package com.javadeeplab.jvm.memory.service.impl;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the isolated worker's captured output into facts. It understands three kinds of lines:
 * <ul>
 *   <li>{@code ALLOCATED <totalMB>} from {@link MemoryWorker} → the largest total it reported</li>
 *   <li>{@code OOM <message>} and {@code DONE} from {@link MemoryWorker}</li>
 *   <li>unified-logging GC lines written by {@code -Xlog:gc:stdout}, for example
 *       {@code [0.123s][info][gc] GC(3) Pause Young (Allocation Failure) 20M->2M(61M) 1.234ms} → the number of
 *       Young and Full pauses and the total pause time in milliseconds</li>
 * </ul>
 * Every other line (startup banner, {@code ROUND <n>}, anything unexpected) is ignored.
 */
final class WorkerOutputParser {

    private static final Pattern ALLOCATED = Pattern.compile("^ALLOCATED\\s+(\\d+)$");

    /** {@code GC(3) Pause Young (Allocation Failure) 20M->2M(61M) 1.234ms}; two spaces are tolerated. */
    private static final Pattern GC_PAUSE =
            Pattern.compile("GC\\(\\d+\\)\\s+Pause\\s+([A-Za-z]+)\\b.*?([0-9]+(?:\\.[0-9]+)?)ms\\b");

    private WorkerOutputParser() {}

    /**
     * The facts parsed from one run's output.
     *
     * @param maxAllocatedMb the largest {@code ALLOCATED <totalMB>} value, or 0 when none was printed
     * @param oom true when the worker printed {@code OOM <message>}
     * @param oomMessage the text after {@code OOM}, e.g. {@code Java heap space}; empty when absent
     * @param done true when the worker printed {@code DONE}
     * @param youngPauses number of {@code Pause Young} GC lines
     * @param fullPauses number of {@code Pause Full} GC lines
     * @param totalPauseMs sum of the pause times of every GC pause line in milliseconds
     */
    record Parsed(
            int maxAllocatedMb,
            boolean oom,
            String oomMessage,
            boolean done,
            int youngPauses,
            int fullPauses,
            double totalPauseMs) {

        /** Number of stop-the-world collections reported by the GC log: Young plus Full pauses. */
        int gcPauses() {
            return youngPauses + fullPauses;
        }
    }

    static Parsed parse(List<String> lines) {
        int maxAllocatedMb = 0;
        boolean oom = false;
        String oomMessage = "";
        boolean done = false;
        int youngPauses = 0;
        int fullPauses = 0;
        double totalPauseMs = 0;
        if (lines != null) {
            for (String raw : lines) {
                if (raw == null) {
                    continue;
                }
                String line = raw.trim();
                Matcher allocated = ALLOCATED.matcher(line);
                if (allocated.matches()) {
                    int mb = Integer.parseInt(allocated.group(1));
                    if (mb > maxAllocatedMb) {
                        maxAllocatedMb = mb;
                    }
                    continue;
                }
                if ("DONE".equals(line)) {
                    done = true;
                    continue;
                }
                if (line.startsWith("OOM")) {
                    oom = true;
                    oomMessage = line.length() > "OOM".length()
                            ? line.substring("OOM".length()).trim()
                            : "";
                    continue;
                }
                Matcher gc = GC_PAUSE.matcher(line);
                if (gc.find()) {
                    String kind = gc.group(1);
                    if ("Young".equals(kind)) {
                        youngPauses++;
                    } else if ("Full".equals(kind)) {
                        fullPauses++;
                    }
                    totalPauseMs += Double.parseDouble(gc.group(2));
                }
            }
        }
        return new Parsed(maxAllocatedMb, oom, oomMessage, done, youngPauses, fullPauses, totalPauseMs);
    }
}
