package com.javadeeplab.database.osiv.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.hibernate.LazyInitializationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.javadeeplab.database.nplusone.entity.LabOrder;
import com.javadeeplab.database.nplusone.entity.LabOrderLine;
import com.javadeeplab.database.osiv.dto.OpenInViewLabResult;
import com.javadeeplab.database.osiv.dto.OpenInViewLabResult.Calculation;
import com.javadeeplab.database.osiv.model.OpenInViewExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

class OpenInViewLabServiceImplTest {

    private static final List<String> SERVICE_SAMPLE =
            List.of("select o1_0.id, o1_0.customer from lab_n1_order o1_0 where o1_0.id=?");
    private static final List<String> VIEW_SAMPLE = List.of(
            "select l1_0.order_id, l1_0.id, l1_0.product, l1_0.quantity from lab_n1_order_line l1_0 where l1_0.order_id=?");
    private static final List<String> EMPTY = List.of();

    @AfterEach
    void clearRequestAttributes() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> OpenInViewExperiment.fromSlug("osiv-sometimes"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Open-in-view experiment");
    }

    @Test
    @Timeout(20)
    void osivOffReportsLazyInitializationExceptionAndNoEntityManagerBound() {
        Fixture fixture = new Fixture();
        fixture.meters(meter(1, SERVICE_SAMPLE), meter(0, EMPTY));
        when(fixture.reader.findOrder(1L)).thenReturn(detachedOrder(1L));

        OpenInViewLabResult result = fixture.service().run(OpenInViewExperiment.OSIV_OFF);

        assertThat(result.experiment()).isEqualTo("osiv-off");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("service SQL", "Integer", "1", "1", true),
                        new Calculation("view SQL", "Integer", "0", "0", true),
                        new Calculation(
                                "view exception",
                                "String",
                                "LazyInitializationException",
                                "LazyInitializationException",
                                true),
                        new Calculation("lines read in view", "Integer", "0", "0", true),
                        new Calculation("orders loaded", "Integer", "1", "1", true),
                        new Calculation("transaction active in view", "Boolean", "false", "false", true),
                        new Calculation("EntityManager left bound", "Boolean", "false", "false", true));
        verify(fixture.reader, times(1)).findOrder(1L);
        verifyNoInteractions(fixture.entityManagerFactory);
        assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                .isFalse();

        List<TraceEvent> events = fixture.recordedEvents(3);
        TraceEvent service = events.get(0);
        assertNote(service, "osivOff", TraceStatus.SUCCESS);
        assertThat(service.title())
                .isEqualTo("Open-in-view experiment osiv-off: service phase ran 1 SQL statement(s)"
                        + " inside the read-only transaction");
        assertThat(service.explanation()).isNotBlank();
        assertThat(service.data()).containsOnlyKeys("step", "experiment", "sqlStatements", "sample");
        assertThat(service.data())
                .containsEntry("step", "service")
                .containsEntry("experiment", "osiv-off")
                .containsEntry("sqlStatements", 1)
                .containsEntry("sample", SERVICE_SAMPLE);

        TraceEvent view = events.get(1);
        assertNote(view, "osivOff", TraceStatus.SUCCESS);
        assertThat(view.title())
                .isEqualTo("Open-in-view experiment osiv-off: view phase ran 0 SQL statement(s)"
                        + " after the transaction ended");
        assertThat(view.explanation()).isNotBlank();
        assertThat(view.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "sqlStatements",
                        "sample",
                        "orders",
                        "linesRead",
                        "exception",
                        "transactionActive",
                        "products")
                .containsEntry("step", "view")
                .containsEntry("experiment", "osiv-off")
                .containsEntry("sqlStatements", 0)
                .containsEntry("sample", EMPTY)
                .containsEntry("orders", 1)
                .containsEntry("linesRead", 0)
                .containsEntry("exception", "LazyInitializationException")
                .containsEntry("transactionActive", false)
                .containsEntry("products", EMPTY);

        TraceEvent checked = events.get(2);
        assertNote(checked, "osivOff", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 open-in-view facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(7).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void osivOnBindsAnEntityManagerForTheServiceAndClosesItAfterTheView() {
        Fixture fixture = new Fixture();
        fixture.requestContext();
        EntityManager entityManager = fixture.entityManager();
        fixture.meters(meter(1, SERVICE_SAMPLE), meter(1, VIEW_SAMPLE));
        when(fixture.reader.findOrder(1L)).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                    .isTrue();
            return orderWithLines(1L);
        });

