package com.javadeeplab.concurrency.virtual.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.javadeeplab.concurrency.virtual.dto.VirtualThreadsResult;
import com.javadeeplab.concurrency.virtual.dto.VirtualThreadsResult.Calculation;
import com.javadeeplab.concurrency.virtual.model.VirtualThreadsExperiment;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

/**
 * Runs real virtual and platform threads in this JVM. The blocking experiment really sleeps for about a second on
 * the fixed pool, so its test allows a generous timeout.
 */
class VirtualThreadsServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final VirtualThreadsGuard guard = new VirtualThreadsGuard();
    private final VirtualThreadsServiceImpl service = new VirtualThreadsServiceImpl(recorder, guard);

    @Test
    @Timeout(30)
    void blockingTasksAreFasterOnVirtualThreadsAndThePlatformPoolNeedsAtLeastTheTheoreticalMinimum() {
        Mockito.clearInvocations(recorder);

        VirtualThreadsResult result = service.run(VirtualThreadsExperiment.BLOCKING_TASKS);

        assertThat(result.experiment()).isEqualTo("blocking-tasks");
        long virtualMs = millis(result, "virtual threads wall time");
        long platformMs = millis(result, "platform pool (100 threads) wall time");
        assertThat(virtualMs).isLessThan(platformMs);
        assertThat(platformMs).isGreaterThanOrEqualTo(1_000);
        assertThat(row(result, "theoretical platform minimum (ceil(2000 / 100) x 50 ms)")
                        .value())
                .isEqualTo("1000 ms");
        assertThat(row(result, "speedup factor (platform / virtual)").type()).isEqualTo("Double");
        Calculation faster = row(result, "virtual faster than half the platform time");
        assertThat(faster.value()).isEqualTo("true");
        assertThat(faster.expected()).isEqualTo("true");
        assertThat(faster.exact()).isTrue();
        assertThat(result.calculations()).extracting(Calculation::exact).doesNotContain(Boolean.FALSE);

        TraceEvent note = recorded(1).getFirst();
        assertThat(note.eventType()).isEqualTo(EventType.NOTE);
        assertThat(note.layer()).isEqualTo(Layer.SERVICE);
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.className()).isEqualTo(VirtualThreadsWorker.class.getName());
        assertThat(note.methodName()).isEqualTo("blockingTasks");
        assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(note.title()).contains("2 000 x 50 ms sleeps").contains("speedup");
        assertThat(note.explanation()).isNotBlank().contains("System.nanoTime()");
        assertThat(note.data()).containsOnlyKeys("calculations");
        List<Map<String, Object>> rows = calculationRows(note);
        assertThat(rows)
                .hasSize(5)
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
    }

    @Test
    @Timeout(30)
    void carrierThreadsAreAllVirtualAndShareBetweenOneAndAvailableProcessorsCarriers() {
        Mockito.clearInvocations(recorder);

        VirtualThreadsResult result = service.run(VirtualThreadsExperiment.CARRIER_THREADS);

        int processors = Runtime.getRuntime().availableProcessors();
        int carriers = Integer.parseInt(row(result, "distinct carrier threads").value());
        assertThat(processors).isPositive();
        assertThat(carriers).isBetween(1, processors);
        assertThat(row(result, "available processors").value()).isEqualTo(String.valueOf(processors));
        Calculation allVirtual = row(result, "all threads isVirtual()");
        assertThat(allVirtual.value()).isEqualTo("true");
        assertThat(allVirtual.expected()).isEqualTo("true");
        assertThat(allVirtual.exact()).isTrue();
        Calculation withinProcessors = row(result, "1 <= carriers <= processors");
        assertThat(withinProcessors.value()).isEqualTo("true");
        assertThat(withinProcessors.expected()).isEqualTo("true");
        assertThat(withinProcessors.exact()).isTrue();

        TraceEvent note = recorded(1).getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.methodName()).isEqualTo("carrierThreads");
        assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(note.title()).contains("200 virtual threads").contains(String.valueOf(processors));
        assertThat(note.explanation()).isNotBlank().contains("carrier");
        assertThat(note.data()).containsOnlyKeys("calculations");
    }

    @Test
    @Timeout(30)
    void cpuBoundReportsBothTimesAndAnInformationalRatio() {
        Mockito.clearInvocations(recorder);

        VirtualThreadsResult result = service.run(VirtualThreadsExperiment.CPU_BOUND);

        assertThat(result.experiment()).isEqualTo("cpu-bound");
        assertThat(result.calculations()).hasSize(3);
        assertThat(row(result, "virtual threads wall time").value()).endsWith(" ms");
        assertThat(row(result, "platform pool (" + Runtime.getRuntime().availableProcessors() + " threads) wall time")
                        .value())
                .endsWith(" ms");
        Calculation ratio = row(result, "virtual / platform time ratio (virtual threads do not make CPU work faster)");
        assertThat(ratio.type()).isEqualTo("Double");
        assertThat(ratio.expected()).isNull();
        assertThat(ratio.exact()).isNull();
        assertThat(result.calculations().subList(0, 2)).allSatisfy(calculation -> {
            assertThat(calculation.expected()).isNull();
            assertThat(calculation.exact()).isNull();
        });

        TraceEvent note = recorded(1).getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.methodName()).isEqualTo("cpuBound");
        assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(note.title()).contains("CPU-bound work");
        assertThat(note.explanation()).isNotBlank().contains("do not make CPU work faster");
        assertThat(note.data()).containsOnlyKeys("calculations");
    }

    @Test
    @Timeout(30)
    void synchronizedPinningReportsTheVersionAndTimingWithoutAnExpectationOnTheTiming() {
        Mockito.clearInvocations(recorder);

        VirtualThreadsResult result = service.run(VirtualThreadsExperiment.SYNCHRONIZED_PINNING);

        int feature = Runtime.version().feature();
        int processors = Runtime.getRuntime().availableProcessors();
        assertThat(result.experiment()).isEqualTo("synchronized-pinning");
        assertThat(result.calculations()).hasSize(4);
        assertThat(row(result, "java feature version").value()).isEqualTo(String.valueOf(feature));
        assertThat(row(result, "virtual threads (4 x processors)").value()).isEqualTo(String.valueOf(processors * 4));
        Calculation wallTime = row(result, "synchronized sleep wall time");
        assertThat(wallTime.type()).isEqualTo("String");
        assertThat(wallTime.value()).endsWith(" ms");
        assertThat(wallTime.expected()).isNull();
        assertThat(wallTime.exact()).isNull();
        boolean jep491 = feature >= 24;
        Calculation jep491Row = row(result, "JEP 491 present (Java 24+)");
        assertThat(jep491Row.value()).isEqualTo(String.valueOf(jep491));
        assertThat(jep491Row.expected()).isEqualTo(String.valueOf(jep491));
        assertThat(jep491Row.exact()).isTrue();

        TraceEvent note = recorded(1).getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.methodName()).isEqualTo("synchronizedPinning");
        assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(note.title()).startsWith("Java " + feature + ":").contains(String.valueOf(processors * 4));
        assertThat(note.explanation()).isNotBlank().contains("JEP 491");
        assertThat(note.data()).containsOnlyKeys("calculations");
    }

    @Test
    @Timeout(5)
    void aHeldSlotRefusesTheRequestWithVirtualThreadsLabBusy() {
        assertThat(guard.acquireSlot()).isTrue();
        try {
            assertThatThrownBy(() -> service.run(VirtualThreadsExperiment.CARRIER_THREADS))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("still running")
                    .extracting(ex -> ((BusinessException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.VIRTUAL_THREADS_LAB_BUSY);
            assertThat(ErrorCode.VIRTUAL_THREADS_LAB_BUSY.status().value()).isEqualTo(409);
        } finally {
            guard.releaseSlot();
        }
        assertThat(guard.acquireSlot()).isTrue();
        guard.releaseSlot();
    }

    @Test
    @Timeout(30)
    void theSlotIsReleasedAfterAnExperimentAndAfterAFailure() {
        service.run(VirtualThreadsExperiment.CARRIER_THREADS);
        assertThat(guard.acquireSlot()).isTrue();
        guard.releaseSlot();

        assertThatThrownBy(() -> service.run(VirtualThreadsExperiment.fromSlug("deadlock")))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(guard.acquireSlot()).isTrue();
        guard.releaseSlot();
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> VirtualThreadsExperiment.fromSlug("deadlock"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Virtual threads experiment");
    }

    private static Calculation row(VirtualThreadsResult result, String expression) {
        return result.calculations().stream()
                .filter(calculation -> calculation.expression().equals(expression))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No calculation: " + expression));
    }

    private static long millis(VirtualThreadsResult result, String expression) {
        String value = row(result, expression).value();
        assertThat(value).endsWith(" ms");
        return Long.parseLong(value.substring(0, value.length() - 3));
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
