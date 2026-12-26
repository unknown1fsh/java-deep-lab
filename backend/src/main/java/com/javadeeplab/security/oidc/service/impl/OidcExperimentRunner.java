package com.javadeeplab.security.oidc.service.impl;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.access.expression.ExpressionUtils;
import org.springframework.security.access.expression.SecurityExpressionRoot;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import com.javadeeplab.security.oidc.dto.OidcLabResult.Calculation;
import com.javadeeplab.security.oidc.dto.OidcLabResult.Row;
import com.javadeeplab.security.oidc.model.OidcExperiment;
import com.javadeeplab.trace.service.TraceText;

import tools.jackson.databind.JsonNode;

final class OidcExperimentRunner {
    private static final String RFC_VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String RFC_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final Pattern VERIFIER = Pattern.compile("[A-Za-z0-9._~-]{43,128}");
    private static final Base64.Encoder BASE64URL = Base64.getUrlEncoder().withoutPadding();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ADMIN = "hasRole('LAB_ADMIN')";
    private static final String VIEWER = "hasRole('LAB_VIEWER')";
    private static final SpelExpressionParser EXPRESSIONS = new SpelExpressionParser();

    private final KeycloakLabClient keycloak;
    private final JwtAuthenticationConverter authentication = new JwtAuthenticationConverter();

    OidcExperimentRunner(KeycloakLabClient keycloak) {
        this.keycloak = keycloak;
        authentication.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
    }

    Run run(OidcExperiment experiment) {
        try {
            return switch (experiment) {
                case DISCOVERY -> discovery();
                case CLIENT_CREDENTIALS -> clientCredentials();
                case ROLE_MAPPING -> roleMapping();
                case PKCE -> pkce();
            };
        } catch (JwtException failure) {
            throw new KeycloakLabClient.Unavailable();
        }
    }

    private Run discovery() {
        var document = keycloak.discovery();
        return checks(List.of(
                check(TraceText.get("sec07.issuer.matches"), keycloak.issuerMatches(document), true),
                check("jwks_uri", !document.path("jwks_uri").asText("").isBlank(), true),
                check(
                        "grant_types_supported contains client_credentials",
                        contains(document.path("grant_types_supported"), "client_credentials"),
                        true),
                check(
                        "code_challenge_methods_supported contains S256",
                        contains(document.path("code_challenge_methods_supported"), "S256"),
                        true)));
    }

    private static boolean contains(JsonNode array, String value) {
        if (!array.isArray()) {
            return false;
        }
        for (JsonNode item : array) {
            if (value.equals(item.asText())) {
                return true;
            }
        }
        return false;
    }

    private Run clientCredentials() {
        var discovery = keycloak.discovery();
        var decoder = keycloak.decoder(discovery);
        String token = keycloak.serviceToken(discovery);
        var jwt = decoder.decode(token);
        String masked = token.substring(0, 6) + "…";
        return checks(List.of(
                check(TraceText.get("sec07.decoded"), true, true),
                check("iss", jwt.getIssuer().toString(), keycloak.issuer()),
                check("azp", jwt.getClaims().get("azp"), keycloak.clientId()),
                check("alg", jwt.getHeaders().get("alg"), "RS256"),
                new Calculation(
                        TraceText.get("sec07.masked"),
                        "String",
                        masked,
                        TraceText.get("sec07.masked.expected"),
                        masked.matches("[A-Za-z0-9_-]{6}…"))));
    }

    private Run roleMapping() {
        var discovery = keycloak.discovery();
        var decoder = keycloak.decoder(discovery);
        var calculations = new ArrayList<Calculation>();
        // Fake users and passwords from the imported local realm.
        Row alice = roleRow(discovery, decoder, "alice", "fake-dev-alice-password", true, false, calculations);
        Row bob = roleRow(discovery, decoder, "bob", "fake-dev-bob-password", false, true, calculations);
        return new Run(TraceText.get("sec07.user"), List.of(ADMIN, VIEWER), List.of(alice, bob), calculations);
    }

    private Row roleRow(
            JsonNode discovery,
            JwtDecoder decoder,
            String user,
            String password,
            boolean expectedAdmin,
            boolean expectedViewer,
            List<Calculation> calculations) {
        var principal = authentication.convert(decoder.decode(keycloak.userToken(discovery, user, password)));
        var context = new StandardEvaluationContext(new SecurityExpressionRoot(principal) {});
        boolean admin = ExpressionUtils.evaluateAsBoolean(EXPRESSIONS.parseExpression(ADMIN), context);
        boolean viewer = ExpressionUtils.evaluateAsBoolean(EXPRESSIONS.parseExpression(VIEWER), context);
        calculations.add(check(user + " " + ADMIN, admin, expectedAdmin));
        calculations.add(check(user + " " + VIEWER, viewer, expectedViewer));
        return new Row(user, List.of(admin, viewer));
    }

    private static Run pkce() {
        String verifier = randomVerifier();
        return checks(List.of(
                check("BASE64URL(SHA-256(ASCII(code_verifier)))", s256(RFC_VERIFIER), RFC_CHALLENGE),
                check(
                        TraceText.get("sec07.verifier.length"),
                        verifier.length() >= 43 && verifier.length() <= 128,
                        true),
                check(
                        TraceText.get("sec07.verifier.characters"),
                        VERIFIER.matcher(verifier).matches(),
                        true)));
    }

    static String s256(String verifier) {
        try {
            return BASE64URL.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(US_ASCII)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", failure);
        }
    }

    static String randomVerifier() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return BASE64URL.encodeToString(bytes);
    }

    private static Run checks(List<Calculation> calculations) {
        return new Run(
                TraceText.get("sec07.check"),
                List.of(TraceText.get("sec07.match")),
                calculations.stream()
                        .map(check -> new Row(check.expression(), List.of(check.exact())))
                        .toList(),
                calculations);
    }

    private static Calculation check(String expression, Object observed, Object expected) {
        return new Calculation(
                expression,
                expected.getClass().getSimpleName(),
                String.valueOf(observed),
                expected.toString(),
                expected.equals(observed));
    }

    record Run(String rowHeader, List<String> columns, List<Row> rows, List<Calculation> calculations) {}
}
