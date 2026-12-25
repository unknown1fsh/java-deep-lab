package com.javadeeplab.database.plan.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import com.javadeeplab.database.plan.dto.ExecutionPlanLabResult;
import com.javadeeplab.database.plan.dto.ExecutionPlanLabResult.Calculation;
import com.javadeeplab.database.plan.model.ExecutionPlanExperiment;
import com.javadeeplab.database.plan.service.impl.ExecutionPlanLabServiceImpl.Observation;
import com.javadeeplab.database.plan.service.impl.ExecutionPlanLabServiceImpl.PlanSummary;
import com.javadeeplab.database.plan.service.impl.ExecutionPlanLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class ExecutionPlanLabServiceImplTest {

    private static final String SEQ_SCAN_PLAN = """
            [
              {
                "Plan": {
                  "Node Type": "Seq Scan",
                  "Parallel Aware": false,
                  "Relation Name": "lab_plan_order",
                  "Alias": "lab_plan_order",
                  "Startup Cost": 0.00,
                  "Total Cost": 368.00,
                  "Plan Rows": 1,
                  "Plan Width": 47,
                  "Actual Startup Time": 0.015,
                  "Actual Total Time": 1.215,
                  "Actual Rows": 1,
                  "Actual Loops": 1,
                  "Filter": "(order_no = 'ORD-012345'::text)",
                  "Rows Removed by Filter": 19999
                },
                "Planning Time": 0.123,
                "Execution Time": 1.456
              }
            ]
            """;

    private static final String INDEX_SCAN_PLAN = """
            [
              {
                "Plan": {
                  "Node Type": "Index Scan",
                  "Parallel Aware": false,
                  "Scan Direction": "Forward",
                  "Index Name": "lab_plan_idx_ab12cd34",
                  "Relation Name": "lab_plan_order",
                  "Alias": "lab_plan_order",
                  "Startup Cost": 0.29,
                  "Total Cost": 8.31,
                  "Plan Rows": 1,
                  "Plan Width": 47,
                  "Actual Startup Time": 0.045,
                  "Actual Total Time": 0.047,
                  "Actual Rows": 1,
                  "Actual Loops": 1,
                  "Index Cond": "(order_no = 'ORD-012345'::text)"
                },
                "Planning Time": 0.100,
                "Execution Time": 0.120
              }
            ]
            """;

    private static final String BITMAP_PLAN = """
            [
              {
                "Plan": {
                  "Node Type": "Bitmap Heap Scan",
                  "Parallel Aware": false,
                  "Relation Name": "lab_plan_order",
                  "Alias": "lab_plan_order",
                  "Startup Cost": 4.52,
                  "Total Cost": 8.54,
                  "Plan Rows": 1,
                  "Plan Width": 47,
                  "Actual Startup Time": 0.060,
                  "Actual Total Time": 0.062,
                  "Actual Rows": 1,
                  "Actual Loops": 1,
                  "Recheck Cond": "(lower((email)::text) = 'user12345@example.test'::text)",
                  "Plans": [
                    {
                      "Node Type": "Bitmap Index Scan",
                      "Parent Relationship": "Outer",
                      "Parallel Aware": false,
                      "Index Name": "lab_plan_idx_ab12cd34",
                      "Startup Cost": 0.00,
                      "Total Cost": 4.52,
                      "Plan Rows": 1,
                      "Plan Width": 0,
                      "Actual Startup Time": 0.050,
                      "Actual Total Time": 0.050,
                      "Actual Rows": 1,
                      "Actual Loops": 1,
                      "Index Cond": "(lower((email)::text) = 'user12345@example.test'::text)"
                    }
                  ]
                },
                "Planning Time": 0.150,
                "Execution Time": 0.300
              }
            ]
            """;

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> ExecutionPlanExperiment.fromSlug("index"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Execution plan experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(ExecutionPlanExperiment.values())
                .extracting(ExecutionPlanExperiment::slug)
                .containsExactly("no-index", "with-index", "low-selectivity", "function-on-column", "expression-index");
        assertThat(ExecutionPlanExperiment.values())
                .extracting(ExecutionPlanLabServiceImpl::methodName)
                .containsExactly("noIndex", "withIndex", "lowSelectivity", "functionOnColumn", "expressionIndex");
        for (ExecutionPlanExperiment experiment : ExecutionPlanExperiment.values()) {
            assertThat(ExecutionPlanExperiment.fromSlug(experiment.slug())).isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void expectedValuesAreHardCodedPerExperiment() {
        for (ExecutionPlanExperiment experiment : ExecutionPlanExperiment.values()) {
            int rows = ExecutionPlanLabServiceImpl.expectedRows(experiment);
            if (experiment == ExecutionPlanExperiment.LOW_SELECTIVITY) {
                assertThat(rows).isEqualTo(19000);
            } else {
                assertThat(rows).isEqualTo(1);
            }
        }
        assertThat(ExecutionPlanLabServiceImpl.expectedIndexUsed(ExecutionPlanExperiment.NO_INDEX))
                .isFalse();
        assertThat(ExecutionPlanLabServiceImpl.expectedIndexUsed(ExecutionPlanExperiment.WITH_INDEX))
                .isTrue();
        assertThat(ExecutionPlanLabServiceImpl.expectedIndexUsed(ExecutionPlanExperiment.LOW_SELECTIVITY))
                .isFalse();
        assertThat(ExecutionPlanLabServiceImpl.expectedIndexUsed(ExecutionPlanExperiment.FUNCTION_ON_COLUMN))
                .isFalse();
        assertThat(ExecutionPlanLabServiceImpl.expectedIndexUsed(ExecutionPlanExperiment.EXPRESSION_INDEX))
                .isTrue();
        assertThat(ExecutionPlanLabServiceImpl.expectedScanNode(ExecutionPlanExperiment.NO_INDEX))
                .isEqualTo("Seq Scan");
        assertThat(ExecutionPlanLabServiceImpl.expectedScanNode(ExecutionPlanExperiment.WITH_INDEX))
                .isEqualTo("Index Scan");
        assertThat(ExecutionPlanLabServiceImpl.expectedScanNode(ExecutionPlanExperiment.LOW_SELECTIVITY))
                .isEqualTo("Seq Scan");
        assertThat(ExecutionPlanLabServiceImpl.expectedScanNode(ExecutionPlanExperiment.FUNCTION_ON_COLUMN))
                .isEqualTo("Seq Scan");
        assertThat(ExecutionPlanLabServiceImpl.expectedScanNode(ExecutionPlanExperiment.EXPRESSION_INDEX))
                .isNull();
        assertThat(ExecutionPlanLabServiceImpl.hasCostRows(ExecutionPlanExperiment.WITH_INDEX))
                .isTrue();
        assertThat(ExecutionPlanLabServiceImpl.hasCostRows(ExecutionPlanExperiment.EXPRESSION_INDEX))
                .isTrue();
        assertThat(ExecutionPlanLabServiceImpl.hasCostRows(ExecutionPlanExperiment.NO_INDEX))
                .isFalse();
        assertThat(ExecutionPlanLabServiceImpl.hasCostRows(ExecutionPlanExperiment.LOW_SELECTIVITY))
                .isFalse();
        assertThat(ExecutionPlanLabServiceImpl.hasCostRows(ExecutionPlanExperiment.FUNCTION_ON_COLUMN))
                .isFalse();
    }

    @Test
    @Timeout(5)
    void indexNamesAreUniquePerRequest() {
        UUID first = UUID.fromString("ab12cd34-5678-4abc-9def-0123456789ab");
        UUID second = UUID.fromString("ab12cd35-5678-4abc-9def-0123456789ab");
        assertThat(ExecutionPlanLabServiceImpl.indexName(first)).isEqualTo("lab_plan_idx_ab12cd34");
        assertThat(ExecutionPlanLabServiceImpl.indexName(second)).isEqualTo("lab_plan_idx_ab12cd35");
        assertThat(ExecutionPlanLabServiceImpl.indexName(UUID.randomUUID())).matches("lab_plan_idx_[0-9a-f]{8}");
    }

    @Test
    @Timeout(5)
    void costsFormatWithTwoDecimalsAndSqlHelpersRecogniseLabStatements() {
        assertThat(ExecutionPlanLabServiceImpl.formatCost(8.31)).isEqualTo("8.31");
        assertThat(ExecutionPlanLabServiceImpl.formatCost(368.0)).isEqualTo("368.00");
        assertThat(ExecutionPlanLabServiceImpl.normalizeSql("  SELECT *\n FROM lab_plan_order "))
                .isEqualTo("select * from lab_plan_order");
        assertThat(ExecutionPlanLabServiceImpl.normalizeSql(null)).isEmpty();
        assertThat(ExecutionPlanLabServiceImpl.isLabStatement(ExecutionPlanLabServiceImpl.QUERY_ORDER_NO))
                .isTrue();
        assertThat(ExecutionPlanLabServiceImpl.isLabStatement(
                        "CREATE INDEX lab_plan_idx_ab12cd34 ON lab_plan_order (order_no)"))
                .isTrue();
        assertThat(ExecutionPlanLabServiceImpl.isLabStatement("SELECT pg_backend_pid()"))
                .isFalse();
        assertThat(ExecutionPlanLabServiceImpl.isLabStatement(null)).isFalse();
    }

    @Test
    @Timeout(5)
    void parsesASeqScanPlanWithoutIndexUse() {
        PlanSummary summary = ExecutionPlanLabServiceImpl.parsePlan(SEQ_SCAN_PLAN, "lab_plan_idx_ab12cd34");

        assertThat(summary.rootNodeType()).isEqualTo("Seq Scan");
        assertThat(summary.scanNodeType()).isEqualTo("Seq Scan");
        assertThat(summary.scanIndexName()).isEmpty();
        assertThat(summary.indexUsed()).isFalse();
        assertThat(summary.totalCost()).isEqualTo(368.0);
        assertThat(summary.actualRows()).isEqualTo(1);
        assertThat(summary.planRows()).isEqualTo(1);
        assertThat(summary.executionTimeMs()).isEqualTo(1.456);
        assertThat(summary.planLines()).hasSize(1);
        assertThat(summary.planLines().getFirst())
                .isEqualTo("Seq Scan on lab_plan_order  (cost=368.00 rows=1 width=47) (actual rows=1 loops=1)");
    }

    @Test
    @Timeout(5)
    void parsesAnIndexScanPlanUsingTheCreatedIndex() {
        PlanSummary summary = ExecutionPlanLabServiceImpl.parsePlan(INDEX_SCAN_PLAN, "lab_plan_idx_ab12cd34");

        assertThat(summary.rootNodeType()).isEqualTo("Index Scan");
        assertThat(summary.scanNodeType()).isEqualTo("Index Scan");
        assertThat(summary.scanIndexName()).isEqualTo("lab_plan_idx_ab12cd34");
        assertThat(summary.indexUsed()).isTrue();
        assertThat(summary.totalCost()).isEqualTo(8.31);
        assertThat(summary.actualRows()).isEqualTo(1);
        assertThat(summary.planRows()).isEqualTo(1);
        assertThat(summary.executionTimeMs()).isEqualTo(0.12);
        assertThat(summary.planLines())
                .containsExactly("Index Scan using lab_plan_idx_ab12cd34 on lab_plan_order  "
                        + "(cost=8.31 rows=1 width=47) (actual rows=1 loops=1)");
    }

    @Test
    @Timeout(5)
    void anIndexWithAnotherNameIsNotTheCreatedIndex() {
        PlanSummary summary = ExecutionPlanLabServiceImpl.parsePlan(INDEX_SCAN_PLAN, "lab_plan_idx_00000000");

        assertThat(summary.scanIndexName()).isEqualTo("lab_plan_idx_ab12cd34");
        assertThat(summary.indexUsed()).isFalse();
    }

    @Test
    @Timeout(5)
    void parsesABitmapPlanWithAnIndentedChildNode() {
        PlanSummary summary = ExecutionPlanLabServiceImpl.parsePlan(BITMAP_PLAN, "lab_plan_idx_ab12cd34");

        assertThat(summary.rootNodeType()).isEqualTo("Bitmap Heap Scan");
        assertThat(summary.scanNodeType()).isEqualTo("Bitmap Heap Scan");
        assertThat(summary.scanIndexName()).isEmpty();
        assertThat(summary.indexUsed()).isTrue();
        assertThat(summary.totalCost()).isEqualTo(8.54);
        assertThat(summary.actualRows()).isEqualTo(1);
        assertThat(summary.planRows()).isEqualTo(1);
        assertThat(summary.planLines()).hasSize(2);
        assertThat(summary.planLines().get(0))
                .isEqualTo("Bitmap Heap Scan on lab_plan_order  (cost=8.54 rows=1 width=47) (actual rows=1 loops=1)");
        assertThat(summary.planLines().get(1))
                .isEqualTo("  Bitmap Index Scan using lab_plan_idx_ab12cd34  "
                        + "(cost=4.52 rows=1 width=0) (actual rows=1 loops=1)");
    }

    @Test
    @Timeout(5)
    void malformedOrEmptyPlansAreRejected() {
        assertThatThrownBy(() -> ExecutionPlanLabServiceImpl.parsePlan("not json", "lab_plan_idx_ab12cd34"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Could not parse");
        assertThatThrownBy(() -> ExecutionPlanLabServiceImpl.parsePlan("[]", "lab_plan_idx_ab12cd34"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) returned no plan");
        assertThatThrownBy(() -> ExecutionPlanLabServiceImpl.parsePlan("[{\"Plan\":{}}]", "lab_plan_idx_ab12cd34"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("EXPLAIN plan has no root Node Type");
    }

    @Test
    @Timeout(20)
    void noIndexReportsSeqScanOneRowAndNoLabIndexLeft() {
        Observation observation = new Observation(
                "Seq Scan",
                false,
                1,
                null,
                null,
                null,
                List.of(new Step("EXPLAIN ANALYZE with no index", Map.of("planStep", "explain", "sql", "_"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.NO_INDEX, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.NO_INDEX);

        assertThat(result.experiment()).isEqualTo("no-index");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("scan node", "String", "Seq Scan", "Seq Scan", true),
                        new Calculation("index used", "Boolean", "false", "false", true),
                        new Calculation("rows returned", "Integer", "1", "1", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(0), "noIndex", TraceStatus.SUCCESS);
        assertThat(events.get(0).data()).containsEntry("planStep", "explain");
        TraceEvent rollback = events.get(1);
        assertNote(rollback, "noIndex", TraceStatus.SUCCESS);
        assertThat(rollback.title()).isEqualTo("Rolled back the transaction: 0 lab indexes left on lab_plan_order");
        assertThat(rollback.data())
                .containsOnlyKeys("planStep", "indexName", "labIndexesLeft")
                .containsEntry("planStep", "rollback")
                .containsEntry("labIndexesLeft", 0);
        assertThat(rollback.data().get("indexName")).isEqualTo(fixture.indexName);
        TraceEvent checked = events.get(2);
        assertNote(checked, "noIndex", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 4 execution plan facts; 0 differ from the observed results");
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(4).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void withIndexReportsTheCostBeforeAndAfterAndALowerCost() {
        Observation observation = new Observation(
                "Index Scan",
                true,
                1,
                368.0,
                8.31,
                null,
                List.of(
                        new Step("before", Map.of("planStep", "explain-before")),
                        new Step("create", Map.of("planStep", "create-index")),
                        new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.WITH_INDEX, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.WITH_INDEX);

        assertThat(result.experiment()).isEqualTo("with-index");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("scan node", "String", "Index Scan", "Index Scan", true),
                        new Calculation("index used", "Boolean", "true", "true", true),
                        new Calculation("rows returned", "Integer", "1", "1", true),
                        new Calculation("total cost before index", "Number", "368.00", "368.00", true),
                        new Calculation("total cost after index", "Number", "8.31", "8.31", true),
                        new Calculation("cost after index is lower", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(5);
        assertNote(events.get(0), "withIndex", TraceStatus.SUCCESS);
        assertNote(events.get(2), "withIndex", TraceStatus.SUCCESS);
        TraceEvent checked = events.get(4);
        assertNote(checked, "withIndex", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 execution plan facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void withIndexMarksTheCostCheckFalseWhenTheAfterCostIsNotLower() {
        Observation observation = new Observation(
                "Index Scan",
                true,
                1,
                8.31,
                400.0,
                null,
                List.of(new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.WITH_INDEX, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.WITH_INDEX);

        assertThat(result.calculations().get(5))
                .isEqualTo(new Calculation("cost after index is lower", "Boolean", "false", "true", false));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 execution plan facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void lowSelectivityReportsSeqScanNineteenThousandRowsAndAForcedIndexPlanThatCostsMore() {
        Observation observation = new Observation(
                "Seq Scan",
                false,
                19000,
                null,
                457.0,
                668.04,
                List.of(
                        new Step("before", Map.of("planStep", "explain-before")),
                        new Step("create", Map.of("planStep", "create-index")),
                        new Step("after", Map.of("planStep", "explain-after")),
                        new Step("forced", Map.of("planStep", "explain-forced"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.LOW_SELECTIVITY, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.LOW_SELECTIVITY);

        assertThat(result.experiment()).isEqualTo("low-selectivity");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("scan node", "String", "Seq Scan", "Seq Scan", true),
                        new Calculation("index used", "Boolean", "false", "false", true),
                        new Calculation("rows returned", "Integer", "19000", "19000", true),
                        new Calculation("total cost with Seq Scan", "Number", "457.00", "457.00", true),
                        new Calculation("total cost with index forced", "Number", "668.04", "668.04", true),
                        new Calculation("index plan would cost more", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(6);
        for (int i = 0; i < 4; i++) {
            assertNote(events.get(i), "lowSelectivity", TraceStatus.SUCCESS);
            assertThat(events.get(i).data()).containsKey("planStep");
        }
        assertThat(events.get(3).data()).containsEntry("planStep", "explain-forced");
        assertNote(events.get(5), "lowSelectivity", TraceStatus.SUCCESS);
        assertThat(events.get(5).title())
                .isEqualTo("Checked 7 execution plan facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void lowSelectivityMarksAUsedIndexAsNotExact() {
        Observation observation = new Observation(
                "Index Scan",
                true,
                19000,
                null,
                457.0,
                500.0,
                List.of(new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.LOW_SELECTIVITY, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.LOW_SELECTIVITY);

        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("scan node", "String", "Index Scan", "Seq Scan", false),
                        new Calculation("index used", "Boolean", "true", "false", false),
                        new Calculation("rows returned", "Integer", "19000", "19000", true),
                        new Calculation("total cost with Seq Scan", "Number", "457.00", "457.00", true),
                        new Calculation("total cost with index forced", "Number", "500.00", "500.00", true),
                        new Calculation("index plan would cost more", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(2), "lowSelectivity", TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 execution plan facts; 2 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void lowSelectivityMarksAForcedIndexPlanCheaperThanSeqScanAsNotExact() {
        Observation observation = new Observation(
                "Seq Scan",
                false,
                19000,
                null,
                457.0,
                300.0,
                List.of(new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.LOW_SELECTIVITY, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.LOW_SELECTIVITY);

        assertThat(result.calculations().get(5))
                .isEqualTo(new Calculation("index plan would cost more", "Boolean", "false", "true", false));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(2), "lowSelectivity", TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 execution plan facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void functionOnColumnReportsSeqScanOneRowAndIndexNotUsed() {
        Observation observation = new Observation(
                "Seq Scan",
                false,
                1,
                null,
                null,
                null,
                List.of(new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.FUNCTION_ON_COLUMN, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.FUNCTION_ON_COLUMN);

        assertThat(result.experiment()).isEqualTo("function-on-column");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("scan node", "String", "Seq Scan", "Seq Scan", true),
                        new Calculation("index used", "Boolean", "false", "false", true),
                        new Calculation("rows returned", "Integer", "1", "1", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(2), "functionOnColumn", TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void expressionIndexReportsTheScanNodeInformationallyAndAssertsTheCreatedIndexIsUsed() {
        Observation observation = new Observation(
                "Bitmap Heap Scan",
                true,
                1,
                368.0,
                8.54,
                null,
                List.of(new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.EXPRESSION_INDEX, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.EXPRESSION_INDEX);

        assertThat(result.experiment()).isEqualTo("expression-index");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("scan node", "String", "Bitmap Heap Scan", "Bitmap Heap Scan", true),
                        new Calculation("index used", "Boolean", "true", "true", true),
                        new Calculation("rows returned", "Integer", "1", "1", true),
                        new Calculation("total cost before index", "Number", "368.00", "368.00", true),
                        new Calculation("total cost after index", "Number", "8.54", "8.54", true),
                        new Calculation("cost after index is lower", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(2), "expressionIndex", TraceStatus.SUCCESS);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 execution plan facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void anExpressionIndexPlanThatDoesNotUseTheCreatedIndexIsNotExact() {
        Observation observation = new Observation(
                "Seq Scan",
                false,
                1,
                368.0,
                368.0,
                null,
                List.of(new Step("after", Map.of("planStep", "explain-after"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.EXPRESSION_INDEX, observation, 0);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.EXPRESSION_INDEX);

        assertThat(result.calculations().get(0))
                .isEqualTo(new Calculation("scan node", "String", "Seq Scan", "Seq Scan", true));
        assertThat(result.calculations().get(1))
                .isEqualTo(new Calculation("index used", "Boolean", "false", "true", false));
        assertThat(result.calculations().get(5))
                .isEqualTo(new Calculation("cost after index is lower", "Boolean", "false", "true", false));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 execution plan facts; 2 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void aLeftoverLabIndexIsReportedAsNotExact() {
        Observation observation = new Observation(
                "Seq Scan", false, 1, null, null, null, List.of(new Step("explain", Map.of("planStep", "explain"))));
        Fixture fixture = new Fixture(ExecutionPlanExperiment.NO_INDEX, observation, 1);

        ExecutionPlanLabResult result = fixture.run(ExecutionPlanExperiment.NO_INDEX);

        assertThat(result.calculations().get(3))
                .isEqualTo(new Calculation("lab indexes left after rollback", "Integer", "1", "0", false));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertThat(events.get(1).title())
                .isEqualTo("Rolled back the transaction: 1 lab indexes left on lab_plan_order");
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.INFO);
    }

    @Test
    @Timeout(20)
    void aFailingRunnerPropagatesWithoutRecordingNotes() {
        ExecutionPlanLabServiceImpl.ExperimentRunner failing = (experiment, requestId, indexName) -> {
            throw new IllegalStateException("runner failed");
        };
        ExecutionPlanLabServiceImpl service = new ExecutionPlanLabServiceImpl(jdbcTemplate, recorder, failing);

        assertThatThrownBy(() -> service.run(ExecutionPlanExperiment.NO_INDEX))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("runner failed");

        verify(jdbcTemplate, never()).queryForObject(eq(ExecutionPlanLabServiceImpl.COUNT_LAB_INDEXES), eq(Long.class));
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(ExecutionPlanLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private List<TraceEvent> recordedEvents(int expectedEvents) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(expectedEvents)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }

    /** Mocked JdbcTemplate and TraceRecorder plus a stub runner for one service call. */
    private final class Fixture {

        private final ExecutionPlanExperiment experiment;
        private final Observation observation;
        private final int labIndexesLeft;
        private String indexName;

        private Fixture(ExecutionPlanExperiment experiment, Observation observation, int labIndexesLeft) {
            this.experiment = experiment;
            this.observation = observation;
            this.labIndexesLeft = labIndexesLeft;
            when(jdbcTemplate.queryForObject(eq(ExecutionPlanLabServiceImpl.COUNT_LAB_INDEXES), eq(Long.class)))
                    .thenReturn((long) labIndexesLeft);
        }

        private ExecutionPlanLabResult run(ExecutionPlanExperiment requested) {
            ExecutionPlanLabServiceImpl service =
                    new ExecutionPlanLabServiceImpl(jdbcTemplate, recorder, (exp, requestId, createdIndexName) -> {
                        assertThat(exp).isEqualTo(experiment);
                        assertThat(createdIndexName).isEqualTo(ExecutionPlanLabServiceImpl.indexName(requestId));
                        this.indexName = createdIndexName;
                        return observation;
                    });
            return service.run(requested);
        }

        private List<TraceEvent> recordedEvents(int expectedEvents) {
            return ExecutionPlanLabServiceImplTest.this.recordedEvents(expectedEvents);
        }
    }
}
