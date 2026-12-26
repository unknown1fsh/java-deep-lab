package com.javadeeplab.security.playground.service.impl;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.StrictHttpFirewall;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.DefaultCorsProcessor;

import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Calculation;
import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Row;
import com.javadeeplab.security.playground.model.SecurityPlaygroundExperiment;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

final class SecurityPlaygroundExperimentRunner {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ISSUER = "https://lab.javadeeplab.dev";
    private static final String ALLOWED_ORIGIN = "https://javadeeplab.dev";
    private static final String DEMO_PASSWORD = "correct-horse";

    List<Scenario> run(SecurityPlaygroundExperiment experiment) {
        return switch (experiment) {
            case JWT -> jwt();
            case PASSWORD -> password();
            case URL_MATCHING -> urlMatching();
            case CORS_CSRF -> corsCsrf();
        };
    }

    private static List<Scenario> jwt() {
        SecretKey key = jwtKey();
        var decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));

        Instant now = Instant.now();
        var validClaims = claims(ISSUER, now, now.plusSeconds(300));
        var expiredClaims = claims(ISSUER, now.minusSeconds(600), now.minusSeconds(300));
        var wrongIssuerClaims = claims("https://other.example", now, now.plusSeconds(300));
        return List.of(
                decode("Valid HS256 token", decoder, sign(validClaims, key), "ACCEPTED"),
                decode("Expired token", decoder, sign(expiredClaims, key), "REJECTED (JwtValidationException)"),
                decode(
                        "Token signed with another key",
                        decoder,
                        sign(validClaims, jwtKey()),
                        "REJECTED (BadJwtException)"),
                decode("Unsigned token", decoder, new PlainJWT(validClaims).serialize(), "REJECTED (BadJwtException)"),
                decode(
                        "Token with wrong issuer",
                        decoder,
                        sign(wrongIssuerClaims, key),
                        "REJECTED (JwtValidationException)"));
    }

    private static SecretKey jwtKey() {
        byte[] key = new byte[32];
        RANDOM.nextBytes(key);
        return new SecretKeySpec(key, "HmacSHA256");
    }

    private static JWTClaimsSet claims(String issuer, Instant issuedAt, Instant expiresAt) {
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject("playground")
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build();
    }

    private static String sign(JWTClaimsSet claims, SecretKey key) {
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            token.sign(new MACSigner(key.getEncoded()));
            return token.serialize();
        } catch (JOSEException failure) {
            throw new IllegalStateException("Could not sign playground token", failure);
        }
    }

    private static Scenario decode(String label, NimbusJwtDecoder decoder, String token, String expected) {
        try {
            decoder.decode(token);
            return new Scenario(label, expected.equals("ACCEPTED"), true, expected, "ACCEPTED");
        } catch (JwtException failure) {
            return new Scenario(
                    label,
                    expected.equals("ACCEPTED"),
                    false,
                    expected,
                    "REJECTED (" + failure.getClass().getSimpleName() + ")");
        }
    }

    private static List<Scenario> password() {
        var delegating = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        var bcrypt = new BCryptPasswordEncoder();
        String hash = delegating.encode(DEMO_PASSWORD);
        boolean upgradeNoop = delegating.upgradeEncoding("{noop}secret");
        boolean upgradeBcrypt = delegating.upgradeEncoding(hash);
        return List.of(
                bool("BCrypt matches the right password", true, delegating.matches(DEMO_PASSWORD, hash)),
                bool("BCrypt matches the wrong password", false, delegating.matches("wrong-horse", hash)),
                bool(
                        "Delegating encoder matches a {noop} password",
                        true,
                        delegating.matches("secret", "{noop}secret")),
                new Scenario(
                        "Upgrade {noop} / fresh bcrypt",
                        true,
                        upgradeNoop && !upgradeBcrypt,
                        "true/false",
                        upgradeNoop + "/" + upgradeBcrypt),
                longPassword(bcrypt));
    }

    private static Scenario longPassword(BCryptPasswordEncoder bcrypt) {
        String boundary = "a".repeat(72);
        String longPassword = boundary + "b";
        String hash = bcrypt.encode(boundary);
        boolean matches = bcrypt.matches(longPassword, hash);
        String expected = "encode=IllegalArgumentException, matches=true";
        try {
            bcrypt.encode(longPassword);
            return new Scenario(
                    "BCrypt encodes a 73-byte password", false, true, expected, "encode=accepted, matches=" + matches);
        } catch (IllegalArgumentException failure) {
            return new Scenario(
                    "BCrypt encodes a 73-byte password",
                    false,
                    false,
                    expected,
                    "encode=" + failure.getClass().getSimpleName() + ", matches=" + matches);
        }
    }

    private static List<Scenario> urlMatching() {
        var builder = PathPatternRequestMatcher.withDefaults();
        var admin = builder.matcher("/api/admin/**");
        var encoded = PlaygroundServletExchange.request("GET", "/api/public/..%2Fadmin", new HttpHeaders());
        boolean encodedMatches = admin.matches(encoded);
        String firewall;
        try {
            new StrictHttpFirewall().getFirewalledRequest(encoded);
            firewall = "accepted";
        } catch (RequestRejectedException failure) {
            firewall = failure.getClass().getSimpleName();
        }
        return List.of(
                bool("/api/admin/** matches /api/admin/users", true, admin.matches(get("/api/admin/users"))),
                bool(
                        "/api/admin matches /api/admin/",
                        false,
                        builder.matcher("/api/admin").matches(get("/api/admin/"))),
                bool("/api/admin/** matches /API/admin/users", false, admin.matches(get("/API/admin/users"))),
                new Scenario(
                        "Matcher and firewall on an encoded path",
                        false,
                        encodedMatches,
                        "match=false, firewall=RequestRejectedException",
                        "match=" + encodedMatches + ", firewall=" + firewall),
                bool(
                        "POST /api/admin/** matches GET",
                        false,
                        builder.matcher(HttpMethod.POST, "/api/admin/**").matches(get("/api/admin/users"))));
    }

    private static jakarta.servlet.http.HttpServletRequest get(String path) {
        return PlaygroundServletExchange.request("GET", path, new HttpHeaders());
    }

    private static List<Scenario> corsCsrf() {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(ALLOWED_ORIGIN));
        config.setAllowedMethods(List.of("GET", "POST"));
        var processor = new DefaultCorsProcessor();
        var csrfToken = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "demo-expected");
        boolean mismatch = !MessageDigest.isEqual(csrfToken.getToken().getBytes(UTF_8), "demo-wrong".getBytes(UTF_8));
        return List.of(
                cors("Simple GET from allowed origin", processor, config, ALLOWED_ORIGIN, null, true),
                cors("Simple GET from another origin", processor, config, "https://other.example", null, false),
                cors("Preflight for POST", processor, config, ALLOWED_ORIGIN, "POST", true),
                cors("Preflight for DELETE", processor, config, ALLOWED_ORIGIN, "DELETE", false),
                bool("Wrong CSRF token detected", true, mismatch));
    }

    private static Scenario cors(
            String label,
            DefaultCorsProcessor processor,
            CorsConfiguration config,
            String origin,
            String preflightMethod,
            boolean expected) {
        var headers = new HttpHeaders();
        headers.setOrigin(origin);
        String method = preflightMethod == null ? "GET" : "OPTIONS";
        if (preflightMethod != null) {
            headers.setAccessControlRequestMethod(HttpMethod.valueOf(preflightMethod));
        }
        var request = PlaygroundServletExchange.request(method, "/api/demo", headers);
        var response = new PlaygroundServletExchange.Response();
        try {
            boolean allowed = processor.processRequest(config, request, response.servletResponse());
            String actual =
                    corsValue(allowed, response.status(), response.headers().getAccessControlAllowOrigin());
            String expectedValue = expected ? corsValue(true, 200, origin) : corsValue(false, 403, null);
            return new Scenario(label, expected, allowed, expectedValue, actual);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not process playground CORS request", failure);
        }
    }

    private static String corsValue(boolean allowed, int status, String allowOrigin) {
        return (allowed ? "ALLOWED" : "REJECTED") + " (" + status + ", Access-Control-Allow-Origin="
                + (allowOrigin == null ? "absent" : allowOrigin) + ")";
    }

    private static Scenario bool(String label, boolean expected, boolean observed) {
        return new Scenario(label, expected, observed, expected, observed);
    }

    record Scenario(
            String label, boolean expectedDecision, boolean observedDecision, Object expected, Object observed) {
        Row matrixRow() {
            return new Row(label, List.of(expectedDecision, observedDecision, expectedDecision == observedDecision));
        }

        Calculation calculation() {
            return new Calculation(
                    label,
                    expected.getClass().getSimpleName(),
                    observed.toString(),
                    expected.toString(),
                    expected.equals(observed));
        }
    }
}
