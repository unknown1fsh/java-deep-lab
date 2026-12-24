package com.javadeeplab.collections.hashmap.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A small, faithful model of {@code java.util.HashMap}'s put path: spread the hash, mask it to a bucket, append
 * collisions to the tail of a chain, and double the table when the size crosses the threshold. It is written for
 * teaching, never for speed, and it never touches the real {@code HashMap}. The model is labelled {@code SIMULATED};
 * {@link HashMapServiceImpl} checks its numbers against a real {@code java.util.HashMap}.
 */
final class BucketTable {

    static final int DEFAULT_CAPACITY = 16;
    static final double LOAD_FACTOR = 0.75;

    /**
     * The outcome of one put.
     *
     * @param index where the key sits after the put, after any resize
     * @param resized whether this put doubled the table
     * @param previousCapacity the capacity before the resize, or {@code 0} when no resize happened
     */
    record Put(int index, boolean resized, int previousCapacity) {}

    private static final class Node {
        final Object key;
        final int hashCode;
        final int spread;
        boolean moved;

        Node(Object key, int hashCode, int spread) {
            this.key = key;
            this.hashCode = hashCode;
            this.spread = spread;
        }
    }

    private int capacity;
    private int threshold;
    private int size;
    private int resizes;
    private Map<Integer, List<Node>> buckets;

    /** A default {@code HashMap}: capacity 16, threshold 12. */
    BucketTable() {
        this.capacity = DEFAULT_CAPACITY;
        this.threshold = (int) (capacity * LOAD_FACTOR);
        this.buckets = new TreeMap<>();
    }

    /** Mirrors {@code HashMap.newHashMap(expectedSize)}: capacity is a power of two for {@code ceil(n / 0.75)}. */
    BucketTable(int expectedSize) {
        if (expectedSize < 0) {
            throw new IllegalArgumentException("expectedSize must not be negative: " + expectedSize);
        }
        this.capacity = tableSizeFor((int) Math.ceil(expectedSize / LOAD_FACTOR));
        this.threshold = (int) (capacity * LOAD_FACTOR);
        this.buckets = new TreeMap<>();
    }

    /** {@code HashMap.hash(key)}: folds the high 16 bits into the low bits. */
    static int spread(int hashCode) {
        return hashCode ^ (hashCode >>> 16);
    }

    /** {@code (n - 1) & hash}: the bucket index when the capacity is a power of two. */
    static int index(int spread, int capacity) {
        return (capacity - 1) & spread;
    }

    /** {@code HashMap.tableSizeFor(cap)}: the smallest power of two that is at least {@code cap}. */
    static int tableSizeFor(int cap) {
        int n = cap - 1;
        n |= n >>> 1;
        n |= n >>> 2;
        n |= n >>> 4;
        n |= n >>> 8;
        n |= n >>> 16;
        return n < 0 ? 1 : n + 1;
    }

    int capacity() {
        return capacity;
    }

    int threshold() {
        return threshold;
    }

    int size() {
        return size;
    }

    int resizes() {
        return resizes;
    }

    Put put(Object key) {
        Objects.requireNonNull(key, "key");
        int hashCode = key.hashCode();
        int spread = spread(hashCode);
        int position = index(spread, capacity);
        List<Node> chain = buckets.get(position);
        if (chain == null) {
            chain = new ArrayList<>();
            buckets.put(position, chain);
        } else {
            for (Node node : chain) {
                if (node.key.equals(key)) {
                    return new Put(position, false, 0);
                }
            }
        }
        chain.add(new Node(key, hashCode, spread));
        size++;
        boolean resized = false;
        int previousCapacity = 0;
        if (size > threshold) {
            previousCapacity = capacity;
            resize();
            resized = true;
        }
        return new Put(index(spread, capacity), resized, previousCapacity);
    }

    /**
     * Doubles the capacity and threshold, then splits every chain in order: entries with the old capacity bit clear
     * stay at {@code j}, entries with the bit set move to {@code j + oldCapacity} and are marked moved for the next
     * snapshot only.
     */
    private void resize() {
        int oldCapacity = capacity;
        capacity = oldCapacity << 1;
        threshold = (int) (capacity * LOAD_FACTOR);
        Map<Integer, List<Node>> split = new TreeMap<>();
        for (Map.Entry<Integer, List<Node>> bucket : buckets.entrySet()) {
            int j = bucket.getKey();
            for (Node node : bucket.getValue()) {
                boolean high = (node.spread & oldCapacity) != 0;
                node.moved = high;
                split.computeIfAbsent(high ? j + oldCapacity : j, index -> new ArrayList<>())
                        .add(node);
            }
        }
        buckets = split;
        resizes++;
    }

    /**
     * Builds the frontend {@code data.hashTable} view. Buckets are non-empty only, in ascending index order, and each
     * chain keeps its insertion order. The {@code moved} flag lives for one snapshot only: it is cleared once copied.
     */
    Map<String, Object> snapshot(Integer highlight, boolean resized, Integer previousCapacity) {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("capacity", capacity);
        table.put("threshold", threshold);
        table.put("loadFactor", LOAD_FACTOR);
        table.put("size", size);
        table.put("resized", resized);
        table.put("previousCapacity", resized ? previousCapacity : null);
        table.put("highlight", highlight);
        List<Map<String, Object>> bucketViews = new ArrayList<>();
        for (Map.Entry<Integer, List<Node>> bucket : buckets.entrySet()) {
            List<Map<String, Object>> entries = new ArrayList<>();
            for (Node node : bucket.getValue()) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("key", String.valueOf(node.key));
                entry.put("hashCode", node.hashCode);
                entry.put("spread", node.spread);
                entry.put("moved", node.moved);
                entries.add(entry);
                node.moved = false;
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("index", bucket.getKey());
            view.put("entries", entries);
            bucketViews.add(view);
        }
        table.put("buckets", bucketViews);
        return table;
    }
}
