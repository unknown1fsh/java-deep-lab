package com.javadeeplab.database.specification.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.javadeeplab.database.specification.dto.SpecificationLabResult;
import com.javadeeplab.database.specification.dto.SpecificationLabResult.Calculation;
import com.javadeeplab.database.specification.entity.LabSpecProduct;
import com.javadeeplab.database.specification.filter.FieldAllowlist;
import com.javadeeplab.database.specification.filter.FilterNode;
import com.javadeeplab.database.specification.filter.FilterRenderer;
import com.javadeeplab.database.specification.filter.NativeSqlRenderer;
import com.javadeeplab.database.specification.filter.NativeSqlRenderer.NativePredicate;
import com.javadeeplab.database.specification.filter.Operator;
import com.javadeeplab.database.specification.filter.RejectedFieldException;
import com.javadeeplab.database.specification.filter.SpecificationBuilder;
import com.javadeeplab.database.specification.model.SpecificationLabExperiment;
import com.javadeeplab.database.specification.repository.LabSpecProductRepository;
import com.javadeeplab.database.specification.service.SpecificationLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs one Dynamic Query Builder experiment against the real Spring Data JPA Specification support on PostgreSQL
 * inside a read-only {@link TransactionTemplate}. A filter tree is validated against the {@link FieldAllowlist}, turned
 * into a Specification by the {@link SpecificationBuilder} and executed; {@code rejected-field} proves a forbidden
 * column is rejected before any SQL runs; {@code page-vs-slice} counts the SQL statements a Page (select + count)
 * needs against a Slice (select with size + 1 rows); {@code explain} renders the tree to parameterized native SQL and
 * reads the root node of PostgreSQL's {@code EXPLAIN (FORMAT JSON)} plan. Expected match counts are computed in Java
 * from the seed formula for ids 1 to 60, never by running the Specification again. One OBSERVED note carries the
 * strategy, the real statement count and a sample of the SQL in {@code data.queries}; a final OBSERVED note carries
 * the checked facts in {@code data.calculations}. Every experiment is read-only, so the seeded rows never change.
 */
@Service
public class SpecificationLabServiceImpl implements SpecificationLabService {

    static final int PRODUCTS = 60;
    static final int PAGE_SIZE = 5;
    static final int PAGE_STATEMENTS = 2;
    static final int SLICE_STATEMENTS = 1;
    static final int EXPLAIN_STATEMENTS = 2;

    static final String EXPECTED_AND_FILTER = "AND(category = BOOKS, price >= 30.00)";
    static final String EXPECTED_OR_TREE = "AND(OR(category = BOOKS, price < 15.00), NOT(name LIKE %Java%))";
    static final String EXPECTED_REJECTED_FIELD = "AND(category = BOOKS, internalCost < 25.00)";
    static final String EXPECTED_NODE_TYPE = "Seq Scan";
    static final String EXPECTED_RELATION = "lab_spec_product";
    static final String REJECTED_FIELD = "internalCost";

    private static final String CLASS_NAME = SpecificationLabServiceImpl.class.getName();
    private static final FieldAllowlist ALLOWLIST = new FieldAllowlist();
    private static final SpecificationBuilder BUILDER = new SpecificationBuilder(ALLOWLIST);
    private static final NativeSqlRenderer SQL_RENDERER = new NativeSqlRenderer(ALLOWLIST);

    private final LabSpecProductRepository productRepository;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final TraceRecorder recorder;
    private final SqlCounter sqlCounter;
    private final ObjectMapper objectMapper;

    @Autowired
    public SpecificationLabServiceImpl(
            LabSpecProductRepository productRepository,
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager,
            TraceRecorder recorder,
            SqlCounter sqlCounter,
            ObjectMapper objectMapper) {
        this.productRepository = productRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = readOnly(transactionManager);
        this.recorder = recorder;
        this.sqlCounter = sqlCounter;
        this.objectMapper = objectMapper;
    }

    private static TransactionTemplate readOnly(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        return template;
    }

