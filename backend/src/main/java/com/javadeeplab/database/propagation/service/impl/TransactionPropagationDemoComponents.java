package com.javadeeplab.database.propagation.service.impl;

import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The demo beans of the transaction propagation lab. None of the classes carries a stereotype annotation and they are
 * never component-scanned: each experiment registers {@link PropagationConfig} in its own fresh child context with the
 * application's {@link DataSource} registered as a plain singleton (not a disposable bean, so closing the child context
 * never closes the pool). No demo bean or transaction manager can therefore enter the running application context.
 */
public final class TransactionPropagationDemoComponents {

    static final String INSERT_EVENT = "INSERT INTO lab_tx_event (run_id, label) VALUES (?, ?)";

    private TransactionPropagationDemoComponents() {}

    /**
     * Enables annotation-driven transactions (CGLIB proxies) for the child context and provides a JDBC
     * {@link DataSourceTransactionManager}. That manager natively supports nested transactions through JDBC savepoints
     * once {@code nestedTransactionAllowed} is enabled, which is why {@code NESTED} can roll back only the inner row.
     */
    @EnableTransactionManagement
    public static class PropagationConfig {

        @Bean
        public PropagationProbe propagationProbe() {
            return new PropagationProbe();
        }

        @Bean
        public JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        public PlatformTransactionManager transactionManager(DataSource dataSource) {
            DataSourceTransactionManager manager = new DataSourceTransactionManager(dataSource);
            manager.setNestedTransactionAllowed(true);
            return manager;
        }

        @Bean
        public InnerTxBean innerTxBean(JdbcTemplate jdbcTemplate, PropagationProbe probe) {
            return new InnerTxBean(jdbcTemplate, probe);
        }

        @Bean
        public OuterTxBean outerTxBean(JdbcTemplate jdbcTemplate, InnerTxBean inner) {
            return new OuterTxBean(jdbcTemplate, inner);
        }
    }

    /** Per-run observations recorded inside the inner methods; a fresh probe bean exists per child context. */
    public static class PropagationProbe {

        private boolean ran;
        private boolean active;
        private boolean joinedOuter;
        private boolean newTransaction;
        private String thrownException;

        /** Records whether the inner method ran inside an actual transaction that it started or joined. */
        public synchronized void record(boolean active, boolean joinedOuter, boolean newTransaction) {
            this.ran = true;
            this.active = active;
            this.joinedOuter = joinedOuter;
            this.newTransaction = newTransaction;
        }

        /** Records the exception whose simple class name the inner method threw on purpose (NESTED). */
        public synchronized void recordThrown(RuntimeException exception) {
            this.thrownException = exception.getClass().getSimpleName();
        }

        public synchronized boolean ran() {
            return ran;
        }

        public synchronized boolean active() {
            return active;
        }

        public synchronized boolean joinedOuter() {
            return joinedOuter;
        }

        public synchronized boolean newTransaction() {
            return newTransaction;
        }

        public synchronized String thrownException() {
            return thrownException;
        }
    }

    /**
     * The inner bean: one {@code @Transactional} method per propagation type. Outer methods receive this bean through
     * dependency injection, so every call goes through the Spring proxy and its transaction interceptor; there is no
     * self-invocation. Each method writes a row labeled {@code inner} through the {@link JdbcTemplate}.
     *
     * <p>The probe records two Spring API readings inside the method:
     *
     * <ul>
     *   <li>{@link TransactionSynchronizationManager#isActualTransactionActive()} is the thread-local flag Spring sets
     *       while a real transaction (or a nested savepoint status inside one) is active. It is false for SUPPORTS and
     *       NOT_SUPPORTED when no transaction exists.
     *   <li>{@link TransactionAspectSupport#currentTransactionStatus()}{@code .isNewTransaction()} is true only when
     *       this call's transaction interceptor started a brand new transaction (REQUIRES_NEW, or REQUIRED with no
     *       outer). It is false when the interceptor joined the caller's transaction (REQUIRED join) or created a
     *       savepoint inside it (NESTED). It is only read while an actual transaction is active, because that is the
     *       only case where a real transaction status is bound to the inner call.
     * </ul>
     *
     * <p>Therefore {@code joinedOuter = active && !newTransaction}: the inner call runs inside a transaction it did
     * not start (a REQUIRED join or a NESTED savepoint on the same connection). Comparing the connection identity in
     * {@link TransactionSynchronizationManager#getResourceMap()} gives the same answer (one shared
     * {@code ConnectionHolder} for joined/NESTED, none for SUPPORTS/NOT_SUPPORTED, a separate holder for
     * REQUIRES_NEW), but {@code isNewTransaction()} is the public transaction status API and states the distinction
     * directly.
     */
    public static class InnerTxBean {

