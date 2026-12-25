package com.javadeeplab.database.rollback.service.impl;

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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The demo beans of the transaction rollback lab. None of the classes carries a stereotype annotation and they are
 * never component-scanned: each experiment registers {@link RollbackConfig} in its own fresh child context with the
 * application's {@link DataSource} registered as a plain singleton (not a disposable bean, so closing the child context
 * never closes the pool). No demo bean or transaction manager can therefore enter the running application context.
 */
public final class TransactionRollbackDemoComponents {

    static final String INSERT_EVENT = "INSERT INTO lab_tx_event (run_id, label) VALUES (?, ?)";

    private TransactionRollbackDemoComponents() {}

    /**
     * A checked exception on purpose: Spring's default rollback rule does not roll back on checked exceptions, which is
     * the trap this lab teaches. {@code rollbackFor} can opt it in and {@code noRollbackFor} can opt a runtime
     * exception out.
     */
    public static class LabCheckedException extends Exception {

        private static final long serialVersionUID = 1L;

        public LabCheckedException(String message) {
            super(message);
        }
    }

    /**
     * Enables annotation-driven transactions (CGLIB proxies) for the child context and provides a JDBC
     * {@link DataSourceTransactionManager}.
     */
    @EnableTransactionManagement
    public static class RollbackConfig {

        @Bean
        public RollbackProbe rollbackProbe() {
            return new RollbackProbe();
        }

        @Bean
        public JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        public PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        public RollbackTxBean rollbackTxBean(JdbcTemplate jdbcTemplate, RollbackProbe probe) {
            return new RollbackTxBean(jdbcTemplate, probe);
        }

        @Bean
        public RollbackInnerBean rollbackInnerBean(JdbcTemplate jdbcTemplate, RollbackProbe probe) {
            return new RollbackInnerBean(jdbcTemplate, probe);
        }

        @Bean
        public RollbackOuterBean rollbackOuterBean(
                JdbcTemplate jdbcTemplate, RollbackInnerBean inner, RollbackProbe probe) {
            return new RollbackOuterBean(jdbcTemplate, inner, probe);
        }
    }

    /**
     * Per-run observations recorded through a {@link TransactionSynchronization}: Spring calls
     * {@code afterCompletion(int status)} once the proxy has either committed ({@code STATUS_COMMITTED}) or rolled
     * back ({@code STATUS_ROLLED_BACK}) the transaction. A fresh probe bean exists per child context.
     */
    public static class RollbackProbe {

        private Boolean rolledBack;

        /** Registers a synchronization on the active transaction so its real completion status is recorded. */
        public synchronized void watchTransaction() {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        recordCompletion(status);
                    }
                });
            }
        }

        private synchronized void recordCompletion(int status) {
            this.rolledBack = status == TransactionSynchronization.STATUS_ROLLED_BACK;
        }

        public synchronized boolean rolledBack() {
            return Boolean.TRUE.equals(rolledBack);
        }
    }

    /**
     * The single-method bean: one {@code @Transactional} method per rollback-rule experiment. Each method writes one
     * row labeled with the experiment slug through the {@link JdbcTemplate}, registers the completion probe, and then
     * does what the experiment needs: throw an unchecked exception, throw a checked exception, throw with
     * {@code rollbackFor} or {@code noRollbackFor}, catch the exception inside the method, throw an {@link Error}, or
     * mark the transaction rollback-only.
     */
    public static class RollbackTxBean {

        private final JdbcTemplate jdbcTemplate;
        private final RollbackProbe probe;

        public RollbackTxBean(JdbcTemplate jdbcTemplate, RollbackProbe probe) {
            this.jdbcTemplate = jdbcTemplate;
            this.probe = probe;
        }

        @Transactional
        public void runtimeException(UUID runId) {
            writeRow(runId, "runtime-exception");
            throw new IllegalStateException("runtime failure on purpose");
        }

        @Transactional
        public void checkedException(UUID runId) throws LabCheckedException {
            writeRow(runId, "checked-exception");
            throw new LabCheckedException("checked failure on purpose");
        }

        @Transactional(rollbackFor = LabCheckedException.class)
        public void rollbackFor(UUID runId) throws LabCheckedException {
            writeRow(runId, "rollback-for");
            throw new LabCheckedException("checked failure with rollbackFor on purpose");
        }

        @Transactional(noRollbackFor = IllegalArgumentException.class)
        public void noRollbackFor(UUID runId) {
            writeRow(runId, "no-rollback-for");
            throw new IllegalArgumentException("runtime failure with noRollbackFor on purpose");
        }

        @Transactional
        public void caughtInside(UUID runId) {
            writeRow(runId, "caught-inside");
            try {
                throw new IllegalStateException("caught inside on purpose");
            } catch (IllegalStateException expected) {
                // Swallowed on purpose: nothing reaches the proxy, so the interceptor commits the transaction.
            }
        }

        @Transactional
        public void error(UUID runId) {
            writeRow(runId, "error");
            throw new AssertionError("error failure on purpose");
        }

        @Transactional
        public void setRollbackOnly(UUID runId) {
            writeRow(runId, "set-rollback-only");
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        }

        private void writeRow(UUID runId, String label) {
            probe.watchTransaction();
            jdbcTemplate.update(INSERT_EVENT, runId, label);
        }
    }

    /**
     * The inner bean of the unexpected-rollback experiment: a REQUIRED method that writes a row labeled {@code inner}
     * and throws an unchecked exception. Because it joins the outer transaction through its own proxy, its
     * transaction interceptor marks the shared transaction rollback-only without physically rolling it back.
     */
    public static class RollbackInnerBean {

        private final JdbcTemplate jdbcTemplate;
        private final RollbackProbe probe;

        public RollbackInnerBean(JdbcTemplate jdbcTemplate, RollbackProbe probe) {
            this.jdbcTemplate = jdbcTemplate;
            this.probe = probe;
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void writeAndFail(UUID runId) {
            probe.watchTransaction();
            jdbcTemplate.update(INSERT_EVENT, runId, "inner");
            throw new IllegalStateException("inner failure on purpose");
        }
    }

    /**
     * The outer bean of the unexpected-rollback experiment: a REQUIRED method that writes a row labeled {@code outer},
     * calls the inner bean through its proxy and catches the inner runtime exception. The outer method therefore
     * returns normally, but the shared transaction is already rollback-only, so the outer proxy commit throws
     * {@code UnexpectedRollbackException} and the transaction rolls back.
     */
    public static class RollbackOuterBean {

        private final JdbcTemplate jdbcTemplate;
        private final RollbackInnerBean inner;
        private final RollbackProbe probe;

        public RollbackOuterBean(JdbcTemplate jdbcTemplate, RollbackInnerBean inner, RollbackProbe probe) {
            this.jdbcTemplate = jdbcTemplate;
            this.inner = inner;
            this.probe = probe;
        }

        @Transactional(propagation = Propagation.REQUIRED)
        public void writeThenCallFailingInner(UUID runId) {
            probe.watchTransaction();
            jdbcTemplate.update(INSERT_EVENT, runId, "outer");
            try {
                inner.writeAndFail(runId);
            } catch (IllegalStateException expected) {
                // Caught on purpose: the inner REQUIRED interceptor already marked the shared transaction
                // rollback-only, so the outer commit will fail with UnexpectedRollbackException.
            }
        }
    }
}
