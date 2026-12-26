package com.javadeeplab.security.jwks.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.javadeeplab.security.jwks.dto.JwksLabResult;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Calculation;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Row;
import com.javadeeplab.security.jwks.model.JwksExperiment;

class JwksExperimentRunnerTest {
    private static final String ACCEPTED = "ACCEPTED";
    private static final String REJECTED = "REJECTED (BadJwtException)";
    private final JwksExperimentRunner runner = new JwksExperimentRunner();

    @Test
    void publishesPublicFieldsAndVerifiesWithMatchingKey() {
        var result = runner.run(JwksExperiment.PUBLIC_KEY_SET);

        assertThat(result.matrix().title()).isEqualTo("Published key fields");
        assertThat(result.matrix().rows())
                .containsExactly(
                        new Row("kty", List.of(true)),
                        new Row("kid", List.of(true)),
                        new Row("use", List.of(true)),
                        new Row("alg", List.of(true)),
                        new Row("n", List.of(true)),
                        new Row("e", List.of(true)),
                        new Row("d", List.of(false)),
                        new Row("p", List.of(false)),
                        new Row("q", List.of(false)),
                        new Row("dp", List.of(false)),
                        new Row("dq", List.of(false)),
                        new Row("qi", List.of(false)));
        assertValues(
                result, "true", "true", "true", "true", "true", "true", "false", "false", "false", "false", "false",
                "false", ACCEPTED, REJECTED);
    }

    @Test
    void verifiesBothKeysDuringOverlapAndRejectsOldKeyAfterRemoval() {
        var result = runner.run(JwksExperiment.ROTATION);

        assertThat(result.matrix().title()).isEqualTo("Key rotation decisions");
        assertThat(result.matrix().columns()).containsExactly("Old token (K1)", "New token (K2)");
        assertThat(result.matrix().rows())
                .extracting(Row::cells)
                .containsExactly(List.of(true, false), List.of(true, true), List.of(false, true), List.of(false, true));
        assertValues(result, ACCEPTED, REJECTED, ACCEPTED, ACCEPTED, REJECTED, ACCEPTED, REJECTED, ACCEPTED, "true");
    }

    @Test
    void refetchesForNewKeyAndBoundsUnknownKeyRefreshes() {
        var result = runner.run(JwksExperiment.JWKS_CACHE);

        assertThat(result.matrix().title()).isEqualTo("JWKS fetch counts");
        assertThat(result.matrix().rows())
                .extracting(Row::cells)
                .containsExactly(List.of(true), List.of(true), List.of(true));
        assertValues(result, "1", "1", "0", "3", ACCEPTED, "12", "12");
    }

    @Test
    void pinnedDecoderRejectsWrongAlgorithmUnsignedAndTamperedTokens() {
        var result = runner.run(JwksExperiment.ALGORITHM_CONFUSION);

        assertThat(result.matrix().title()).isEqualTo("Pinned decoder decisions");
        assertThat(result.matrix().rows())
                .extracting(Row::cells)
                .containsExactly(List.of(true), List.of(false), List.of(false), List.of(false));
        assertValues(result, ACCEPTED, REJECTED, REJECTED, REJECTED);
    }

    private static void assertValues(JwksLabResult result, String... values) {
        assertThat(result.calculations())
                .allMatch(Calculation::exact)
                .extracting(Calculation::value)
                .containsExactly(values);
    }
}
