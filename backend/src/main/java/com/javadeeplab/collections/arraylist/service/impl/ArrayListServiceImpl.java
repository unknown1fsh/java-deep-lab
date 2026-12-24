package com.javadeeplab.collections.arraylist.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.collections.arraylist.dto.ArrayListResult;
import com.javadeeplab.collections.arraylist.dto.ArrayListResult.Calculation;
import com.javadeeplab.collections.arraylist.model.ArrayListExperiment;
import com.javadeeplab.collections.arraylist.service.ArrayListService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Replays one experiment on {@link CapacityModel} and records a single {@code SIMULATED} note with every allocation
 * and the taught totals in {@code data.calculations}. A final {@code OBSERVED} note replays the same script on a real
 * {@code java.util.ArrayList} in this JVM and checks its size and last element against the model in
 * {@code data.calculations}; the model is simulated because {@code elementData} is private and is not read by
 * reflection. Only the expected values are fixed, because they are what the lab teaches.
 */
@Service
public class ArrayListServiceImpl implements ArrayListService {

    private static final String CLASS_NAME = ArrayListExamples.class.getName();

    private final TraceRecorder recorder;

    public ArrayListServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public ArrayListResult run(ArrayListExperiment experiment) {
        ArrayListExamples.Script script = script(experiment);
        Expectations expected = expectations(experiment);
        String slug = experiment.slug();
        String methodName = methodName(slug);

        CapacityModel model =
                script.initialCapacity() == null ? new CapacityModel() : new CapacityModel(script.initialCapacity());
        List<Calculation> modelled = new ArrayList<>();
        int adds = 0;
        for (ArrayListExamples.Op op : script.ops()) {
            int before = model.allocations();
            int addOrdinal = 0;
            switch (op) {
                case ArrayListExamples.Add add -> {
                    addOrdinal = ++adds;
                    model.add();
                }
                case ArrayListExamples.RemoveLast ignored -> model.remove();
                case ArrayListExamples.EnsureCapacity ensure -> model.ensureCapacity(ensure.minCapacity());
                case ArrayListExamples.TrimToSize ignored -> model.trimToSize();
            }
            List<CapacityModel.Growth> grown = model.growths().subList(before, model.allocations());
            for (CapacityModel.Growth growth : grown) {
                String expression = switch (op) {
                    case ArrayListExamples.Add ignored -> "add #" + addOrdinal;
                    case ArrayListExamples.RemoveLast ignored -> "remove()";
                    case ArrayListExamples.EnsureCapacity ensure -> "ensureCapacity(" + ensure.minCapacity() + ")";
                    case ArrayListExamples.TrimToSize ignored -> "trimToSize()";
                };
                modelled.add(new Calculation(
                        expression,
                        "capacity",
                        growth.oldCapacity() + " \u2192 " + growth.newCapacity() + " (copied " + growth.copied() + ")",
                        null,
                        null));
            }
        }
        modelled.add(summary("final capacity", model.capacity(), expected.finalCapacity()));
        modelled.add(summary("allocations", model.allocations(), expected.allocations()));
        modelled.add(summary("elements copied", model.copiedElements(), expected.copiedElements()));
        int mismatches = (int)
                modelled.stream().filter(c -> Boolean.FALSE.equals(c.exact())).count();

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("co02.modelled.title", model.allocations(), model.copiedElements()))
                .observationType(ObservationType.SIMULATED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("co02." + slug + ".explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        modelled.stream().map(ArrayListServiceImpl::asMap).toList())));

        List<Calculation> calculations = check(script, model.size());
        int checkMismatches = (int) calculations.stream()
                .filter(c -> Boolean.FALSE.equals(c.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("co02.checked.title", calculations.size(), checkMismatches))
                .className(CLASS_NAME)
                .methodName(methodName)
                .status(checkMismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(ArrayListServiceImpl::asMap).toList())));
        return new ArrayListResult(
                slug, model.capacity(), model.size(), model.allocations(), model.copiedElements(), calculations);
    }

    /** Replays the same script on a real ArrayList and checks its size and last element against the model. */
    private static List<Calculation> check(ArrayListExamples.Script script, int modelSize) {
        ArrayList<Integer> list =
                script.initialCapacity() == null ? new ArrayList<>() : new ArrayList<>(script.initialCapacity());
        for (ArrayListExamples.Op op : script.ops()) {
            switch (op) {
                case ArrayListExamples.Add add -> list.add(add.value());
                case ArrayListExamples.RemoveLast ignored -> list.remove(list.size() - 1);
                case ArrayListExamples.EnsureCapacity ensure -> list.ensureCapacity(ensure.minCapacity());
                case ArrayListExamples.TrimToSize ignored -> list.trimToSize();
            }
        }
        int lastIndex = list.size() - 1;
        return List.of(
                calculation("list.size()", list.size(), String.valueOf(modelSize)),
                calculation("list.get(" + lastIndex + ")", list.get(lastIndex), String.valueOf(modelSize - 1)));
    }

    private static Calculation summary(String expression, int value, int expected) {
        String text = String.valueOf(value);
        String expectedText = String.valueOf(expected);
        return new Calculation(expression, "Integer", text, expectedText, expectedText.equals(text));
    }

    private static Calculation calculation(String expression, Object value, String expected) {
        String type = value.getClass().getSimpleName();
        String text = String.valueOf(value);
        Boolean exact = expected == null ? null : expected.equals(text);
        return new Calculation(expression, type, text, expected, exact);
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

    private static ArrayListExamples.Script script(ArrayListExperiment experiment) {
        return switch (experiment) {
            case DEFAULT_GROWTH -> ArrayListExamples.defaultGrowth();
            case ZERO_CAPACITY -> ArrayListExamples.zeroCapacity();
            case PRESIZED -> ArrayListExamples.presized();
            case ENSURE_CAPACITY -> ArrayListExamples.ensureCapacity();
            case TRIM_TO_SIZE -> ArrayListExamples.trimToSize();
        };
    }

    private static Expectations expectations(ArrayListExperiment experiment) {
        return switch (experiment) {
            case DEFAULT_GROWTH -> new Expectations(109, 7, 202);
            case ZERO_CAPACITY -> new Expectations(13, 7, 25);
            case PRESIZED -> new Expectations(100, 0, 0);
            case ENSURE_CAPACITY -> new Expectations(100, 1, 0);
            case TRIM_TO_SIZE -> new Expectations(10, 8, 212);
        };
    }

    /** The totals the lesson teaches; the same numbers are asserted by {@code CapacityModelTest}. */
    private record Expectations(int finalCapacity, int allocations, int copiedElements) {}

    /** {@code "default-growth"} → {@code "defaultGrowth"}, the method of {@link ArrayListExamples} that ran. */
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
