package com.javadeeplab.database.specification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import com.javadeeplab.database.specification.dto.SpecificationLabResult;
import com.javadeeplab.database.specification.dto.SpecificationLabResult.Calculation;
import com.javadeeplab.database.specification.entity.LabSpecProduct;
import com.javadeeplab.database.specification.model.SpecificationLabExperiment;
import com.javadeeplab.database.specification.repository.LabSpecProductRepository;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import tools.jackson.databind.ObjectMapper;

class SpecificationLabServiceImplTest {

    private static final List<String> SAMPLE =
            List.of("select p.id, p.name from lab_spec_product p where p.category = ? and p.price >= ?");

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> SpecificationLabExperiment.fromSlug("regex-injection"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Specification experiment");
    }

    @Test
    @Timeout(5)
    void expectedMatchesAreComputedInJavaFromTheSeedFormula() {
        assertThat(SpecificationLabServiceImpl.expectedMatches(SpecificationLabServiceImpl.andFilterTree()))
                .isEqualTo(13);
        assertThat(SpecificationLabServiceImpl.expectedMatches(SpecificationLabServiceImpl.orTree()))
                .isEqualTo(22);
        SpecificationLabServiceImpl.SeedProduct seventh = SpecificationLabServiceImpl.seed(7);
        assertThat(seventh.name()).isEqualTo("Java Product 07");
        assertThat(seventh.category()).isEqualTo("GAMES");
        assertThat(seventh.price()).isEqualByComparingTo("59.50");
        assertThat(seventh.stock()).isEqualTo(17);
        assertThat(SpecificationLabServiceImpl.seed(3).category()).isEqualTo("BOOKS");
        assertThat(SpecificationLabServiceImpl.seed(3).price()).isEqualByComparingTo("31.00");
        assertThat(SpecificationLabServiceImpl.likeMatches("Java Product 07", "%Java%"))
                .isTrue();
        assertThat(SpecificationLabServiceImpl.likeMatches("Product 01", "%Java%"))
                .isFalse();
    }

