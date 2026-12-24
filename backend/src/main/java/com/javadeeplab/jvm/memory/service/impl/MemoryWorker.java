package com.javadeeplab.jvm.memory.service.impl;

import java.util.ArrayList;
import java.util.List;

/**
 * The program the isolated child JVM runs. It uses only JDK classes and has no inner, anonymous or lambda
 * classes, so javac compiles it to exactly one class file that the parent copies from its classpath into a
 * temporary directory and launches as {@code java -Xmx64m ... -cp <dir> MemoryWorker <mode>}.
 *
 * <p>Output protocol, one line per event, flushed immediately:
 * <ul>
 *   <li>{@code ALLOCATED <totalMB>} — the given number of 1 MB arrays were handed out so far</li>
 *   <li>{@code OOM <message>} — an {@link OutOfMemoryError} was caught and the retained list was cleared</li>
 *   <li>{@code DONE} — the mode finished without an error</li>
 * </ul>
 *
 * Modes:
 * <ul>
 *   <li>{@code leak} — keeps every 1 MB array in a list until the 64 MB heap is full, then reports the OOM and
 *       exits with code 3</li>
 *   <li>{@code no-leak} — allocates the same 256 MB in total but keeps only the last four arrays, so the older
 *       ones become garbage and are collected; prints DONE and exits 0</li>
 *   <li>{@code gc-log} — allocates short-lived garbage for a fixed number of rounds; the GC pauses appear because
 *       the parent starts this JVM with {@code -Xlog:gc:stdout}, then it prints DONE and exits 0</li>
 * </ul>
 */
public final class MemoryWorker {

    private static final int MB = 1024 * 1024;
    private static final int NO_LEAK_TOTAL_MB = 256;
    private static final int NO_LEAK_WINDOW = 4;
    private static final int NO_LEAK_REPORT_EVERY = 16;
    private static final int GC_ROUNDS = 32;
    private static final int GC_ARRAYS_PER_ROUND = 16;
    private static final int GC_ARRAY_BYTES = 512 * 1024;

    /** Keeps the garbage allocations from being optimised away; written once per array. */
    private static long sink;

    private MemoryWorker() {}

    public static void main(String[] args) {
        String mode = args.length > 0 ? args[0] : "";
        if ("leak".equals(mode)) {
            leak();
        } else if ("no-leak".equals(mode)) {
            noLeak();
        } else if ("gc-log".equals(mode)) {
            gcLog();
        } else {
            System.out.println("UNKNOWN " + mode);
            System.out.flush();
            System.exit(2);
        }
    }

    /** Leak: every 1 MB array stays reachable through the list, so the GC cannot reclaim any of them. */
    static void leak() {
        List<byte[]> kept = new ArrayList<>();
        int allocatedMb = 0;
        while (true) {
            try {
                kept.add(new byte[MB]);
                allocatedMb++;
                System.out.println("ALLOCATED " + allocatedMb);
                System.out.flush();
            } catch (OutOfMemoryError e) {
                // Drop every reference first: the JVM needs a little heap to build the message and exit.
                kept = null;
                System.out.println("OOM " + e.getMessage());
                System.out.flush();
                System.exit(3);
            }
        }
    }

    /** No leak: the same 256 MB pass through, but only the last four arrays stay reachable. */
    static void noLeak() {
        byte[][] recent = new byte[NO_LEAK_WINDOW][];
        for (int mb = 1; mb <= NO_LEAK_TOTAL_MB; mb++) {
            recent[(mb - 1) % NO_LEAK_WINDOW] = new byte[MB];
            if (mb % NO_LEAK_REPORT_EVERY == 0) {
                System.out.println("ALLOCATED " + mb);
                System.out.flush();
            }
        }
        System.out.println("DONE");
        System.out.flush();
    }

    /** GC log: 32 rounds of 16 half-megabyte arrays that are garbage as soon as the round ends. */
    static void gcLog() {
        for (int round = 1; round <= GC_ROUNDS; round++) {
            for (int i = 0; i < GC_ARRAYS_PER_ROUND; i++) {
                byte[] garbage = new byte[GC_ARRAY_BYTES];
                garbage[0] = (byte) round;
                sink += garbage[0];
            }
            System.out.println("ROUND " + round);
            System.out.flush();
        }
        System.out.println("DONE");
        System.out.flush();
    }
}
