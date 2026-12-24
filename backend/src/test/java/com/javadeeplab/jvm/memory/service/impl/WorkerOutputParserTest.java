package com.javadeeplab.jvm.memory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.javadeeplab.jvm.memory.service.impl.WorkerOutputParser.Parsed;

class WorkerOutputParserTest {

    @Test
    void parsesAllocatedLinesAndKeepsTheLargestTotal() {
        Parsed parsed = WorkerOutputParser.parse(
                List.of("ALLOCATED 1", "ALLOCATED 2", "ALLOCATED 16", "ALLOCATED 256", "DONE"));

        assertThat(parsed.maxAllocatedMb()).isEqualTo(256);
        assertThat(parsed.done()).isTrue();
        assertThat(parsed.oom()).isFalse();
        assertThat(parsed.oomMessage()).isEmpty();
        assertThat(parsed.gcPauses()).isZero();
        assertThat(parsed.totalPauseMs()).isZero();
    }

    @Test
    void parsesOomMessageAndIgnoresOtherLines() {
        Parsed parsed = WorkerOutputParser.parse(List.of(
                "[0.007s][info][gc] Using Serial",
                "ALLOCATED 60",
                "ALLOCATED 61",
                "[0.086s][info][gc] GC(12) Pause Full (Allocation Failure) 61M->61M(61M) 4.171ms",
                "OOM Java heap space",
                "ROUND 1"));

        assertThat(parsed.oom()).isTrue();
        assertThat(parsed.oomMessage()).isEqualTo("Java heap space");
        assertThat(parsed.done()).isFalse();
        assertThat(parsed.maxAllocatedMb()).isEqualTo(61);
        assertThat(parsed.fullPauses()).isEqualTo(1);
        assertThat(parsed.youngPauses()).isZero();
    }

    @Test
    void parsesYoungAndFullGcPausesAndSumsTheirMilliseconds() {
        Parsed parsed = WorkerOutputParser.parse(List.of(
                "[0.007s][info][gc] Using Serial",
                "[0.045s][info][gc] GC(0) Pause Young (Allocation Failure) 3M->3M(15M) 1.215ms",
                "[0.046s][info][gc] GC(1) Pause Young (Allocation Failure) 7M->7M(15M) 1.108ms",
                "[0.047s][info][gc] GC(2) Pause Full (Allocation Failure) 11M->4M(15M) 1.215ms",
                "ROUND 1",
                "[0.123s][info][gc] GC(3) Pause Young (Allocation Failure) 20M->2M(61M) 1.234ms",
                "DONE"));

        assertThat(parsed.youngPauses()).isEqualTo(3);
        assertThat(parsed.fullPauses()).isEqualTo(1);
        assertThat(parsed.gcPauses()).isEqualTo(4);
        assertThat(parsed.totalPauseMs()).isCloseTo(4.772, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(parsed.done()).isTrue();
        assertThat(parsed.oom()).isFalse();
        assertThat(parsed.maxAllocatedMb()).isZero();
    }

    @Test
    void toleratesSpacesTrailingTextAndEmptyInput() {
        Parsed spaced = WorkerOutputParser.parse(List.of(
                "  ALLOCATED 8  ",
                "  DONE  ",
                "[0.123s][info][gc] GC(3) Pause Young (Allocation Failure) 20M->2M(61M) 1.234ms ",
                "[0.124s][info][gc] GC(4) Pause Full (System.gc()) 61M->2M(61M) 12.5ms"));
        assertThat(spaced.maxAllocatedMb()).isEqualTo(8);
        assertThat(spaced.done()).isTrue();
        assertThat(spaced.youngPauses()).isEqualTo(1);
        assertThat(spaced.fullPauses()).isEqualTo(1);
        assertThat(spaced.totalPauseMs()).isCloseTo(13.734, org.assertj.core.data.Offset.offset(1e-9));

        Parsed empty = WorkerOutputParser.parse(List.of());
        assertThat(empty.maxAllocatedMb()).isZero();
        assertThat(empty.oom()).isFalse();
        assertThat(empty.done()).isFalse();
        assertThat(empty.gcPauses()).isZero();
        assertThat(empty.totalPauseMs()).isZero();
    }
}
