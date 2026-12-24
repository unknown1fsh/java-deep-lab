package com.javadeeplab.concurrency.race.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.javadeeplab.concurrency.race.dto.RaceResult.Step;

class RaceRecorderTest {

    @Test
    @Timeout(5)
    void recordsEveryActionInCallOrderWithRealSequenceNumbers() {
        RaceRecorder recorder = new RaceRecorder();

        recorder.start("worker-A");
        recorder.read("worker-A", 0);
        recorder.waiting("worker-A");
        recorder.lock("worker-A");
        recorder.write("worker-A", 1);
        recorder.unlock("worker-A");
        recorder.cas("worker-A", 2);
        recorder.end("worker-A", 2);

        assertThat(recorder.steps())
                .containsExactly(
                        new Step(1, "worker-A", "START", "", "started"),
                        new Step(2, "worker-A", "READ", "0", "read counter = 0"),
                        new Step(3, "worker-A", "WAIT", "", "waiting at the barrier"),
                        new Step(4, "worker-A", "LOCK", "", "acquired the lock"),
                        new Step(5, "worker-A", "WRITE", "1", "wrote counter = 1"),
                        new Step(6, "worker-A", "UNLOCK", "", "released the lock"),
                        new Step(7, "worker-A", "CAS", "2", "compare-and-swap -> 2"),
                        new Step(8, "worker-A", "END", "2", "finished"));
    }

    @Test
    @Timeout(5)
    void stepsReturnsAnImmutableSnapshotOfTheStepsSoFar() {
        RaceRecorder recorder = new RaceRecorder();
        recorder.start("worker-A");

        List<Step> snapshot = recorder.steps();
        recorder.end("worker-A", 0);

        assertThat(snapshot).hasSize(1);
        assertThat(recorder.steps()).hasSize(2);
        assertThatThrownBy(() -> snapshot.add(snapshot.getFirst())).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @Timeout(10)
    void concurrentThreadsGetUniqueSequenceNumbersInListOrder() throws Exception {
        RaceRecorder recorder = new RaceRecorder();
        int threads = 4;
        int perThread = 250;
        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            String lane = "worker-" + (char) ('A' + t);
            workers.add(new Thread(
                    () -> {
                        for (int i = 0; i < perThread; i++) {
                            recorder.start(lane);
                        }
                    },
                    lane));
        }

        workers.forEach(Thread::start);
        for (Thread worker : workers) {
            worker.join(4_000);
            assertThat(worker.isAlive()).isFalse();
        }

        List<Step> steps = recorder.steps();
        assertThat(steps).hasSize(threads * perThread);
        for (int i = 0; i < steps.size(); i++) {
            assertThat(steps.get(i).seq()).isEqualTo(i + 1);
        }
        assertThat(steps).extracting(Step::lane).containsOnly("worker-A", "worker-B", "worker-C", "worker-D");
        assertThat(steps).extracting(Step::action).containsOnly("START");
    }
}