        OpenInViewLabResult result = fixture.service().run(OpenInViewExperiment.OSIV_ON);

        assertThat(result.experiment()).isEqualTo("osiv-on");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("service SQL", "Integer", "1", "1", true),
                        new Calculation("view SQL", "Integer", "1", "1", true),
                        new Calculation("view exception", "String", "none", "none", true),
                        new Calculation("lines read in view", "Integer", "2", "2", true),
                        new Calculation("orders loaded", "Integer", "1", "1", true),
                        new Calculation("transaction active in view", "Boolean", "false", "false", true),
                        new Calculation("EntityManager left bound", "Boolean", "false", "false", true));
        assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                .isFalse();
        verify(entityManager, times(1)).close();

        List<TraceEvent> events = fixture.recordedEvents(3);
        TraceEvent view = events.get(1);
        assertNote(view, "osivOn", TraceStatus.SUCCESS);
        assertThat(view.data())
                .containsEntry("step", "view")
                .containsEntry("sqlStatements", 1)
                .containsEntry("sample", VIEW_SAMPLE)
                .containsEntry("orders", 1)
                .containsEntry("linesRead", 2)
                .containsEntry("exception", "none")
                .containsEntry("transactionActive", false)
                .containsEntry("products", List.of("Product 1-1", "Product 1-2"));
        TraceEvent checked = events.get(2);
        assertNote(checked, "osivOn", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 open-in-view facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void osivOnListReadsTenOrdersAndTwentyLinesWithTenHiddenSelectsInTheView() {
        Fixture fixture = new Fixture();
        fixture.requestContext();
        fixture.entityManager();
        fixture.meters(meter(1, SERVICE_SAMPLE), meter(10, VIEW_SAMPLE));
        when(fixture.reader.findOrders(1L, 10L)).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                    .isTrue();
            return ordersWithLines(10);
        });

        OpenInViewLabResult result = fixture.service().run(OpenInViewExperiment.OSIV_ON_LIST);

        assertThat(result.experiment()).isEqualTo("osiv-on-list");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("service SQL", "Integer", "1", "1", true),
                        new Calculation("view SQL", "Integer", "10", "10", true),
                        new Calculation("view exception", "String", "none", "none", true),
                        new Calculation("lines read in view", "Integer", "20", "20", true),
                        new Calculation("orders loaded", "Integer", "10", "10", true),
                        new Calculation("transaction active in view", "Boolean", "false", "false", true),
                        new Calculation("EntityManager left bound", "Boolean", "false", "false", true));
        assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                .isFalse();
        verify(fixture.reader, times(1)).findOrders(1L, 10L);

        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(1), "osivOnList", TraceStatus.SUCCESS);
        assertThat(events.get(1).data())
                .containsEntry("orders", 10)
                .containsEntry("linesRead", 20)
                .containsEntry("sqlStatements", 10);
        assertThat((List<?>) events.get(1).data().get("products")).hasSize(20);
    }

    @Test
    @Timeout(20)
    void fetchJoinReadsTheLinesInTheServiceWithOsivOffAndNoViewSql() {
        Fixture fixture = new Fixture();
        fixture.meters(meter(1, SERVICE_SAMPLE), meter(0, EMPTY));
        when(fixture.reader.findOrdersWithLines(1L, 10L)).thenReturn(ordersWithLines(10));

        OpenInViewLabResult result = fixture.service().run(OpenInViewExperiment.FETCH_JOIN);

        assertThat(result.experiment()).isEqualTo("fetch-join");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("service SQL", "Integer", "1", "1", true),
                        new Calculation("view SQL", "Integer", "0", "0", true),
                        new Calculation("view exception", "String", "none", "none", true),
                        new Calculation("lines read in view", "Integer", "20", "20", true),
                        new Calculation("orders loaded", "Integer", "10", "10", true),
                        new Calculation("transaction active in view", "Boolean", "false", "false", true),
                        new Calculation("EntityManager left bound", "Boolean", "false", "false", true));
        verify(fixture.reader, times(1)).findOrdersWithLines(1L, 10L);
        verifyNoInteractions(fixture.entityManagerFactory);
        assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                .isFalse();

        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(0), "fetchJoin", TraceStatus.SUCCESS);
        assertNote(events.get(1), "fetchJoin", TraceStatus.SUCCESS);
        assertThat(events.get(1).data())
                .containsEntry("sqlStatements", 0)
                .containsEntry("linesRead", 20)
                .containsEntry("exception", "none")
                .containsEntry("transactionActive", false);
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void aDifferenceFromTheExpectedValueMarksTheRowAndTheCheckedNoteAsMismatch() {
        Fixture fixture = new Fixture();
        fixture.meters(meter(1, SERVICE_SAMPLE), meter(1, VIEW_SAMPLE));
        when(fixture.reader.findOrder(1L)).thenReturn(detachedOrder(1L));

        OpenInViewLabResult result = fixture.service().run(OpenInViewExperiment.OSIV_OFF);

        assertThat(result.calculations().get(1)).isEqualTo(new Calculation("view SQL", "Integer", "1", "0", false));
        assertThat(result.calculations())
                .filteredOn(calculation -> !calculation.exact())
                .hasSize(1);
        TraceEvent checked = fixture.recordedEvents(3).get(2);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 7 open-in-view facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void osivOnNeedsACurrentServletRequestAndLeavesNoEntityManagerBoundWithoutOne() {
        Fixture fixture = new Fixture();
        RequestContextHolder.resetRequestAttributes();

        assertThatThrownBy(() -> fixture.service().run(OpenInViewExperiment.OSIV_ON))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("servlet request");
        verifyNoInteractions(fixture.entityManagerFactory);
        assertThat(TransactionSynchronizationManager.hasResource(fixture.entityManagerFactory))
                .isFalse();
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(OpenInViewLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private static OpenInViewSqlCounter.Meter meter(int statements, List<String> sample) {
        OpenInViewSqlCounter.Meter meter = mock(OpenInViewSqlCounter.Meter.class);
        when(meter.statements()).thenReturn(statements);
        when(meter.sample()).thenReturn(sample);
        return meter;
    }

    /** An order whose lazy lines collection throws like Hibernate's after the session closed. */
    private static LabOrder detachedOrder(long id) {
        LabOrder order = new LabOrder();
        order.setId(id);
        order.setCustomer("Customer " + id);
        order.setLines(new AbstractList<>() {
            @Override
            public LabOrderLine get(int index) {
                throw new LazyInitializationException(
                        "failed to lazily initialize a collection of role: lines: could not initialize proxy - no Session");
            }

            @Override
            public int size() {
                throw new LazyInitializationException(
                        "failed to lazily initialize a collection of role: lines: could not initialize proxy - no Session");
            }
        });
        return order;
    }

    private static LabOrder orderWithLines(long id) {
        LabOrder order = new LabOrder();
        order.setId(id);
        order.setCustomer("Customer " + id);
        order.setLines(new ArrayList<>(lines(id)));
        return order;
    }

    private static List<LabOrder> ordersWithLines(int count) {
        List<LabOrder> orders = new ArrayList<>();
        for (long id = 1; id <= count; id++) {
            orders.add(orderWithLines(id));
        }
        return orders;
    }

    private static List<LabOrderLine> lines(long orderId) {
        List<LabOrderLine> lines = new ArrayList<>();
        for (int line = 1; line <= 2; line++) {
            LabOrderLine orderLine = new LabOrderLine();
            orderLine.setId(orderId * 2 + line - 1);
            orderLine.setProduct("Product " + orderId + "-" + line);
            orderLine.setQuantity(line);
            lines.add(orderLine);
        }
        return lines;
    }

    private static final class Fixture {

        private final OpenInViewOrderReader reader = mock(OpenInViewOrderReader.class);
        private final EntityManagerFactory entityManagerFactory = mock(EntityManagerFactory.class);
        private final TraceRecorder recorder = mock(TraceRecorder.class);
        private final OpenInViewSqlCounter sqlCounter = mock(OpenInViewSqlCounter.class);

        private void meters(OpenInViewSqlCounter.Meter service, OpenInViewSqlCounter.Meter view) {
            when(sqlCounter.start()).thenReturn(service, view);
        }

        private EntityManager entityManager() {
            EntityManager entityManager = mock(EntityManager.class);
            when(entityManager.isOpen()).thenReturn(true);
            when(entityManagerFactory.createEntityManager()).thenReturn(entityManager);
            when(entityManagerFactory.createEntityManager(anyMap())).thenReturn(entityManager);
            return entityManager;
        }

        private void requestContext() {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        }

        private OpenInViewLabServiceImpl service() {
            return new OpenInViewLabServiceImpl(reader, entityManagerFactory, recorder, sqlCounter);
        }

        private List<TraceEvent> recordedEvents(int expectedEvents) {
            ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                    ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
            verify(recorder, times(expectedEvents)).record(captor.capture());
            return captor.getAllValues().stream()
                    .map(TraceEvent.TraceEventBuilder::build)
                    .toList();
        }
    }
}
