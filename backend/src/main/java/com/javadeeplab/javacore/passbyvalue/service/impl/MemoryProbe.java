package com.javadeeplab.javacore.passbyvalue.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult.VariableView;
import com.javadeeplab.javacore.passbyvalue.model.Box;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Records what the stack and the heap hold at one point of an experiment. Every reference is the real
 * {@link System#identityHashCode} of the object it points to, so the events are {@code OBSERVED}: two variables with
 * the same ref point to the same object in this JVM.
 *
 * <p>The event's {@code data.memory} is {@code {frames: [{name, variables: [{name, ref}]}], objects: [{ref, type,
 * value}]}}; the frontend's memory view draws it.
 */
final class MemoryProbe {

    private static final String CLASS_NAME = PassByValueExamples.class.getName();

    private final TraceRecorder recorder;
    private final Map<String, Box> caller = new LinkedHashMap<>();

    MemoryProbe(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    /** Sets or replaces a variable of the caller's frame. */
    void callerVariable(String name, Box value) {
        caller.put(name, value);
    }

    List<VariableView> callerView() {
        return caller.entrySet().stream()
                .map(e -> new VariableView(
                        e.getKey(), ref(e.getValue()), e.getValue().label()))
                .toList();
    }

    /** The caller's frame alone, as a note. */
    void caller(String titleKey, String explanationKey) {
        record(EventType.NOTE, TraceText.get(titleKey), TraceText.get(explanationKey), "run", null, Map.of());
    }

    /** The caller's frame and the called method's frame, right after the method starts. */
    void enter(String method, String explanationKey, Map<String, Box> locals) {
        record(EventType.METHOD_ENTER, method, TraceText.get(explanationKey), methodName(method), method, locals);
    }

    /** The caller's frame and the called method's frame, just before the method returns. */
    void exit(String method, String explanationKey, Map<String, Box> locals) {
        record(
                EventType.METHOD_EXIT,
                method + " returns",
                TraceText.get(explanationKey),
                methodName(method),
                method,
                locals);
    }

    private void record(
            EventType type,
            String title,
            String explanation,
            String methodName,
            String frame,
            Map<String, Box> locals) {
        List<Map<String, Object>> frames = new ArrayList<>();
        frames.add(frame("caller", caller));
        if (frame != null) {
            frames.add(frame(frame, locals));
        }
        Map<String, Box> objects = new LinkedHashMap<>();
        caller.values().forEach(box -> objects.putIfAbsent(ref(box), box));
        locals.values().forEach(box -> objects.putIfAbsent(ref(box), box));
        List<Map<String, Object>> heap = objects.entrySet().stream()
                .map(e -> Map.<String, Object>of(
                        "ref", e.getKey(), "type", "Box", "value", e.getValue().label()))
                .toList();
        recorder.record(TraceRecorder.event(type, Layer.SERVICE, title)
                .status(type == EventType.METHOD_EXIT ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(explanation)
                .data(Map.of("memory", Map.of("frames", frames, "objects", heap))));
    }

    private static Map<String, Object> frame(String name, Map<String, Box> variables) {
        List<Map<String, Object>> vars = variables.entrySet().stream()
                .map(e -> Map.<String, Object>of("name", e.getKey(), "ref", ref(e.getValue())))
                .toList();
        return Map.of("name", name, "variables", vars);
    }

    private static String methodName(String signature) {
        int paren = signature.indexOf('(');
        return paren < 0 ? signature : signature.substring(0, paren);
    }

    static String ref(Object value) {
        return Integer.toHexString(System.identityHashCode(value));
    }
}
