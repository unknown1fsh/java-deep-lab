package com.javadeeplab.modernjava.features.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.javadeeplab.modernjava.features.dto.JavaFeaturesResult;
import com.javadeeplab.modernjava.features.dto.JavaFeaturesResult.Calculation;
import com.javadeeplab.modernjava.features.model.JavaFeaturesExperiment;
import com.javadeeplab.modernjava.features.service.JavaFeaturesService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment in this JVM and records a single {@code OBSERVED} note with the facts in
 * {@code data.calculations}. Java 21 features run directly; Java 24 and 25 features are probed through
 * {@link FeatureProbe} and, on an older JVM, report themselves unavailable with the release they need as a correct
 * row ({@code exact = true}). Only the expected values are fixed, because they are what the lab teaches.
 */
@Service
public class JavaFeaturesServiceImpl implements JavaFeaturesService {

    private static final String CLASS_NAME = JavaFeaturesExamples.class.getName();

    private final TraceRecorder recorder;

    public JavaFeaturesServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public JavaFeaturesResult run(JavaFeaturesExperiment experiment) {
        String slug = experiment.slug();
        List<JavaFeaturesExamples.Line> lines = switch (experiment) {
            case RUNTIME_VERSION -> JavaFeaturesExamples.runtimeVersion();
            case PATTERN_MATCHING -> JavaFeaturesExamples.patternMatching();
            case SEQUENCED_COLLECTIONS -> JavaFeaturesExamples.sequencedCollections();
            case STREAM_GATHERERS -> JavaFeaturesExamples.streamGatherers();
            case SCOPED_VALUES -> JavaFeaturesExamples.scopedValues();
        };
        List<Calculation> calculations =
                lines.stream().map(JavaFeaturesServiceImpl::calculation).toList();
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        boolean unavailable = unavailable(experiment);
        String prefix = "mj02." + slug + (unavailable ? ".unavailable" : "");
        Object[] titleArguments = titleArguments(experiment, unavailable, calculations);
        String title = titleArguments.length == 0
                ? TraceText.get(prefix + ".title")
                : TraceText.get(prefix + ".title", titleArguments);
        String explanation = unavailable
                ? TraceText.get(prefix + ".explanation", FeatureProbe.runningFeature())
                : TraceText.get(prefix + ".explanation");

        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName(slug))
                .explanation(explanation)
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(JavaFeaturesServiceImpl::asMap)
                                .toList())));
        return new JavaFeaturesResult(slug, calculations);
    }

    private static boolean unavailable(JavaFeaturesExperiment experiment) {
        return switch (experiment) {
            case RUNTIME_VERSION, PATTERN_MATCHING, SEQUENCED_COLLECTIONS -> false;
            case STREAM_GATHERERS -> !FeatureProbe.hasApi(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE);
            case SCOPED_VALUES -> !FeatureProbe.hasApi(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE);
        };
    }

    private static Object[] titleArguments(
            JavaFeaturesExperiment experiment, boolean unavailable, List<Calculation> calculations) {
        return switch (experiment) {
            case RUNTIME_VERSION ->
                new Object[] {FeatureProbe.runningFeature(), System.getProperty("java.vendor", "unknown")};
            case PATTERN_MATCHING, SEQUENCED_COLLECTIONS -> new Object[0];
            case STREAM_GATHERERS ->
                unavailable
                        ? new Object[] {FeatureProbe.runningFeature()}
                        : new Object[] {calculations.getFirst().value()};
            case SCOPED_VALUES ->
                unavailable
                        ? new Object[] {FeatureProbe.runningFeature()}
                        : new Object[] {
                            calculations.get(0).value(), calculations.get(1).value()
                        };
        };
    }

    private static Calculation calculation(JavaFeaturesExamples.Line line) {
        Object value = line.value();
        return new Calculation(
                line.expression(), typeName(value), String.valueOf(value), line.expected(), line.exact());
    }

    /** A stable type name: internal collection classes are reported as their public interface. */
    private static String typeName(Object value) {
        if (value == null) {
            return "Object";
        }
        if (value instanceof Map.Entry<?, ?>) {
            return "Map.Entry";
        }
        if (value instanceof Map<?, ?>) {
            return "Map";
        }
        if (value instanceof List<?>) {
            return "List";
        }
        if (value instanceof Set<?>) {
            return "Set";
        }
        return value.getClass().getSimpleName();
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

    /** {@code "runtime-version"} → {@code "runtimeVersion"}, the method of {@link JavaFeaturesExamples} that ran. */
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
