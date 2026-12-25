package com.javadeeplab.springcore.jackson.service.impl;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.springcore.jackson.dto.CountHolder;
import com.javadeeplab.springcore.jackson.dto.DatedEvent;
import com.javadeeplab.springcore.jackson.dto.Jackson3LabResult;
import com.javadeeplab.springcore.jackson.dto.Jackson3LabResult.Calculation;
import com.javadeeplab.springcore.jackson.dto.PropertyOrderSample;
import com.javadeeplab.springcore.jackson.dto.SingleValue;
import com.javadeeplab.springcore.jackson.model.Jackson3LabExperiment;
import com.javadeeplab.springcore.jackson.service.Jackson3LabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs one Jackson 3 defaults experiment side by side on three mappers: a plain {@code JsonMapper.builder().build()},
 * the Spring Boot auto-configured {@code JsonMapper} bean, and a plain builder with only the one feature set to its
 * Jackson 2 default. Every expected value below was measured on the Jackson 3 version on the classpath. No repository
 * or database is touched.
 */
@Service
public class Jackson3LabServiceImpl implements Jackson3LabService {

    static final LocalDate DATE = LocalDate.of(2026, 3, 15);
    static final Instant INSTANT = Instant.parse("2026-03-15T10:30:00Z");
    static final String ISO_DATES_JSON = "{\"date\":\"2026-03-15\",\"instant\":\"2026-03-15T10:30:00Z\"}";
    static final String TIMESTAMP_DATES_JSON = "{\"date\":[2026,3,15],\"instant\":1773570600.000000000}";
    static final String SORTED_KEYS = "apple,mango,zebra";
    static final String DECLARED_KEYS = "zebra,apple,mango";
    static final String NULL_PRIMITIVE_JSON = "{\"count\":null}";
    static final String TWO_OBJECTS_JSON = "{\"a\":1} {\"a\":2}";
    static final String TRAILING_CHAR_JSON = "{\"a\":1}x";
    static final String UNKNOWN_PROPERTY_JSON = "{\"a\":1,\"extra\":2}";
    static final String MALFORMED_JSON = "{\"a\":";

    static final String MISMATCHED_INPUT = "tools.jackson.databind.exc.MismatchedInputException";
    static final String STREAM_READ = "tools.jackson.core.exc.StreamReadException";
    static final String UNRECOGNIZED_PROPERTY = "tools.jackson.databind.exc.UnrecognizedPropertyException";
    static final String UNEXPECTED_END = "tools.jackson.core.exc.UnexpectedEndOfInputException";
    static final String SINGLE_VALUE = "SingleValue[a=1]";
    static final String ZERO_COUNT = "CountHolder[count=0]";

    private static final String CLASS_NAME = Jackson3LabServiceImpl.class.getName();

    private final JsonMapper bootMapper;
    private final TraceRecorder recorder;

    public Jackson3LabServiceImpl(JsonMapper bootMapper, TraceRecorder recorder) {
        this.bootMapper = bootMapper;
        this.recorder = recorder;
    }

