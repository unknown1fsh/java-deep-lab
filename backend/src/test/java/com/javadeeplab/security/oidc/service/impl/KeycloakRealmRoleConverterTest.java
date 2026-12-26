package com.javadeeplab.security.oidc.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRealmRoleConverterTest {
    private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

    @Test
    void mapsRealmRolesAndIgnoresOtherClaimsAndInvalidEntries() {
        Jwt jwt = jwtBuilder()
                .claim("realm_access", Map.of("roles", List.of("lab-admin", "lab-viewer", "lab-admin", 7, " ")))
                .claim("resource_access", Map.of("client", Map.of("roles", List.of("other"))))
                .build();
        assertThat(converter.convert(jwt))
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_LAB_ADMIN", "ROLE_LAB_VIEWER");
    }

    @Test
    void absentOrMalformedRealmRolesGrantNothing() {
        assertThat(converter.convert(jwtBuilder().build())).isEmpty();
        assertThat(converter.convert(
                        jwtBuilder().claim("realm_access", "lab-admin").build()))
                .isEmpty();
        assertThat(converter.convert(jwtBuilder()
                        .claim("realm_access", Map.of("roles", "lab-admin"))
                        .build()))
                .isEmpty();
    }

    private static Jwt.Builder jwtBuilder() {
        return Jwt.withTokenValue("fixture").header("alg", "RS256").subject("demo");
    }
}
