package com.javadeeplab.trace.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.javadeeplab.trace.config.TraceProperties;

import tools.jackson.databind.json.JsonMapper;

class TraceSanitizerTest {

    private final TraceSanitizer sanitizer =
            new TraceSanitizer(JsonMapper.builder().build(), properties(80));

    record LoginLike(String username, String password, String accessToken) {}

    @Test
    void masksSensitiveFieldsInRecords() {
        String summary = sanitizer.summarize(new LoginLike("admin", "S3cret!", "eyJhbGciOi"));

        assertThat(summary)
                .contains("admin")
                .doesNotContain("S3cret!")
                .doesNotContain("eyJhbGciOi")
                .contains(TraceSanitizer.MASK);
    }

    @Test
    void sensitiveKeyMatchingIgnoresCaseAndUnderscores() {
        assertThat(sanitizer.isSensitiveKey("Refresh_Token")).isTrue();
        assertThat(sanitizer.isSensitiveKey("AUTHORIZATION")).isTrue();
        assertThat(sanitizer.isSensitiveKey("username")).isFalse();
        assertThat(sanitizer.isSensitiveKey(null)).isFalse();
    }

    @Test
    void masksMapValuesByKey() {
        Map<String, Object> values = new LinkedHashMap<>(Map.of("password", "x", "name", "Book"));

        assertThat(sanitizer.maskMap(values))
                .containsEntry("password", TraceSanitizer.MASK)
                .containsEntry("name", "Book");
    }

    @Test
    void detectsSqlTouchingCredentialTables() {
        assertThat(sanitizer.isSensitiveSql("select u.password_hash from app_user u"))
                .isTrue();
        assertThat(sanitizer.isSensitiveSql("select * from product")).isFalse();
    }

    @Test
    void truncatesLongSummaries() {
        String summary = sanitizer.summarize(List.of("x".repeat(200)));

        assertThat(summary).startsWith("[\"xxx").contains("chars truncated");
    }

    static TraceProperties properties(int maxSummaryLength) {
        return new TraceProperties(
                true,
                3,
                2,
                Duration.ofMinutes(30),
                100,
                100,
                Duration.ofMinutes(30),
                maxSummaryLength,
                List.of("/api/"),
                List.of("/api/v1/traces"));
    }
}
