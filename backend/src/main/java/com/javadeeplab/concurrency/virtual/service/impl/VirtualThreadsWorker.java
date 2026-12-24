package com.javadeeplab.concurrency.virtual.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs each experiment with real virtual threads and real platform threads in this JVM and measures the wall time
 * with {@link System#nanoTime()}. Every executor is created per call and shut down with a timeout ({@value #TIMEOUT_SECONDS}
 * seconds is the whole budget of one experiment), and the tasks are cancelled on timeout, so no thread is left
 * running after a request.
 */
final class VirtualThreadsWorker {

    static final int BLOCKING_TASKS = 2_000;
    static final int BLOCKING_SLEEP_MS = 50;
    static final int PLATFORM_POOL_THREADS = 100;

    static final int CARRIER_THREADS = 200;
    static final int CARRIER_SLEEP_MS = 5;

    static final int CPU_ITERATIONS = 2_000_000;
    static final int PIN_THREADS_PER_PROCESSOR = 4;
    static final int PIN_SLEEP_MS = 20;

    /** JDK release that shipped JEP 491: virtual threads unmount instead of pinning inside {@code synchronized}. */
    static final int JEP_491_FEATURE = 24;

    static final long TIMEOUT_SECONDS = 10;

    /** Keeps the CPU loop's result observable so the JIT cannot remove the work. */
    private static volatile double cpuSink;

    private VirtualThreadsWorker() {}

    /** What one sleeping task needs to do; {@link Thread#sleep(long)} is an I/O-like wait that lets virtual threads unmount. */
    @FunctionalInterface
    interface Task {
        void run() throws InterruptedException;
    }

    /** COMPARE: 2 000 tasks each sleep 50 ms on virtual threads and on a fixed pool of 100 platform threads. */
    record BlockingTasks(long virtualNanos, long platformNanos, long platformMinimumMs) {}

    /** LEARN: 200 virtual threads slept briefly and reported the carrier they were mounted on afterwards. */
    record Carriers(boolean allVirtual, int distinctCarriers, int processors) {}

    /** BREAK: the same fixed CPU loop on virtual threads and on a platform pool of {@code processors}. */
    record CpuBound(long virtualNanos, long platformNanos, int processors, int tasks) {}

    /** OBSERVE: virtual threads sleeping inside {@code synchronized}, next to the running JDK's feature version. */
    record Pinning(int feature, long wallNanos, int threads) {}

    static BlockingTasks blockingTasks() {
        long virtualNanos = timeTasks(
                Executors.newVirtualThreadPerTaskExecutor(), BLOCKING_TASKS, () -> Thread.sleep(BLOCKING_SLEEP_MS));
        long platformNanos = timeTasks(
                Executors.newFixedThreadPool(PLATFORM_POOL_THREADS),
                BLOCKING_TASKS,
                () -> Thread.sleep(BLOCKING_SLEEP_MS));
        long minimumMs =
                ((long) BLOCKING_TASKS + PLATFORM_POOL_THREADS - 1) / PLATFORM_POOL_THREADS * BLOCKING_SLEEP_MS;
        return new BlockingTasks(virtualNanos, platformNanos, minimumMs);
    }

    static Carriers carrierThreads() {
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        long deadline = deadlineNanos();
        Set<String> carriers = ConcurrentHashMap.newKeySet();
        AtomicBoolean allVirtual = new AtomicBoolean(true);
        try {
            List<Future<?>> futures = new ArrayList<>(CARRIER_THREADS);
            for (int i = 0; i < CARRIER_THREADS; i++) {
                futures.add(executor.submit(() -> {
                    try {
                        Thread.sleep(CARRIER_SLEEP_MS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Carrier experiment task was interrupted", e);
                    }
                    // After the sleep the virtual thread has parked and remounted; its description names the carrier.
                    Thread current = Thread.currentThread();
                    if (!current.isVirtual()) {
                        allVirtual.set(false);
                    }
                    CarrierNames.carrierOf(current.toString()).ifPresent(carriers::add);
                }));
            }
            awaitAll(futures, deadline);
        } finally {
            shutdown(executor, deadline);
        }
        return new Carriers(
                allVirtual.get(), carriers.size(), Runtime.getRuntime().availableProcessors());
    }

    static CpuBound cpuBound() {
        int processors = Runtime.getRuntime().availableProcessors();
        int tasks = processors * 2;
        long virtualNanos =
                timeTasks(Executors.newVirtualThreadPerTaskExecutor(), tasks, VirtualThreadsWorker::burnCpu);
        long platformNanos = timeTasks(Executors.newFixedThreadPool(processors), tasks, VirtualThreadsWorker::burnCpu);
        return new CpuBound(virtualNanos, platformNanos, processors, tasks);
    }

    static Pinning synchronizedPinning() {
        int threads = Runtime.getRuntime().availableProcessors() * PIN_THREADS_PER_PROCESSOR;
        long wallNanos = timeTasks(Executors.newVirtualThreadPerTaskExecutor(), threads, () -> {
            Object lock = new Object();
            synchronized (lock) {
                Thread.sleep(PIN_SLEEP_MS);
            }
        });
        return new Pinning(Runtime.version().feature(), wallNanos, threads);
    }

    /** A fixed CPU-bound loop: it never sleeps, so a virtual thread stays mounted on its carrier for all of it. */
    private static void burnCpu() {
        double sum = 0;
        for (int i = 0; i < CPU_ITERATIONS; i++) {
            sum += Math.sqrt(i);
        }
        cpuSink = sum;
    }

    /** Submits {@code tasks} tasks, waits for all of them within the budget and returns the wall time in nanos. */
    private static long timeTasks(ExecutorService executor, int tasks, Task task) {
        long deadline = deadlineNanos();
        long startedNanos = System.nanoTime();
        try {
            List<Future<?>> futures = new ArrayList<>(tasks);
            for (int i = 0; i < tasks; i++) {
                futures.add(executor.submit(() -> {
                    try {
                        task.run();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Virtual threads experiment task was interrupted", e);
                    }
                }));
            }
            awaitAll(futures, deadline);
            return System.nanoTime() - startedNanos;
        } finally {
            shutdown(executor, deadline);
        }
    }

    private static long deadlineNanos() {
        return System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
    }

    private static void awaitAll(List<Future<?>> futures, long deadlineNanos) {
        for (Future<?> future : futures) {
            long remaining = deadlineNanos - System.nanoTime();
            if (remaining <= 0) {
                cancelAll(futures);
                throw new IllegalStateException(
                        "Virtual threads experiment exceeded its time budget of " + TIMEOUT_SECONDS + " seconds");
            }
            try {
                future.get(remaining, TimeUnit.NANOSECONDS);
            } catch (TimeoutException e) {
                cancelAll(futures);
                throw new IllegalStateException(
                        "Virtual threads experiment exceeded its time budget of " + TIMEOUT_SECONDS + " seconds", e);
            } catch (ExecutionException e) {
                cancelAll(futures);
                throw new IllegalStateException("Virtual threads experiment task failed", e.getCause());
            } catch (InterruptedException e) {
                cancelAll(futures);
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for the virtual threads experiment", e);
            }
        }
    }

    private static void cancelAll(List<Future<?>> futures) {
        for (Future<?> future : futures) {
            future.cancel(true);
        }
    }

    /** Shuts the executor down and waits only until the experiment's deadline; after it, running tasks are interrupted. */
    private static void shutdown(ExecutorService executor, long deadlineNanos) {
        long remaining = Math.max(0, deadlineNanos - System.nanoTime());
        executor.shutdown();
        try {
            if (!executor.awaitTermination(remaining, TimeUnit.NANOSECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
