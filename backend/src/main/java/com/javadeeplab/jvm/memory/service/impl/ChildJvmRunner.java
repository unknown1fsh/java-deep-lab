package com.javadeeplab.jvm.memory.service.impl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;

/**
 * Starts {@link MemoryWorker} in a separate JVM with a tiny heap, captures its output and reports the exit code and
 * wall time. The parent application never runs the leaking code itself: the child is another OS process with its
 * own 64 MB heap, so an {@link OutOfMemoryError} there cannot touch the server handling the request.
 *
 * <p>Isolation details:
 * <ul>
 *   <li>The worker's bytecode is copied from the classpath into a fresh temporary directory, so the child needs
 *       neither the Spring Boot fat jar nor the application classpath; the directory is deleted afterwards.</li>
 *   <li>{@code JAVA_TOOL_OPTIONS}, {@code JDK_JAVA_OPTIONS} and {@code _JAVA_OPTIONS} are removed from the
 *       child's environment. The production image sets {@code JAVA_TOOL_OPTIONS=-Xmx256m ... -XX:+ExitOnOutOfMemoryError},
 *       which would give the child the wrong heap and kill it before it could report its OOM.</li>
 *   <li>A single {@link Semaphore} allows only one child JVM at a time across the whole application; a second
 *       request is refused with HTTP 409 instead of doubling the memory footprint of the host.</li>
 *   <li>The child gets 20 seconds and a capped output buffer; a hung process is destroyed forcibly.</li>
 * </ul>
 */
@Component
public class ChildJvmRunner {

    private static final Logger log = LoggerFactory.getLogger(ChildJvmRunner.class);

    static final String WORKER_CLASS = "com.javadeeplab.jvm.memory.service.impl.MemoryWorker";
    static final String WORKER_RESOURCE = "/com/javadeeplab/jvm/memory/service/impl/MemoryWorker.class";
    static final String WORKER_PACKAGE_PATH = "com/javadeeplab/jvm/memory/service/impl/";

    /** The child's whole memory budget: heap, metaspace, code cache and thread stacks are all bounded. */
    static final List<String> JVM_FLAGS = List.of(
            "-Xmx64m",
            "-Xms16m",
            "-XX:+UseSerialGC",
            "-XX:MaxMetaspaceSize=32m",
            "-XX:ReservedCodeCacheSize=16m",
            "-Xss256k",
            "-XX:TieredStopAtLevel=1",
            "-XX:CICompilerCount=1",
            "-Xlog:gc:stdout");

    /** Option variables inherited from the production image that would change the child JVM's heap or exit behaviour. */
    static final List<String> INHERITED_OPTION_VARIABLES =
            List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS");

    static final long TIMEOUT_SECONDS = 20;
    static final int MAX_STORED_LINES = 400;
    static final int MAX_LINE_LENGTH = 400;

    private final Semaphore slot = new Semaphore(1);

    /**
     * What one child JVM run produced.
     *
     * @param mode the worker mode that ran: {@code leak}, {@code no-leak} or {@code gc-log}
     * @param command the exact command line that was launched, without environment variables
     * @param exitCode the process exit code, or {@code -1} when the process was still alive at the end
     * @param timedOut true when the child was destroyed after {@link #TIMEOUT_SECONDS} seconds
     * @param durationMs wall time of the run in milliseconds
     * @param outputLines captured stdout and stderr (merged), at most the last {@link #MAX_STORED_LINES} lines
     */
    public record ChildRun(
            String mode,
            List<String> command,
            int exitCode,
            boolean timedOut,
            long durationMs,
            List<String> outputLines) {

        /** The command as one line for display; two arguments are kept apart so the copy is exact. */
        public String commandLine() {
            return command.stream()
                    .map(ChildJvmRunner::quoteIfNeeded)
                    .reduce((a, b) -> a + " " + b)
                    .orElse("");
        }
    }