    @Override
    public Jackson3LabResult run(Jackson3LabExperiment experiment) {
        String slug = experiment.slug();
        Observed observed = switch (experiment) {
            case DATES -> dates();
            case PROPERTY_ORDER -> propertyOrder();
            case NULL_PRIMITIVE -> nullPrimitive();
            case TRAILING_TOKENS -> trailingTokens();
            case UNKNOWN_PROPERTIES -> unknownProperties();
            case EXCEPTIONS -> exceptions();
        };
        List<Calculation> calculations = observed.calculations();
        String methodName = methodName(experiment);

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "jks01." + slug + ".title",
                                observed.titleArguments().toArray()))
                .observationType(ObservationType.OBSERVED)
                .className(observed.className())
                .methodName(observed.methodName())
                .explanation(TraceText.get("jks01." + slug + ".explanation"))
                .status(TraceStatus.SUCCESS)
                .data(Map.of(
                        "results",
                        observed.results().stream()
                                .map(Jackson3LabServiceImpl::asMap)
                                .toList())));

        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("jks01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("jks01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(Jackson3LabServiceImpl::asMap).toList())));
        return new Jackson3LabResult(slug, calculations);
    }

    /** Experiment 1: WRITE_DATES_AS_TIMESTAMPS lives on DateTimeFeature and defaults to false in Jackson 3. */
    private Observed dates() {
        JsonMapper plain = JsonMapper.builder().build();
        JsonMapper jackson2 = JsonMapper.builder()
                .configure(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, true)
                .build();
        DatedEvent event = new DatedEvent(DATE, INSTANT);
        boolean plainState = plain.isEnabled(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
        boolean bootState = bootMapper.isEnabled(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
        boolean jackson2State = jackson2.isEnabled(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
        String plainJson = plain.writeValueAsString(event);
        String bootJson = bootMapper.writeValueAsString(event);
        String jackson2Json = jackson2.writeValueAsString(event);

        List<Calculation> calculations = List.of(
                bool("WRITE_DATES_AS_TIMESTAMPS plain", plainState, false),
                bool("WRITE_DATES_AS_TIMESTAMPS boot", bootState, false),
                bool("WRITE_DATES_AS_TIMESTAMPS jackson2", jackson2State, true),
                text("plain JSON", plainJson, ISO_DATES_JSON),
                text("boot JSON", bootJson, ISO_DATES_JSON),
                text("jackson2 JSON", jackson2Json, TIMESTAMP_DATES_JSON));
        return new Observed(
                results(row("plain", plainJson), row("boot", bootJson), row("jackson2", jackson2Json)),
                calculations,
                List.of(),
                JsonMapper.class.getName(),
                "writeValueAsString");
    }

    /** Experiment 2: SORT_PROPERTIES_ALPHABETICALLY defaults to true in Jackson 3. */
    private Observed propertyOrder() {
        JsonMapper plain = JsonMapper.builder().build();
        JsonMapper jackson2 = JsonMapper.builder()
                .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, false)
                .build();
        PropertyOrderSample sample = new PropertyOrderSample();
        boolean plainState = plain.isEnabled(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);
        boolean bootState = bootMapper.isEnabled(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);
        boolean jackson2State = jackson2.isEnabled(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);
        String plainJson = plain.writeValueAsString(sample);
        String bootJson = bootMapper.writeValueAsString(sample);
        String jackson2Json = jackson2.writeValueAsString(sample);
        String plainKeys = keysInOrder(plainJson);
        String bootKeys = keysInOrder(bootJson);
        String jackson2Keys = keysInOrder(jackson2Json);

        List<Calculation> calculations = List.of(
                bool("SORT_PROPERTIES_ALPHABETICALLY plain", plainState, true),
                bool("SORT_PROPERTIES_ALPHABETICALLY boot", bootState, true),
                bool("SORT_PROPERTIES_ALPHABETICALLY jackson2", jackson2State, false),
                text("plain JSON key order", plainKeys, SORTED_KEYS),
                text("boot JSON key order", bootKeys, SORTED_KEYS),
                text("jackson2 JSON key order", jackson2Keys, DECLARED_KEYS));
        return new Observed(
                results(row("plain", plainJson), row("boot", bootJson), row("jackson2", jackson2Json)),
                calculations,
                List.of(plainKeys, jackson2Keys),
                JsonMapper.class.getName(),
                "writeValueAsString");
    }

    /** Experiment 3: FAIL_ON_NULL_FOR_PRIMITIVES defaults to true in Jackson 3. */
    private Observed nullPrimitive() {
        JsonMapper plain = JsonMapper.builder().build();
        JsonMapper jackson2 = JsonMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
                .build();
        boolean plainState = plain.isEnabled(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        boolean bootState = bootMapper.isEnabled(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        boolean jackson2State = jackson2.isEnabled(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        String plainOutcome = readOutcome(plain, NULL_PRIMITIVE_JSON, CountHolder.class);
        String bootOutcome = readOutcome(bootMapper, NULL_PRIMITIVE_JSON, CountHolder.class);
        String jackson2Outcome = readOutcome(jackson2, NULL_PRIMITIVE_JSON, CountHolder.class);

        List<Calculation> calculations = List.of(
                bool("FAIL_ON_NULL_FOR_PRIMITIVES plain", plainState, true),
                bool("FAIL_ON_NULL_FOR_PRIMITIVES boot", bootState, true),
                bool("FAIL_ON_NULL_FOR_PRIMITIVES jackson2", jackson2State, false),
                text("plain {\"count\":null}", plainOutcome, MISMATCHED_INPUT),
                text("boot {\"count\":null}", bootOutcome, MISMATCHED_INPUT),
                text("jackson2 {\"count\":null}", jackson2Outcome, ZERO_COUNT));
        return new Observed(
                results(row("plain", plainOutcome), row("boot", bootOutcome), row("jackson2", jackson2Outcome)),
                calculations,
                List.of(plainOutcome, jackson2Outcome),
                JsonMapper.class.getName(),
                "readValue");
    }

    /** Experiment 4: FAIL_ON_TRAILING_TOKENS defaults to true in Jackson 3. */
    private Observed trailingTokens() {
        JsonMapper plain = JsonMapper.builder().build();
        JsonMapper jackson2 = JsonMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, false)
                .build();
        boolean plainState = plain.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        boolean bootState = bootMapper.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        boolean jackson2State = jackson2.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        String plainOutcome = readOutcome(plain, TWO_OBJECTS_JSON, SingleValue.class);
        String bootOutcome = readOutcome(bootMapper, TWO_OBJECTS_JSON, SingleValue.class);
        String jackson2Outcome = readOutcome(jackson2, TWO_OBJECTS_JSON, SingleValue.class);
        String plainCharOutcome = readOutcome(plain, TRAILING_CHAR_JSON, SingleValue.class);
        String jackson2CharOutcome = readOutcome(jackson2, TRAILING_CHAR_JSON, SingleValue.class);

        List<Calculation> calculations = List.of(
                bool("FAIL_ON_TRAILING_TOKENS plain", plainState, true),
                bool("FAIL_ON_TRAILING_TOKENS boot", bootState, true),
                bool("FAIL_ON_TRAILING_TOKENS jackson2", jackson2State, false),
                text("plain {\"a\":1} {\"a\":2}", plainOutcome, MISMATCHED_INPUT),
                text("boot {\"a\":1} {\"a\":2}", bootOutcome, MISMATCHED_INPUT),
                text("jackson2 {\"a\":1} {\"a\":2}", jackson2Outcome, SINGLE_VALUE),
                text("plain {\"a\":1}x", plainCharOutcome, STREAM_READ),
                text("jackson2 {\"a\":1}x", jackson2CharOutcome, SINGLE_VALUE));
        return new Observed(
                results(row("plain", plainOutcome), row("boot", bootOutcome), row("jackson2", jackson2Outcome)),
                calculations,
                List.of(plainOutcome, jackson2Outcome),
                JsonMapper.class.getName(),
                "readValue");
    }

    /** Experiment 5: FAIL_ON_UNKNOWN_PROPERTIES defaults to false in Jackson 3, also on the Boot bean. */
    private Observed unknownProperties() {
        JsonMapper plain = JsonMapper.builder().build();
        JsonMapper jackson2 = JsonMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
                .build();
        boolean plainState = plain.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        boolean bootState = bootMapper.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        boolean jackson2State = jackson2.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        String plainOutcome = readOutcome(plain, UNKNOWN_PROPERTY_JSON, SingleValue.class);
        String bootOutcome = readOutcome(bootMapper, UNKNOWN_PROPERTY_JSON, SingleValue.class);
        String jackson2Outcome = readOutcome(jackson2, UNKNOWN_PROPERTY_JSON, SingleValue.class);

        List<Calculation> calculations = List.of(
                bool("FAIL_ON_UNKNOWN_PROPERTIES plain", plainState, false),
                bool("FAIL_ON_UNKNOWN_PROPERTIES boot", bootState, false),
                bool("FAIL_ON_UNKNOWN_PROPERTIES jackson2", jackson2State, true),
                text("plain {\"a\":1,\"extra\":2}", plainOutcome, SINGLE_VALUE),
                text("boot {\"a\":1,\"extra\":2}", bootOutcome, SINGLE_VALUE),
                text("jackson2 {\"a\":1,\"extra\":2}", jackson2Outcome, UNRECOGNIZED_PROPERTY));
        return new Observed(
                results(row("plain", plainOutcome), row("boot", bootOutcome), row("jackson2", jackson2Outcome)),
                calculations,
                List.of(String.valueOf(plainState), String.valueOf(jackson2State)),
                JsonMapper.class.getName(),
                "readValue");
    }

    /**
     * Experiment 6: JacksonException extends RuntimeException in Jackson 3, and a malformed read throws an unchecked
     * subclass. Jackson 2 shipped a checked JsonProcessingException, so there is no feature to restore here.
     */
    private Observed exceptions() {
        JsonMapper plain = JsonMapper.builder().build();
        Throwable plainThrown = thrownBy(plain, MALFORMED_JSON);
        Throwable bootThrown = thrownBy(bootMapper, MALFORMED_JSON);
        String plainType = plainThrown == null ? "none" : plainThrown.getClass().getName();
        String bootType = bootThrown == null ? "none" : bootThrown.getClass().getName();
        boolean extendsRuntime = RuntimeException.class.isAssignableFrom(JacksonException.class);
        boolean extendsIo = IOException.class.isAssignableFrom(JacksonException.class);
        String superclass = JacksonException.class.getSuperclass().getName();
        boolean plainIsJackson = plainThrown instanceof JacksonException;

        List<Calculation> calculations = List.of(
                bool("JacksonException extends RuntimeException", extendsRuntime, true),
                bool("JacksonException extends IOException", extendsIo, false),
                text("JacksonException superclass", superclass, RuntimeException.class.getName()),
                text("plain malformed JSON exception", plainType, UNEXPECTED_END),
                text("boot malformed JSON exception", bootType, UNEXPECTED_END),
                bool("plain thrown type is a JacksonException", plainIsJackson, true));
        return new Observed(
                results(
                        row("plain", plainType),
                        row("boot", bootType),
                        row("jackson2", "checked IOException; no feature to configure")),
                calculations,
                List.of(plainType, RuntimeException.class.getName()),
                plainType,
                "readValue");
    }

    private static String keysInOrder(String json) {
        return String.join(",", JsonMapper.builder().build().readTree(json).propertyNames());
    }

    private static String readOutcome(JsonMapper mapper, String json, Class<?> type) {
        try {
            return String.valueOf(mapper.readValue(json, type));
        } catch (RuntimeException e) {
            return e.getClass().getName();
        }
    }

    private static Throwable thrownBy(JsonMapper mapper, String json) {
        try {
            mapper.readValue(json, SingleValue.class);
            return null;
        } catch (Exception thrown) {
            return thrown;
        }
    }

    private static String methodName(Jackson3LabExperiment experiment) {
        return switch (experiment) {
            case DATES -> "dates";
            case PROPERTY_ORDER -> "propertyOrder";
            case NULL_PRIMITIVE -> "nullPrimitive";
            case TRAILING_TOKENS -> "trailingTokens";
            case UNKNOWN_PROPERTIES -> "unknownProperties";
            case EXCEPTIONS -> "exceptions";
        };
    }

    private static Calculation text(String expression, Object value, Object expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "String", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String text = String.valueOf(value);
        return new Calculation(
                expression, "Boolean", text, String.valueOf(expected), text.equals(String.valueOf(expected)));
    }

    private static List<ResultRow> results(ResultRow... rows) {
        return List.of(rows);
    }

    private static ResultRow row(String mapper, String outcome) {
        return new ResultRow(mapper, outcome);
    }

    private static Map<String, Object> asMap(ResultRow result) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("mapper", result.mapper());
        map.put("outcome", result.outcome());
        return map;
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

    private record ResultRow(String mapper, String outcome) {}

    private record Observed(
            List<ResultRow> results,
            List<Calculation> calculations,
            List<Object> titleArguments,
            String className,
            String methodName) {}
}
