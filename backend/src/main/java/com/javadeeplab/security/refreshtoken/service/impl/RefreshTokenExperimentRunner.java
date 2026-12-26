package com.javadeeplab.security.refreshtoken.service.impl;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;

import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult.Calculation;
import com.javadeeplab.security.refreshtoken.model.RefreshTokenExperiment;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenStore.Rotation;
import com.javadeeplab.trace.context.TraceContextHolder;

/** Executes and measures experiments using only the lab table. */
final class RefreshTokenExperimentRunner implements RefreshTokenLabServiceImpl.ExperimentRunner {
    private final DataSource dataSource;
    private final RefreshTokenSqlCapture sqlCapture;
    private final Clock clock;

    RefreshTokenExperimentRunner(DataSource dataSource, RefreshTokenSqlCapture sqlCapture, Clock clock) {
        this.dataSource = dataSource;
        this.sqlCapture = sqlCapture;
        this.clock = clock;
    }

    @Override
    public Observation run(RefreshTokenExperiment experiment, UUID family) {
        var meter = sqlCapture.start();
        try {
            Facts facts = experiment == RefreshTokenExperiment.CONCURRENT_ROTATION
                    ? concurrentRotation(family)
                    : rolledBack(experiment, family);
            return new Observation(facts, rowsLeft(family), meter.statements());
        } catch (SQLException failure) {
            throw new IllegalStateException("Refresh token lab JDBC experiment failed", failure);
        }
    }

