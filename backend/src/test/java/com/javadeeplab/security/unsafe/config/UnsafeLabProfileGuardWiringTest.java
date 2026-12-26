package com.javadeeplab.security.unsafe.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The guard really is a bean that runs at startup, and only when the unsafe lab is switched on. */
class UnsafeLabProfileGuardWiringTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(UnsafeLabProfileGuard.class);

    @Test
    void startupFailsWhenTheUnsafeLabMeetsThePublicDemo() {
        runner.withPropertyValues("lab.unsafe-lab.enabled=true")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("public-demo", "unsafe-lab"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause().hasMessageContaining("unsafe lab");
                });
    }

    @Test
    void startupFailsWhenTheUnsafeLabMeetsProduction() {
        runner.withPropertyValues("lab.unsafe-lab.enabled=true")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void theGuardRunsForALocalUnsafeLab() {
        runner.withPropertyValues("lab.unsafe-lab.enabled=true")
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("education", "unsafe-lab"))
                .run(context -> assertThat(context).hasSingleBean(UnsafeLabProfileGuard.class));
    }

    @Test
    void withoutThePropertyThereIsNoGuardAndNoUnsafeLab() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("public-demo"))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(UnsafeLabProfileGuard.class));
    }
}
