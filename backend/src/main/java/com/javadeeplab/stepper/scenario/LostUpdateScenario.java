package com.javadeeplab.stepper.scenario;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Two threads run {@code counter++} on a shared counter. {@code counter++} is three separate actions (read, add,
 * write), so when the learner interleaves them (A reads, B reads, A writes, B writes) one increment is lost and the
 * counter ends at 1 instead of 2. This is the reference scenario of the control channel; the race condition lab
 * (CC-01) builds on it.
 */
@Component
public class LostUpdateScenario implements SteppedScenario {

    public static final String ID = "lost-update";
    public static final String CORRECT = "CORRECT";
    public static final String LOST_UPDATE = "LOST_UPDATE";

    private static final List<String> THREADS = List.of("A", "B");
    private static final int EXPECTED = THREADS.size();

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<String> threadNames() {
        return THREADS;
    }

    @Override
    public SteppedScenario.Instance newInstance() {
        return new Instance();
    }

    private static final class Instance implements SteppedScenario.Instance {

        /**
         * Deliberately a plain field: the lesson is the lost update, not visibility. The step gates (semaphores)
         * already order every access, so each read sees the last write.
         */
        private int counter;

        private final Map<String, Integer> locals = new ConcurrentHashMap<>();

        @Override
        public void run(String threadName, Checkpoint checkpoint) throws InterruptedException {
            checkpoint.reach("read");
            int local = counter;
            locals.put(threadName, local);

            checkpoint.reach("increment");
            local = local + 1;
            locals.put(threadName, local);

            checkpoint.reach("write");
            counter = local;
        }

        @Override
        public Map<String, Object> sharedState() {
            return Map.of("counter", counter, "expected", EXPECTED);
        }

        @Override
        public Map<String, Object> localState(String threadName) {
            Integer local = locals.get(threadName);
            return local == null ? Map.of() : Map.of("local", local);
        }

        @Override
        public String verdict() {
            return counter == EXPECTED ? CORRECT : LOST_UPDATE;
        }
    }
}
