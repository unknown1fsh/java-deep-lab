package com.javadeeplab.security.oidc.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class KeycloakLabProfileGuardTest {
    @ParameterizedTest
    @ValueSource(strings = {"public-demo", "prod"})
    void refusesPublicAndProductionProfiles(String profile) {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("keycloak", profile);
        assertThatThrownBy(() -> KeycloakLabProfileGuard.check(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Keycloak lab");
    }

    @ParameterizedTest
    @ValueSource(strings = {"education", "test"})
    void allowsLocalProfiles(String profile) {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("keycloak", profile);
        assertThatCode(() -> KeycloakLabProfileGuard.check(environment)).doesNotThrowAnyException();
    }
}
