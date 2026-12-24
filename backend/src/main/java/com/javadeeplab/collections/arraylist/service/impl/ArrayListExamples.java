package com.javadeeplab.collections.arraylist.service.impl;

import java.util.ArrayList;
import java.util.List;

/**
 * The operation script each experiment replays on {@link CapacityModel} and on a real {@code java.util.ArrayList},
 * kept small so the source panel can show it whole. Every method returns a fresh script; the model computes the
 * capacity when the script runs.
 */
final class ArrayListExamples {

    /** The number of adds in the default growth, presized and ensureCapacity experiments. */
    static final int FULL_SIZE = 100;

    /** The number of adds in the zero-capacity experiment. */
    static final int ZERO_CAPACITY_SIZE = 10;

    /** The number of elements removed before trimToSize. */
    static final int TRIM_REMOVE = 90;

    private ArrayListExamples() {}

    /** One step of a script. */
    sealed interface Op permits Add, RemoveLast, EnsureCapacity, TrimToSize {}

    /** Appends an Integer. */
    record Add(int value) implements Op {}

    /** Removes the last element, like {@code list.remove(list.size() - 1)}. */
    record RemoveLast() implements Op {}

    /** Calls {@code ensureCapacity(minCapacity)}. */
    record EnsureCapacity(int minCapacity) implements Op {}

    /** Calls {@code trimToSize()}. */
    record TrimToSize() implements Op {}

    /**
     * The constructor and operations of one experiment.
     *
     * @param initialCapacity {@code null} for {@code new ArrayList<>()}, otherwise the explicit capacity passed to
     *     {@code new ArrayList<>(n)}
     * @param ops the operations in order
     */
    record Script(Integer initialCapacity, List<Op> ops) {}

    /** 100 adds to {@code new ArrayList<>()}: capacities 10, 15, 22, 33, 49, 73, 109 and 202 elements copied. */
    static Script defaultGrowth() {
        return new Script(null, adds(FULL_SIZE));
    }

    /** 10 adds to {@code new ArrayList<>(0)}: capacities 1, 2, 3, 4, 6, 9, 13 and 25 elements copied. */
    static Script zeroCapacity() {
        return new Script(0, adds(ZERO_CAPACITY_SIZE));
    }

    /** 100 adds to {@code new ArrayList<>(100)}: the array fits them all, so nothing grows or is copied. */
    static Script presized() {
        return new Script(FULL_SIZE, adds(FULL_SIZE));
    }

    /** {@code new ArrayList<>()}, {@code ensureCapacity(100)}, then 100 adds: one allocation, no copies. */
    static Script ensureCapacity() {
        List<Op> ops = new ArrayList<>();
        ops.add(new EnsureCapacity(FULL_SIZE));
        ops.addAll(adds(FULL_SIZE));
        return new Script(null, List.copyOf(ops));
    }

    /** 100 adds to {@code new ArrayList<>()}, 90 removes from the end, then {@code trimToSize()}. */
    static Script trimToSize() {
        List<Op> ops = new ArrayList<>(adds(FULL_SIZE));
        for (int i = 0; i < TRIM_REMOVE; i++) {
            ops.add(new RemoveLast());
        }
        ops.add(new TrimToSize());
        return new Script(null, List.copyOf(ops));
    }

    private static List<Op> adds(int count) {
        List<Op> ops = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ops.add(new Add(i));
        }
        return List.copyOf(ops);
    }
}
