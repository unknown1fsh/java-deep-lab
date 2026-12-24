package com.javadeeplab.javacore.equality.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.javacore.equality.dto.EqualityResult;
import com.javadeeplab.javacore.equality.dto.EqualityResult.Calculation;
import com.javadeeplab.javacore.equality.model.EqualityExperiment;
import com.javadeeplab.javacore.equality.service.EqualityService;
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
public class EqualityServiceImpl implements EqualityService {

    private static final String CLASS_NAME = EqualityExamples.class.getName();

    private final TraceRecorder recorder;

    public EqualityServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public EqualityResult run(EqualityExperiment experiment) {
        List<EqualityExamples.Line> lines = switch (experiment) {
            case NO_OVERRIDE -> EqualityExamples.noOverride();
            case EQUALS_ONLY -> EqualityExamples.equalsOnly();
            case EQUALS_AND_HASH_CODE -> EqualityExamples.equalsAndHashCode();
            case RECORD_POINT -> EqualityExamples.recordPoint();
            case MUTABLE_KEY -> EqualityExamples.mutableKey();
            case CONSTANT_HASH_CODE -> EqualityExamples.constantHashCode();
        };
        List<Calculation> calculations =
                lines.stream().map(EqualityServiceImpl::calculation).toList();
        int mismatches = (int) calculations.stream()
                .filter(c -> Boolean.FALSE.equals(c.exact()))
                .count();
        String slug = experiment.slug();

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("jc04.calculated.title", calculations.size(), mismatches))
                .className(CLASS_NAME)
                .methodName(methodName(slug))
                .explanation(TraceText.get("jc04." + slug + ".explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(EqualityServiceImpl::asMap).toList())));
        return new EqualityResult(slug, calculations, mismatches);
    }

    private static Calculation calculation(EqualityExamples.Line line) {
        Object value = line.value();
        String type = value.getClass().getSimpleName();
        String text = String.valueOf(value);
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

    /** {@code "equals-and-hash-code"} → {@code "equalsAndHashCode"}. */
    private static String methodName(String slug) {
        StringBuilder name = new StringBuilder();
        boolean upper = false;
        for (char c : slug.toCharArray()) {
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
