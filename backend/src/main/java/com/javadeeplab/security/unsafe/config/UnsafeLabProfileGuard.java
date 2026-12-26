package com.javadeeplab.security.unsafe.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** Refuses to start when the unsafe lab is switched on together with a public or production profile. */
@Component
@ConditionalOnBooleanProperty("lab.unsafe-lab.enabled")
public class UnsafeLabProfileGuard {
    static final Profiles FORBIDDEN = Profiles.of("public-demo | prod");

    public UnsafeLabProfileGuard(Environment environment) {
        check(environment);
    }

    static void check(Environment environment) {
        if (environment.acceptsProfiles(FORBIDDEN)) {
            throw new IllegalStateException(
                    "The unsafe lab must never run with the public-demo or prod profile. Remove unsafe-lab.");
        }
    }
}
