package com.javadeeplab.javacore.identity.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.javacore.identity.dto.IdentityResult;
import com.javadeeplab.javacore.identity.dto.IdentityResult.Operand;
import com.javadeeplab.javacore.identity.model.IdentityExperiment;
import com.javadeeplab.javacore.identity.service.IdentityService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment and records two notes: the objects the variables point to, then the answers of {@code ==} and
 * {@code equals}. Both answers are computed here in this JVM, never written down in advance, and every ref is the real
 * {@link System#identityHashCode}, so the events are {@code OBSERVED}.
 *
 * <p>The notes carry {@code data.memory} in the memory view's shape ({@code frames}, {@code objects}) and
 * {@code data.comparison} ({@code sameReference}, {@code equal}).
 */
@Service
public class IdentityServiceImpl implements IdentityService {

    private static final String CLASS_NAME = IdentityExamples.class.getName();

    private final TraceRecorder recorder;

    public IdentityServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public IdentityResult run(IdentityExperiment experiment) {
        IdentityExamples.Pair pair = switch (experiment) {
            case TWO_LITERALS -> IdentityExamples.twoLiterals();
            case NEW_STRING -> IdentityExamples.newString();
            case INTERN -> IdentityExamples.intern();
            case COMPILE_TIME_CONCAT -> IdentityExamples.compileTimeConcat();
            case RUNTIME_CONCAT -> IdentityExamples.runtimeConcat("ja");
            case INTEGER_127 -> IdentityExamples.integer127();
            case INTEGER_128 -> IdentityExamples.integer128();
        };
        boolean sameReference = pair.left() == pair.right();
        boolean equal = pair.left().equals(pair.right());
        String slug = experiment.slug();
        Operand left = operand("left", TraceText.get("jc02." + slug + ".left"), pair.left());
        Operand right = operand("right", TraceText.get("jc02." + slug + ".right"), pair.right());

        Map<String, Object> memory = memory(slug, left, right);
        recorder.record(note(slug, TraceText.get("jc02.created.title"), TraceText.get("jc02." + slug + ".created"))
                .data(Map.of("memory", memory)));
        recorder.record(note(
                        slug,
                        TraceText.get("jc02.compared.title", sameReference, equal),
                        TraceText.get("jc02." + slug + "." + (sameReference ? "same" : "different")))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("memory", memory, "comparison", Map.of("sameReference", sameReference, "equal", equal))));
        return new IdentityResult(slug, left, right, sameReference, equal);
    }

    private static TraceEvent.TraceEventBuilder note(String slug, String title, String explanation) {
        return TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .className(CLASS_NAME)
                .methodName(methodName(slug))
                .explanation(explanation);
    }

    private static Map<String, Object> memory(String slug, Operand left, Operand right) {
        List<Map<String, Object>> variables = List.of(
                Map.of("name", left.name(), "ref", left.ref()), Map.of("name", right.name(), "ref", right.ref()));
        Map<String, Map<String, Object>> objects = new LinkedHashMap<>();
        for (Operand operand : List.of(left, right)) {
            objects.putIfAbsent(
                    operand.ref(), Map.of("ref", operand.ref(), "type", operand.type(), "value", operand.value()));
        }
        return Map.of(
                "frames",
                List.of(Map.of("name", methodName(slug), "variables", variables)),
                "objects",
                new ArrayList<>(objects.values()));
    }

    private static Operand operand(String name, String expression, Object value) {
        return new Operand(
                name,
                expression,
                value.getClass().getSimpleName(),
                String.valueOf(value),
                Integer.toHexString(System.identityHashCode(value)));
    }

    /** {@code "runtime-concat"} → {@code "runtimeConcat"}, the method of {@link IdentityExamples} that ran. */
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