    @Test
    @Timeout(20)
    void andFilterBuildsTheThreeRowsFromTheRealStatementCountAndTheMatchedRows() {
        Fixture fixture = new Fixture();
        fixture.findAllReturns(products(13));
        fixture.sqlCounter = counterReturning(1, SAMPLE);

        SpecificationLabResult result = fixture.service().run(SpecificationLabExperiment.AND_FILTER);

        assertThat(result.experiment()).isEqualTo("and-filter");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "filter tree",
                                "String",
                                SpecificationLabServiceImpl.EXPECTED_AND_FILTER,
                                SpecificationLabServiceImpl.EXPECTED_AND_FILTER,
                                true),
                        new Calculation("SQL statements", "Integer", "1", "1", true),
                        new Calculation("matching rows", "Integer", "13", "13", true));
        assertThat(fixture.transactionIsReadOnly()).isTrue();
        verify(fixture.repository).findAll(any(Specification.class));

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent queries = events.get(0);
        assertNote(queries, "andFilter", TraceStatus.SUCCESS);
        assertThat(queries.title())
                .isEqualTo("Specification experiment and-filter: 1 SQL statement(s) recorded by the datasource proxy");
        assertThat(queries.explanation()).isNotBlank();
        assertThat(queries.data()).containsOnlyKeys("queries");
        Map<String, Object> queryData = queries(queries);
        assertThat(queryData).containsOnlyKeys("strategy", "statements", "sample");
        assertThat(queryData).containsEntry("strategy", "and-filter").containsEntry("statements", 1);
        assertThat(queryData.get("sample")).isEqualTo(SAMPLE);

        TraceEvent checked = events.get(1);
        assertNote(checked, "andFilter", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 3 specification facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(3).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void orTreeExpectsTwentyTwoMatchesInOneStatement() {
        Fixture fixture = new Fixture();
        fixture.findAllReturns(products(22));
        fixture.sqlCounter = counterReturning(1, SAMPLE);

        SpecificationLabResult result = fixture.service().run(SpecificationLabExperiment.OR_TREE);

        assertThat(result.experiment()).isEqualTo("or-tree");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "filter tree",
                                "String",
                                SpecificationLabServiceImpl.EXPECTED_OR_TREE,
                                SpecificationLabServiceImpl.EXPECTED_OR_TREE,
                                true),
                        new Calculation("SQL statements", "Integer", "1", "1", true),
                        new Calculation("matching rows", "Integer", "22", "22", true));
        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "orTree", TraceStatus.SUCCESS);
        assertThat(queries(queries)).containsEntry("strategy", "or-tree").containsEntry("statements", 1);
    }

    @Test
    @Timeout(20)
    void aStatementCountThatDiffersFromTheExpectedOneIsMarkedAsAMismatch() {
        Fixture fixture = new Fixture();
        fixture.findAllReturns(products(13));
        fixture.sqlCounter = counterReturning(2, SAMPLE);

        SpecificationLabResult result = fixture.service().run(SpecificationLabExperiment.AND_FILTER);

        assertThat(result.calculations().get(1))
                .isEqualTo(new Calculation("SQL statements", "Integer", "2", "1", false));
        TraceEvent checked = fixture.recordedEvents(2).get(1);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 3 specification facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void rejectedFieldNeverCallsTheRepositoryAndRecordsZeroStatements() {
        Fixture fixture = new Fixture();
        fixture.sqlCounter = counterReturning(0, List.of());

        SpecificationLabResult result = fixture.service().run(SpecificationLabExperiment.REJECTED_FIELD);

        assertThat(result.experiment()).isEqualTo("rejected-field");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "filter tree",
                                "String",
                                SpecificationLabServiceImpl.EXPECTED_REJECTED_FIELD,
                                SpecificationLabServiceImpl.EXPECTED_REJECTED_FIELD,
                                true),
                        new Calculation("rejected field", "String", "internalCost", "internalCost", true),
                        new Calculation("SQL statements", "Integer", "0", "0", true),
                        new Calculation("matching rows", "Integer", "0", "0", true));
        verifyNoInteractions(fixture.repository);
        verifyNoInteractions(fixture.jdbcTemplate);
        assertThat(fixture.transactionIsReadOnly()).isTrue();

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent queries = events.get(0);
        assertNote(queries, "rejectedField", TraceStatus.SUCCESS);
        assertThat(queries.title())
                .isEqualTo(
                        "Specification experiment rejected-field: 0 SQL statement(s) recorded by the datasource proxy");
        assertThat(queries(queries)).containsEntry("statements", 0).containsEntry("sample", List.of());
        TraceEvent checked = events.get(1);
        assertThat(checked.title()).isEqualTo("Checked 4 specification facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    @SuppressWarnings("unchecked")
    void pageVsSliceCountsTwoStatementsForPageAndOneForSlice() {
        Fixture fixture = new Fixture();
        Pageable pageable = PageRequest.of(0, 5, Sort.by("id"));
        List<LabSpecProduct> content = products(5);
        when(fixture.repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(content, pageable, 13));
        when(fixture.repository.findBy(any(Specification.class), any()))
                .thenReturn(new SliceImpl<>(content, pageable, true));
        fixture.sqlCounter = sequentialCounter(List.of(0, 2, 1));

        SpecificationLabResult result = fixture.service().run(SpecificationLabExperiment.PAGE_VS_SLICE);

        assertThat(result.experiment()).isEqualTo("page-vs-slice");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "filter tree",
                                "String",
                                SpecificationLabServiceImpl.EXPECTED_AND_FILTER,
                                SpecificationLabServiceImpl.EXPECTED_AND_FILTER,
                                true),
                        new Calculation("SQL statements (Page)", "Integer", "2", "2", true),
                        new Calculation("SQL statements (Slice)", "Integer", "1", "1", true),
                        new Calculation("matching rows", "Integer", "13", "13", true),
                        new Calculation("page content rows", "Integer", "5", "5", true),
                        new Calculation("slice content rows", "Integer", "5", "5", true),
                        new Calculation("slice has next", "Boolean", "true", "true", true));
        verify(fixture.repository).findAll(any(Specification.class), any(Pageable.class));
        verify(fixture.repository).findBy(any(Specification.class), any());

        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "pageVsSlice", TraceStatus.SUCCESS);
        assertThat(queries.title())
                .isEqualTo(
                        "Specification experiment page-vs-slice: 3 SQL statement(s) recorded by the datasource proxy");
        assertThat(queries(queries)).containsEntry("statements", 3);
        TraceEvent checked = fixture.recordedEvents(2).get(1);
        assertThat(checked.title()).isEqualTo("Checked 7 specification facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void explainReadsTheSeqScanPlanAndBindsTheParameters() {
        Fixture fixture = new Fixture();
        when(fixture.jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(13L);
        when(fixture.jdbcTemplate.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn("[{\"Plan\":{\"Node Type\":\"Seq Scan\",\"Relation Name\":\"lab_spec_product\"}}]");
        fixture.sqlCounter = counterReturning(2, SAMPLE);

        SpecificationLabResult result = fixture.service().run(SpecificationLabExperiment.EXPLAIN);

        assertThat(result.experiment()).isEqualTo("explain");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "filter tree",
                                "String",
                                SpecificationLabServiceImpl.EXPECTED_AND_FILTER,
                                SpecificationLabServiceImpl.EXPECTED_AND_FILTER,
                                true),
                        new Calculation("SQL statements", "Integer", "2", "2", true),
                        new Calculation("matching rows", "Integer", "13", "13", true),
                        new Calculation("plan node type", "String", "Seq Scan", "Seq Scan", true),
                        new Calculation("plan relation", "String", "lab_spec_product", "lab_spec_product", true));
        verifyNoInteractions(fixture.repository);
        verify(fixture.jdbcTemplate)
                .queryForObject(
                        eq("SELECT count(*) FROM lab_spec_product WHERE (category = ? AND price >= ?)"),
                        eq(Long.class),
                        eq("BOOKS"),
                        eq(new BigDecimal("30.00")));
        verify(fixture.jdbcTemplate)
                .queryForObject(
                        eq("EXPLAIN (FORMAT JSON) SELECT id, name, category, price, stock FROM lab_spec_product"
                                + " WHERE (category = ? AND price >= ?)"),
                        eq(String.class),
                        eq("BOOKS"),
                        eq(new BigDecimal("30.00")));
        verify(fixture.repository, never()).findAll(any(Specification.class));

        TraceEvent queries = fixture.recordedEvents(2).get(0);
        assertNote(queries, "explain", TraceStatus.SUCCESS);
        assertThat(queries(queries)).containsEntry("strategy", "explain").containsEntry("statements", 2);
        TraceEvent checked = fixture.recordedEvents(2).get(1);
        assertThat(checked.title()).isEqualTo("Checked 5 specification facts; 0 differ from the observed results");
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(SpecificationLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    private static SqlCounter counterReturning(int statements, List<String> sample) {
        return () -> meter(statements, sample);
    }

    private static SqlCounter sequentialCounter(List<Integer> statements) {
        int[] next = {0};
        return () -> {
            int index = Math.min(next[0]++, statements.size() - 1);
            return meter(statements.get(index), List.of());
        };
    }

    private static SqlCounter.Meter meter(int statements, List<String> sample) {
        return new SqlCounter.Meter() {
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

    private static List<LabSpecProduct> products(int count) {
        return new ArrayList<>(Collections.nCopies(count, new LabSpecProduct()));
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

        private final LabSpecProductRepository repository = mock(LabSpecProductRepository.class);
        private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        private final TraceRecorder recorder = mock(TraceRecorder.class);
        private final ArgumentCaptor<TransactionDefinition> definitions =
                ArgumentCaptor.forClass(TransactionDefinition.class);
        private SqlCounter sqlCounter = counterReturning(0, List.of());

        private Fixture() {
            when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        }

        private SpecificationLabServiceImpl service() {
            return new SpecificationLabServiceImpl(
                    repository, jdbcTemplate, transactionManager, recorder, sqlCounter, new ObjectMapper());
        }

        @SuppressWarnings("unchecked")
        private void findAllReturns(List<LabSpecProduct> rows) {
            when(repository.findAll(any(Specification.class))).thenReturn(rows);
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
