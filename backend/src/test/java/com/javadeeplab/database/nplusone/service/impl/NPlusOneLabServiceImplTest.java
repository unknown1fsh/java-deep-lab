package com.javadeeplab.database.nplusone.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import com.javadeeplab.database.nplusone.dto.NPlusOneLabResult;
import com.javadeeplab.database.nplusone.dto.NPlusOneLabResult.Calculation;
import com.javadeeplab.database.nplusone.dto.OrderLineCount;
import com.javadeeplab.database.nplusone.entity.LabOrder;
import com.javadeeplab.database.nplusone.entity.LabOrderLine;
import com.javadeeplab.database.nplusone.model.NPlusOneLabExperiment;
import com.javadeeplab.database.nplusone.repository.LabOrderRepository;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

class NPlusOneLabServiceImplTest {

    private static final List<String> SAMPLE =
            List.of("select o.id from lab_n1_order o", "select l.id from lab_n1_order_line l");

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> NPlusOneLabExperiment.fromSlug("pattern-regex"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("N+1 query experiment");
    }

    @Test
    @Timeout(20)
    void naiveLoopBuildsTheThreeRowsFromTheRealStatementCountAndTheLoadedRows() {
        Fixture fixture = new Fixture();
        fixture.ordersQueryReturns(orders(100, 2));
        fixture.sqlCounter = counterReturning(101, SAMPLE);

        NPlusOneLabResult result = fixture.service().run(NPlusOneLabExperiment.NAIVE_LOOP);

        assertThat(result.experiment()).isEqualTo("naive-loop");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("SQL statements", "Integer", "101", "101", true),
                        new Calculation("orders loaded", "Integer", "100", "100", true),
                        new Calculation("order lines loaded", "Integer", "200", "200", true));
        assertThat(fixture.transactionIsReadOnly()).isTrue();

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent queries = events.get(0);
        assertNote(queries, "naiveLoop", TraceStatus.SUCCESS);
        assertThat(queries.title())
                .isEqualTo("N+1 experiment naive-loop: 101 SQL statement(s) recorded by the datasource proxy");
        assertThat(queries.explanation()).isNotBlank();
        assertThat(queries.data()).containsOnlyKeys("queries");
        Map<String, Object> queryData = queries(queries);
        assertThat(queryData).containsOnlyKeys("strategy", "statements", "sample");
        assertThat(queryData).containsEntry("strategy", "naive-loop").containsEntry("statements", 101);
        assertThat(queryData.get("sample")).isEqualTo(SAMPLE);

        TraceEvent checked = events.get(1);
        assertNote(checked, "naiveLoop", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 3 N+1 query facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(3).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void aStatementCountThatDiffersFromTheExpectedOneIsMarkedAsAMismatch() {
        Fixture fixture = new Fixture();
        fixture.ordersQueryReturns(orders(100, 2));
        fixture.sqlCounter = counterReturning(100, SAMPLE);

        NPlusOneLabResult result = fixture.service().run(NPlusOneLabExperiment.NAIVE_LOOP);

        assertThat(result.calculations().get(0))
                .isEqualTo(new Calculation("SQL statements", "Integer", "100", "101", false));
        assertThat(result.calculations().subList(1, 3))
                .allSatisfy(calculation -> assertThat(calculation.exact()).isTrue());
        TraceEvent checked = fixture.recordedEvents(2).get(1);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 3 N+1 query facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void joinFetchExpectsOneStatementAndRecordsTheSingleSqlSample() {
        Fixture fixture = new Fixture();
        fixture.ordersQueryReturns(orders(100, 2));
        fixture.sqlCounter = counterReturning(
                1, List.of("select distinct o.id, l.id from lab_n1_order o left join lab_n1_order_line l"));

        NPlusOneLabResult result = fixture.service().run(NPlusOneLabExperiment.JOIN_FETCH);

        assertThat(result.experiment()).isEqualTo("join-fetch");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("SQL statements", "Integer", "1", "1", true),
                        new Calculation("orders loaded", "Integer", "100", "100", true),
                        new Calculation("order lines loaded", "Integer", "200", "200", true));
        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "joinFetch", TraceStatus.SUCCESS);
        assertThat(queries(queries)).containsEntry("strategy", "join-fetch").containsEntry("statements", 1);
        verify(fixture.entityManager).createQuery(eq(NPlusOneLabServiceImpl.ORDERS_WITH_LINES), eq(LabOrder.class));
    }

