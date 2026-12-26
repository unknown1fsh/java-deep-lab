package com.javadeeplab.integration;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.security.oidc.dto.OidcLabResult;
import com.javadeeplab.security.oidc.dto.OidcLabResult.Calculation;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test", "keycloak"})
@Timeout(30)
class OidcLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/oidc/";
    private static final String REALM = "/realms/java-deep-lab";
    private static final String SECRET = "fake-sec07-test-secret";
    private static final String SERVICE_CLIENT = "jdl-lab-service";
    // A signed JWT starts with an encoded JSON object. Avoid matching IP addresses or Java class names.
    private static final String FULL_JWT = "ey[A-Za-z0-9_-]{6,}[.][A-Za-z0-9_-]{8,}[.][A-Za-z0-9_-]{40,}";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicBoolean DISCONNECT = new AtomicBoolean();
    private static final AtomicBoolean WRONG_ISSUER = new AtomicBoolean();
    private static final RSAKey KEY = fixtureKey();
    private static final HttpServer SERVER = startIssuer();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
        registry.add("lab.keycloak.issuer-uri", OidcLabIntegrationTest::issuer);
        registry.add("lab.keycloak.client-secret", () -> SECRET);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private ApplicationContext context;

    @AfterAll
    static void stopIssuer() {
        SERVER.stop(0);
    }

    @ParameterizedTest
    @CsvSource({"discovery, 4", "client-credentials, 5", "role-mapping, 4", "pkce, 3"})
    void comparesEveryObservationAndTracesBothViews(String experiment, int count) throws Exception {
        String session = "oidc-" + UUID.randomUUID();
        String body = mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "oidc")
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(UTF_8);

        assertThat(body).doesNotContain(SECRET).doesNotContainPattern(FULL_JWT);
        var result = JSON.readValue(body, OidcLabResult.class);
        assertThat(result.experiment()).isEqualTo(experiment);
        assertThat(result.matrix().rows()).isNotEmpty();
        assertThat(result.calculations()).hasSize(count).allMatch(Calculation::exact);

        if ("client-credentials".equals(experiment)) {
            assertThat(result.calculations().getLast().value()).matches("[A-Za-z0-9_-]{6}…");
        }
        if ("role-mapping".equals(experiment)) {
            assertThat(result.matrix().columns()).containsExactly("hasRole('LAB_ADMIN')", "hasRole('LAB_VIEWER')");
            assertThat(result.matrix().rows())
                    .containsExactly(
                            new OidcLabResult.Row("alice", List.of(true, false)),
                            new OidcLabResult.Row("bob", List.of(false, true)));
        }

        var notes = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow()
                .stream()
                .filter(event -> event.data() != null
                        && (event.data().containsKey("matrix") || event.data().containsKey("calculations")))
                .toList();
        assertThat(notes).hasSize(2).allSatisfy(note -> {
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        });
        assertThat(notes.getFirst().data()).containsKey("matrix");
        assertThat(notes.getLast().data()).containsKey("calculations");
        assertThat(notes.getLast().title()).contains("Checked " + count, "(0 mismatches)");
        assertThat(JSON.writeValueAsString(notes)).doesNotContain(SECRET).doesNotContainPattern(FULL_JWT);
    }

    @Test
    void catalogExposesTheLabWithoutAnAdditionalDecoderBean() throws Exception {
        String catalog = mvc.perform(get("/api/v1/laboratories/catalog").header("Accept-Language", "tr"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(UTF_8);
        assertThat(catalog).contains("sec-oidc", "OAuth2 ve OpenID Connect");
        mvc.perform(get("/api/v1/laboratories/oidc")).andExpect(status().isOk());
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
        assertThat(context.getBeansOfType(JwtDecoder.class)).hasSize(1);
    }

    @Test
    void issuerOutageProducesASafeTraceAndServiceUnavailableWhilePkceStillRuns() throws Exception {
        String session = "oidc-" + UUID.randomUUID();
        DISCONNECT.set(true);
        try {
            String body = unavailable("discovery", session);
            assertThat(body).contains("KEYCLOAK_LAB_UNAVAILABLE").doesNotContain(SECRET, "Exception");
            var traceId = traceStore.summaries(session, 10).getFirst().traceId();
            assertThat(traceStore.events(traceId).orElseThrow()).anySatisfy(event -> {
                assertThat(event.eventType()).isEqualTo(EventType.NOTE);
                assertThat(event.status()).isEqualTo(TraceStatus.FAILED);
                assertThat(event.title()).contains("Local Keycloak");
            });
            mvc.perform(get(BASE + "pkce")).andExpect(status().isOk());
        } finally {
            DISCONNECT.set(false);
        }
    }

    @Test
    void rejectsAnOtherwiseValidTokenFromTheWrongIssuer() throws Exception {
        WRONG_ISSUER.set(true);
        try {
            assertThat(unavailable("client-credentials", "oidc-" + UUID.randomUUID()))
                    .contains("KEYCLOAK_LAB_UNAVAILABLE")
                    .doesNotContain(SECRET)
                    .doesNotContainPattern(FULL_JWT);
        } finally {
            WRONG_ISSUER.set(false);
        }
    }

    private String unavailable(String experiment, String session) throws Exception {
        return mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "oidc")
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isServiceUnavailable())
                .andReturn()
                .getResponse()
                .getContentAsString(UTF_8);
    }

    private static String issuer() {
        return "http://127.0.0.1:" + SERVER.getAddress().getPort() + REALM;
    }

    private static HttpServer startIssuer() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext(REALM + "/.well-known/openid-configuration", OidcLabIntegrationTest::discovery);
            server.createContext(
                    REALM + "/jwks", exchange -> respond(exchange, 200, new JWKSet(KEY.toPublicJWK()).toJSONObject()));
            server.createContext(REALM + "/token", OidcLabIntegrationTest::token);
            server.start();
            return server;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void discovery(HttpExchange exchange) throws IOException {
        if (DISCONNECT.get()) {
            exchange.close();
            return;
        }
        respond(
                exchange,
                200,
                Map.of(
                        "issuer", issuer(),
                        "jwks_uri", issuer() + "/jwks",
                        "token_endpoint", issuer() + "/token",
                        "grant_types_supported", List.of("client_credentials", "password"),
                        "code_challenge_methods_supported", List.of("S256")));
    }

    private static void token(HttpExchange exchange) throws IOException {
        String form = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
        String basic = "Basic " + Base64.getEncoder().encodeToString((SERVICE_CLIENT + ":" + SECRET).getBytes(UTF_8));
        if (!"POST".equals(exchange.getRequestMethod())
                || !basic.equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            respond(exchange, 401, Map.of("error", "invalid_client"));
            return;
        }
        String accessToken = switch (form) {
            case "grant_type=client_credentials" -> signedToken(SERVICE_CLIENT, List.of());
            case "grant_type=password&username=alice&password=fake-dev-alice-password" ->
                signedToken("alice", List.of("lab-admin"));
            case "grant_type=password&username=bob&password=fake-dev-bob-password" ->
                signedToken("bob", List.of("lab-viewer"));
            default -> null;
        };
        if (accessToken == null) {
            respond(exchange, 400, Map.of("error", "invalid_grant"));
        } else {
            respond(exchange, 200, Map.of("access_token", accessToken));
        }
    }

    private static String signedToken(String subject, List<String> roles) {
        Instant now = Instant.now();
        var jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),
                new JWTClaimsSet.Builder()
                        .issuer(WRONG_ISSUER.get() ? issuer() + "-wrong" : issuer())
                        .subject(subject)
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plusSeconds(300)))
                        .claim("azp", SERVICE_CLIENT)
                        .claim("realm_access", Map.of("roles", roles))
                        .build());
        try {
            jwt.sign(new RSASSASigner(KEY));
            return jwt.serialize();
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static RSAKey fixtureKey() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            var pair = generator.generateKeyPair();
            return new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                    .privateKey((RSAPrivateKey) pair.getPrivate())
                    .algorithm(JWSAlgorithm.RS256)
                    .keyID("oidc-lab-fixture")
                    .build();
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void respond(HttpExchange exchange, int status, Map<String, ?> document) throws IOException {
        try (exchange) {
            byte[] body = JSON.writeValueAsBytes(document);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
