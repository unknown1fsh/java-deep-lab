package com.javadeeplab.collections.hashmap.service.impl;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.collections.hashmap.dto.HashMapResult;
import com.javadeeplab.collections.hashmap.dto.HashMapResult.Calculation;
import com.javadeeplab.collections.hashmap.model.HashMapExperiment;
import com.javadeeplab.collections.hashmap.service.HashMapService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment through {@link BucketTable} and records one {@code SIMULATED} note per key with the table
 * snapshot in {@code data.hashTable}. A final {@code OBSERVED} note puts the same keys into a real
 * {@code java.util.HashMap} in this JVM and records what it answers in {@code data.calculations}; only the expected
 * values are fixed, because they are what the lab teaches.
 */
@Service
public class HashMapServiceImpl implements HashMapService {

    private static final String CLASS_NAME = HashMapExamples.class.getName();

    private final TraceRecorder recorder;

    public HashMapServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public HashMapResult run(HashMapExperiment experiment) {
        List<Object> keys = switch (experiment) {
            case INDEX_MATH -> HashMapExamples.indexMath();
            case COLLISION -> HashMapExamples.collision();
            case RESIZE -> HashMapExamples.resize();
            case PRESIZED -> HashMapExamples.presized();
        };
        BucketTable table = experiment == HashMapExperiment.PRESIZED
                ? new BucketTable(HashMapExamples.PRESIZED_SIZE)
                : new BucketTable();
        String slug = experiment.slug();
        String methodName = methodName(slug);
        String explanation = TraceText.get("co01." + slug + ".explanation");

        for (int i = 0; i < keys.size(); i++) {
            Object key = keys.get(i);
            BucketTable.Put put = table.put(key);
            String title = put.resized()
                    ? TraceText.get("co01.resize.title", put.previousCapacity(), table.capacity())
                    : TraceText.get("co01.put.title", key, put.index());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put(
                    "hashTable",
                    table.snapshot(put.index(), put.resized(), put.resized() ? put.previousCapacity() : null));
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                    .observationType(ObservationType.SIMULATED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(i == keys.size() - 1 ? explanation : null)
                    .status(TraceStatus.INFO)
                    .data(data));
        }

        List<Calculation> calculations = check(keys, experiment, table.size());
        int mismatches = (int) calculations.stream()
                .filter(c -> Boolean.FALSE.equals(c.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("co01.checked.title", calculations.size(), mismatches))
                .className(CLASS_NAME)
                .methodName(methodName)
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(HashMapServiceImpl::asMap).toList())));
        return new HashMapResult(slug, table.capacity(), table.size(), table.resizes(), calculations);
    }

    /** Puts the same keys into a real HashMap and checks its answers against the model. */
    private static List<Calculation> check(List<Object> keys, HashMapExperiment experiment, int modelSize) {
        Map<Object, Integer> map =
                experiment == HashMapExperiment.PRESIZED ? HashMap.newHashMap(keys.size()) : new HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            map.put(keys.get(i), i);
        }
        Object first = keys.getFirst();
        Object last = keys.getLast();
        return List.of(
                calculation("map.size()", map.size(), String.valueOf(modelSize)),
                calculation(expression(first), map.get(first), "0"),
                calculation(expression(last), map.get(last), String.valueOf(keys.size() - 1)));
    }

    private static Calculation calculation(String expression, Object value, String expected) {
        String type = value.getClass().getSimpleName();
        String text = String.valueOf(value);
        Boolean exact = expected == null ? null : expected.equals(text);
        return new Calculation(expression, type, text, expected, exact);
    }

    private static String expression(Object key) {
        String literal = key instanceof String text ? "\"" + text + "\"" : String.valueOf(key);
        return "map.get(" + literal + ")";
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

    /** {@code "index-math"} → {@code "indexMath"}. */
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
