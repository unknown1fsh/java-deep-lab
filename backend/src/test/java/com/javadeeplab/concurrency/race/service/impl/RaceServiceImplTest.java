package com.javadeeplab.concurrency.race.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.javadeeplab.concurrency.race.dto.RaceResult;
import com.javadeeplab.concurrency.race.dto.RaceResult.Calculation;
import com.javadeeplab.concurrency.race.dto.RaceResult.Lane;
import com.javadeeplab.concurrency.race.dto.RaceResult.Step;
import com.javadeeplab.concurrency.race.dto.RaceResult.Threads;
import com.javadeeplab.concurrency.race.model.RaceExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

/** Runs real platform threads: each experiment finishes in a few milliseconds. */
class RaceServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final RaceServiceImpl service = new RaceServiceImpl(recorder);

    @Test
    @Timeout(30)
    void lostUpdateLosesOneUpdateOnEveryRun() {
        for (int run = 0; run < 20; run++) {
            RaceResult result = service.run(RaceExperiment.LOST_UPDATE);
            Threads threads = result.threads();

            assertThat(result.experiment()).isEqualTo("lost-update");
            assertThat(threads.lanes()).containsExactly(new Lane("worker-A"), new Lane("worker-B"));
            assertThat(threads.expected()).isEqualTo("2");
            assertThat(threads.actual()).isEqualTo("1");
            assertThat(threads.lostUpdates()).isEqualTo(1);
            assertThat(threads.steps()).hasSize(10);
        }
    }

    @Test
    @Timeout(10)
    void lostUpdateReadsBothThreadsBeforeEitherWrites() {
        Threads threads = service.run(RaceExperiment.LOST_UPDATE).threads();
        List<Step> steps = threads.steps();

        List<Step> reads =
                steps.stream().filter(step -> step.action().equals("READ")).toList();
        List<Step> waits =
                steps.stream().filter(step -> step.action().equals("WAIT")).toList();
        List<Step> writes =
                steps.stream().filter(step -> step.action().equals("WRITE")).toList();
        assertThat(reads).hasSize(2);
        assertThat(waits).hasSize(2);
        assertThat(writes).hasSize(2);
        assertThat(reads).extracting(Step::value).containsOnly("0");
        assertThat(writes).extracting(Step::value).containsOnly("1");
        assertThat(reads).extracting(Step::lane).containsExactlyInAnyOrder("worker-A", "worker-B");
        assertThat(writes).extracting(Step::lane).containsExactlyInAnyOrder("worker-A", "worker-B");

        int lastRead = reads.stream().mapToInt(Step::seq).max().orElseThrow();
        int firstWrite = writes.stream().mapToInt(Step::seq).min().orElseThrow();
        assertThat(lastRead).isLessThan(firstWrite);
        assertThat(waits).allSatisfy(step -> assertThat(step.seq()).isBetween(1, firstWrite - 1));

        for (String lane : List.of("worker-A", "worker-B")) {
            assertThat(actionsOf(steps, lane)).containsExactly("START", "READ", "WAIT", "WRITE", "END");
        }
        for (int i = 0; i < steps.size(); i++) {
            assertThat(steps.get(i).seq()).isEqualTo(i + 1);
        }
    }

    @Test
    @Timeout(15)
    void synchronizedFixCountsBothIncrementsOnEveryRun() {
        for (int run = 0; run < 5; run++) {
            RaceResult result = service.run(RaceExperiment.SYNCHRONIZED_FIX);
            Threads threads = result.threads();

            assertThat(threads.expected()).isEqualTo("2");
            assertThat(threads.actual()).isEqualTo("2");
            assertThat(threads.lostUpdates()).isZero();
            assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        }
    }

    @Test
    @Timeout(10)
    void synchronizedFixNestsLockReadWriteUnlockWithoutOverlap() {
        Threads threads = service.run(RaceExperiment.SYNCHRONIZED_FIX).threads();
        List<Step> steps = threads.steps();

        for (String lane : List.of("worker-A", "worker-B")) {
            assertThat(actionsOf(steps, lane))
                    .containsExactly("START", "WAIT", "LOCK", "READ", "WRITE", "UNLOCK", "END");
        }
        List<Step> reads =
                steps.stream().filter(step -> step.action().equals("READ")).toList();
        assertThat(reads).extracting(Step::value).containsExactlyInAnyOrder("0", "1");
        assertThat(reads).extracting(Step::lane).doesNotHaveDuplicates();

        Step firstLock = steps.stream()
                .filter(step -> step.action().equals("LOCK"))
                .min(Comparator.comparingInt(Step::seq))
                .orElseThrow();
        String firstLane = firstLock.lane();
        String secondLane = firstLane.equals("worker-A") ? "worker-B" : "worker-A";
        Step firstUnlock = stepOf(steps, firstLane, "UNLOCK");
        Step secondLock = stepOf(steps, secondLane, "LOCK");
        assertThat(firstLock.seq()).isLessThan(firstUnlock.seq());
        assertThat(firstUnlock.seq()).isLessThan(secondLock.seq());

        // The thread that owns the lock first reads 0 and writes 1; the second one reads 1 and writes 2.
        assertThat(stepOf(steps, firstLane, "READ").value()).isEqualTo("0");
        assertThat(stepOf(steps, firstLane, "WRITE").value()).isEqualTo("1");
        assertThat(stepOf(steps, secondLane, "READ").value()).isEqualTo("1");
        assertThat(stepOf(steps, secondLane, "WRITE").value()).isEqualTo("2");
    }

    private static Step stepOf(List<Step> steps, String lane, String action) {
        return steps.stream()
                .filter(step -> step.lane().equals(lane) && step.action().equals(action))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No step " + action + " for " + lane));
    }

    @Test
    @Timeout(15)
    void atomicFixCountsBothIncrementsWithCasOnEveryRun() {
        for (int run = 0; run < 5; run++) {
            RaceResult result = service.run(RaceExperiment.ATOMIC_FIX);
            Threads threads = result.threads();

            assertThat(threads.expected()).isEqualTo("2");
            assertThat(threads.actual()).isEqualTo("2");
            assertThat(threads.lostUpdates()).isZero();
            assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        }
    }

    @Test
    @Timeout(10)
    void atomicFixRecordsTheValueEachCasReturned() {
        Threads threads = service.run(RaceExperiment.ATOMIC_FIX).threads();
        List<Step> steps = threads.steps();

        for (String lane : List.of("worker-A", "worker-B")) {
            assertThat(actionsOf(steps, lane)).containsExactly("START", "WAIT", "CAS", "END");
        }
        List<Step> cas =
                steps.stream().filter(step -> step.action().equals("CAS")).toList();
        assertThat(cas).extracting(Step::value).containsExactlyInAnyOrder("1", "2");
        assertThat(cas).extracting(Step::lane).containsExactlyInAnyOrder("worker-A", "worker-B");
    }

    @Test
    @Timeout(30)
    void unsynchronizedLoopReportsAtMost40000AndChecksActualAgainstExpected() {
        RaceResult result = service.run(RaceExperiment.UNSYNCHRONIZED_LOOP);
        Threads threads = result.threads();

        assertThat(result.experiment()).isEqualTo("unsynchronized-loop");
        assertThat(threads.lanes())
                .containsExactly(
                        new Lane("worker-A"), new Lane("worker-B"), new Lane("worker-C"), new Lane("worker-D"));
        assertThat(threads.expected()).isEqualTo("40000");
        int actual = Integer.parseInt(threads.actual());
        assertThat(actual).isBetween(0, 40_000);
        assertThat(threads.lostUpdates()).isEqualTo(40_000 - actual);

        assertThat(threads.steps()).hasSize(8);
        assertThat(threads.steps()).extracting(Step::action).containsOnly("START", "END");
        for (String lane : List.of("worker-A", "worker-B", "worker-C", "worker-D")) {
            assertThat(actionsOf(threads.steps(), lane)).containsExactly("START", "END");
        }

        assertThat(calculation(result, "expected counter"))
                .isEqualTo(new Calculation("expected counter", "Integer", "40000", "40000", true));
        assertThat(calculation(result, "actual counter"))
                .isEqualTo(new Calculation(
                        "actual counter", "Integer", String.valueOf(actual), "40000", actual == 40_000));
        assertThat(calculation(result, "lost updates"))
                .isEqualTo(new Calculation(
                        "lost updates",
                        "Integer",
                        String.valueOf(threads.lostUpdates()),
                        "0",
                        threads.lostUpdates() == 0));
    }

    @Test
    @Timeout(10)
    void recordsTwoObservedNotesWithTheThreadTimelineAndCalculations() {
        RaceResult result = service.run(RaceExperiment.LOST_UPDATE);

        List<TraceEvent> events = recorded(2);
        TraceEvent timeline = events.get(0);
        assertThat(timeline.eventType()).isEqualTo(EventType.NOTE);
        assertThat(timeline.layer()).isEqualTo(Layer.SERVICE);
        assertThat(timeline.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(timeline.className()).isEqualTo(RaceWorker.class.getName());
        assertThat(timeline.methodName()).isEqualTo("lostUpdate");
        assertThat(timeline.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(timeline.title()).isEqualTo("Lost update: expected 2, observed 1, lost updates 1");
        assertThat(timeline.explanation())
                .isNotNull()
                .contains("read-modify-write")
                .contains("CyclicBarrier")
                .contains("lost");
        assertThat(timeline.data()).containsOnlyKeys("threads");

        @SuppressWarnings("unchecked")
        Map<String, Object> threads = (Map<String, Object>) timeline.data().get("threads");
        assertThat(threads).containsOnlyKeys("lanes", "steps", "expected", "actual", "lostUpdates");
        assertThat(threads.get("expected")).isEqualTo("2");
        assertThat(threads.get("actual")).isEqualTo("1");
        assertThat(threads.get("lostUpdates")).isEqualTo(1);
        assertThat(threads.get("lanes")).isEqualTo(List.of(Map.of("name", "worker-A"), Map.of("name", "worker-B")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) threads.get("steps");
        assertThat(steps).hasSize(10);
        assertThat(steps)
                .allSatisfy(step -> assertThat(step)
                        .containsKeys("seq", "lane", "action", "value", "note")
                        .containsOnlyKeys("seq", "lane", "action", "value", "note"));
        assertThat(steps.getFirst())
                .containsEntry("seq", 1)
                .containsEntry("action", "START");
        // Which thread the scheduler starts first is not fixed; only the order around the barrier is.
        assertThat(steps.getFirst().get("lane")).isIn("worker-A", "worker-B");
        assertThat(steps)
                .filteredOn(step -> step.get("action").equals("READ"))
                .allSatisfy(
                        step -> assertThat(step).containsEntry("value", "0").containsEntry("note", "read counter = 0"));

        TraceEvent checked = events.get(1);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(RaceWorker.class.getName());
        assertThat(checked.methodName()).isEqualTo("lostUpdate");
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 3 counter facts; 2 differ from the observed threads");
        assertThat(checked.explanation()).isNotNull().contains("lost updates");
        assertThat(checked.data()).containsOnlyKeys("calculations");
        List<Map<String, Object>> rows = calculationRows(checked);
        assertThat(rows).hasSize(3);
        assertThat(rows)
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
        assertThat(rows.get(1))
                .containsEntry("expression", "actual counter")
                .containsEntry("type", "Integer")
                .containsEntry("value", "1")
                .containsEntry("expected", "2")
                .containsEntry("exact", false);
        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("2", "1", "1");
    }

    @ParameterizedTest(name = "{0} records success with matching calculations")
    @CsvSource({"synchronized-fix, synchronizedFix", "atomic-fix, atomicFix"})
    @Timeout(15)
    void fixesRecordSuccessAndMatchingCalculations(String slug, String methodName) {
        Mockito.clearInvocations(recorder);

        RaceResult result = service.run(RaceExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.threads().actual()).isEqualTo("2");
        assertThat(result.threads().lostUpdates()).isZero();
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        List<TraceEvent> events = recorded(2);
        TraceEvent timeline = events.get(0);
        assertThat(timeline.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(timeline.methodName()).isEqualTo(methodName);
        assertThat(timeline.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(timeline.explanation()).isNotBlank();
        assertThat(timeline.data()).containsOnlyKeys("threads");
        assertThat(timeline.title()).contains("expected 2, observed 2, lost updates 0");

        TraceEvent checked = events.get(1);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 3 counter facts; 0 differ from the observed threads");
        assertThat(calculationRows(checked)).hasSize(3);
    }

    @Test
    @Timeout(30)
    void unsynchronizedLoopExplanationSaysTheResultVariesPerRun() {
        Mockito.clearInvocations(recorder);

        RaceResult result = service.run(RaceExperiment.UNSYNCHRONIZED_LOOP);

        List<TraceEvent> events = recorded(2);
        TraceEvent timeline = events.get(0);
        assertThat(timeline.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(timeline.methodName()).isEqualTo("unsynchronizedLoop");
        assertThat(timeline.title()).contains("4 workers x 10 000 increments");
        assertThat(timeline.explanation()).isNotNull().contains("varies from run to run");
        assertThat(timeline.explanation()).contains("volatile");
        TraceEvent checked = events.get(1);
        boolean mismatch = result.threads().lostUpdates() != 0;
        assertThat(checked.status()).isEqualTo(mismatch ? TraceStatus.INFO : TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked 3 counter facts; " + (mismatch ? 2 : 0) + " differ from the observed threads");
    }

    @ParameterizedTest(name = "{0} records a timeline note and a checked note, both OBSERVED")
    @CsvSource({"lost-update", "synchronized-fix", "atomic-fix", "unsynchronized-loop"})
    @Timeout(30)
    void everyExperimentRecordsTwoObservedNotes(String slug) {
        Mockito.clearInvocations(recorder);

        RaceResult result = service.run(RaceExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.threads().lanes()).isNotEmpty();
        assertThat(result.threads().steps()).isNotEmpty();
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("expected counter", "actual counter", "lost updates");
        List<TraceEvent> events = recorded(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(RaceWorker.class.getName());
            assertThat(event.title()).isNotBlank();
            assertThat(event.explanation()).isNotBlank();
        });
        assertThat(events.get(0).data()).containsOnlyKeys("threads");
        assertThat(events.get(1).data()).containsOnlyKeys("calculations");
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> RaceExperiment.fromSlug("deadlock"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Race experiment");
    }

    private static List<String> actionsOf(List<Step> steps, String lane) {
        return steps.stream()
                .filter(step -> step.lane().equals(lane))
                .map(Step::action)
                .toList();
    }

    private static Calculation calculation(RaceResult result, String expression) {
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
