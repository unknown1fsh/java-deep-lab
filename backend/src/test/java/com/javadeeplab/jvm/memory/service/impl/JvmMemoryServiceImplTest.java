package com.javadeeplab.jvm.memory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.javadeeplab.jvm.memory.dto.JvmMemoryResult;
import com.javadeeplab.jvm.memory.dto.JvmMemoryResult.Calculation;
import com.javadeeplab.jvm.memory.model.JvmMemoryExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

/** Runs the real child JVM: each experiment takes well under a second. */
class JvmMemoryServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final JvmMemoryServiceImpl service = new JvmMemoryServiceImpl(recorder, new ChildJvmRunner());

    @Test
    void heapOomRunsOutOfMemoryInTheChildJvmAndExitsWithCode3() {
        JvmMemoryResult result = service.run(JvmMemoryExperiment.HEAP_OOM);

        assertThat(result.experiment()).isEqualTo("heap-oom");
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "child process exit code",
                        "OutOfMemoryError message",
                        "kept 1 MB arrays (allocated MB)",
                        "allocated MB < 64 (-Xmx64m)");
        assertThat(calculation(result, "child process exit code"))
                .isEqualTo(new Calculation("child process exit code", "Integer", "3", "3", true));
        assertThat(calculation(result, "OutOfMemoryError message"))
                .isEqualTo(new Calculation(
                        "OutOfMemoryError message", "String", "Java heap space", "Java heap space", true));
        assertThat(calculation(result, "allocated MB < 64 (-Xmx64m)"))
                .isEqualTo(new Calculation("allocated MB < 64 (-Xmx64m)", "Boolean", "true", "true", true));
        Calculation allocated = calculation(result, "kept 1 MB arrays (allocated MB)");
        assertThat(allocated.type()).isEqualTo("Integer");
        assertThat(allocated.expected()).isNull();
        assertThat(allocated.exact()).isNull();
        assertThat(Integer.parseInt(allocated.value())).isPositive().isLessThan(64);
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true, null);

        List<TraceEvent> events = recorded(2);
        TraceEvent launch = events.get(0);
        assertThat(launch.eventType()).isEqualTo(EventType.NOTE);
        assertThat(launch.layer()).isEqualTo(Layer.SERVICE);
        assertThat(launch.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(launch.className()).isEqualTo(ChildJvmRunner.class.getName());
        assertThat(launch.methodName()).isEqualTo("run");
        assertThat(launch.title())
                .contains("Launched isolated child JVM")
                .contains("-Xmx64m")
                .contains("MemoryWorker leak");
        assertThat(launch.explanation())
                .isNotNull()
                .contains("JAVA_TOOL_OPTIONS")
                .contains("64 MB");
        assertThat(launch.data()).containsEntry("exitCode", 3).containsKey("command");

        TraceEvent resultNote = events.get(1);
        assertThat(resultNote.eventType()).isEqualTo(EventType.NOTE);
        assertThat(resultNote.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(resultNote.className()).isEqualTo(ChildJvmRunner.class.getName());
        assertThat(resultNote.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(resultNote.title()).contains("ran out of memory").contains("exit code 3");
        assertThat(resultNote.explanation())
                .isNotNull()
                .contains("OutOfMemoryError")
                .contains("reachable");
        assertThat(resultNote.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(resultNote)).hasSize(4);
    }

    @Test
    void noLeakAllocates256MbWithExitCode0AndAtLeastOneGcPause() {
        JvmMemoryResult result = service.run(JvmMemoryExperiment.NO_LEAK);

        assertThat(result.experiment()).isEqualTo("no-leak");
        assertThat(calculation(result, "child process exit code"))
                .isEqualTo(new Calculation("child process exit code", "Integer", "0", "0", true));
        assertThat(calculation(result, "1 MB arrays allocated in total"))
                .isEqualTo(new Calculation("1 MB arrays allocated in total", "Integer", "256", "256", true));
        assertThat(calculation(result, "GC pauses ≥ 1"))
                .isEqualTo(new Calculation("GC pauses ≥ 1", "Boolean", "true", "true", true));
        Calculation pauses = calculation(result, "GC pauses (Young + Full)");
        assertThat(pauses.expected()).isNull();
        assertThat(pauses.exact()).isNull();
        assertThat(Integer.parseInt(pauses.value())).isPositive();
        Calculation pauseMs = calculation(result, "total GC pause ms");
        assertThat(pauseMs.type()).isEqualTo("Double");
        assertThat(pauseMs.expected()).isNull();
        assertThat(Double.parseDouble(pauseMs.value())).isPositive();

        List<TraceEvent> events = recorded(2);
        assertThat(events.get(0).title())
                .contains("Launched isolated child JVM")
                .contains("MemoryWorker no-leak");
        TraceEvent resultNote = events.get(1);
        assertThat(resultNote.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(resultNote.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(resultNote.title()).contains("survived 256 MB").contains("GC pauses");
        assertThat(resultNote.explanation()).isNotNull().contains("unreachable").contains("exit code 0");
        assertThat(calculationRows(resultNote)).hasSize(5);
    }

    @Test
    void gcLogReportsRealYoungAndFullPausesAndTheirTotalPauseTime() {
        JvmMemoryResult result = service.run(JvmMemoryExperiment.GC_LOG);

        assertThat(result.experiment()).isEqualTo("gc-log");
        assertThat(calculation(result, "child process exit code"))
                .isEqualTo(new Calculation("child process exit code", "Integer", "0", "0", true));
        assertThat(calculation(result, "GC pauses ≥ 1").value()).isEqualTo("true");
        assertThat(calculation(result, "GC pauses ≥ 1").exact()).isTrue();
        assertThat(calculation(result, "total GC pause ms > 0").value()).isEqualTo("true");
        assertThat(calculation(result, "total GC pause ms > 0").exact()).isTrue();
        int pauses =
                Integer.parseInt(calculation(result, "GC pauses (Young + Full)").value());
        int young = Integer.parseInt(calculation(result, "Pause Young").value());
        int full = Integer.parseInt(calculation(result, "Pause Full").value());
        assertThat(pauses).isEqualTo(young + full).isPositive();
        assertThat(young).isPositive();
        assertThat(Double.parseDouble(calculation(result, "total GC pause ms").value()))
                .isPositive();

        List<TraceEvent> events = recorded(2);
        assertThat(events.get(0).title())
                .contains("Launched isolated child JVM")
                .contains("MemoryWorker gc-log");
        assertThat(events.get(0).explanation()).isNotNull().contains("-Xlog:gc:stdout");
        TraceEvent resultNote = events.get(1);
        assertThat(resultNote.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(resultNote.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(resultNote.title()).contains("GC pauses").contains(" ms");
        assertThat(resultNote.explanation()).isNotNull().contains("Pause Young").contains("Pause Full");
        assertThat(calculationRows(resultNote)).hasSize(7);
    }

    @ParameterizedTest(name = "{0} records a launch note and a result note, both OBSERVED")
    @CsvSource({"heap-oom, leak", "no-leak, no-leak", "gc-log, gc-log"})
    void everyExperimentRecordsTwoObservedNotesWithCalculationsInData(String slug, String mode) {
        Mockito.clearInvocations(recorder);
        JvmMemoryResult result = service.run(JvmMemoryExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.calculations()).isNotEmpty();
        assertThat(result.calculations()).extracting(Calculation::exact).doesNotContain(false);

        List<TraceEvent> events = recorded(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(ChildJvmRunner.class.getName());
            assertThat(event.methodName()).isEqualTo("run");
        });
        TraceEvent launch = events.get(0);
        assertThat(launch.title())
                .contains("-Xmx64m")
                .contains("-XX:+UseSerialGC")
                .contains("MemoryWorker " + mode);
        assertThat(launch.title()).doesNotContain("JAVA_TOOL_OPTIONS=").doesNotContain("ExitOnOutOfMemoryError");
        TraceEvent resultNote = events.get(1);
        assertThat(resultNote.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(resultNote.explanation()).isNotBlank();
        assertThat(resultNote.title()).isNotBlank();
        assertThat(resultNote.data()).containsOnlyKeys("calculations");
        List<Map<String, Object>> rows = calculationRows(resultNote);
        assertThat(rows).hasSize(result.calculations().size());
        assertThat(rows)
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
        assertThat(rows.getFirst().get("expression"))
                .isEqualTo(result.calculations().getFirst().expression());
    }

    @Test
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> JvmMemoryExperiment.fromSlug("stack-overflow"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("JVM memory experiment");
    }

    private static Calculation calculation(JvmMemoryResult result, String expression) {
        return result.calculations().stream()
                .filter(calculation -> calculation.expression().equals(expression))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No calculation: " + expression));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private List<TraceEvent> recorded(int times) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(times)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
