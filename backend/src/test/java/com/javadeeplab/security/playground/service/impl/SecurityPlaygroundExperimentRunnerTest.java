package com.javadeeplab.security.playground.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Calculation;
import com.javadeeplab.security.playground.model.SecurityPlaygroundExperiment;
import com.javadeeplab.security.playground.service.impl.SecurityPlaygroundExperimentRunner.Scenario;

class SecurityPlaygroundExperimentRunnerTest {
    @ParameterizedTest
    @MethodSource("observedDecisions")
    void measuresRealDecisions(
            SecurityPlaygroundExperiment experiment, List<String> observedValues, List<Boolean> observedDecisions) {
        var scenarios = new SecurityPlaygroundExperimentRunner().run(experiment);
        var calculations = scenarios.stream().map(Scenario::calculation).toList();

        assertThat(scenarios).extracting(Scenario::observedDecision).containsExactlyElementsOf(observedDecisions);
        assertThat(calculations).extracting(Calculation::value).containsExactlyElementsOf(observedValues);
        assertThat(calculations).allMatch(Calculation::exact);
    }

    private static Stream<Arguments> observedDecisions() {
        return Stream.of(
                Arguments.of(
                        SecurityPlaygroundExperiment.JWT,
                        List.of(
                                "ACCEPTED",
                                "REJECTED (JwtValidationException)",
                                "REJECTED (BadJwtException)",
                                "REJECTED (BadJwtException)",
                                "REJECTED (JwtValidationException)"),
                        List.of(true, false, false, false, false)),
                Arguments.of(
                        SecurityPlaygroundExperiment.PASSWORD,
                        List.of("true", "false", "true", "true/false", "encode=IllegalArgumentException, matches=true"),
                        List.of(true, false, true, true, false)),
                Arguments.of(
                        SecurityPlaygroundExperiment.URL_MATCHING,
                        List.of("true", "false", "false", "match=false, firewall=RequestRejectedException", "false"),
                        List.of(true, false, false, false, false)),
                Arguments.of(
                        SecurityPlaygroundExperiment.CORS_CSRF,
                        List.of(
                                "ALLOWED (200, Access-Control-Allow-Origin=https://javadeeplab.dev)",
                                "REJECTED (403, Access-Control-Allow-Origin=absent)",
                                "ALLOWED (200, Access-Control-Allow-Origin=https://javadeeplab.dev)",
                                "REJECTED (403, Access-Control-Allow-Origin=absent)",
                                "true"),
                        List.of(true, false, true, false, true)));
    }
}
