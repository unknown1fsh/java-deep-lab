package com.javadeeplab.security.oidc.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** Refuses to start when the Keycloak lab is switched on together with a public or production profile. */
@Component
@ConditionalOnBooleanProperty("lab.keycloak.enabled")
public class KeycloakLabProfileGuard {
    static final Profiles FORBIDDEN = Profiles.of("public-demo | prod");

    public KeycloakLabProfileGuard(Environment environment) {
        check(environment);
    }

    static void check(Environment environment) {
        if (environment.acceptsProfiles(FORBIDDEN)) {
            throw new IllegalStateException(
                    "The Keycloak lab must never run with the public-demo or prod profile. Disable lab.keycloak.enabled.");
        }
    }
}
