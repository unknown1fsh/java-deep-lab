package com.javadeeplab.database.plan.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.javadeeplab.database.plan.dto.ExecutionPlanLabResult;
import com.javadeeplab.database.plan.dto.ExecutionPlanLabResult.Calculation;
import com.javadeeplab.database.plan.model.ExecutionPlanExperiment;
import com.javadeeplab.database.plan.service.ExecutionPlanLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Shows PostgreSQL's real execution plan of one query on the read-only seeded {@code lab_plan_order} table (20 000
 * deterministic rows, no index besides the primary key) before and after an index, using
 * {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)} with bound parameters and parsing the JSON plan with Jackson. Every
 * experiment gets a UUID request id and creates its index with a unique name {@code lab_plan_idx_<8 hex chars>} inside
 * one JDBC transaction ({@code autoCommit(false)}, {@code SET LOCAL statement_timeout = '5s'}); the transaction is always
 * rolled back in a finally block, so no index ever survives, and the service then counts the remaining
 * {@code lab_plan_idx_%} indexes on {@code lab_plan_order} through {@link JdbcTemplate}. {@code no-index} runs
 * {@code order_no = 'ORD-012345'} without any index (Seq Scan, 1 row). {@code with-index} runs the same query before
 * and after {@code CREATE INDEX ... (order_no)} (Index Scan using the created index, 1 row, lower total cost).
 * {@code low-selectivity} creates an index on {@code status} where {@code status = 'NEW'} matches 19 000 of the 20 000
 * rows (the seed leaves 1 000 PAID rows on every 20th id), about 95 percent of the table, so the planner ignores the
 * index and keeps the Seq Scan returning 19 000 rows; the same query is explained once more with
 * {@code SET LOCAL enable_seqscan = off} inside the rolled-back transaction to measure the forced index plan, which
 * costs more than the Seq Scan and is reported informationally with the check {@code index plan would cost more}.
 * {@code function-on-column} creates an index on {@code email} but
 * {@code lower(email) = 'user12345@example.test'} wraps the column, so the index is not used (Seq Scan, 1 row).
 * {@code expression-index} creates an index on {@code lower(email)} and the same query uses it (Index Scan or Bitmap
 * Heap Scan whose Bitmap Index Scan uses the created index, 1 row, lower total cost); "index used" is true when any
 * plan node carries the created index name, so the assertion does not depend on the planner choosing between the two
 * scan shapes. The SQL each step ran is captured from the trace SQL events through {@code planSqlCapture}; every step
 * is an OBSERVED note whose data also holds the plan as readable text lines and the execution time in ms, followed by
 * a rollback note and a final checked note with {@code data.calculations}.
 */
@Service
public class ExecutionPlanLabServiceImpl implements ExecutionPlanLabService {

    static final String QUERY_ORDER_NO = "SELECT * FROM lab_plan_order WHERE order_no = ?";
    static final String QUERY_STATUS = "SELECT * FROM lab_plan_order WHERE status = ?";
    static final String QUERY_LOWER_EMAIL = "SELECT * FROM lab_plan_order WHERE lower(email) = ?";

    static final String ORDER_NO = "ORD-012345";
    static final String STATUS_NEW = "NEW";
    static final String LOWER_EMAIL = "user12345@example.test";

    static final String LABEL_ORDER_NO = "order_no = ?";
    static final String LABEL_STATUS = "status = ?";
    static final String LABEL_LOWER_EMAIL = "lower(email) = ?";

    static final String EXPLAIN_PREFIX = "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ";
    static final String SET_STATEMENT_TIMEOUT = "SET LOCAL statement_timeout = '5s'";
    static final String SET_ENABLE_SEQSCAN_OFF = "SET LOCAL enable_seqscan = off";
    static final String CREATE_INDEX_TEMPLATE = "CREATE INDEX %s ON lab_plan_order (%s)";
    static final String INDEX_PREFIX = "lab_plan_idx_";
    static final String COUNT_LAB_INDEXES =
            "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_plan_order' AND indexname LIKE 'lab_plan_idx_%'";