    private Facts rolledBack(RefreshTokenExperiment experiment, UUID family) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                setTimeouts(connection);
                var store = new RefreshTokenStore(connection, clock);
                return switch (experiment) {
                    case ROTATION -> rotation(connection, store, family);
                    case REUSE_DETECTION -> reuseDetection(connection, store, family);
                    case EXPIRED -> expired(connection, store, family);
                    case CONCURRENT_ROTATION ->
                        throw new IllegalArgumentException("Experiment needs multiple sessions");
                };
            } finally {
                // Restoring autoCommit to true can commit pending work. Restore it only after a successful rollback.
                connection.rollback();
                connection.setAutoCommit(originalAutoCommit);
            }
        }
    }

    private Facts rotation(Connection connection, RefreshTokenStore store, UUID family) throws SQLException {
        var t1 = store.issue(family);
        var first = store.rotate(t1.raw());
        var t2 = first.child();
        var second = store.rotate(t2.raw());
        var t3 = second.child();
        var root = store.findById(t1.id());
        var middle = store.findById(t2.id());
        var leaf = store.findById(t3.id());
        boolean parentChain = root.parentId() == null
                && root.id().equals(middle.parentId())
                && middle.id().equals(leaf.parentId());
        return new Facts(
                Map.of("T1", t1.masked(), "T2", t2.masked(), "T3", t3.masked()),
                List.of(
                        fact("first rotation outcome", first.outcome(), "ROTATED_OK"),
                        fact("second rotation outcome", second.outcome(), "ROTATED_OK"),
                        fact("family rows", countFamily(connection, family), 3),
                        fact("T1 status", root.status(), "ROTATED"),
                        fact("T2 status", middle.status(), "ROTATED"),
                        fact("T3 status", leaf.status(), "ACTIVE"),
                        fact("parent chain T3 to T2 to T1", parentChain, true),
                        fact(
                                "stored T1 hash matches SHA-256",
                                root.hash().equals(RefreshTokenStore.hash(t1.raw())),
                                true),
                        fact(
                                "stored T1 hash differs from raw token",
                                !root.hash().equals(t1.raw()),
                                true)));
    }

    private Facts reuseDetection(Connection connection, RefreshTokenStore store, UUID family) throws SQLException {
        var t1 = store.issue(family);
        var t2 = store.rotate(t1.raw()).child();
        var replay = store.rotate(t1.raw());
        int rowsAfterReplay = countFamily(connection, family);
        var rejected = store.rotate(t2.raw());
        return new Facts(
                Map.of("T1", t1.masked(), "T2", t2.masked()),
                List.of(
                        fact("replay outcome", replay.outcome(), "REUSE_DETECTED"),
                        fact("revoked rows updated", replay.updatedRows(), 2),
                        fact("T1 status", store.findById(t1.id()).status(), "REVOKED"),
                        fact("T2 status", store.findById(t2.id()).status(), "REVOKED"),
                        fact("child rotation outcome", rejected.outcome(), "REVOKED"),
                        fact("new rows after child rotation", countFamily(connection, family) - rowsAfterReplay, 0),
                        fact("family rows", countFamily(connection, family), 2)));
    }

    private Facts expired(Connection connection, RefreshTokenStore store, UUID family) throws SQLException {
        var token = store.issueExpired(family);
        var attempt = store.rotate(token.raw());
        return new Facts(
                Map.of("T1", token.masked()),
                List.of(
                        fact("rotation outcome", attempt.outcome(), "EXPIRED"),
                        fact("family rows", countFamily(connection, family), 1),
                        fact("T1 status", store.findById(token.id()).status(), "ACTIVE")));
    }

    // Only one race at a time can reserve three pool connections. Other experiments borrow one at a time.
    private synchronized Facts concurrentRotation(UUID family) throws SQLException {
        try {
            var token = inCommittedTransaction(connection -> new RefreshTokenStore(connection, clock).issue(family));
            try (var winner = dataSource.getConnection();
                    var contender = dataSource.getConnection();
                    var observer = dataSource.getConnection()) {
                beginReadCommitted(winner);
                beginReadCommitted(contender);
                var first = new RefreshTokenStore(winner, clock).rotate(token.raw());
                int winnerPid = backendPid(winner);
                int contenderPid = backendPid(contender);
                var trace = TraceContextHolder.current().orElse(null);
                try (var worker = Executors.newSingleThreadExecutor()) {
                    var future = worker.submit(() -> {
                        if (trace != null) {
                            TraceContextHolder.set(trace);
                        }
                        try {
                            return new RefreshTokenStore(contender, clock).rotate(token.raw());
                        } finally {
                            TraceContextHolder.clear();
                        }
                    });
                    awaitBlocked(observer, winnerPid, contenderPid);
                    winner.commit();
                    var second = awaitRotation(future);
                    contender.rollback();
                    return new Facts(
                            Map.of("T1", token.masked(), "T2", first.child().masked()),
                            List.of(
                                    fact("C blocked on B before commit", true, true),
                                    fact("B updated rows", first.updatedRows(), 1),
                                    fact("C updated rows", second.updatedRows(), 0),
                                    fact("B outcome", first.outcome(), "ROTATED_OK"),
                                    fact("C outcome", second.outcome(), "CONCURRENT_LOSER"),
                                    fact(
                                            "T2 status after the race",
                                            new RefreshTokenStore(observer, clock)
                                                    .findById(first.child().id())
                                                    .status(),
                                            "ACTIVE")));
                }
            }
        } finally {
            inCommittedTransaction(connection -> {
                try (var statement =
                        connection.prepareStatement("DELETE FROM lab_sec_refresh_token WHERE family_id = ?")) {
                    statement.setObject(1, family);
                    return statement.executeUpdate();
                }
            });
        }
    }

    private static void beginReadCommitted(Connection connection) throws SQLException {
        connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        connection.setAutoCommit(false);
        setTimeouts(connection);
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
            throw new IllegalStateException("Interrupted while observing the row lock", failure);
        }
        throw new IllegalStateException("PostgreSQL did not report the contender waiting on the winner");
    }

    private static Rotation awaitRotation(Future<Rotation> future) {
        try {
            return future.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the contender", failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Refresh token contender did not finish normally", failure);
        }
    }

    private static void setTimeouts(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("SET LOCAL statement_timeout = '5s'");
            statement.execute("SET LOCAL lock_timeout = '2s'");
        }
    }

    private <T> T inCommittedTransaction(SqlWork<T> work) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                setTimeouts(connection);
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        }
    }

    private int rowsLeft(UUID family) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            return countFamily(connection, family);
        }
    }

    private static int countFamily(Connection connection, UUID family) throws SQLException {
        try (var statement =
                connection.prepareStatement("SELECT count(*) FROM lab_sec_refresh_token WHERE family_id = ?")) {
            statement.setObject(1, family);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    @FunctionalInterface
    private interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    record Observation(Facts facts, int rowsLeft, List<String> sql) {}

    private static Calculation fact(String expression, Object value, Object expected) {
        String actual = value.toString();
        String target = expected.toString();
        return new Calculation(expression, expected.getClass().getSimpleName(), actual, target, actual.equals(target));
    }

    record Facts(Map<String, String> tokens, List<Calculation> calculations) {}
}
