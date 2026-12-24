package com.javadeeplab.javacore.money.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.javacore.money.dto.MoneyResult;
import com.javadeeplab.javacore.money.dto.MoneyResult.Calculation;
import com.javadeeplab.javacore.money.model.MoneyExperiment;
import com.javadeeplab.javacore.money.service.MoneyService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment and records one note with every calculation in {@code data.calculations}. The values are computed
 * here in this JVM, never written down in advance, so the event is {@code OBSERVED}; only the expected values are
 * fixed, because they are what the lab teaches.
 */
@Service
public class MoneyServiceImpl implements MoneyService {

    private static final String CLASS_NAME = MoneyExamples.class.getName();

    private final TraceRecorder recorder;

    public MoneyServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public MoneyResult run(MoneyExperiment experiment) {
        List<MoneyExamples.Line> lines = switch (experiment) {
            case DOUBLE_SUM -> MoneyExamples.doubleSum();
            case DOUBLE_LOOP -> MoneyExamples.doubleLoop();
            case BIGDECIMAL_FROM_DOUBLE -> MoneyExamples.bigDecimalFromDouble();
            case BIGDECIMAL_FROM_STRING -> MoneyExamples.bigDecimalFromString();
            case EQUALS_VS_COMPARE_TO -> MoneyExamples.equalsVsCompareTo();
            case DIVIDE_NON_TERMINATING -> MoneyExamples.divideNonTerminating();
            case DIVIDE_WITH_SCALE -> MoneyExamples.divideWithScale();
            case ROUNDING_BIAS -> MoneyExamples.roundingBias();
        };
        List<Calculation> calculations =
                lines.stream().map(MoneyServiceImpl::calculation).toList();
        int mismatches = (int) calculations.stream()
                .filter(c -> Boolean.FALSE.equals(c.exact()))
                .count();
        String slug = experiment.slug();

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("jc03.calculated.title", calculations.size(), mismatches))
                .className(CLASS_NAME)
                .methodName(methodName(slug))
                .explanation(TraceText.get("jc03." + slug + ".explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(MoneyServiceImpl::asMap).toList())));
        return new MoneyResult(slug, calculations, mismatches);
    }

    private static Calculation calculation(MoneyExamples.Line line) {
        Object value = line.value();
        String type = value.getClass().getSimpleName();
        String text = value instanceof Throwable error ? error.getMessage() : String.valueOf(value);
        Boolean exact = line.expected() == null ? null : line.expected().equals(text);
        return new Calculation(line.expression(), type, text, line.expected(), exact);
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

    /** {@code "double-sum"} → {@code "doubleSum"}; BigDecimal slugs map to the {@code bigDecimal…} methods. */
    private static String methodName(String slug) {
        StringBuilder name = new StringBuilder();
        boolean upper = false;
        for (char c : slug.replace("bigdecimal", "big-decimal").toCharArray()) {
            if (c == '-') {
                upper = true;
            } else {
                name.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return name.toString();
    }
}
