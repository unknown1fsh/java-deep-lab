package com.javadeeplab.jvm.memory.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;

class ChildJvmRunnerTest {

    @Test
    void commandBoundsTheChildHeapAndRunsTheWorkerFromTheTemporaryDirectory() {
        ProcessBuilder builder = ChildJvmRunner.processBuilder("java", Path.of("/tmp/jvm-lab-worker"), "leak");

        List<String> command = builder.command();
        assertThat(command.getFirst()).isEqualTo("java");
        assertThat(command)
                .contains(
                        "-Xmx64m",
                        "-Xms16m",
                        "-XX:+UseSerialGC",
                        "-XX:MaxMetaspaceSize=32m",
                        "-XX:ReservedCodeCacheSize=16m",
                        "-Xss256k",
                        "-XX:TieredStopAtLevel=1",
                        "-XX:CICompilerCount=1",
                        "-Xlog:gc:stdout");
        assertThat(command)
                .containsSubsequence("-cp", Path.of("/tmp/jvm-lab-worker").toString())
                .endsWith(
                        "-cp",
                        Path.of("/tmp/jvm-lab-worker").toString(),
                        "com.javadeeplab.jvm.memory.service.impl.MemoryWorker",
                        "leak");
        assertThat(command).doesNotContain("-Xmx256m", "-XX:+ExitOnOutOfMemoryError");
        assertThat(builder.redirectErrorStream()).isTrue();
    }

    @Test
    void environmentOmitsInheritedJvmOptionVariablesFromTheBuiltBuilder() {
        // The production image's variables, set here so the test proves the wiring on any machine.
        Map<String, String> inherited = Map.of(
                "JAVA_TOOL_OPTIONS", "-Xmx256m -XX:+ExitOnOutOfMemoryError",
                "JDK_JAVA_OPTIONS", "-Xmx512m",
                "_JAVA_OPTIONS", "-Xmx128m",
                "PATH", "/usr/bin");

        ProcessBuilder builder =
                ChildJvmRunner.processBuilder("java", Path.of("/tmp/jvm-lab-worker"), "no-leak", inherited);

        assertThat(builder.environment())
                .doesNotContainKeys("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")
                .containsEntry("PATH", "/usr/bin");
    }

    @Test
    void sanitizeRemovesTheThreeInheritedOptionVariablesAndKeepsTheRest() {
        Map<String, String> environment = new HashMap<>();
        environment.put("JAVA_TOOL_OPTIONS", "-Xmx256m -XX:+ExitOnOutOfMemoryError");
        environment.put("JDK_JAVA_OPTIONS", "-Xmx512m");
        environment.put("_JAVA_OPTIONS", "-Xmx128m");
        environment.put("PATH", "/usr/bin");

        ChildJvmRunner.sanitizeEnvironment(environment);

        assertThat(environment)
                .doesNotContainKeys("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")
                .containsEntry("PATH", "/usr/bin");
    }

    @Test
    void onlyOneChildSlotCanBeTakenAtATime() {
        ChildJvmRunner runner = new ChildJvmRunner();

        assertThat(runner.acquireSlot()).isTrue();
        assertThat(runner.acquireSlot()).isFalse();
        try {
            assertThatThrownBy(() -> runner.run("leak"))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("still running")
                    .extracting(ex -> ((BusinessException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.JVM_LAB_BUSY);
            assertThat(ErrorCode.JVM_LAB_BUSY.status().value()).isEqualTo(409);
        } finally {
            runner.releaseSlot();
        }
        assertThat(runner.acquireSlot()).isTrue();
        runner.releaseSlot();
    }
}