    @Test
    @Timeout(20)
    void entityGraphUsesTheRepositoryMethodAndExpectsOneStatement() {
        Fixture fixture = new Fixture();
        when(fixture.orderRepository.findAllWithLines()).thenReturn(orders(100, 2));
        fixture.sqlCounter =
                counterReturning(1, List.of("select distinct o.id from lab_n1_order o left join lab_n1_order_line l"));

        NPlusOneLabResult result = fixture.service().run(NPlusOneLabExperiment.ENTITY_GRAPH);

        assertThat(result.experiment()).isEqualTo("entity-graph");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("SQL statements", "Integer", "1", "1", true),
                        new Calculation("orders loaded", "Integer", "100", "100", true),
                        new Calculation("order lines loaded", "Integer", "200", "200", true));
        verify(fixture.orderRepository).findAllWithLines();
        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "entityGraph", TraceStatus.SUCCESS);
        assertThat(queries(queries)).containsEntry("strategy", "entity-graph").containsEntry("statements", 1);
    }

    @Test
    @Timeout(20)
    void batchSizeSetsTheSessionFetchBatchSizeTo25AndExpectsFiveStatements() {
        Fixture fixture = new Fixture();
        Session session = mock(Session.class);
        when(fixture.entityManager.unwrap(Session.class)).thenReturn(session);
        fixture.ordersQueryReturns(orders(100, 2));
        fixture.sqlCounter = counterReturning(
                5,
                List.of(
                        "select o.id from lab_n1_order o",
                        "select l.id from lab_n1_order_line l where l.order_id in (?, ?, ...)"));

        NPlusOneLabResult result = fixture.service().run(NPlusOneLabExperiment.BATCH_SIZE);

        assertThat(result.experiment()).isEqualTo("batch-size");
        verify(session).setFetchBatchSize(25);
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("SQL statements", "Integer", "5", "5", true),
                        new Calculation("orders loaded", "Integer", "100", "100", true),
                        new Calculation("order lines loaded", "Integer", "200", "200", true));
        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "batchSize", TraceStatus.SUCCESS);
        assertThat(queries(queries)).containsEntry("strategy", "batch-size").containsEntry("statements", 5);
    }

    @Test
    @Timeout(20)
    void dtoProjectionSumsTheLineCountsOfTheProjectedRowsInOneStatement() {
        Fixture fixture = new Fixture();
        List<OrderLineCount> rows = new ArrayList<>();
        for (long id = 1; id <= 100; id++) {
            rows.add(new OrderLineCount(id, 2L));
        }
        fixture.projectionQueryReturns(rows);
        fixture.sqlCounter = counterReturning(
                1, List.of("select o.id, count(l.id) from lab_n1_order o left join lab_n1_order_line l group by o.id"));

        NPlusOneLabResult result = fixture.service().run(NPlusOneLabExperiment.DTO_PROJECTION);

        assertThat(result.experiment()).isEqualTo("dto-projection");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("SQL statements", "Integer", "1", "1", true),
                        new Calculation("orders loaded", "Integer", "100", "100", true),
                        new Calculation("order lines loaded", "Integer", "200", "200", true));
        verify(fixture.entityManager).createQuery(eq(NPlusOneLabServiceImpl.LINE_COUNTS), eq(OrderLineCount.class));
        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "dtoProjection", TraceStatus.SUCCESS);
        assertThat(queries(queries)).containsEntry("strategy", "dto-projection").containsEntry("statements", 1);
    }

    @Test
    @Timeout(5)
    void expectedStatementsAreOnePlusOnePerOrderForNaiveAndOnePlusCeilOfOrdersOverBatchSize() {
        assertThat(NPlusOneLabServiceImpl.expectedStatements(NPlusOneLabExperiment.NAIVE_LOOP))
                .isEqualTo(101);
        assertThat(NPlusOneLabServiceImpl.expectedStatements(NPlusOneLabExperiment.JOIN_FETCH))
                .isEqualTo(1);
        assertThat(NPlusOneLabServiceImpl.expectedStatements(NPlusOneLabExperiment.ENTITY_GRAPH))
                .isEqualTo(1);
        assertThat(NPlusOneLabServiceImpl.expectedStatements(NPlusOneLabExperiment.BATCH_SIZE))
                .isEqualTo(5);
        assertThat(NPlusOneLabServiceImpl.expectedStatements(NPlusOneLabExperiment.DTO_PROJECTION))
                .isEqualTo(1);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(NPlusOneLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    private static SqlCounter counterReturning(int statements, List<String> sample) {
        return () -> new SqlCounter.Meter() {
            @Override
            public int statements() {
                return statements;
            }

            @Override
            public List<String> sample() {
                return sample;
            }
        };
    }

    private static List<LabOrder> orders(int orderCount, int linesPerOrder) {
        List<LabOrder> orders = new ArrayList<>();
        for (long orderId = 1; orderId <= orderCount; orderId++) {
            LabOrder order = new LabOrder();
            order.setId(orderId);
            order.setCustomer("Customer " + orderId);
            List<LabOrderLine> lines = new ArrayList<>();
            for (long line = 1; line <= linesPerOrder; line++) {
                LabOrderLine orderLine = new LabOrderLine();
                orderLine.setId((orderId - 1) * linesPerOrder + line);
                orderLine.setOrder(order);
                orderLine.setProduct("Product " + orderId + "-" + line);
                orderLine.setQuantity((int) line);
                lines.add(orderLine);
            }
            order.setLines(lines);
            orders.add(order);
        }
        return orders;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> queries(TraceEvent event) {
        return (Map<String, Object>) event.data().get("queries");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    /** Mocked collaborators for one service run; the statement count comes from a stub SqlCounter. */
    private static final class Fixture {

        private final EntityManager entityManager = mock(EntityManager.class);
        private final LabOrderRepository orderRepository = mock(LabOrderRepository.class);
        private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        private final TraceRecorder recorder = mock(TraceRecorder.class);
        private final ArgumentCaptor<TransactionDefinition> definitions =
                ArgumentCaptor.forClass(TransactionDefinition.class);
        private SqlCounter sqlCounter = counterReturning(0, List.of());

        private Fixture() {
            when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        }

        private NPlusOneLabServiceImpl service() {
            return new NPlusOneLabServiceImpl(entityManager, orderRepository, transactionManager, recorder, sqlCounter);
        }

        @SuppressWarnings("unchecked")
        private void ordersQueryReturns(List<LabOrder> orders) {
            TypedQuery<LabOrder> query = mock(TypedQuery.class);
            when(query.getResultList()).thenReturn(orders);
            when(entityManager.createQuery(eq(NPlusOneLabServiceImpl.ALL_ORDERS), eq(LabOrder.class)))
                    .thenReturn(query);
            when(entityManager.createQuery(eq(NPlusOneLabServiceImpl.ORDERS_WITH_LINES), eq(LabOrder.class)))
                    .thenReturn(query);
        }

        @SuppressWarnings("unchecked")
        private void projectionQueryReturns(List<OrderLineCount> rows) {
            TypedQuery<OrderLineCount> query = mock(TypedQuery.class);
            when(query.getResultList()).thenReturn(rows);
            when(entityManager.createQuery(eq(NPlusOneLabServiceImpl.LINE_COUNTS), eq(OrderLineCount.class)))
                    .thenReturn(query);
        }

        private boolean transactionIsReadOnly() {
            verify(transactionManager, times(1)).getTransaction(definitions.capture());
            return definitions.getValue().isReadOnly();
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
