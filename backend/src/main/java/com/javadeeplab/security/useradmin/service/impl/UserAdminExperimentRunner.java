package com.javadeeplab.security.useradmin.service.impl;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;

import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Audit;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Matrix;
import com.javadeeplab.security.useradmin.model.UserAdminExperiment;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.service.TraceText;

final class UserAdminExperimentRunner implements UserAdminLabServiceImpl.ExperimentRunner {
    private final DataSource dataSource;

    UserAdminExperimentRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Observation run(UserAdminExperiment experiment, UUID runId) {
        try {
            Facts facts = experiment == UserAdminExperiment.LAST_ADMIN_GUARD
                    ? race(runId)
                    : singleTransaction(experiment, runId);
            try (var fresh = dataSource.getConnection()) {
                return new Observation(facts, new RoleAdminStore(fresh).rowsLeft(runId));
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("User administration experiment failed", failure);
        }
    }

    private Facts singleTransaction(UserAdminExperiment experiment, UUID runId) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            return inTransaction(connection, () -> {
                var store = new RoleAdminStore(connection);
                seed(store, runId);
                Matrix before = matrix(store, runId, "before");
                var service = new RoleAdminService(store);
                switch (experiment) {
                    case ASSIGN_ROLE -> service.grant(runId, "alice", "dave", "MANAGER");
                    case PRIVILEGE_ESCALATION -> {
                        service.grant(runId, "bob", "bob", "ADMIN");
                        service.grant(runId, "bob", "carol", "ADMIN");
                        service.grant(runId, "bob", "dave", "VIEWER");
                    }
                    case SELF_LOCKOUT -> service.revoke(runId, "alice", "alice", "ADMIN");
                    case LAST_ADMIN_GUARD ->
                        throw new IllegalArgumentException("The last admin guard requires two writers");
                }
                return new Facts(before, matrix(store, runId, "after"), store.audits(runId));
            });
        }
    }

    // Reserve three connections for only one race at a time, as in the refresh-token lab.
    private synchronized Facts race(UUID runId) throws SQLException {
        try (var observer = dataSource.getConnection()) {
            var store = new RoleAdminStore(observer);
            try {
                inTransaction(observer, () -> {
                    seed(store, runId);
                    store.seedUser(runId, "erin", "ADMIN");
                    observer.commit();
                    return null;
                });
                Matrix before = matrix(store, runId, "before");
                runCompetingRevokes(runId, observer);
                return new Facts(before, matrix(store, runId, "after"), store.audits(runId));
            } finally {
                inTransaction(observer, () -> {
                    store.cleanup(runId);
                    observer.commit();
                    return null;
                });
            }
        }
    }

    private void runCompetingRevokes(UUID runId, Connection observer) throws SQLException {
        try (var winner = dataSource.getConnection();
                var contender = dataSource.getConnection();
                var worker = Executors.newSingleThreadExecutor()) {
            int winnerPid = backendPid(winner);
            int contenderPid = backendPid(contender);
            var trace = TraceContextHolder.current().orElse(null);
            inTransaction(winner, () -> {
                new RoleAdminService(new RoleAdminStore(winner)).revoke(runId, "alice", "erin", "ADMIN");
                var future = worker.submit(() -> {
                    if (trace != null) {
                        TraceContextHolder.set(trace);
                    }
                    try {
                        return inTransaction(contender, () -> {
                            var decision = new RoleAdminService(new RoleAdminStore(contender))
                                    .revoke(runId, "erin", "alice", "ADMIN");
                            contender.commit();
                            return decision;
                        });
                    } finally {
                        TraceContextHolder.clear();
                    }
                });
                awaitBlocked(observer, winnerPid, contenderPid);
                winner.commit();
                awaitContender(future);
                return null;
            });
        }
    }

    private static void seed(RoleAdminStore store, UUID runId) throws SQLException {
        store.seedUser(runId, "alice", "ADMIN");
        store.seedUser(runId, "bob", "MANAGER");
        store.seedUser(runId, "carol", "VIEWER");
        store.seedUser(runId, "dave", null);
    }

    private static Matrix matrix(RoleAdminStore store, UUID runId, String step) throws SQLException {
        return store.matrix(runId, TraceText.get("sec03.matrix." + step), TraceText.get("sec03.matrix.user"));
    }

    private static <T> T inTransaction(Connection connection, TransactionWork<T> work) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        int isolation = connection.getTransactionIsolation();
        connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        try {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.createStatement()) {
                    statement.execute("SET LOCAL statement_timeout = '5s'");
                    statement.execute("SET LOCAL lock_timeout = '2s'");
                }
                return work.run();
            } finally {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            }
        } finally {
            connection.setTransactionIsolation(isolation);
        }
    }

    private static int backendPid(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
                var rows = statement.executeQuery("SELECT pg_backend_pid()")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static void awaitBlocked(Connection observer, int winnerPid, int contenderPid) throws SQLException {
        long deadline = System.nanoTime() + Duration.ofMillis(1500).toNanos();
        try (var statement = observer.prepareStatement("SELECT ? = ANY(pg_blocking_pids(?))")) {
            statement.setQueryTimeout(2);
            statement.setInt(1, winnerPid);
            statement.setInt(2, contenderPid);
            do {
                try (var rows = statement.executeQuery()) {
                    rows.next();
                    if (rows.getBoolean(1)) {
                        return;
                    }
                }
                Thread.sleep(10);
            } while (System.nanoTime() < deadline);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while observing the admin row lock", failure);
        }
        throw new IllegalStateException("PostgreSQL did not report the contender waiting on the winner");
    }

    private static void awaitContender(Future<?> future) {
        try {
            future.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the admin revoke", failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("The competing admin revoke did not finish normally", failure);
        }
    }

    @FunctionalInterface
    private interface TransactionWork<T> {
        T run() throws SQLException;
    }

    record Facts(Matrix before, Matrix after, List<Audit> decisions) {}

    record Observation(Facts facts, int rowsLeft) {}
}
