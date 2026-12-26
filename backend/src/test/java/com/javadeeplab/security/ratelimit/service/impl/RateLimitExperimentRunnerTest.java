package com.javadeeplab.security.ratelimit.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Calculation;
import com.javadeeplab.security.ratelimit.model.RateLimitExperiment;
import com.javadeeplab.security.ratelimit.service.impl.RateLimitExperimentRunner.Scenario;

class RateLimitExperimentRunnerTest {
    @ParameterizedTest
    @MethodSource("observedDecisions")
    void measuresRealDecisionsWithFreshState(
            RateLimitExperiment experiment, List<String> observedValues, List<Boolean> observedDecisions) {
        var runner = new RateLimitExperimentRunner();
        var result = runner.run(experiment);

        assertThat(result.scenarios())
                .extracting(Scenario::observedDecision)
                .containsExactlyElementsOf(observedDecisions);
        assertThat(result.calculations()).extracting(Calculation::value).containsExactlyElementsOf(observedValues);
        assertThat(result.calculations()).allMatch(Calculation::exact);
        assertThat(runner.run(experiment)).isEqualTo(result);
    }

    private static Stream<Arguments> observedDecisions() {
        String invalid = "BadCredentialsException";
        String limited = "429, Retry-After: 1";
        String neitherBlocked = "Per-user blocked=false, per-IP blocked=false";
        String ipBlocked = "Per-user blocked=false, per-IP blocked=true";
        return Stream.of(
                Arguments.of(
                        RateLimitExperiment.LOCKOUT,
                        List.of(invalid, invalid, invalid, invalid, invalid, "LockedException", "AUTHENTICATED", "0"),
                        List.of(false, false, false, false, false, false, true)),
                Arguments.of(
                        RateLimitExperiment.TOKEN_BUCKET,
                        List.of(
                                "200", "200", "200", "200", "200", limited, limited, "200", "200", limited, "5", "2",
                                "2", "1"),
                        List.of(true, true, true, true, true, false, false, true, true, false)),
                Arguments.of(
                        RateLimitExperiment.DISTRIBUTED,
                        List.of(
                                neitherBlocked,
                                neitherBlocked,
                                neitherBlocked,
                                neitherBlocked,
                                neitherBlocked,
                                ipBlocked,
                                ipBlocked,
                                ipBlocked,
                                ipBlocked,
                                ipBlocked,
                                "0",
                                "5",
                                "6"),
                        List.of(true, true, true, true, true, false, false, false, false, false)),
                Arguments.of(
                        RateLimitExperiment.USER_ENUMERATION,
                        List.of(invalid, invalid, "true", "1", "1"),
                        List.of(false, false)));
    }
}
