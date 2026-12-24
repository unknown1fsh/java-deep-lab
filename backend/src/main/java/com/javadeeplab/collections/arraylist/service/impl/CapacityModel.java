package com.javadeeplab.collections.arraylist.service.impl;

import java.util.ArrayList;
import java.util.List;

/**
 * A small, faithful model of JDK 21+ {@code java.util.ArrayList} capacity growth, written for teaching and never
 * touching the real class: {@code elementData} is private, so {@link ArrayListServiceImpl} labels these numbers
 * {@code SIMULATED} and checks them against a real {@code java.util.ArrayList}.
 *
 * <p>Like the JDK it keeps two empty states. {@code new ArrayList<>()} has no array yet (capacity 0, {@link
 * State#DEFAULT}) and its first growth allocates {@code max(10, minCapacity)}. {@code new ArrayList<>(n)} holds an
 * explicit array of length {@code n}, even {@code 0} ({@link State#EXPLICIT}), and always grows with the formula
 * {@code oldCapacity + max(minCapacity - oldCapacity, oldCapacity >> 1)}.
 *
 * <p>An allocation is every recorded {@link Growth}: each {@link #grow} call and a {@link #trimToSize()} that
 * shrinks. The array allocated eagerly by {@code new ArrayList<>(n)} is not recorded as a growth because nothing is
 * grown or copied; it is part of the starting capacity. {@code copiedElements} is the sum of {@code copied} over all
 * recorded growths.
 */
final class CapacityModel {

    static final int DEFAULT_CAPACITY = 10;

    enum State {
        /** {@code new ArrayList<>()}: capacity 0, no array yet. */
        DEFAULT,
        /** {@code new ArrayList<>(n)}: an explicit array of length n, including length 0. */
        EXPLICIT
    }

    /**
     * One allocation of a new backing array.
     *
     * @param atAdd the 1-based element position of the add that triggered the growth, or {@code 0} when
     *     {@code ensureCapacity} or {@code trimToSize} triggered it
     * @param oldCapacity the capacity before the allocation
     * @param newCapacity the capacity of the new array
     * @param copied how many current elements were copied into the new array
     */
    record Growth(int atAdd, int oldCapacity, int newCapacity, int copied) {}

    private final State state;
    private final List<Growth> growths = new ArrayList<>();
    private int capacity;
    private int size;
    private int copiedElements;

    /** Mirrors {@code new ArrayList<>()}: no array yet, so capacity is 0 and the first growth goes to 10. */
    CapacityModel() {
        this.state = State.DEFAULT;
        this.capacity = 0;
    }

    /** Mirrors {@code new ArrayList<>(initialCapacity)}: an explicit array of that length, including 0. */
    CapacityModel(int initialCapacity) {
        if (initialCapacity < 0) {
            throw new IllegalArgumentException("initialCapacity must not be negative: " + initialCapacity);
        }
        this.state = State.EXPLICIT;
        this.capacity = initialCapacity;
    }

    int capacity() {
        return capacity;
    }

    int size() {
        return size;
    }

    /** The number of allocations recorded: every grow and a shrinking trimToSize. */
    int allocations() {
        return growths.size();
    }

    int copiedElements() {
        return copiedElements;
    }

    List<Growth> growths() {
        return List.copyOf(growths);
    }

    /** Appends one element; when the array is full it grows to {@code max(10, size + 1)} or 1.5× first. */
    void add() {
        if (size == capacity) {
            grow(size + 1, size + 1);
        }
        size++;
    }

    /** Mirrors {@code remove(size - 1)}: decrements size only; the backing array keeps its capacity. */
    void remove() {
        if (size == 0) {
            throw new IllegalStateException("Cannot remove from an empty list");
        }
        size--;
    }

    /**
     * Mirrors {@code ArrayList.ensureCapacity(minCapacity)}: grows only when {@code minCapacity} is larger than the
     * capacity, except on a default empty list with {@code minCapacity <= 10}, which stays at capacity 0.
     */
    void ensureCapacity(int minCapacity) {
        if (minCapacity > capacity && !(state == State.DEFAULT && capacity == 0 && minCapacity <= DEFAULT_CAPACITY)) {
            grow(minCapacity, 0);
        }
    }

    /** Mirrors {@code trimToSize()}: when size < capacity, allocates an array of size and copies the elements. */
    void trimToSize() {
        if (size < capacity) {
            record(new Growth(0, capacity, size, size));
        }
    }

    private void grow(int minCapacity, int atAdd) {
        int oldCapacity = capacity;
        int newCapacity;
        if (oldCapacity > 0 || state == State.EXPLICIT) {
            // ArraysSupport.newLength(oldCapacity, minCapacity - oldCapacity, oldCapacity >> 1)
            int minGrowth = minCapacity - oldCapacity;
            int preferredGrowth = oldCapacity >> 1;
            newCapacity = oldCapacity + Math.max(minGrowth, preferredGrowth);
        } else {
            newCapacity = Math.max(DEFAULT_CAPACITY, minCapacity);
        }
        record(new Growth(atAdd, oldCapacity, newCapacity, size));
    }

    /** Stores a new array of the growth's capacity and copies the current elements into it. */
    private void record(Growth growth) {
        growths.add(growth);
        copiedElements += growth.copied();
        capacity = growth.newCapacity();
    }
}
