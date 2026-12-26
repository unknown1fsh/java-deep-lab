package com.javadeeplab.security.jwks.service.impl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.javadeeplab.security.jwks.dto.JwksLabResult;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Calculation;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Matrix;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Row;
import com.javadeeplab.security.jwks.model.JwksExperiment;
import com.javadeeplab.trace.service.TraceText;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.CachingJWKSetSource;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSetBasedJWKSource;
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator;
import com.nimbusds.jose.jwk.source.JWKSetSource;
import com.nimbusds.jose.jwk.source.JWKSetSourceWrapper;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.RateLimitedJWKSetSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

final class JwksExperimentRunner {
    private static final String ACCEPTED = "ACCEPTED";
    private static final String REJECTED = "REJECTED (BadJwtException)";
    private static final int BURST_SIZE = 12;

    JwksLabResult run(JwksExperiment experiment) {
        try {
            return switch (experiment) {
                case PUBLIC_KEY_SET -> publicKeySet();
                case ROTATION -> rotation();
                case JWKS_CACHE -> cache();
                case ALGORITHM_CONFUSION -> algorithmConfusion();
            };
        } catch (JOSEException ex) {
            throw new IllegalStateException("Could not prepare the in-memory JWKS experiment");
        }
    }

    private static JwksLabResult publicKeySet() throws JOSEException {
        RSAKey key = key("K1");
        RSAKey unrelated = key("K2");
        JWKSet published = publicSet(key);
        Map<String, Object> fields = published.getKeys().getFirst().toJSONObject();
        String token = sign(key, key.getKeyID(), claims("lab", Instant.now().plusSeconds(300)))
                .serialize();
        List<Row> rows = new ArrayList<>();
        List<Calculation> calculations = new ArrayList<>();
        for (String field : List.of("kty", "kid", "use", "alg", "n", "e", "d", "p", "q", "dp", "dq", "qi")) {
            boolean present = fields.containsKey(field);
            boolean expected = List.of("kty", "kid", "use", "alg", "n", "e").contains(field);
            rows.add(new Row(field, List.of(present)));
            calculations.add(check(field, "boolean", present, expected));
        }
        calculations.add(decision("published", decode(decoder(published), token), ACCEPTED));
        calculations.add(decision("unrelated", decode(decoder(publicSet(unrelated)), token), REJECTED));
        return result(JwksExperiment.PUBLIC_KEY_SET, "field", List.of(label("present")), rows, calculations);
    }

    private static JwksLabResult rotation() throws JOSEException {
        RSAKey oldKey = key("K1");
        RSAKey newKey = key("K2");
        Instant expiry = Instant.now().plusSeconds(300);
        String oldToken = sign(oldKey, oldKey.getKeyID(), claims("lab", expiry)).serialize();
        String newToken = sign(newKey, newKey.getKeyID(), claims("lab", expiry)).serialize();
        List<Row> rows = new ArrayList<>();
        List<Calculation> calculations = new ArrayList<>();

        phase("before", publicSet(oldKey), oldToken, newToken, ACCEPTED, REJECTED, rows, calculations);
        phase("overlap", publicSet(oldKey, newKey), oldToken, newToken, ACCEPTED, ACCEPTED, rows, calculations);
        phase("retired", publicSet(newKey), oldToken, newToken, REJECTED, ACCEPTED, rows, calculations);
        phase("hard-switch", publicSet(newKey), oldToken, newToken, REJECTED, ACCEPTED, rows, calculations);
        calculations.add(check(label("unexpired"), "boolean", Instant.now().isBefore(expiry), true));

        return result(JwksExperiment.ROTATION, "phase", List.of(label("old"), label("new")), rows, calculations);
    }

    private static void phase(
            String name,
            JWKSet keys,
            String oldToken,
            String newToken,
            String expectedOld,
            String expectedNew,
            List<Row> rows,
            List<Calculation> calculations) {
        NimbusJwtDecoder decoder = decoder(keys);
        String oldDecision = decode(decoder, oldToken);
        String newDecision = decode(decoder, newToken);
        String phase = label(name);
        rows.add(new Row(phase, List.of(ACCEPTED.equals(oldDecision), ACCEPTED.equals(newDecision))));
        calculations.add(check(phase + " / " + label("old"), "decision", oldDecision, expectedOld));
        calculations.add(check(phase + " / " + label("new"), "decision", newDecision, expectedNew));
    }

