package com.javadeeplab.security.oidc.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The guard really is a bean that runs at startup, and only when the Keycloak lab is switched on. */
class KeycloakLabProfileGuardWiringTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(KeycloakLabProfileGuard.class);

    @Test
    void startupFailsWhenTheKeycloakLabMeetsThePublicDemo() {
        runner.withPropertyValues("lab.keycloak.enabled=true")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("public-demo", "keycloak"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause().hasMessageContaining("Keycloak lab");
                });
    }

    @Test
    void startupFailsWhenTheKeycloakLabMeetsProduction() {
        runner.withPropertyValues("lab.keycloak.enabled=true")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void theGuardRunsForALocalKeycloakLab() {
        runner.withPropertyValues("lab.keycloak.enabled=true")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("education", "keycloak"))
                .run(context -> assertThat(context).hasSingleBean(KeycloakLabProfileGuard.class));
    }

    @Test
    void withoutThePropertyThereIsNoGuardAndNoKeycloakLab() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("public-demo"))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(KeycloakLabProfileGuard.class));
    }
}
