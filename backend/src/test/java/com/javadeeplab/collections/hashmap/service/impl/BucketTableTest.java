package com.javadeeplab.collections.hashmap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class BucketTableTest {

    @Test
    void spreadFoldsTheHighBitsIntoTheLowBits() {
        assertThat(BucketTable.spread(0)).isZero();
        assertThat(BucketTable.spread(0x12345678)).isEqualTo(0x1234444C);
        assertThat(BucketTable.spread(2112)).isEqualTo(2112);
        assertThat(BucketTable.index(2112, 16)).isZero();
        assertThat(BucketTable.spread(93029210)).isEqualTo(93030097);
        assertThat(BucketTable.index(93030097, 16)).isEqualTo(1);
        assertThat(BucketTable.spread(2031744)).isEqualTo(2031775);
        assertThat(BucketTable.index(2031775, 16)).isEqualTo(15);
    }

    @Test
    void tableSizeForRoundsUpToTheNextPowerOfTwo() {
        assertThat(BucketTable.tableSizeFor(18)).isEqualTo(32);
        assertThat(BucketTable.tableSizeFor(16)).isEqualTo(16);
        assertThat(BucketTable.tableSizeFor(17)).isEqualTo(32);
        assertThat(BucketTable.tableSizeFor(1)).isEqualTo(1);
    }

    @Test
    void indexMathPlacesTheFiveStringsInThreeBuckets() {
        BucketTable table = new BucketTable();
        List<Map<String, Object>> snapshots = new ArrayList<>();
        BucketTable.Put last = null;
        for (Object key : HashMapExamples.indexMath()) {
            last = table.put(key);
            snapshots.add(table.snapshot(last.index(), last.resized(), null));
        }

        assertThat(table.capacity()).isEqualTo(16);
        assertThat(table.threshold()).isEqualTo(12);
        assertThat(table.size()).isEqualTo(5);
        assertThat(table.resizes()).isZero();
        assertThat(last.index()).isEqualTo(12);
        assertThat(last.resized()).isFalse();

        Map<String, Object> snapshot = snapshots.getLast();
        assertThat(snapshot.get("capacity")).isEqualTo(16);
        assertThat(snapshot.get("threshold")).isEqualTo(12);
        assertThat(snapshot.get("loadFactor")).isEqualTo(0.75);
        assertThat(snapshot.get("size")).isEqualTo(5);
        assertThat(snapshot.get("resized")).isEqualTo(false);
        assertThat(snapshot.get("previousCapacity")).isNull();
        assertThat(snapshot.get("highlight")).isEqualTo(12);
        assertThat(buckets(snapshot)).extracting(bucket -> bucket.get("index")).containsExactly(0, 1, 12);
        assertThat(keysAt(snapshot, 0)).containsExactly("banana", "date");
        assertThat(keysAt(snapshot, 1)).containsExactly("apple", "cherry");
        assertThat(keysAt(snapshot, 12)).containsExactly("elderberry");

        Map<String, Object> apple = entriesAt(snapshot, 1).getFirst();
        assertThat(apple.get("key")).isEqualTo("apple");
        assertThat(apple.get("hashCode")).isEqualTo(93029210);
        assertThat(apple.get("spread")).isEqualTo(93030097);
        assertThat(apple.get("moved")).isEqualTo(false);
    }

    @Test
    void collidingKeysShareABucketAndKeepInsertionOrder() {
        BucketTable table = new BucketTable();
        for (Object key : HashMapExamples.collision()) {
            BucketTable.Put put = table.put(key);
            assertThat(put.resized()).isFalse();
        }

        assertThat(table.capacity()).isEqualTo(16);
        assertThat(table.size()).isEqualTo(6);
        assertThat(table.resizes()).isZero();
        Map<String, Object> snapshot = table.snapshot(null, false, null);
        assertThat(buckets(snapshot)).extracting(bucket -> bucket.get("index")).containsExactly(0, 15);
        assertThat(keysAt(snapshot, 0)).containsExactly("Aa", "BB");
        assertThat(keysAt(snapshot, 15)).containsExactly("AaAa", "BBBB", "AaBB", "BBAa");
        assertThat(entriesAt(snapshot, 0))
                .extracting(entry -> entry.get("hashCode"))
                .containsOnly(2112);
        assertThat(entriesAt(snapshot, 0))
                .extracting(entry -> entry.get("spread"))
                .containsOnly(2112);
        assertThat(entriesAt(snapshot, 15))
                .extracting(entry -> entry.get("hashCode"))
                .containsOnly(2031744);
        assertThat(entriesAt(snapshot, 15))
                .extracting(entry -> entry.get("spread"))
                .containsOnly(2031775);
        assertThat(entries(snapshot)).extracting(entry -> entry.get("moved")).containsOnly(false);
    }

    @Test
    void theThirteenthKeyResizesAndSplitsChainsInOrder() {
        BucketTable table = new BucketTable();
        List<BucketTable.Put> puts = new ArrayList<>();
        List<Map<String, Object>> snapshots = new ArrayList<>();
        for (Object key : HashMapExamples.resize()) {
            BucketTable.Put put = table.put(key);
            puts.add(put);
            snapshots.add(table.snapshot(put.index(), put.resized(), put.resized() ? put.previousCapacity() : null));
        }

        assertThat(puts.subList(0, 12)).allSatisfy(put -> {
            assertThat(put.resized()).isFalse();
            assertThat(put.previousCapacity()).isZero();
        });
        BucketTable.Put thirteenth = puts.getLast();
        assertThat(thirteenth.resized()).isTrue();
        assertThat(thirteenth.previousCapacity()).isEqualTo(16);
        assertThat(thirteenth.index()).isZero();
        assertThat(table.capacity()).isEqualTo(32);
        assertThat(table.threshold()).isEqualTo(24);
        assertThat(table.size()).isEqualTo(13);
        assertThat(table.resizes()).isEqualTo(1);

        Map<String, Object> before = snapshots.get(11);
        assertThat(before.get("capacity")).isEqualTo(16);
        assertThat(before.get("size")).isEqualTo(12);
        assertThat(before.get("resized")).isEqualTo(false);
        assertThat(before.get("previousCapacity")).isNull();
        assertThat(buckets(before)).extracting(bucket -> bucket.get("index")).containsExactly(0, 8);
        assertThat(entries(before)).extracting(entry -> entry.get("moved")).containsOnly(false);

        Map<String, Object> after = snapshots.getLast();
        assertThat(after.get("capacity")).isEqualTo(32);
        assertThat(after.get("threshold")).isEqualTo(24);
        assertThat(after.get("size")).isEqualTo(13);
        assertThat(after.get("resized")).isEqualTo(true);
        assertThat(after.get("previousCapacity")).isEqualTo(16);
        assertThat(after.get("highlight")).isEqualTo(0);
        assertThat(buckets(after)).extracting(bucket -> bucket.get("index")).containsExactly(0, 8, 16, 24);
        assertThat(keysAt(after, 0)).containsExactly("0", "32", "64", "96");
        assertThat(keysAt(after, 8)).containsExactly("8", "40", "72");
        assertThat(keysAt(after, 16)).containsExactly("16", "48", "80");
        assertThat(keysAt(after, 24)).containsExactly("24", "56", "88");

        Map<String, Integer> indexByKey = new HashMap<>();
        List<Object> moved = new ArrayList<>();
        for (Map<String, Object> bucket : buckets(after)) {
            int index = (Integer) bucket.get("index");
            for (Map<String, Object> entry : entriesOf(bucket)) {
                indexByKey.put((String) entry.get("key"), index);
                if (Boolean.TRUE.equals(entry.get("moved"))) {
                    moved.add(entry.get("key"));
                }
            }
        }
        assertThat(moved).containsExactlyInAnyOrder("16", "24", "48", "56", "80", "88");
        for (int key = 0; key <= 96; key += 8) {
            int oldIndex = key & 15;
            int expectedIndex = (key & 16) != 0 ? oldIndex + 16 : oldIndex;
            assertThat(indexByKey.get(String.valueOf(key))).isEqualTo(expectedIndex);
        }

        Map<String, Object> snapshotAgain = table.snapshot(0, false, null);
        assertThat(entries(snapshotAgain))
                .extracting(entry -> entry.get("moved"))
                .containsOnly(false);
    }

    @Test
    void presizedStartsAtCapacity32AndNeverResizes() {
        BucketTable table = new BucketTable(HashMapExamples.PRESIZED_SIZE);

        assertThat(table.capacity()).isEqualTo(32);
        assertThat(table.threshold()).isEqualTo(24);
        for (Object key : HashMapExamples.presized()) {
            BucketTable.Put put = table.put(key);
            assertThat(put.resized()).isFalse();
            assertThat(put.previousCapacity()).isZero();
            Map<String, Object> snapshot = table.snapshot(put.index(), put.resized(), null);
            assertThat(snapshot.get("resized")).isEqualTo(false);
            assertThat(snapshot.get("previousCapacity")).isNull();
        }

        assertThat(table.capacity()).isEqualTo(32);
        assertThat(table.threshold()).isEqualTo(24);
        assertThat(table.size()).isEqualTo(13);
        assertThat(table.resizes()).isZero();
        Map<String, Object> snapshot = table.snapshot(0, false, null);
        assertThat(snapshot.get("capacity")).isEqualTo(32);
        assertThat(snapshot.get("threshold")).isEqualTo(24);
        assertThat(snapshot.get("previousCapacity")).isNull();
        assertThat(buckets(snapshot)).extracting(bucket -> bucket.get("index")).containsExactly(0, 8, 16, 24);
        assertThat(keysAt(snapshot, 0)).containsExactly("0", "32", "64", "96");
        assertThat(keysAt(snapshot, 8)).containsExactly("8", "40", "72");
        assertThat(keysAt(snapshot, 16)).containsExactly("16", "48", "80");
        assertThat(keysAt(snapshot, 24)).containsExactly("24", "56", "88");
        assertThat(entries(snapshot)).extracting(entry -> entry.get("moved")).containsOnly(false);
    }

    @Test
    void replacingAnExistingKeyDoesNotGrowTheSizeOrTheChain() {
        BucketTable table = new BucketTable();
        table.put("Aa");
        table.put("BB");
        BucketTable.Put replaced = table.put("Aa");

        assertThat(replaced.resized()).isFalse();
        assertThat(replaced.index()).isZero();
        assertThat(table.size()).isEqualTo(2);
        assertThat(table.resizes()).isZero();
        Map<String, Object> snapshot = table.snapshot(replaced.index(), false, null);
        assertThat(keysAt(snapshot, 0)).containsExactly("Aa", "BB");
    }

    @Test
    void replacingTheTwelfthKeyDoesNotCrossTheThreshold() {
        BucketTable table = new BucketTable();
        for (int i = 0; i < 12; i++) {
            table.put(i * 8);
        }
        BucketTable.Put replaced = table.put(0);

        assertThat(replaced.resized()).isFalse();
        assertThat(table.size()).isEqualTo(12);
        assertThat(table.capacity()).isEqualTo(16);
        assertThat(table.resizes()).isZero();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> buckets(Map<String, Object> snapshot) {
        return (List<Map<String, Object>>) snapshot.get("buckets");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> entriesOf(Map<String, Object> bucket) {
        return (List<Map<String, Object>>) bucket.get("entries");
    }

    private static List<Map<String, Object>> entriesAt(Map<String, Object> snapshot, int index) {
        return buckets(snapshot).stream()
                .filter(bucket -> Integer.valueOf(index).equals(bucket.get("index")))
                .findFirst()
                .map(BucketTableTest::entriesOf)
                .orElseThrow();
    }

    private static List<Object> keysAt(Map<String, Object> snapshot, int index) {
        return entriesAt(snapshot, index).stream()
                .map(entry -> entry.get("key"))
                .toList();
    }

    private static List<Map<String, Object>> entries(Map<String, Object> snapshot) {
        return buckets(snapshot).stream()
                .flatMap(bucket -> entriesOf(bucket).stream())
                .toList();
    }
}
