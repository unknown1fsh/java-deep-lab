package com.javadeeplab.security.unsafe.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class UnsafeLabProfileGuardTest {
    @ParameterizedTest
    @ValueSource(strings = {"public-demo", "prod"})
    void refusesPublicAndProductionProfiles(String profile) {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("unsafe-lab", profile);
        assertThatThrownBy(() -> UnsafeLabProfileGuard.check(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unsafe lab");
    }

    @ParameterizedTest
    @ValueSource(strings = {"education", "test"})
    void allowsLocalProfiles(String profile) {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("unsafe-lab", profile);
        assertThatCode(() -> UnsafeLabProfileGuard.check(environment)).doesNotThrowAnyException();
    }
}
