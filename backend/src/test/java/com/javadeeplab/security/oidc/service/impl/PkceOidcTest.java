package com.javadeeplab.security.oidc.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PkceOidcTest {
    @Test
    void s256ReproducesRfc7636AppendixB() {
        assertThat(OidcExperimentRunner.s256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
                .isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }

    @Test
    void freshVerifiersUseTheAllowedCharactersAndLength() {
        String first = OidcExperimentRunner.randomVerifier();
        assertThat(first).matches("[A-Za-z0-9._~-]{43,128}");
        assertThat(OidcExperimentRunner.randomVerifier())
                .matches("[A-Za-z0-9._~-]{43,128}")
                .isNotEqualTo(first);
    }
}
