package com.javadeeplab.collections.hashmap.service.impl;

import java.util.ArrayList;
import java.util.List;

/**
 * The keys each experiment puts into the model, kept small so the source panel can show it whole. Every method
 * returns a fresh list; the model computes the buckets when the keys are put.
 */
final class HashMapExamples {

    /** The number of keys in the resize and presized experiments. */
    static final int PRESIZED_SIZE = 13;

    private HashMapExamples() {}

    /** Five everyday strings whose hashes and spreads land in buckets 0, 1 and 12 of a 16-bucket table. */
    static List<Object> indexMath() {
        return List.of("apple", "banana", "cherry", "date", "elderberry");
    }

    /** "Aa" and "BB" share hashCode 2112; "AaAa", "BBBB", "AaBB" and "BBAa" share hashCode 2031744. */
    static List<Object> collision() {
        return List.of("Aa", "BB", "AaAa", "BBBB", "AaBB", "BBAa");
    }

    /** Integer keys 0, 8, 16, ..., 96: the 13th put crosses the threshold 12 and doubles 16 to 32. */
    static List<Object> resize() {
        List<Object> keys = new ArrayList<>();
        for (int i = 0; i <= 12; i++) {
            keys.add(i * 8);
        }
        return keys;
    }

    /** The same 13 keys into a table built with {@code HashMap.newHashMap(13)}: capacity 32 from the start. */
    static List<Object> presized() {
        return resize();
    }
}
