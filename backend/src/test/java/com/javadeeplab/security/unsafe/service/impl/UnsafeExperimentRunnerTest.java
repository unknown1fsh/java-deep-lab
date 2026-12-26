package com.javadeeplab.security.unsafe.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Calculation;
import com.javadeeplab.security.unsafe.model.UnsafeExperiment;

/** The in-memory experiments need no database. */
class UnsafeExperimentRunnerTest {
    private final UnsafeExperimentRunner runner = new UnsafeExperimentRunner(null);

    @Test
    void entityBindingTakesTheRoleAndTheRecordDropsIt() throws Exception {
        var run = runner.run(UnsafeExperiment.MASS_ASSIGNMENT);
        assertThat(values(run.calculations())).containsExactly("false", "ADMIN", "USER", "mallory");
        assertThat(run.calculations()).allMatch(Calculation::exact);
    }

    @Test
    void plainResolveEscapesAndNormalizedContainmentRejects() throws Exception {
        var run = runner.run(UnsafeExperiment.PATH_TRAVERSAL);
        assertThat(values(run.calculations())).containsExactly("11", "false", "REJECTED", "true");
        assertThat(run.rows().get(0).cells()).containsExactly(true, true, true);
        assertThat(run.rows().get(1).cells()).containsExactly(false, false, true);
        try (var leftovers = java.nio.file.Files.list(java.nio.file.Path.of(System.getProperty("java.io.tmpdir")))) {
            assertThat(leftovers.filter(path -> path.getFileName().toString().startsWith("jdl-unsafe-lab-")))
                    .isEmpty();
        }
    }

    @Test
    void theInjectedSqlTextContainsTheTautology() {
        assertThat(UnsafeLabStore.unsafeSql(UnsafeExperimentRunner.INJECTION))
                .isEqualTo("SELECT username FROM lab_sec_unsafe_customer WHERE username = 'nobody' OR '1'='1'");
    }

    private static List<String> values(List<Calculation> calculations) {
        return calculations.stream().map(Calculation::value).toList();
    }
}