        private final JdbcTemplate jdbcTemplate;
        private final PropagationProbe probe;

        public InnerTxBean(JdbcTemplate jdbcTemplate, PropagationProbe probe) {
            this.jdbcTemplate = jdbcTemplate;
            this.probe = probe;
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void required(UUID runId) {
            enter(runId, "inner");
        }

        @Transactional(propagation = Propagation.SUPPORTS)
        public void supports(UUID runId) {
            enter(runId, "inner");
        }

        @Transactional(propagation = Propagation.MANDATORY)
        public void mandatory(UUID runId) {
            enter(runId, "inner");
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void requiresNew(UUID runId) {
            enter(runId, "inner");
        }

        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        public void notSupported(UUID runId) {
            enter(runId, "inner");
        }

        @Transactional(propagation = Propagation.NEVER)
        public void never(UUID runId) {
            enter(runId, "inner");
        }

        @Transactional(propagation = Propagation.NESTED)
        public void nested(UUID runId) {
            enter(runId, "inner");
            IllegalStateException failure = new IllegalStateException("nested inner failed on purpose");
            probe.recordThrown(failure);
            throw failure;
        }

        private void enter(UUID runId, String label) {
            boolean active = TransactionSynchronizationManager.isActualTransactionActive();
            boolean newTransaction = active
                    && TransactionAspectSupport.currentTransactionStatus().isNewTransaction();
            boolean joinedOuter = active && !newTransaction;
            probe.record(active, joinedOuter, newTransaction);
            jdbcTemplate.update(INSERT_EVENT, runId, label);
        }
    }

    /**
     * The outer bean: {@code @Transactional(REQUIRED)} methods that write a row labeled {@code outer}, call the inner
     * bean through its Spring proxy and then either mark the transaction rollback-only (so the outer interceptor rolls
     * it back on return), let an exception roll it back, or catch the inner failure so the outer transaction commits.
     */
    public static class OuterTxBean {

        private final JdbcTemplate jdbcTemplate;
        private final InnerTxBean inner;

        public OuterTxBean(JdbcTemplate jdbcTemplate, InnerTxBean inner) {
            this.jdbcTemplate = jdbcTemplate;
            this.inner = inner;
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void requiredThenRollback(UUID runId) {
            jdbcTemplate.update(INSERT_EVENT, runId, "outer");
            inner.required(runId);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void requiresNewThenRollback(UUID runId) {
            jdbcTemplate.update(INSERT_EVENT, runId, "outer");
            inner.requiresNew(runId);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void notSupportedThenRollback(UUID runId) {
            jdbcTemplate.update(INSERT_EVENT, runId, "outer");
            inner.notSupported(runId);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void neverInsideOuter(UUID runId) {
            jdbcTemplate.update(INSERT_EVENT, runId, "outer");
            inner.never(runId);
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void nestedWithCatch(UUID runId) {
            jdbcTemplate.update(INSERT_EVENT, runId, "outer");
            try {
                inner.nested(runId);
            } catch (IllegalStateException expected) {
                // Caught on purpose: the NESTED savepoint was already rolled back by the inner interceptor, so the
                // outer transaction is still healthy and commits the outer row only.
            }
        }
    }
}