    /**
     * Runs the worker in a fresh child JVM. Throws {@link BusinessException} with
     * {@link ErrorCode#JVM_LAB_BUSY} (HTTP 409) when another child is still running.
     */
    public ChildRun run(String mode) {
        if (!acquireSlot()) {
            throw new BusinessException(
                    ErrorCode.JVM_LAB_BUSY, "Another isolated JVM experiment is still running; retry in a moment");
        }
        Path workerDir = null;
        try {
            workerDir = copyWorker();
            ProcessBuilder builder = processBuilder(javaExecutable(), workerDir, mode);
            builder.directory(workerDir.toFile());
            List<String> command = List.copyOf(builder.command());
            long startedNanos = System.nanoTime();
            Process process = builder.start();
            List<String> lines = Collections.synchronizedList(new ArrayList<>());
            Thread reader = new Thread(() -> readOutput(process.getInputStream(), lines), "jvm-lab-output-reader");
            reader.setDaemon(true);
            reader.start();
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
            reader.join(TimeUnit.SECONDS.toMillis(5));
            if (reader.isAlive()) {
                reader.interrupt();
            }
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
            int exitCode = process.isAlive() ? -1 : process.exitValue();
            List<String> snapshot;
            synchronized (lines) {
                snapshot = List.copyOf(lines);
            }
            return new ChildRun(mode, command, exitCode, !finished, durationMs, snapshot);
        } catch (IOException e) {
            throw new IllegalStateException("Could not run the isolated JVM worker", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the isolated JVM worker", e);
        } finally {
            deleteQuietly(workerDir);
            releaseSlot();
        }
    }

    /** Takes the single child-JVM slot without waiting. Package-private so tests can hold it. */
    boolean acquireSlot() {
        return slot.tryAcquire();
    }

    /** Frees the child-JVM slot. Package-private so tests can release a slot they took. */
    void releaseSlot() {
        slot.release();
    }

    /** Builds the child's command from this process's environment; see the overload. */
    static ProcessBuilder processBuilder(String javaExecutable, Path workerDir, String mode) {
        return processBuilder(javaExecutable, workerDir, mode, System.getenv());
    }

    /**
     * Builds the child's command, merges stderr into stdout and gives it {@code inheritedEnvironment} without the
     * JVM option variables. Taking the environment as an argument lets a test prove the wiring with the production
     * image's {@code JAVA_TOOL_OPTIONS} even on a machine that does not set it.
     */
    static ProcessBuilder processBuilder(
            String javaExecutable, Path workerDir, String mode, Map<String, String> inheritedEnvironment) {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable);
        command.addAll(JVM_FLAGS);
        command.add("-cp");
        command.add(workerDir.toString());
        command.add(WORKER_CLASS);
        command.add(mode);
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.clear();
        environment.putAll(inheritedEnvironment);
        sanitizeEnvironment(environment);
        return builder;
    }

    /** Removes the option variables a parent image may export; the child must run with only {@link #JVM_FLAGS}. */
    static void sanitizeEnvironment(Map<String, String> environment) {
        for (String variable : INHERITED_OPTION_VARIABLES) {
            environment.remove(variable);
        }
    }

    /** The java launcher of the JVM running this code, so the child always matches the parent's version. */
    static String javaExecutable() {
        return ProcessHandle.current().info().command().orElseGet(ChildJvmRunner::javaFromHome);
    }

    private static String javaFromHome() {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        Path windowsLauncher = bin.resolve("java.exe");
        return Files.exists(windowsLauncher)
                ? windowsLauncher.toString()
                : bin.resolve("java").toString();
    }

    /** Copies the worker's single class file from the classpath into a fresh temporary directory. */
    private static Path copyWorker() {
        Path dir = null;
        try {
            dir = Files.createTempDirectory("jvm-lab-worker-");
            Path target = dir.resolve(WORKER_PACKAGE_PATH + "MemoryWorker.class");
            Files.createDirectories(target.getParent());
            try (InputStream in = ChildJvmRunner.class.getResourceAsStream(WORKER_RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("Worker bytecode not found on the classpath: " + WORKER_RESOURCE);
                }
                Files.copy(in, target);
            }
            return dir;
        } catch (IOException e) {
            deleteQuietly(dir);
            throw new IllegalStateException("Could not prepare the isolated JVM worker directory", e);
        } catch (RuntimeException e) {
            deleteQuietly(dir);
            throw e;
        }
    }

    /** Reads the merged output line by line, keeping only the last {@link #MAX_STORED_LINES} capped lines. */
    private static void readOutput(InputStream stream, List<String> lines) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String capped = line.length() > MAX_LINE_LENGTH ? line.substring(0, MAX_LINE_LENGTH) : line;
                synchronized (lines) {
                    if (lines.size() == MAX_STORED_LINES) {
                        lines.remove(0);
                    }
                    lines.add(capped);
                }
            }
        } catch (IOException e) {
            // The stream closed because the process exited or was destroyed; whatever was read stays in lines.
        }
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.debug("Could not delete {}", path, e);
                }
            });
        } catch (IOException e) {
            log.debug("Could not clean the isolated JVM worker directory {}", dir, e);
        }
    }

    private static String quoteIfNeeded(String argument) {
        return argument.contains(" ") ? "\"" + argument + "\"" : argument;
    }
}
