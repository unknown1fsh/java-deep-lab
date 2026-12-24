package com.javadeeplab.springcore.aop.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.javadeeplab.springcore.aop.Audited;
import com.javadeeplab.springcore.aop.dto.SelfInvocationResult.CallStep;

/**
 * The demo beans of the self-invocation lab. None of the classes carries a stereotype annotation and they are never
 * component-scanned: each experiment registers {@link AopConfig} in its own fresh child context, so no demo bean,
 * aspect or transaction manager can enter the running application context.
 */
public final class SelfInvocationDemoComponents {

    private SelfInvocationDemoComponents() {}

    /**
     * Enables AspectJ auto-proxying and annotation-driven transactions for the child context. It deliberately has no
     * {@code @Component} or {@code @Configuration} stereotype that the main component scan could pick up; the lab
     * registers it explicitly.
     */
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    @EnableTransactionManagement
    public static class AopConfig {

        @Bean
        public Recorder recorder() {
            return new Recorder();
        }

        @Bean
        public AuditAspect auditAspect(Recorder recorder) {
            return new AuditAspect(recorder);
        }

        @Bean
        public GreetingService greetingService(Recorder recorder, ObjectProvider<GreetingService> self) {
            return new GreetingService(recorder, self);
        }

        @Bean
        public PlatformTransactionManager transactionManager(Recorder recorder) {
            return new CountingTransactionManager(recorder);
        }
    }

    /** Per-run state registered as a bean in one child context. All reads and writes are thread-safe. */
    public static class Recorder {

        private final AtomicInteger adviceCount = new AtomicInteger();
        private final AtomicInteger innerExecutions = new AtomicInteger();
        private final AtomicInteger transactionsBegun = new AtomicInteger();
        private final List<CallStep> steps = new ArrayList<>();
        private final List<Boolean> activeTransactionObservations = new CopyOnWriteArrayList<>();

        /** Appends one observed step with the next 1-based sequence number. */
        public synchronized void step(String from, String to, String note) {
            steps.add(new CallStep(steps.size() + 1, from, to, note));
        }

        /** Snapshot of the steps recorded so far, in real call order. */
        public synchronized List<CallStep> steps() {
            return List.copyOf(steps);
        }

        public int incrementAdvice() {
            return adviceCount.incrementAndGet();
        }

        public int adviceCount() {
            return adviceCount.get();
        }

        public int recordInnerExecution() {
            return innerExecutions.incrementAndGet();
        }

        public int innerExecutions() {
            return innerExecutions.get();
        }

        public int incrementTransactionsBegun() {
            return transactionsBegun.incrementAndGet();
        }

        public int transactionsBegun() {
            return transactionsBegun.get();
        }

        public void recordTransactionActive(boolean active) {
            activeTransactionObservations.add(active);
        }

        public List<Boolean> activeTransactionObservations() {
            return List.copyOf(activeTransactionObservations);
        }
    }

    /** The {@code @Around} advice that counts every invocation of an {@link Audited} method. */
    @Aspect
    public static class AuditAspect {

        private final Recorder recorder;

        public AuditAspect(Recorder recorder) {
            this.recorder = recorder;
        }

        @Around("@annotation(com.javadeeplab.springcore.aop.Audited)")
        public Object aroundAudited(ProceedingJoinPoint joinPoint) throws Throwable {
            String method = joinPoint.getSignature().getName();
            recorder.step(
                    "proxy",
                    "advice",
                    "@Around advice matched @" + Audited.class.getSimpleName() + " on " + method + "()");
            recorder.incrementAdvice();
            recorder.step("advice", "target." + method, "proceed() invokes " + method + "() on the target");
            Object result = joinPoint.proceed();
            recorder.step("target." + method, "advice", method + "() returned; the advice completes");
            return result;
        }
    }

    /**
     * A demo bean whose {@code inner()} is {@code @Audited} and whose {@code innerTx()} is
     * {@code @Transactional(REQUIRES_NEW)}. The outer methods call {@code this.inner...()} directly, while the
     * {@code ...ViaProxy} methods ask an injected {@link ObjectProvider} for the bean and therefore get the Spring
     * proxy.
     */
    public static class GreetingService {

        private final Recorder recorder;
        private final ObjectProvider<GreetingService> self;

