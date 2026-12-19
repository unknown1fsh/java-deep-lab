package com.javadeeplab.identity.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code lab.security.*}. The JWT secret comes from the environment ({@code LAB_JWT_SECRET}); it is never
 * committed. The demo password is a synthetic, local-only education credential.
 */
@ConfigurationProperties(prefix = "lab.security")
public record IdentityProperties(
        String jwtSecret,
        @DefaultValue("java-deep-lab") String issuer,
        @DefaultValue("15m") Duration accessTokenTtl,
        @DefaultValue("http://localhost:5173") List<String> corsAllowedOrigins,
        @DefaultValue Demo demo) {

    public record Demo(
            @DefaultValue("false") boolean enabled,
            String password,

            @DefaultValue({"admin", "manager", "customer", "auditor", "locked.user"})
            List<String> usernames) {}
}
