package com.javadeeplab.security.oidc.service.impl;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.text.ParseException;
import java.time.Duration;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;

import tools.jackson.databind.JsonNode;

/** Owns the HTTP client and builds a decoder for one lab run, outside application authentication. */
final class KeycloakLabClient {
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final URI issuer;
    private final String clientId;
    private final String clientSecret;
    private final RestClient rest;

    KeycloakLabClient(URI issuer, String clientId, String clientSecret) {
        this.issuer = issuer;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requests.setReadTimeout(TIMEOUT);
        this.rest = RestClient.builder().requestFactory(requests).build();
    }

    JsonNode discovery() {
        try {
            JsonNode document = rest.get()
                    .uri(URI.create(issuer + "/.well-known/openid-configuration"))
                    .retrieve()
                    .body(JsonNode.class);
            if (document == null || !document.isObject()) {
                throw new Unavailable();
            }
            return document;
        } catch (RestClientException failure) {
            // Keep remote response bodies and credentials out of the API, trace and logs.
            throw new Unavailable();
        }
    }

    String serviceToken(JsonNode discovery) {
        return token(discovery, "grant_type=client_credentials");
    }

    String userToken(JsonNode discovery, String username, String password) {
        // Password grant is a shortcut for these fake users in the local lab. OAuth 2.1 drops it.
        return token(
                discovery,
                "grant_type=password&username=" + URLEncoder.encode(username, UTF_8) + "&password="
                        + URLEncoder.encode(password, UTF_8));
    }

    private String token(JsonNode discovery, String form) {
        try {
            JsonNode response = rest.post()
                    .uri(endpoint(discovery, "token_endpoint"))
                    .headers(headers -> headers.setBasicAuth(clientId, clientSecret, UTF_8))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(output -> output.write(form.getBytes(UTF_8)))
                    .retrieve()
                    .body(JsonNode.class);
            String token = response == null ? "" : response.path("access_token").asText("");
            if (token.isBlank()) {
                throw new Unavailable();
            }
            return token;
        } catch (RestClientException failure) {
            throw new Unavailable();
        }
    }

    NimbusJwtDecoder decoder(JsonNode discovery) {
        try {
            String document =
                    rest.get().uri(endpoint(discovery, "jwks_uri")).retrieve().body(String.class);
            if (document == null) {
                throw new Unavailable();
            }
            var keys = new ImmutableJWKSet<SecurityContext>(JWKSet.parse(document));
            var decoder = NimbusJwtDecoder.withJwkSource(keys)
                    .jwsAlgorithm(SignatureAlgorithm.RS256)
                    .build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer.toString()));
            return decoder;
        } catch (RestClientException | ParseException failure) {
            throw new Unavailable();
        }
    }

    private URI endpoint(JsonNode discovery, String field) {
        URI endpoint;
        try {
            endpoint = URI.create(discovery.path(field).asText(""));
        } catch (IllegalArgumentException malformed) {
            throw new Unavailable();
        }
        // The imported realm serves both endpoints on its own origin. Keep credentials there.
        if (!issuerMatches(discovery)
                || !issuer.getScheme().equals(endpoint.getScheme())
                || !issuer.getAuthority().equals(endpoint.getAuthority())) {
            throw new Unavailable();
        }
        return endpoint;
    }

    boolean issuerMatches(JsonNode discovery) {
        return issuer.toString().equals(discovery.path("issuer").asText());
    }

    String issuer() {
        return issuer.toString();
    }

    String clientId() {
        return clientId;
    }

    static final class Unavailable extends RuntimeException {}
}