        public GreetingService(Recorder recorder, ObjectProvider<GreetingService> self) {
            this.recorder = recorder;
            this.self = self;
        }

        public void outer() {
            recorder.step(
                    "proxy", "target.outer", "outer() is not @Audited; the proxy invokes the target method directly");
            recorder.step(
                    "target.outer",
                    "target.inner",
                    "this.inner() calls the target directly and never goes back through the proxy");
            inner();
            recorder.step(
                    "target.inner",
                    "target.outer",
                    "inner() returned without advice; advice count is " + recorder.adviceCount());
            recorder.step("target.outer", "caller", "outer() returned to the caller");
        }

        @Audited
        public void inner() {
            recorder.recordInnerExecution();
        }

        public void outerViaProxy() {
            recorder.step(
                    "proxy",
                    "target.outer",
                    "outerViaProxy() is not @Audited; the proxy invokes the target method directly");
            GreetingService proxy = self.getObject();
            recorder.step(
                    "target.outer",
                    "proxy",
                    "ObjectProvider.getObject() returns the self proxy "
                            + proxy.getClass().getSimpleName());
            proxy.inner();
            recorder.step("advice", "target.outer", "inner() returned through the self proxy to outerViaProxy()");
            recorder.step("target.outer", "caller", "outerViaProxy() returned to the caller");
        }

        public void outerTx() {
            recorder.step(
                    "proxy",
                    "target.outer",
                    "outerTx() is not @Transactional; the proxy invokes the target method directly");
            recorder.step(
                    "target.outer",
                    "target.inner",
                    "this.innerTx() calls the target directly, bypassing the proxy and its transaction interceptor");
            innerTx();
            recorder.step(
                    "target.outer",
                    "caller",
                    "outerTx() returned; transactions begun so far: " + recorder.transactionsBegun());
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void innerTx() {
            boolean active = TransactionSynchronizationManager.isActualTransactionActive();
            recorder.recordTransactionActive(active);
            if (active) {
                recorder.step(
                        "advice",
                        "target.inner",
                        "innerTx() entered inside the transaction; actualTransactionActive=true");
                recorder.step(
                        "target.inner",
                        "advice",
                        "innerTx() returning to the transaction interceptor; actualTransactionActive=true");
            } else {
                recorder.step(
                        "target.inner",
                        "target.outer",
                        "innerTx() returned with actualTransactionActive=false; no transaction was begun");
            }
        }

        public void outerTxViaProxy() {
            recorder.step(
                    "proxy",
                    "target.outer",
                    "outerTxViaProxy() is not annotated; the proxy invokes the target method directly");
            GreetingService proxy = self.getObject();
            recorder.step("target.outer", "proxy", "ObjectProvider.getObject() returns the self proxy");
            proxy.innerTx();
            recorder.step(
                    "advice",
                    "target.outer",
                    "innerTx() returned through the transaction interceptor to outerTxViaProxy()");
            recorder.step(
                    "target.outer",
                    "caller",
                    "outerTxViaProxy() returned; transactions begun so far: " + recorder.transactionsBegun());
        }
    }

    /**
     * An in-memory {@link PlatformTransactionManager} that needs no database: it counts every {@code doBegin} call
     * and records the transaction steps in the per-run {@link Recorder}.
     */
    public static class CountingTransactionManager extends AbstractPlatformTransactionManager {

        private final Recorder recorder;

        public CountingTransactionManager(Recorder recorder) {
            this.recorder = recorder;
        }

        @Override
        protected Object doGetTransaction() {
            return new InMemoryTransaction();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            int count = recorder.incrementTransactionsBegun();
            recorder.step(
                    "advice",
                    "txManager",
                    "getTransaction(REQUIRES_NEW) asks the transaction manager to begin a transaction");
            recorder.step("txManager", "advice", "doBegin() opened in-memory transaction #" + count);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            recorder.step("advice", "txManager", "commit() asks the transaction manager to finish");
            recorder.step("txManager", "advice", "doCommit() finished the in-memory transaction");
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            recorder.step("advice", "txManager", "rollback() asks the transaction manager to roll back");
            recorder.step("txManager", "advice", "doRollback() rolled back the in-memory transaction");
        }

        private static final class InMemoryTransaction {}
    }
}
