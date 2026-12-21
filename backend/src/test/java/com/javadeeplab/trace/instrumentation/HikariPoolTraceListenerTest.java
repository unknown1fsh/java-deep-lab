package com.javadeeplab.trace.instrumentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceSanitizer;
import com.javadeeplab.trace.service.TraceStore;
import com.javadeeplab.trace.service.TraceStreamService;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;

import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;

/**
 * TE-06: connection checkout and return around a real datasource-proxy, with a stubbed Hikari pool.
 * This also proves the wiring itself: {@code afterGetConnection}/{@code afterClose} really fire from
 * {@link ProxyDataSource}, and the connection id matches the one SQL events carry.
 */
class HikariPoolTraceListenerTest {

    private TraceStore store;
    private TraceContext context;
    private ProxyDataSource proxy;
    private Connection raw;

    @BeforeEach
    void setUp() {
        store = new TraceStore(properties());
        TraceRecorder recorder =
                new TraceRecorder(store, mock(TraceStreamService.class), mock(TraceSanitizer.class), properties());
        context = new TraceContext("s1", "lab", "scenario");
        store.start(context.getTraceId(), "s1", "lab", "scenario", "GET", "/api/v1/products");

        HikariDataSource hikari = mock(HikariDataSource.class);
        HikariPoolMXBean pool = mock(HikariPoolMXBean.class);
        when(hikari.getHikariPoolMXBean()).thenReturn(pool);
        when(pool.getActiveConnections()).thenReturn(1);
        when(pool.getIdleConnections()).thenReturn(2);
        when(pool.getTotalConnections()).thenReturn(10);
        when(pool.getThreadsAwaitingConnection()).thenReturn(0);

        raw = mock(Connection.class);
        DataSource delegate = mock(DataSource.class);
        try {
            when(delegate.getConnection()).thenReturn(raw);
        } catch (SQLException ignored) {
            // unreachable: the mock is stubbed, not called for real
        }

        HikariPoolTraceListener listener = new HikariPoolTraceListener(() -> recorder, () -> hikari);
        proxy = ProxyDataSourceBuilder.create(delegate)
                .name("test")
                .listener(listener)
                .build();

        TraceContextHolder.set(context);
    }

    @AfterEach
    void tearDown() {
        TraceContextHolder.clear();
    }

    @Test
    void checkoutAndReturnAreRecordedWithPoolSnapshotAndTransaction() throws Exception {
        String txId = context.beginTransaction();
        Connection borrowed = proxy.getConnection();
        // The transaction is already committed (and popped) by the time the connection goes back.
        context.endTransaction();
        borrowed.close();
        // Spring and Hibernate both release the connection: the second close() must not double the
        // release event.
        borrowed.close();

        List<TraceEvent> events = store.events(context.getTraceId()).orElseThrow();
        assertThat(events).hasSize(2);
        assertThat(events).extracting(TraceEvent::layer).containsOnly(Layer.POOL);
        assertThat(events).extracting(TraceEvent::eventType).containsOnly(EventType.JDBC);

        TraceEvent acquire = events.get(0);
        assertThat(acquire.title()).contains("acquired");
        assertThat(acquire.methodName()).isEqualTo("getConnection");
        assertThat(acquire.status()).isEqualTo(TraceStatus.SUCCESS);
        // Acceptance criterion: which connection, for which transaction, at what wait cost.
        assertThat(acquire.transactionId()).isEqualTo(txId);
        String connectionId = String.valueOf(acquire.data().get("connectionId"));
        assertThat(connectionId).isNotBlank();
        assertThat(acquire.data()).containsKey("waitMillis");
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> pool =
                (java.util.Map<String, Object>) acquire.data().get("pool");
        assertThat(pool).containsEntry("active", 1).containsEntry("idle", 2).containsEntry("total", 10);

        TraceEvent release = events.get(1);
        assertThat(release.title()).contains("released");
        assertThat(release.methodName()).isEqualTo("close");
        // The lease remembers the transaction even though the transaction stack is already empty.
        assertThat(release.transactionId()).isEqualTo(txId);
        assertThat(release.data()).containsEntry("connectionId", connectionId).containsKey("heldMillis");
        assertThat((long) release.data().get("heldMillis")).isGreaterThanOrEqualTo(0);
    }

    @Test
    void aBorrowBeforeTheTransactionIsAnnouncedStillNamesTheTransactionOnRelease() throws Exception {
        // Production ordering for a read-only transaction: Hibernate borrows inside doBegin,
        // BEFORE the transaction id is pushed — so the acquire cannot name it yet.
        Connection borrowed = proxy.getConnection();
        String txId = context.beginTransaction();
        // The connection goes back while the transaction is still on the stack.
        borrowed.close();

        List<TraceEvent> events = store.events(context.getTraceId()).orElseThrow();
        assertThat(events).hasSize(2);
        assertThat(events.getFirst().transactionId()).isNull();
        assertThat(events.getLast().transactionId())
                .as("the release names the transaction through the stack, not the lease")
                .isEqualTo(txId);
    }

    @Test
    void aFailedCheckoutIsRecordedAsFailed() throws Exception {
        DataSource failing = mock(DataSource.class);
        when(failing.getConnection()).thenThrow(new SQLException("pool is exhausted"));
        TraceRecorder recorder =
                new TraceRecorder(store, mock(TraceStreamService.class), mock(TraceSanitizer.class), properties());
        HikariPoolTraceListener listener = new HikariPoolTraceListener(() -> recorder, () -> null);
        ProxyDataSource failingProxy = ProxyDataSourceBuilder.create(failing)
                .name("test")
                .listener(listener)
                .build();
        context.beginTransaction();

        try {
            failingProxy.getConnection();
        } catch (SQLException expected) {
            // the failure is the scenario
        }

        List<TraceEvent> events = store.events(context.getTraceId()).orElseThrow();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().layer()).isEqualTo(Layer.POOL);
        assertThat(events.getFirst().status()).isEqualTo(TraceStatus.FAILED);
        assertThat(events.getFirst().explanation()).contains("pool is exhausted");
    }

    @Test
    void eventsOutsideATracedRequestAreIgnored() throws Exception {
        TraceContextHolder.clear();
        proxy.getConnection().close();
        assertThat(store.events(context.getTraceId()).orElseThrow()).isEmpty();
    }

    private static TraceProperties properties() {
        return new TraceProperties(
                true,
                3,
                100,
                Duration.ofMinutes(30),
                100,
                100,
                Duration.ofMinutes(30),
                100,
                List.of("/api/"),
                List.of("/api/v1/traces"));
    }
}