    @Override
    public SpecificationLabResult run(SpecificationLabExperiment experiment) {
        SqlCounter.Meter meter = sqlCounter.start();
        Observed observed = switch (experiment) {
            case AND_FILTER -> transactionTemplate.execute(status -> filtered(andFilterTree(), meter));
            case OR_TREE -> transactionTemplate.execute(status -> filtered(orTree(), meter));
            case REJECTED_FIELD -> transactionTemplate.execute(status -> rejected(rejectedFieldTree(), meter));
            case PAGE_VS_SLICE -> transactionTemplate.execute(status -> pageVsSlice(andFilterTree()));
            case EXPLAIN -> transactionTemplate.execute(status -> explain(andFilterTree(), meter));
        };
        Objects.requireNonNull(observed, "observed");
        String slug = experiment.slug();
        String methodName = methodName(experiment);

        Map<String, Object> queries = new LinkedHashMap<>();
        queries.put("strategy", slug);
        queries.put("statements", observed.statements());
        queries.put("sample", observed.sample());
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("spec01.queries.title", slug, observed.statements()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("spec01.explain." + slug))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("queries", queries)));

        List<Calculation> calculations = calculations(experiment, observed);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("spec01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("spec01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(SpecificationLabServiceImpl::asMap)
                                .toList())));
        return new SpecificationLabResult(slug, calculations);
    }

    /** and-filter and or-tree: validate the tree, build the Specification and run one SELECT. */
    private Observed filtered(FilterNode tree, SqlCounter.Meter meter) {
        Specification<LabSpecProduct> specification = BUILDER.build(tree);
        List<LabSpecProduct> rows = productRepository.findAll(specification);
        return new Observed(
                FilterRenderer.render(tree),
                meter.statements(),
                null,
                null,
                rows.size(),
                0,
                null,
                null,
                null,
                null,
                null,
                meter.sample());
    }

    /** rejected-field: the builder throws on internalCost before any repository call, so 0 SQL statements run. */
    private Observed rejected(FilterNode tree, SqlCounter.Meter meter) {
        String rendered = FilterRenderer.render(tree);
        String rejectedField = null;
        try {
            BUILDER.build(tree);
        } catch (RejectedFieldException rejected) {
            rejectedField = rejected.field();
        }
        return new Observed(
                rendered, meter.statements(), null, null, 0, 0, null, null, rejectedField, null, null, meter.sample());
    }

    /** page-vs-slice: the same filter on a Page (select + count) and on a Slice (select with size + 1 rows). */
    private Observed pageVsSlice(FilterNode tree) {
        Specification<LabSpecProduct> specification = BUILDER.build(tree);
        Sort sort = Sort.by("id");
        Pageable pageable = PageRequest.of(0, PAGE_SIZE, sort);

        SqlCounter.Meter pageMeter = sqlCounter.start();
        Page<LabSpecProduct> page = productRepository.findAll(specification, pageable);
        int pageStatements = pageMeter.statements();
        List<String> sample = new ArrayList<>(pageMeter.sample());

        SqlCounter.Meter sliceMeter = sqlCounter.start();
        Slice<LabSpecProduct> slice = productRepository.findBy(
                specification, query -> query.sortBy(sort).slice(pageable));
        int sliceStatements = sliceMeter.statements();
        sample.addAll(sliceMeter.sample());
        if (sample.size() > TraceSqlCounter.SAMPLE_LIMIT) {
            sample = new ArrayList<>(sample.subList(0, TraceSqlCounter.SAMPLE_LIMIT));
        }
        return new Observed(
                FilterRenderer.render(tree),
                pageStatements + sliceStatements,
                pageStatements,
                sliceStatements,
                page.getTotalElements(),
                page.getContent().size(),
                slice.getContent().size(),
                slice.hasNext(),
                null,
                null,
                null,
                List.copyOf(sample));
    }

    /** explain: parameterized native SQL count plus EXPLAIN (FORMAT JSON), both with bound parameters. */
    private Observed explain(FilterNode tree, SqlCounter.Meter meter) {
        String rendered = FilterRenderer.render(tree);
        BUILDER.build(tree);
        NativePredicate predicate = SQL_RENDERER.render(tree);
        Object[] parameters = predicate.parameters().toArray();

        Long matches = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM lab_spec_product WHERE " + predicate.where(), Long.class, parameters);
        String planJson = jdbcTemplate.queryForObject(
                "EXPLAIN (FORMAT JSON) SELECT id, name, category, price, stock FROM lab_spec_product WHERE "
                        + predicate.where(),
                String.class,
                parameters);
        JsonNode plan = readTree(planJson).get(0).get("Plan");
        String nodeType = plan.path("Node Type").asString();
        String relation = plan.path("Relation Name").asString();
        return new Observed(
                rendered,
                meter.statements(),
                null,
                null,
                matches == null ? 0 : matches,
                0,
                null,
                null,
                null,
                nodeType,
                relation,
                meter.sample());
    }

    private JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Could not parse the EXPLAIN (FORMAT JSON) plan", exception);
        }
    }

    static FilterNode andFilterTree() {
        return new FilterNode.And(List.of(
                new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                new FilterNode.Compare("price", Operator.GTE, new BigDecimal("30.00"))));
    }

    static FilterNode orTree() {
        return new FilterNode.And(List.of(
                new FilterNode.Or(List.of(
                        new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                        new FilterNode.Compare("price", Operator.LT, new BigDecimal("15.00")))),
                new FilterNode.Not(new FilterNode.Compare("name", Operator.LIKE, "%Java%"))));
    }

    static FilterNode rejectedFieldTree() {
        return new FilterNode.And(List.of(
                new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                new FilterNode.Compare(REJECTED_FIELD, Operator.LT, new BigDecimal("25.00"))));
    }

    static String expectedRendering(SpecificationLabExperiment experiment) {
        return switch (experiment) {
            case AND_FILTER, PAGE_VS_SLICE, EXPLAIN -> EXPECTED_AND_FILTER;
            case OR_TREE -> EXPECTED_OR_TREE;
            case REJECTED_FIELD -> EXPECTED_REJECTED_FIELD;
        };
    }

    static int expectedStatements(SpecificationLabExperiment experiment) {
        return switch (experiment) {
            case AND_FILTER, OR_TREE -> 1;
            case REJECTED_FIELD -> 0;
            case PAGE_VS_SLICE -> PAGE_STATEMENTS + SLICE_STATEMENTS;
            case EXPLAIN -> EXPLAIN_STATEMENTS;
        };
    }

    static String methodName(SpecificationLabExperiment experiment) {
        return switch (experiment) {
            case AND_FILTER -> "andFilter";
            case OR_TREE -> "orTree";
            case REJECTED_FIELD -> "rejectedField";
            case PAGE_VS_SLICE -> "pageVsSlice";
            case EXPLAIN -> "explain";
        };
    }

    /** The expected match count computed in Java from the seed formula, iterating ids 1 to 60 in memory. */
    static long expectedMatches(FilterNode tree) {
        long matches = 0;
        for (long id = 1; id <= PRODUCTS; id++) {
            if (matches(tree, seed(id))) {
                matches++;
            }
        }
        return matches;
    }

    /** The Java mirror of the Flyway V7 seed formula for one product id. */
    static SeedProduct seed(long id) {
        String category = switch ((int) (id % 3)) {
            case 0 -> "BOOKS";
            case 1 -> "GAMES";
            default -> "TOOLS";
        };
        BigDecimal price = BigDecimal.valueOf((10 + (id * 7) % 50) * 100L + (id % 3) * 50L, 2);
        int stock = (int) ((id * 11) % 30);
        String name = (id % 7 == 0 ? "Java Product " : "Product ") + String.format(Locale.ROOT, "%02d", id);
        BigDecimal internalCost = price.multiply(new BigDecimal("0.60")).setScale(2, RoundingMode.HALF_UP);
        return new SeedProduct(id, name, category, price, stock, internalCost);
    }

    static boolean matches(FilterNode node, SeedProduct product) {
        return switch (node) {
            case FilterNode.And and -> and.children().stream().allMatch(child -> matches(child, product));
            case FilterNode.Or or -> or.children().stream().anyMatch(child -> matches(child, product));
            case FilterNode.Not not -> !matches(not.child(), product);
            case FilterNode.Compare compare -> compare(compare, product);
        };
    }

    private static boolean compare(FilterNode.Compare compare, SeedProduct product) {
        ALLOWLIST.entityPath(compare.field());
        Object actual = switch (compare.field()) {
            case "name" -> product.name();
            case "category" -> product.category();
            case "price" -> product.price();
            case "stock" -> product.stock();
            default ->
                throw new RejectedFieldException(
                        compare.field(), "Field '" + compare.field() + "' is not allowed in filters");
        };
        if (compare.op() == Operator.LIKE) {
            return likeMatches(String.valueOf(actual), String.valueOf(compare.value()));
        }
        int comparison = compareValues(actual, compare.value());
        return switch (compare.op()) {
            case EQ -> comparison == 0;
            case GT -> comparison > 0;
            case GTE -> comparison >= 0;
            case LT -> comparison < 0;
            case LTE -> comparison <= 0;
            case LIKE -> false;
        };
    }

    private static int compareValues(Object actual, Object expected) {
        if (actual instanceof BigDecimal left && expected instanceof BigDecimal right) {
            return left.compareTo(right);
        }
        if (actual instanceof Integer left && expected instanceof Integer right) {
            return left.compareTo(right);
        }
        return String.valueOf(actual).compareTo(String.valueOf(expected));
    }

    static boolean likeMatches(String value, String pattern) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char character = pattern.charAt(i);
            switch (character) {
                case '%' -> regex.append(".*");
                case '_' -> regex.append('.');
                default -> regex.append(Pattern.quote(String.valueOf(character)));
            }
        }
        return Pattern.compile(regex.toString(), Pattern.DOTALL).matcher(value).matches();
    }

    private static List<Calculation> calculations(SpecificationLabExperiment experiment, Observed observed) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(text("filter tree", observed.rendered(), expectedRendering(experiment)));
        switch (experiment) {
            case AND_FILTER, OR_TREE -> {
                FilterNode tree = experiment == SpecificationLabExperiment.AND_FILTER ? andFilterTree() : orTree();
                calculations.add(number("SQL statements", observed.statements(), expectedStatements(experiment)));
                calculations.add(number("matching rows", observed.matches(), expectedMatches(tree)));
            }
            case REJECTED_FIELD -> {
                String rejected = observed.rejectedField() == null ? "<none>" : observed.rejectedField();
                calculations.add(text("rejected field", rejected, REJECTED_FIELD));
                calculations.add(number("SQL statements", observed.statements(), expectedStatements(experiment)));
                calculations.add(number("matching rows", observed.matches(), 0));
            }
            case PAGE_VS_SLICE -> {
                calculations.add(number("SQL statements (Page)", value(observed.pageStatements()), PAGE_STATEMENTS));
                calculations.add(number("SQL statements (Slice)", value(observed.sliceStatements()), SLICE_STATEMENTS));
                calculations.add(number("matching rows", observed.matches(), expectedMatches(andFilterTree())));
                calculations.add(number("page content rows", observed.pageContentRows(), PAGE_SIZE));
                calculations.add(number("slice content rows", value(observed.sliceContentRows()), PAGE_SIZE));
                calculations.add(bool("slice has next", observed.sliceHasNext(), true));
            }
            case EXPLAIN -> {
                calculations.add(number("SQL statements", observed.statements(), expectedStatements(experiment)));
                calculations.add(number("matching rows", observed.matches(), expectedMatches(andFilterTree())));
                calculations.add(text("plan node type", observed.planNodeType(), EXPECTED_NODE_TYPE));
                calculations.add(text("plan relation", observed.planRelation(), EXPECTED_RELATION));
            }
        }
        return List.copyOf(calculations);
    }

    private static long value(Integer number) {
        return number == null ? 0 : number;
    }

    private static Calculation number(String expression, long value, long expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, Boolean value, boolean expected) {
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

    /** Java mirror of one seeded lab_spec_product row, used to compute expected match counts in memory. */
    record SeedProduct(long id, String name, String category, BigDecimal price, int stock, BigDecimal internalCost) {}

    private record Observed(
            String rendered,
            int statements,
            Integer pageStatements,
            Integer sliceStatements,
            long matches,
            int pageContentRows,
            Integer sliceContentRows,
            Boolean sliceHasNext,
            String rejectedField,
            String planNodeType,
            String planRelation,
            List<String> sample) {}
}
