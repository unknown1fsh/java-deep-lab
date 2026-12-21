package com.javadeeplab.trace.instrumentation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import javax.sql.DataSource;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;
import com.zaxxer.hikari.HikariDataSource;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.lifecycle.JdbcLifecycleEventListenerAdapter;

/**
 * Connection pool observation (TE-06) through datasource-proxy lifecycle callbacks: the moment
 * HikariCP hands out a connection (with the wait time it cost) and the moment the caller returns it
 * (with how long it was held), each with a snapshot of the pool.
 *
 * <p>Both events carry the connection id the SQL events use. The transaction that held the
 * connection is taken from the lease when the borrow happened inside a running transaction; a
 * borrow at transaction begin (Hibernate acquires the connection in {@code doBegin}, before the
 * transaction id is announced) is named on the release event, while the transaction is on the
 * stack. A second {@code close()} of the same connection (Spring and Hibernate both release it)
 * finds no lease and is ignored — the return was already recorded.
 */
public class HikariPoolTraceListener extends JdbcLifecycleEventListenerAdapter {

    /** What the pool charged a borrower: when it got the connection and which transaction asked for it. */
    private record Lease(long acquiredNanos, String transactionId) {}

    private final Supplier<TraceRecorder> recorderSupplier;
    private final Supplier<DataSource> poolOwnerSupplier;

    /** connectionId → open lease. Entries are removed on close, so the map tracks live borrowings. */
    private final ConcurrentHashMap<String, Lease> leases = new ConcurrentHashMap<>();

    /** Suppliers: the DataSource is created before the recorder; resolve lazily on first checkout. */
    public HikariPoolTraceListener(Supplier<TraceRecorder> recorderSupplier, Supplier<DataSource> poolOwnerSupplier) {
        this.recorderSupplier = recorderSupplier;
        this.poolOwnerSupplier = poolOwnerSupplier;
    }

    @Override
    public void afterGetConnection(MethodExecutionContext context) {
        TraceRecorder recorder = recorderSupplier.get();
        if (!recorder.isActive()) {
            return;
        }
        boolean failed = context.getThrown() != null;
        String connectionId = connectionId(context);
        String transactionId = TraceContextHolder.current()
                .map(TraceContext::currentTransactionId)
                .orElse(null);
        if (!failed) {
            leases.put(connectionId, new Lease(System.nanoTime(), transactionId));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("connectionId", connectionId);
        data.put("waitMillis", context.getElapsedTime());
        poolSnapshot().ifPresent(snapshot -> data.put("pool", snapshot));
        recorder.record(TraceRecorder.event(
                        EventType.JDBC,
                        Layer.POOL,
                        "Connection " + connectionId + " acquired (waited " + context.getElapsedTime() + " ms)")
                .status(failed ? TraceStatus.FAILED : TraceStatus.SUCCESS)
                .durationMicros(context.getElapsedTime() * 1_000)
                .transactionId(transactionId)
                .className("com.zaxxer.hikari.HikariDataSource")
                .methodName("getConnection")
                .data(data)
                .explanation(
                        failed
                                ? TraceText.get("pool.acquire.no", String.valueOf(context.getThrown()))
                                : TraceText.get("pool.acquire.yes"))
                .educationalNote(TraceText.get("pool.note")));
    }

    @Override
    public void afterClose(MethodExecutionContext context) {
        String connectionId = connectionId(context);
        Lease lease = leases.remove(connectionId);
        if (lease == null) {
            // Either the connection was borrowed outside a traced request, or this is the second
            // close() of a connection Spring and Hibernate both release — already recorded.
            return;
        }
        TraceRecorder recorder = recorderSupplier.get();
        if (!recorder.isActive()) {
            return;
        }
        long heldMillis = Math.round((System.nanoTime() - lease.acquiredNanos()) / 1_000_000.0);
        // The lease names the transaction when the borrow happened inside one; a borrow at
        // transaction begin (before the TX id was announced) falls back to the current stack,
        // where the transaction still sits while the connection is being returned.
        String transactionId = lease.transactionId() != null
                ? lease.transactionId()
                : TraceContextHolder.current()
                        .map(TraceContext::currentTransactionId)
                        .orElse(null);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("connectionId", connectionId);
        data.put("heldMillis", heldMillis);
        poolSnapshot().ifPresent(snapshot -> data.put("pool", snapshot));
        recorder.record(TraceRecorder.event(
                        EventType.JDBC,
                        Layer.POOL,
                        "Connection " + connectionId + " released (held " + heldMillis + " ms)")
                .status(context.getThrown() == null ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                .transactionId(transactionId)
                .className("com.zaxxer.hikari.HikariDataSource")
                .methodName("close")
                .data(data)
                .explanation(TraceText.get("pool.release")));
    }

    private static String connectionId(MethodExecutionContext context) {
        return context.getConnectionInfo() == null
                ? "?"
                : context.getConnectionInfo().getConnectionId();
    }

    /** Active/idle/total/awaiting of the Hikari pool, when the wrapped DataSource is a Hikari one. */
    private Optional<Map<String, Object>> poolSnapshot() {
        return Optional.ofNullable(poolOwnerSupplier.get())
                .filter(HikariDataSource.class::isInstance)
                .map(HikariDataSource.class::cast)
                .map(HikariDataSource::getHikariPoolMXBean)
                .map(bean -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("active", bean.getActiveConnections());
                    snapshot.put("idle", bean.getIdleConnections());
                    snapshot.put("total", bean.getTotalConnections());
                    snapshot.put("awaiting", bean.getThreadsAwaitingConnection());
                    return snapshot;
                });
    }
}
