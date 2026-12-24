package com.javadeeplab.concurrency.race.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.javadeeplab.concurrency.race.dto.RaceResult.Lane;
import com.javadeeplab.concurrency.race.dto.RaceResult.Threads;

/**
 * Runs each race experiment with real platform threads in this JVM. A {@link CyclicBarrier} releases the threads
 * together at a chosen point, so the interleaving the experiment teaches happens on every run instead of by luck.
 * Every thread is created per request, joined with a timeout and interrupted on failure, so no worker is left behind.
 */
final class RaceWorker {

    static final int LOOP_THREADS = 4;
    static final int LOOP_ITERATIONS = 10_000;
    static final int LOOP_EXPECTED = LOOP_THREADS * LOOP_ITERATIONS;

    private static final int BARRIER_TIMEOUT_SECONDS = 5;
    private static final long JOIN_TIMEOUT_MILLIS = 5_000;
    private static final long INTERRUPT_GRACE_MILLIS = 1_000;

    private static final String[] TWO_LANES = {"worker-A", "worker-B"};
    private static final String[] FOUR_LANES = {"worker-A", "worker-B", "worker-C", "worker-D"};

    private RaceWorker() {}

    /**
     * BREAK: every thread reads the counter into a local, waits at a barrier until both have read, then writes
     * {@code local + 1}. Both read 0 and both write 1, so one increment is lost on every run: expected 2, actual 1.
     */
    static Threads lostUpdate() {
        Counter counter = new Counter();
        RaceRecorder recorder = new RaceRecorder();
        CyclicBarrier readBarrier = new CyclicBarrier(TWO_LANES.length);
        runLanes(TWO_LANES, lane -> {
            recorder.start(lane);
            int local = counter.value;
            recorder.read(lane, local);
            recorder.waiting(lane);
            await(readBarrier);
            int written = local + 1;
            counter.value = written;
            recorder.write(lane, written);
            recorder.end(lane, written);
        });
        return threads(TWO_LANES, recorder, 2, counter.value);
    }

    /**
     * FIX: the read and the write happen inside {@code synchronized (lock)}. A barrier outside the lock releases
     * both threads after they started, so they really contend for the monitor; the second one reads the first one's
     * write: expected 2, actual 2.
     */
    static Threads synchronizedFix() {
        Counter counter = new Counter();
        Object lock = new Object();
        RaceRecorder recorder = new RaceRecorder();
        CyclicBarrier startBarrier = new CyclicBarrier(TWO_LANES.length);
        runLanes(TWO_LANES, lane -> {
            recorder.start(lane);
            recorder.waiting(lane);
            await(startBarrier);
            int written;
            synchronized (lock) {
                recorder.lock(lane);
                int local = counter.value;
                recorder.read(lane, local);
                written = local + 1;
                counter.value = written;
                recorder.write(lane, written);
                recorder.unlock(lane);
            }
            recorder.end(lane, written);
        });
        return threads(TWO_LANES, recorder, 2, counter.value);
    }

    /**
     * FIX: {@code AtomicInteger.incrementAndGet()} does the read, the add and the write as one atomic CAS, so the
     * two threads released by the barrier get 1 and 2: expected 2, actual 2.
     */
    static Threads atomicFix() {
        AtomicInteger counter = new AtomicInteger();
        RaceRecorder recorder = new RaceRecorder();
        CyclicBarrier startBarrier = new CyclicBarrier(TWO_LANES.length);
        runLanes(TWO_LANES, lane -> {
            recorder.start(lane);
            recorder.waiting(lane);
            await(startBarrier);
            int value = counter.incrementAndGet();
            recorder.cas(lane, value);
            recorder.end(lane, value);
        });
        return threads(TWO_LANES, recorder, 2, counter.get());
    }

    /**
     * COMPARE: four threads each run 10 000 plain {@code counter++} operations on a shared, unsynchronized int.
     * Only START and END are recorded; the final total varies from run to run and is at most 40 000.
     */
    static Threads unsynchronizedLoop() {
        Counter counter = new Counter();
        RaceRecorder recorder = new RaceRecorder();
        CyclicBarrier startBarrier = new CyclicBarrier(LOOP_THREADS);
        runLanes(FOUR_LANES, lane -> {
            recorder.start(lane);
            await(startBarrier);
            for (int i = 0; i < LOOP_ITERATIONS; i++) {
                counter.value++;
            }
            recorder.end(lane, counter.value);
        });
        return threads(FOUR_LANES, recorder, LOOP_EXPECTED, counter.value);
    }

    private static Threads threads(String[] laneNames, RaceRecorder recorder, int expected, int actual) {
        List<Lane> lanes = Arrays.stream(laneNames).map(Lane::new).toList();
        return new Threads(
                lanes, recorder.steps(), String.valueOf(expected), String.valueOf(actual), expected - actual);
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(BARRIER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting at the barrier", e);
        } catch (BrokenBarrierException | TimeoutException e) {
            throw new IllegalStateException("Barrier broken or timed out", e);
        }
    }

    private static void runLanes(String[] lanes, LaneTask task) {
        List<Thread> threads = new ArrayList<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (String lane : lanes) {
            threads.add(new Thread(
                    () -> {
                        try {
                            task.run(lane);
                        } catch (Throwable thrown) {
                            failure.compareAndSet(null, thrown);
                        }
                    },
                    lane));
        }
        threads.forEach(Thread::start);
        try {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(JOIN_TIMEOUT_MILLIS);
            for (Thread thread : threads) {
                long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                thread.join(Math.max(1, remainingMillis));
            }
            List<Thread> stuck = threads.stream().filter(Thread::isAlive).toList();
            if (!stuck.isEmpty()) {
                threads.forEach(Thread::interrupt);
                for (Thread thread : threads) {
                    thread.join(INTERRUPT_GRACE_MILLIS);
                }
                throw new IllegalStateException("Worker threads did not finish within "
                        + JOIN_TIMEOUT_MILLIS
                        + " ms: "
                        + stuck.stream().map(Thread::getName).toList());
            }
        } catch (InterruptedException e) {
            threads.forEach(Thread::interrupt);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for worker threads", e);
        }
        Throwable thrown = failure.get();
        if (thrown != null) {
            throw new IllegalStateException("A worker thread failed", thrown);
        }
    }

    @FunctionalInterface
    private interface LaneTask {
        void run(String lane) throws Exception;
    }

    /** A shared counter with a plain, non-volatile field: the unsynchronized object of the race. */
    private static final class Counter {
        private int value;
    }
}