    static final String SEQ_SCAN = "Seq Scan";
    static final String INDEX_SCAN = "Index Scan";
    static final int ORDER_ROWS = 1;
    static final int STATUS_ROWS = 19000;
    static final String NO_SQLSTATE = "none";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CLASS_NAME = ExecutionPlanLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public ExecutionPlanLabServiceImpl(
            DataSource dataSource, JdbcTemplate jdbcTemplate, TraceRecorder recorder, PlanSqlCapture sqlCapture) {
        this(jdbcTemplate, recorder, new JdbcExperimentRunner(dataSource, sqlCapture));
    }

    ExecutionPlanLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public ExecutionPlanLabResult run(ExecutionPlanExperiment experiment) {
        UUID requestId = UUID.randomUUID();
        String indexName = indexName(requestId);
        Observation observation = runner.run(experiment, requestId, indexName);
        int labIndexesLeft = countLabIndexes();

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        String stepExplanation = TraceText.get("sql01.step.explanation");
        for (Step step : observation.steps()) {
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, step.title())
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(stepExplanation)
                    .status(TraceStatus.SUCCESS)
                    .data(step.data()));
        }
        recorder.record(
                TraceRecorder.event(EventType.NOTE, Layer.SERVICE, TraceText.get("sql01.step.rollback", labIndexesLeft))
                        .observationType(ObservationType.OBSERVED)
                        .className(CLASS_NAME)
                        .methodName(methodName)
                        .explanation(stepExplanation)
                        .status(TraceStatus.SUCCESS)
                        .data(Map.of(
                                "planStep", "rollback",
                                "indexName", indexName,
                                "labIndexesLeft", labIndexesLeft)));

        List<Calculation> calculations = calculations(experiment, observation, labIndexesLeft);
        recordChecked(slug, methodName, "sql01.explain." + slug, calculations);
        return new ExecutionPlanLabResult(slug, calculations);
    }

    private int countLabIndexes() {
        Long count = jdbcTemplate.queryForObject(COUNT_LAB_INDEXES, Long.class);
        return count == null ? 0 : count.intValue();
    }

    private void recordChecked(String slug, String methodName, String explanationKey, List<Calculation> calculations) {
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("sql01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get(explanationKey))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(ExecutionPlanLabServiceImpl::asMap)
                                .toList())));
    }

    /** The unique index name of one request: {@code lab_plan_idx_} plus 8 lowercase hex chars of the request UUID. */
    static String indexName(UUID requestId) {
        return INDEX_PREFIX + requestId.toString().replace("-", "").substring(0, 8);
    }

    static String methodName(ExecutionPlanExperiment experiment) {
        return switch (experiment) {
            case NO_INDEX -> "noIndex";
            case WITH_INDEX -> "withIndex";
            case LOW_SELECTIVITY -> "lowSelectivity";
            case FUNCTION_ON_COLUMN -> "functionOnColumn";
            case EXPRESSION_INDEX -> "expressionIndex";
        };
    }

    static int expectedRows(ExecutionPlanExperiment experiment) {
        return experiment == ExecutionPlanExperiment.LOW_SELECTIVITY ? STATUS_ROWS : ORDER_ROWS;
    }

    static boolean expectedIndexUsed(ExecutionPlanExperiment experiment) {
        return switch (experiment) {
            case NO_INDEX, LOW_SELECTIVITY, FUNCTION_ON_COLUMN -> false;
            case WITH_INDEX, EXPRESSION_INDEX -> true;
        };
    }

    /**
     * The scan node PostgreSQL is expected to choose, hard-coded per experiment, or {@code null} when the choice is
     * informational: {@code expression-index} may use an Index Scan or a Bitmap Heap Scan over the created expression
     * index, so only "index used" is asserted there and the node type is reported with expected = observed.
     */
    static String expectedScanNode(ExecutionPlanExperiment experiment) {
        return switch (experiment) {
            case NO_INDEX, LOW_SELECTIVITY, FUNCTION_ON_COLUMN -> SEQ_SCAN;
            case WITH_INDEX -> INDEX_SCAN;
            case EXPRESSION_INDEX -> null;
        };
    }

    static boolean hasCostRows(ExecutionPlanExperiment experiment) {
        return experiment == ExecutionPlanExperiment.WITH_INDEX
                || experiment == ExecutionPlanExperiment.EXPRESSION_INDEX;
    }

    /**
     * Builds the checked facts for one experiment from what the runner observed and the remaining lab index count read
     * from {@code pg_indexes} after the rollback. Expected values are PostgreSQL's documented planner behaviour for
     * this table and query, hard-coded per experiment; every row is exact only when the observed value matches the
     * expected one. The cost rows are informational (expected = observed) and "cost after index is lower" asserts the
     * index really reduces the total cost. The expression-index scan node row is informational as well, because the
     * planner may pick an Index Scan or a Bitmap Heap Scan for the same expression index. For low-selectivity the
     * Seq Scan cost and the cost of the same query with {@code enable_seqscan = off} are informational rows, and
     * "index plan would cost more" asserts that the forced index plan is more expensive than the Seq Scan.
     */
    static List<Calculation> calculations(
            ExecutionPlanExperiment experiment, Observation observed, int labIndexesLeft) {
        List<Calculation> calculations = new ArrayList<>();
        String expectedScan = expectedScanNode(experiment);
        if (expectedScan == null) {
            calculations.add(new Calculation("scan node", "String", observed.scanNode(), observed.scanNode(), true));
        } else {
            calculations.add(text("scan node", observed.scanNode(), expectedScan));
        }
        calculations.add(bool("index used", observed.indexUsed(), expectedIndexUsed(experiment)));
        calculations.add(number("rows returned", observed.rowsReturned(), expectedRows(experiment)));
        if (observed.costBefore() != null && observed.costAfter() != null) {
            String before = formatCost(observed.costBefore());
            String after = formatCost(observed.costAfter());
            calculations.add(new Calculation("total cost before index", "Number", before, before, true));
            calculations.add(new Calculation("total cost after index", "Number", after, after, true));
            calculations.add(bool("cost after index is lower", observed.costAfter() < observed.costBefore(), true));
        }
        if (observed.costForced() != null && observed.costAfter() != null) {
            String seqScan = formatCost(observed.costAfter());
            String forced = formatCost(observed.costForced());
            calculations.add(new Calculation("total cost with Seq Scan", "Number", seqScan, seqScan, true));
            calculations.add(new Calculation("total cost with index forced", "Number", forced, forced, true));
            calculations.add(bool("index plan would cost more", observed.costForced() > observed.costAfter(), true));
        }
        calculations.add(number("lab indexes left after rollback", labIndexesLeft, 0));
        return List.copyOf(calculations);
    }

    static String formatCost(double cost) {
        return String.format(Locale.ROOT, "%.2f", cost);
    }

    static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static boolean isLabStatement(String sql) {
        return normalizeSql(sql).contains("lab_plan_order");
    }

    /**
     * Extracts the SQLSTATE of a SQL exception, walking the cause chain when the exception is wrapped, and returns
     * {@code none} when no cause carries a SQLSTATE.
     */
    static String sqlState(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if (state != null && !state.isBlank()) {
                    return state;
                }
            }
            current = current.getCause();
        }
        return NO_SQLSTATE;
    }

    /**
     * Parses one {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)} result and summarizes it: the root node type, the
     * first scan node in pre-order (node type, index name, actual rows, plan rows), whether any node in the whole plan
     * uses {@code createdIndexName}, the root total cost, the top-level execution time in ms and the plan as readable
     * text lines indented by depth.
     */
    static PlanSummary parsePlan(String json, String createdIndexName) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (RuntimeException failure) {
            throw new IllegalStateException(
                    "Could not parse the EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) plan", failure);
        }
        if (root == null || !root.isArray() || root.isEmpty()) {
            throw new IllegalStateException("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) returned no plan");
        }
        JsonNode top = root.get(0);
        JsonNode plan = top.path("Plan");
        String rootNodeType = plan.path("Node Type").asString();
        if (rootNodeType == null || rootNodeType.isBlank()) {
            throw new IllegalStateException("EXPLAIN plan has no root Node Type");
        }
        PlanWalker walker = new PlanWalker(createdIndexName);
        walker.visit(plan, 0);
        return new PlanSummary(
                rootNodeType,
                walker.scanNodeType(),
                walker.scanIndexName(),
                walker.indexUsed(),
                plan.path("Total Cost").asDouble(),
                walker.scanActualRows(),
                walker.scanPlanRows(),
                top.path("Execution Time").asDouble(),
                List.copyOf(walker.lines()));
    }

    private static String indent(int depth) {
        return "  ".repeat(depth);
    }

    private static Calculation number(String expression, Number value, long expected) {
        String actual = value == null ? "null" : String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Boolean", actual, wanted, actual.equals(wanted));
    }

    private static Calculation text(String expression, String value, String expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "String", actual, wanted, actual.equals(wanted));
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    /** Runs one experiment against PostgreSQL and returns what it observed before the index count after rollback. */
    interface ExperimentRunner {

        Observation run(ExecutionPlanExperiment experiment, UUID requestId, String indexName);
    }

    /** One observed step: its localized title and note data. */
    record Step(String title, Map<String, Object> data) {}

    /**
     * What one experiment observed: the scan node type of the measured plan (after the index for the experiments that
     * create one), whether the created index appears in any plan node, the Actual Rows of that scan node, the root
     * Total Cost before and after the index (or null when the experiment has no cost rows), the root Total Cost of the
     * forced index plan with {@code enable_seqscan = off} (or null for experiments without that cost comparison) and
     * the recorded steps.
     */
    record Observation(
            String scanNode,
            boolean indexUsed,
            int rowsReturned,
            Double costBefore,
            Double costAfter,
            Double costForced,
            List<Step> steps) {}

    /** Parsed summary of one EXPLAIN JSON plan. */
    record PlanSummary(
            String rootNodeType,
            String scanNodeType,
            String scanIndexName,
            boolean indexUsed,
            double totalCost,
            int actualRows,
            int planRows,
            double executionTimeMs,
            List<String> planLines) {}

    /** One EXPLAIN run: the parsed plan and the captured SQL of the step. */
    private record Explained(PlanSummary summary, String sql) {}

    /** Walks a plan node tree in pre-order, collecting readable plan lines and the first scan node. */
    private static final class PlanWalker {

        private final String createdIndexName;
        private final List<String> lines = new ArrayList<>();
        private boolean scanFound;
        private String scanNodeType = "";
        private String scanIndexName = "";
        private int scanActualRows;
        private int scanPlanRows;
        private boolean indexUsed;

        private PlanWalker(String createdIndexName) {
            this.createdIndexName = createdIndexName;
        }

        private void visit(JsonNode node, int depth) {
            String nodeType = node.path("Node Type").asString();
            String relation = node.path("Relation Name").asString();
            String indexName = node.path("Index Name").asString();
            if (!indexName.isEmpty() && indexName.equals(createdIndexName)) {
                indexUsed = true;
            }
            if (!scanFound && nodeType.contains("Scan")) {
                scanFound = true;
                scanNodeType = nodeType;
                scanIndexName = indexName;
                scanActualRows = (int) Math.round(node.path("Actual Rows").asDouble());
                scanPlanRows = (int) Math.round(node.path("Plan Rows").asDouble());
            }
            lines.add(describe(node, depth, nodeType, relation, indexName));
            JsonNode children = node.get("Plans");
            if (children != null && children.isArray()) {
                for (JsonNode child : children) {
                    visit(child, depth + 1);
                }
            }
        }

        private static String describe(JsonNode node, int depth, String nodeType, String relation, String indexName) {
            StringBuilder line = new StringBuilder(indent(depth)).append(nodeType);
            if (!indexName.isEmpty()) {
                line.append(" using ").append(indexName);
            }
            if (!relation.isEmpty()) {
                line.append(" on ").append(relation);
            }
            line.append(String.format(
                    Locale.ROOT,
                    "  (cost=%.2f rows=%d width=%d) (actual rows=%d loops=%d)",
                    node.path("Total Cost").asDouble(),
                    Math.round(node.path("Plan Rows").asDouble()),
                    Math.round(node.path("Plan Width").asDouble()),
                    Math.round(node.path("Actual Rows").asDouble()),
                    Math.round(node.path("Actual Loops").asDouble())));
            return line.toString();
        }

        private String scanNodeType() {
            return scanNodeType;
        }

        private String scanIndexName() {
            return scanIndexName;
        }

        private int scanActualRows() {
            return scanActualRows;
        }

        private int scanPlanRows() {
            return scanPlanRows;
        }

        private boolean indexUsed() {
            return indexUsed;
        }

        private List<String> lines() {
            return lines;
        }
    }

    /** Opens one autoCommit false connection from the application DataSource and runs one experiment. */
    private static final class JdbcExperimentRunner implements ExperimentRunner {

        private final DataSource dataSource;
        private final PlanSqlCapture sqlCapture;

        private JdbcExperimentRunner(DataSource dataSource, PlanSqlCapture sqlCapture) {
            this.dataSource = dataSource;
            this.sqlCapture = sqlCapture;
        }

        @Override
        public Observation run(ExecutionPlanExperiment experiment, UUID requestId, String indexName) {
            try (Connection connection = dataSource.getConnection()) {
                boolean originalAutoCommit = connection.getAutoCommit();
                try {
                    connection.setAutoCommit(false);
                    prepareTransaction(connection);
                    return switch (experiment) {
                        case NO_INDEX -> noIndex(connection, indexName);
                        case WITH_INDEX ->
                            runWithIndex(
                                    connection, indexName, QUERY_ORDER_NO, ORDER_NO, LABEL_ORDER_NO, "order_no", true);
                        case LOW_SELECTIVITY -> lowSelectivity(connection, indexName);
                        case FUNCTION_ON_COLUMN ->
                            runWithIndex(
                                    connection,
                                    indexName,
                                    QUERY_LOWER_EMAIL,
                                    LOWER_EMAIL,
                                    LABEL_LOWER_EMAIL,
                                    "email",
                                    false);
                        case EXPRESSION_INDEX ->
                            runWithIndex(
                                    connection,
                                    indexName,
                                    QUERY_LOWER_EMAIL,
                                    LOWER_EMAIL,
                                    LABEL_LOWER_EMAIL,
                                    "lower(email)",
                                    true);
                    };
                } finally {
                    rollbackQuietly(connection);
                    try {
                        connection.setAutoCommit(originalAutoCommit);
                    } catch (SQLException ignored) {
                        // Best effort; HikariCP resets connection state when the connection returns to the pool.
                    }
                }
            } catch (SQLException failure) {
                throw new IllegalStateException(
                        "Execution plan experiment " + experiment.slug() + " failed with SQLSTATE " + sqlState(failure),
                        failure);
            }
        }

        /** Safety net only: no statement of this lab may run longer than 5 s. */
        private static void prepareTransaction(Connection connection) throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute(SET_STATEMENT_TIMEOUT);
            }
        }

        private Observation noIndex(Connection connection, String indexName) throws SQLException {
            Explained explained = explain(connection, QUERY_ORDER_NO, ORDER_NO, indexName);
            Step step = explainStep("explain", "sql01.step.explainOnly", LABEL_ORDER_NO, indexName, explained);
            PlanSummary summary = explained.summary();
            return new Observation(
                    summary.scanNodeType(), summary.indexUsed(), summary.actualRows(), null, null, null, List.of(step));
        }

        /**
         * Explains status = NEW before and after CREATE INDEX on status (the planner ignores the index because 19 000
         * of 20 000 rows match), then sets SET LOCAL enable_seqscan = off inside the same rolled-back transaction and
         * explains the query once more, so the forced index plan cost can be compared with the Seq Scan cost.
         */
        private Observation lowSelectivity(Connection connection, String indexName) throws SQLException {
            Explained before = explain(connection, QUERY_STATUS, STATUS_NEW, indexName);
            Step beforeStep =
                    explainStep("explain-before", "sql01.step.explainBefore", LABEL_STATUS, indexName, before);
            String createSql = createIndex(connection, indexName, "status");
            Step createStep = createIndexStep(indexName, createSql);
            Explained after = explain(connection, QUERY_STATUS, STATUS_NEW, indexName);
            Step afterStep = explainStep("explain-after", "sql01.step.explainAfter", LABEL_STATUS, indexName, after);
            Explained forced = explainWithSeqScanOff(connection, indexName);
            Step forcedStep =
                    explainStep("explain-forced", "sql01.step.explainForced", LABEL_STATUS, indexName, forced);
            PlanSummary summary = after.summary();
            return new Observation(
                    summary.scanNodeType(),
                    summary.indexUsed(),
                    summary.actualRows(),
                    null,
                    summary.totalCost(),
                    forced.summary().totalCost(),
                    List.of(beforeStep, createStep, afterStep, forcedStep));
        }

        private Explained explainWithSeqScanOff(Connection connection, String createdIndexName) throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute(SET_ENABLE_SEQSCAN_OFF);
            }
            return explain(connection, QUERY_STATUS, STATUS_NEW, createdIndexName);
        }

        /**
         * Runs the query with EXPLAIN once before any index, creates the index inside the same transaction and runs
         * the same EXPLAIN again. When {@code withCost} is true the caller expects the index to lower the total cost
         * and the observation carries the before and after root total cost.
         */
        private Observation runWithIndex(
                Connection connection,
                String indexName,
                String query,
                String parameter,
                String label,
                String indexColumn,
                boolean withCost)
                throws SQLException {
            Explained before = explain(connection, query, parameter, indexName);
            Step beforeStep = explainStep("explain-before", "sql01.step.explainBefore", label, indexName, before);
            String createSql = createIndex(connection, indexName, indexColumn);
            Step createStep = createIndexStep(indexName, createSql);
            Explained after = explain(connection, query, parameter, indexName);
            Step afterStep = explainStep("explain-after", "sql01.step.explainAfter", label, indexName, after);
            PlanSummary summary = after.summary();
            return new Observation(
                    summary.scanNodeType(),
                    summary.indexUsed(),
                    summary.actualRows(),
                    withCost ? before.summary().totalCost() : null,
                    withCost ? summary.totalCost() : null,
                    null,
                    List.of(beforeStep, createStep, afterStep));
        }

        private Explained explain(Connection connection, String query, String parameter, String createdIndexName)
                throws SQLException {
            PlanSqlCapture.Meter meter = sqlCapture.start();
            String json;
            try (PreparedStatement statement = connection.prepareStatement(EXPLAIN_PREFIX + query)) {
                statement.setString(1, parameter);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new IllegalStateException("EXPLAIN returned no plan row");
                    }
                    json = resultSet.getString(1);
                }
            }
            String sql = captureSql(meter);
            return new Explained(parsePlan(json, createdIndexName), sql);
        }

        private String createIndex(Connection connection, String indexName, String column) throws SQLException {
            PlanSqlCapture.Meter meter = sqlCapture.start();
            try (Statement statement = connection.createStatement()) {
                statement.execute(String.format(CREATE_INDEX_TEMPLATE, indexName, column));
            }
            return captureSql(meter);
        }

        private String captureSql(PlanSqlCapture.Meter meter) {
            List<String> statements = meter.statements().stream()
                    .filter(ExecutionPlanLabServiceImpl::isLabStatement)
                    .toList();
            return statements.isEmpty() ? null : String.join("\n", statements);
        }

        private Step explainStep(String phase, String titleKey, String label, String indexName, Explained explained) {
            PlanSummary summary = explained.summary();
            String title = TraceText.get(titleKey, label, summary.actualRows(), summary.scanNodeType());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("planStep", phase);
            if (explained.sql() != null) {
                data.put("sql", explained.sql());
            }
            data.put("indexName", indexName);
            data.put("rootNode", summary.rootNodeType());
            data.put("scanNode", summary.scanNodeType());
            if (!summary.scanIndexName().isEmpty()) {
                data.put("scanIndexName", summary.scanIndexName());
            }
            data.put("indexUsed", summary.indexUsed());
            data.put("totalCost", summary.totalCost());
            data.put("planRows", summary.planRows());
            data.put("actualRows", summary.actualRows());
            data.put("executionTimeMs", summary.executionTimeMs());
            data.put("planLines", summary.planLines());
            return new Step(title, Map.copyOf(data));
        }

        private static Step createIndexStep(String indexName, String sql) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("planStep", "create-index");
            if (sql != null) {
                data.put("sql", sql);
            }
            data.put("indexName", indexName);
            return new Step(TraceText.get("sql01.step.createIndex", indexName), Map.copyOf(data));
        }

        private static void rollbackQuietly(Connection connection) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
                // The failed statement may already have aborted the transaction; the finally block resets the
                // connection.
            }
        }
    }
}
