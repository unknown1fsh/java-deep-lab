package com.javadeeplab.jvm.memory.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.jvm.memory.dto.JvmMemoryResult;
import com.javadeeplab.jvm.memory.dto.JvmMemoryResult.Calculation;
import com.javadeeplab.jvm.memory.model.JvmMemoryExperiment;
import com.javadeeplab.jvm.memory.service.JvmMemoryService;
import com.javadeeplab.jvm.memory.service.impl.ChildJvmRunner.ChildRun;
import com.javadeeplab.jvm.memory.service.impl.WorkerOutputParser.Parsed;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment in an isolated child JVM through {@link ChildJvmRunner}, parses its output with
 * {@link WorkerOutputParser} and records two {@code OBSERVED} notes: one for the launch with the exact command line
 * (no environment variables), and one for the result with the observed facts in {@code data.calculations}. The
 * facts come from a real OS process that really ran out of memory or really garbage-collected.
 */
@Service
public class JvmMemoryServiceImpl implements JvmMemoryService {

    private static final String CLASS_NAME = ChildJvmRunner.class.getName();

    private final TraceRecorder recorder;
    private final ChildJvmRunner runner;

    public JvmMemoryServiceImpl(TraceRecorder recorder, ChildJvmRunner runner) {
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public JvmMemoryResult run(JvmMemoryExperiment experiment) {
        String slug = experiment.slug();
        String prefix = "jvm01." + slug;
        ChildRun run = runner.run(experiment.workerMode());
        Parsed parsed = WorkerOutputParser.parse(run.outputLines());
        List<Calculation> calculations = calculations(experiment, run, parsed);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();

        Map<String, Object> launchData = new LinkedHashMap<>();
        launchData.put("command", run.commandLine());
        launchData.put("exitCode", run.exitCode());
        launchData.put("timedOut", run.timedOut());
        launchData.put("durationMs", run.durationMs());
        recorder.record(TraceRecorder.event(
                        EventType.NOTE, Layer.SERVICE, TraceText.get("jvm01.launch.title", run.commandLine()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName("run")
                .inputSummary(run.commandLine())
                .durationMicros(run.durationMs() * 1000)
                .explanation(TraceText.get(prefix + ".launch.explanation"))
                .status(run.timedOut() ? TraceStatus.FAILED : TraceStatus.SUCCESS)
                .data(launchData));

        String explanation = TraceText.get(prefix + ".explanation");
        String title = TraceText.get(prefix + ".title", titleArguments(experiment, run, parsed));
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName("run")
                .outputSummary(run.commandLine())
                .explanation(explanation)
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(JvmMemoryServiceImpl::asMap).toList())));
        return new JvmMemoryResult(slug, calculations);
    }

    /** The rows of each experiment: what the child process really did, next to what the lab teaches. */
    private static List<Calculation> calculations(JvmMemoryExperiment experiment, ChildRun run, Parsed parsed) {
        return switch (experiment) {
            case HEAP_OOM ->
                List.of(
                        integer("child process exit code", run.exitCode(), 3),
                        text(
                                "OutOfMemoryError message",
                                parsed.oom() ? parsed.oomMessage() : "(no OOM printed)",
                                "Java heap space"),
                        integer("kept 1 MB arrays (allocated MB)", parsed.maxAllocatedMb(), null),
                        bool(
                                "allocated MB < 64 (-Xmx64m)",
                                parsed.maxAllocatedMb() > 0 && parsed.maxAllocatedMb() < 64,
                                true));
            case NO_LEAK ->
                List.of(
                        integer("child process exit code", run.exitCode(), 0),
                        integer("1 MB arrays allocated in total", parsed.maxAllocatedMb(), 256),
                        integer("GC pauses (Young + Full)", parsed.gcPauses(), null),
                        bool("GC pauses ≥ 1", parsed.gcPauses() >= 1, true),
                        decimal("total GC pause ms", parsed.totalPauseMs()));
            case GC_LOG ->
                List.of(
                        integer("child process exit code", run.exitCode(), 0),
                        bool("GC pauses ≥ 1", parsed.gcPauses() >= 1, true),
                        integer("GC pauses (Young + Full)", parsed.gcPauses(), null),
                        integer("Pause Young", parsed.youngPauses(), null),
                        integer("Pause Full", parsed.fullPauses(), null),
                        decimal("total GC pause ms", parsed.totalPauseMs()),
                        bool("total GC pause ms > 0", parsed.totalPauseMs() > 0, true));
        };
    }

    private static Object[] titleArguments(JvmMemoryExperiment experiment, ChildRun run, Parsed parsed) {
        return switch (experiment) {
            case HEAP_OOM -> new Object[] {parsed.maxAllocatedMb(), run.exitCode()};
            case NO_LEAK -> new Object[] {parsed.maxAllocatedMb(), parsed.gcPauses()};
            case GC_LOG -> new Object[] {parsed.gcPauses(), formatMillis(parsed.totalPauseMs())};
        };
    }

    private static Calculation integer(String expression, int value, Integer expected) {
        String actual = String.valueOf(value);
        String wanted = expected == null ? null : String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, wanted == null ? null : wanted.equals(actual));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Boolean", actual, wanted, wanted.equals(actual));
    }

    private static Calculation text(String expression, String value, String expected) {
        return new Calculation(expression, "String", value, expected, expected.equals(value));
    }

    private static Calculation decimal(String expression, double value) {
        return new Calculation(expression, "Double", formatMillis(value), null, null);
    }

    private static String formatMillis(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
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