    private static JwksLabResult cache() throws JOSEException {
        RSAKey oldKey = key("K1");
        RSAKey newKey = key("K2");
        JWTClaimsSet claims = claims("lab", Instant.now().plusSeconds(300));
        String oldToken = sign(oldKey, oldKey.getKeyID(), claims).serialize();
        String newToken = sign(newKey, newKey.getKeyID(), claims).serialize();
        List<String> unknownTokens = new ArrayList<>();
        for (int index = 0; index < BURST_SIZE; index++) {
            unknownTokens.add(sign(newKey, "unknown-" + index, claims).serialize());
        }

        var published = new AtomicReference<>(publicSet(oldKey));
        var fetches = new AtomicInteger();
        var limited = new AtomicInteger();
        JWKSetSource<SecurityContext> retriever = new JWKSetSource<>() {
            @Override
            public JWKSet getJWKSet(JWKSetCacheRefreshEvaluator refresh, long time, SecurityContext context) {
                fetches.incrementAndGet();
                return published.get();
            }

            @Override
            public void close() {}
        };
        var limiter = new RateLimitedJWKSetSource<>(retriever, 30_000, event -> limited.incrementAndGet());
        var cache = new CachingJWKSetSource<>(limiter, 300_000, 1_000, null);
        // Pin Nimbus's cache and rate-limit clock so all requests run in one window.
        long fixedTime = System.currentTimeMillis();
        var source = new JWKSetBasedJWKSource<>(new JWKSetSourceWrapper<SecurityContext>(cache) {
            @Override
            public JWKSet getJWKSet(JWKSetCacheRefreshEvaluator refresh, long time, SecurityContext context)
                    throws com.nimbusds.jose.KeySourceException {
                return getSource().getJWKSet(refresh, fixedTime, context);
            }
        });
        NimbusJwtDecoder decoder = decoder(source);

        long knownAccepted = IntStream.range(0, 3)
                .filter(index -> ACCEPTED.equals(decode(decoder, oldToken)))
                .count();
        int knownFetches = fetches.get();
        published.set(publicSet(oldKey, newKey));
        String newDecision = decode(decoder, newToken);
        int rotationFetches = fetches.get() - knownFetches;
        long unknownRejected = unknownTokens.stream()
                .map(token -> decode(decoder, token))
                .filter(value -> !ACCEPTED.equals(value))
                .count();
        int burstFetches = fetches.get() - knownFetches - rotationFetches;

        var counts = List.of(
                check(label("known-fetches"), "count", knownFetches, 1),
                check(label("rotation-fetches"), "count", rotationFetches, 1),
                check(label("burst-fetches"), "count", burstFetches, 0));
        var rows = counts.stream()
                .map(count -> new Row(count.expression() + " (" + count.value() + ")", List.of(count.exact())))
                .toList();
        var calculations = new ArrayList<>(counts);
        calculations.add(check(label("known-accepted"), "count", knownAccepted, 3));
        calculations.add(decision("new", newDecision, ACCEPTED));
        calculations.add(check(label("unknown-rejected"), "count", unknownRejected, BURST_SIZE));
        calculations.add(check(label("rate-limited"), "count", limited.get(), BURST_SIZE));
        return result(JwksExperiment.JWKS_CACHE, "phase", List.of(label("match")), rows, calculations);
    }

    private static JwksLabResult algorithmConfusion() throws JOSEException {
        RSAKey key = key("K1");
        NimbusJwtDecoder decoder = decoder(publicSet(key));
        Instant expiry = Instant.now().plusSeconds(300);
        JWTClaimsSet claims = claims("lab", expiry);
        SignedJWT signed = sign(key, key.getKeyID(), claims);
        var hs256 =
                new JWSHeader.Builder(JWSAlgorithm.HS256).keyID(key.getKeyID()).build();
        String hmac = sign(hs256, claims, new MACSigner(key.toRSAPublicKey().getEncoded()))
                .serialize();
        String unsigned = new PlainJWT(claims).serialize();
        String payload = Base64URL.encode(claims("changed", expiry).toString()).toString();
        String tampered = signed.getHeader().toBase64URL() + "." + payload + "." + signed.getSignature();
        var calculations = List.of(
                decision("untouched", decode(decoder, signed.serialize()), ACCEPTED),
                decision("hmac", decode(decoder, hmac), REJECTED),
                decision("unsigned", decode(decoder, unsigned), REJECTED),
                decision("tampered", decode(decoder, tampered), REJECTED));
        var rows = calculations.stream()
                .map(check -> new Row(check.expression(), List.of(ACCEPTED.equals(check.value()))))
                .toList();
        return result(JwksExperiment.ALGORITHM_CONFUSION, "input", List.of(label("accepted")), rows, calculations);
    }

    private static RSAKey key(String kid) throws JOSEException {
        return new RSAKeyGenerator(2048)
                .keyID(kid)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .generate();
    }

    private static JWKSet publicSet(RSAKey... keys) {
        return new JWKSet(List.of(keys)).toPublicJWKSet();
    }

    private static JWTClaimsSet claims(String subject, Instant expiry) {
        return new JWTClaimsSet.Builder()
                .subject(subject)
                .expirationTime(Date.from(expiry))
                .build();
    }

    private static SignedJWT sign(RSAKey key, String kid, JWTClaimsSet claims) throws JOSEException {
        return sign(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), claims, new RSASSASigner(key));
    }

    private static SignedJWT sign(JWSHeader header, JWTClaimsSet claims, JWSSigner signer) throws JOSEException {
        SignedJWT token = new SignedJWT(header, claims);
        token.sign(signer);
        return token;
    }

    private static NimbusJwtDecoder decoder(JWKSet keys) {
        return decoder(new ImmutableJWKSet<>(keys));
    }

    private static NimbusJwtDecoder decoder(JWKSource<SecurityContext> source) {
        return NimbusJwtDecoder.withJwkSource(source)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
    }

    private static String decode(NimbusJwtDecoder decoder, String token) {
        try {
            decoder.decode(token);
            return ACCEPTED;
        } catch (JwtException ex) {
            return "REJECTED (" + ex.getClass().getSimpleName() + ")";
        }
    }

    private static Calculation decision(String name, String value, String expected) {
        return check(label(name), "decision", value, expected);
    }

    private static Calculation check(String expression, String type, Object value, Object expected) {
        String observed = value.toString();
        String target = expected.toString();
        return new Calculation(expression, type, observed, target, observed.equals(target));
    }

    private static JwksLabResult result(
            JwksExperiment experiment,
            String rowHeader,
            List<String> columns,
            List<Row> rows,
            List<Calculation> calculations) {
        String title = TraceText.get("sec08.matrix.title." + experiment.slug());
        return new JwksLabResult(experiment.slug(), new Matrix(title, label(rowHeader), columns, rows), calculations);
    }

    private static String label(String key) {
        return TraceText.get("sec08.label." + key);
    }
}
