package com.javadeeplab.concurrency.virtual.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;

import com.javadeeplab.concurrency.virtual.dto.VirtualThreadsResult;
import com.javadeeplab.concurrency.virtual.dto.VirtualThreadsResult.Calculation;
import com.javadeeplab.concurrency.virtual.model.VirtualThreadsExperiment;
import com.javadeeplab.concurrency.virtual.service.VirtualThreadsService;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment with real virtual threads and real platform threads through {@link VirtualThreadsWorker},
 * measures both with {@link System#nanoTime()} and records one {@code OBSERVED} note with the observed facts in
 * {@code data.calculations}. A single-semaphore guard ({@link VirtualThreadsGuard}) allows one experiment at a time;
 * a concurrent request is refused with {@code 409 VIRTUAL_THREADS_LAB_BUSY}.
 */
@Service
public class VirtualThreadsServiceImpl implements VirtualThreadsService {

    private static final String CLASS_NAME = VirtualThreadsWorker.class.getName();

    private final TraceRecorder recorder;
    private final VirtualThreadsGuard guard;

    public VirtualThreadsServiceImpl(TraceRecorder recorder, VirtualThreadsGuard guard) {
        this.recorder = recorder;
        this.guard = guard;
    }

    @Override
    public VirtualThreadsResult run(VirtualThreadsExperiment experiment) {
        if (!guard.acquireSlot()) {
            throw new BusinessException(
                    ErrorCode.VIRTUAL_THREADS_LAB_BUSY,
                    "Another virtual threads experiment is still running; retry in a moment");
        }
        try {
            String slug = experiment.slug();
            Outcome outcome = switch (experiment) {
                case BLOCKING_TASKS -> blockingTasks(VirtualThreadsWorker.blockingTasks());
                case CARRIER_THREADS -> carrierThreads(VirtualThreadsWorker.carrierThreads());
                case CPU_BOUND -> cpuBound(VirtualThreadsWorker.cpuBound());
                case SYNCHRONIZED_PINNING -> synchronizedPinning(VirtualThreadsWorker.synchronizedPinning());
            };
            List<Calculation> calculations = outcome.calculations();
            int mismatches = (int) calculations.stream()
                    .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                    .count();
            String title = TraceText.get("cc02." + slug + ".title", outcome.titleArguments());
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName(experiment))
                    .explanation(TraceText.get("cc02." + slug + ".explanation"))
                    .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                    .data(Map.of(
                            "calculations",
                            calculations.stream()
                                    .map(VirtualThreadsServiceImpl::asMap)
                                    .toList())));
            return new VirtualThreadsResult(slug, calculations);
        } finally {
            guard.releaseSlot();
        }
    }

    /** The rows produced by one experiment and the arguments its title template expects. */
    private record Outcome(List<Calculation> calculations, Object[] titleArguments) {}

    private static Outcome blockingTasks(VirtualThreadsWorker.BlockingTasks observed) {
        long virtualMs = TimeUnit.NANOSECONDS.toMillis(observed.virtualNanos());
        long platformMs = TimeUnit.NANOSECONDS.toMillis(observed.platformNanos());
        double speedup = (double) observed.platformNanos() / observed.virtualNanos();
        boolean fasterThanHalf = virtualMs * 2 < platformMs;
        String virtualText = formatMillis(virtualMs);
        String platformText = formatMillis(platformMs);
        String speedupText = formatDecimal(speedup);
        List<Calculation> calculations = List.of(
                text("virtual threads wall time", virtualText),
                text(
                        "platform pool (" + VirtualThreadsWorker.PLATFORM_POOL_THREADS + " threads) wall time",
                        platformText),
                decimal("speedup factor (platform / virtual)", speedup),
                text(
                        "theoretical platform minimum (ceil(" + VirtualThreadsWorker.BLOCKING_TASKS + " / "
                                + VirtualThreadsWorker.PLATFORM_POOL_THREADS + ") x "
                                + VirtualThreadsWorker.BLOCKING_SLEEP_MS + " ms)",
                        formatMillis(observed.platformMinimumMs())),
                bool("virtual faster than half the platform time", fasterThanHalf, true));
        return new Outcome(calculations, new Object[] {virtualText, platformText, speedupText});
    }

    private static Outcome carrierThreads(VirtualThreadsWorker.Carriers observed) {
        boolean withinProcessors =
                observed.distinctCarriers() >= 1 && observed.distinctCarriers() <= observed.processors();
        List<Calculation> calculations = List.of(
                bool("all threads isVirtual()", observed.allVirtual(), true),
                integer("distinct carrier threads", observed.distinctCarriers()),
                integer("available processors", observed.processors()),
                bool("1 <= carriers <= processors", withinProcessors, true));
        return new Outcome(calculations, new Object[] {observed.distinctCarriers(), observed.processors()});
    }

    private static Outcome cpuBound(VirtualThreadsWorker.CpuBound observed) {
        long virtualMs = TimeUnit.NANOSECONDS.toMillis(observed.virtualNanos());
        long platformMs = TimeUnit.NANOSECONDS.toMillis(observed.platformNanos());
        double ratio = (double) observed.virtualNanos() / observed.platformNanos();
        String virtualText = formatMillis(virtualMs);
        String platformText = formatMillis(platformMs);
        String ratioText = formatDecimal(ratio);
        List<Calculation> calculations = List.of(
                text("virtual threads wall time", virtualText),
                text("platform pool (" + observed.processors() + " threads) wall time", platformText),
                decimal("virtual / platform time ratio (virtual threads do not make CPU work faster)", ratio));
        return new Outcome(calculations, new Object[] {virtualText, platformText, ratioText});
    }

    private static Outcome synchronizedPinning(VirtualThreadsWorker.Pinning observed) {
        boolean jep491 = observed.feature() >= VirtualThreadsWorker.JEP_491_FEATURE;
        long wallMs = TimeUnit.NANOSECONDS.toMillis(observed.wallNanos());
        String wallText = formatMillis(wallMs);
        List<Calculation> calculations = List.of(
                integer("java feature version", observed.feature()),
                integer(
                        "virtual threads (" + VirtualThreadsWorker.PIN_THREADS_PER_PROCESSOR + " x processors)",
                        observed.threads()),
                text("synchronized sleep wall time", wallText),
                bool("JEP 491 present (Java 24+)", jep491, jep491));
        return new Outcome(calculations, new Object[] {observed.feature(), observed.threads(), wallText});
    }

    private static String methodName(VirtualThreadsExperiment experiment) {
        return switch (experiment) {
            case BLOCKING_TASKS -> "blockingTasks";
            case CARRIER_THREADS -> "carrierThreads";
            case CPU_BOUND -> "cpuBound";
            case SYNCHRONIZED_PINNING -> "synchronizedPinning";
        };
    }

    private static Calculation text(String expression, String value) {
        return new Calculation(expression, "String", value, null, null);
    }

    private static Calculation integer(String expression, int value) {
        return new Calculation(expression, "Integer", String.valueOf(value), null, null);
    }

    private static Calculation decimal(String expression, double value) {
        return new Calculation(expression, "Double", formatDecimal(value), null, null);
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Boolean", actual, wanted, wanted.equals(actual));
    }

    private static String formatMillis(long millis) {
        return millis + " ms";
    }

    private static String formatDecimal(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }
}
