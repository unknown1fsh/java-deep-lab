package com.javadeeplab.security.refreshtoken.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/** JDBC operations scoped to the caller's lab transaction. */
final class RefreshTokenStore {
    static final String MARK_ROTATED =
            "UPDATE lab_sec_refresh_token SET status='ROTATED' WHERE id=? AND status='ACTIVE'";
    private static final String REVOKE_FAMILY =
            "UPDATE lab_sec_refresh_token SET status='REVOKED' WHERE family_id=? AND status<>'REVOKED'";
    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Connection connection;
    private final Clock clock;

    RefreshTokenStore(Connection connection, Clock clock) {
        this.connection = connection;
        this.clock = clock;
    }

    IssuedToken issue(UUID family) throws SQLException {
        var now = OffsetDateTime.now(clock);
        return insert(family, null, now, now.plus(LIFETIME));
    }

    IssuedToken issueExpired(UUID family) throws SQLException {
        var expiresAt = OffsetDateTime.now(clock).minusMinutes(1);
        return insert(family, null, expiresAt.minus(LIFETIME), expiresAt);
    }

    Rotation rotate(String raw) throws SQLException {
        TokenRow token = find("token_hash", hash(raw));
        if (token == null) {
            return new Rotation(Outcome.UNKNOWN, null, 0);
        }
        return switch (token.status()) {
            case REVOKED -> new Rotation(Outcome.REVOKED, null, 0);
            case ROTATED -> new Rotation(Outcome.REUSE_DETECTED, null, update(REVOKE_FAMILY, token.familyId()));
            case ACTIVE -> rotateActive(token);
        };
    }

    TokenRow findById(UUID id) throws SQLException {
        return find("id", id);
    }

    private Rotation rotateActive(TokenRow token) throws SQLException {
        var now = OffsetDateTime.now(clock);
        if (token.expiresAt().isBefore(now)) {
            return new Rotation(Outcome.EXPIRED, null, 0);
        }
        int updated = update(MARK_ROTATED, token.id());
        if (updated == 0) {
            return new Rotation(Outcome.CONCURRENT_LOSER, null, updated);
        }
        var child = insert(token.familyId(), token.id(), now, now.plus(LIFETIME));
        return new Rotation(Outcome.ROTATED_OK, child, updated);
    }

    private IssuedToken insert(UUID family, UUID parent, OffsetDateTime issuedAt, OffsetDateTime expiresAt)
            throws SQLException {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id = UUID.randomUUID();
        try (var statement = connection.prepareStatement("""
                INSERT INTO lab_sec_refresh_token (id, family_id, parent_id, token_hash, status, issued_at, expires_at)
                VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?)
                """)) {
            statement.setObject(1, id);
            statement.setObject(2, family);
            statement.setObject(3, parent);
            statement.setString(4, hash(raw));
            statement.setObject(5, issuedAt);
            statement.setObject(6, expiresAt);
            statement.executeUpdate();
        }
        return new IssuedToken(id, raw);
    }

    private TokenRow find(String column, Object value) throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT id, family_id, parent_id, token_hash, status, expires_at
                FROM lab_sec_refresh_token WHERE %s = ?
                """.formatted(column))) {
            statement.setObject(1, value);
            try (var rows = statement.executeQuery()) {
                return rows.next()
                        ? new TokenRow(
                                rows.getObject("id", UUID.class),
                                rows.getObject("family_id", UUID.class),
                                rows.getObject("parent_id", UUID.class),
                                rows.getString("token_hash"),
                                Status.valueOf(rows.getString("status")),
                                rows.getObject("expires_at", OffsetDateTime.class))
                        : null;
            }
        }
    }

    private int update(String sql, UUID argument) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, argument);
            return statement.executeUpdate();
        }
    }

    static String hash(String raw) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 unavailable", failure);
        }
    }

    enum Status {
        ACTIVE,
        ROTATED,
        REVOKED
    }

    enum Outcome {
        UNKNOWN,
        REVOKED,
        REUSE_DETECTED,
        EXPIRED,
        ROTATED_OK,
        CONCURRENT_LOSER
    }

    record IssuedToken(UUID id, String raw) {
        String masked() {
            return raw.substring(0, 6) + "…";
        }

        @Override
        public String toString() {
            return masked();
        }
    }

    record Rotation(Outcome outcome, IssuedToken child, int updatedRows) {}

    record TokenRow(UUID id, UUID familyId, UUID parentId, String hash, Status status, OffsetDateTime expiresAt) {}
}
