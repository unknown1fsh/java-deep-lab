package com.javadeeplab.background.scheduling.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Calculation;
import com.javadeeplab.background.scheduling.model.SchedulingExperiment;

class SchedulingExperimentRunnerTest {
    private final ScheduledTaskHolder holder = mock(ScheduledTaskHolder.class);
    private final DataSource dataSource = mock(DataSource.class);
    private final SchedulingExperimentRunner runner = new SchedulingExperimentRunner(holder, dataSource);

    @Test
    void reportsMissingRegistrationsWithoutInventingRows() {
        when(holder.getScheduledTasks()).thenReturn(Set.of());

        var result = runner.run(SchedulingExperiment.REGISTRY);

        assertThat(result.matrix().rows()).isEmpty();
        assertThat(result.calculations()).hasSize(3).allSatisfy(check -> {
            assertThat(check.value()).isEqualTo("Missing");
            assertThat(check.exact()).isFalse();
        });
    }

    @Test
    void computesNextPeriodicTimesFromScheduledStartOrCompletion() {
        var result = runner.run(SchedulingExperiment.RATE_VS_DELAY);

        assertThat(result.calculations())
                .allMatch(Calculation::exact)
                .extracting(Calculation::value)
                .containsExactly("2", "5", "4", "10", "6", "15");
    }

    @Test
    void rollsBackAndClosesBothConnectionsWhenTheLockQueryFails() throws SQLException {
        var a = mock(Connection.class);
        var b = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(a, b);
        when(a.prepareStatement(anyString())).thenThrow(new SQLException("Test query failure"));

        assertThatThrownBy(() -> runner.run(SchedulingExperiment.SINGLE_RUNNER))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(SQLException.class);

        verify(a).rollback();
        verify(b).rollback();
        verify(a).close();
        verify(b).close();
    }
}
