package com.javadeeplab.security.refreshtoken.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenStore.Outcome;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenStore.Status;

class RefreshTokenStoreTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-25T00:00:00Z"), ZoneOffset.UTC);
    private static final OffsetDateTime NOW = OffsetDateTime.now(CLOCK);
    private static final String RAW = "abc";
    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private final Connection connection = mock(Connection.class);
    private final RefreshTokenStore store = new RefreshTokenStore(connection, CLOCK);
    private final UUID id = UUID.randomUUID();
    private final UUID family = UUID.randomUUID();

    @Test
    void issuesA32ByteTokenAndStoresOnlyItsDigestWith15MinuteLifetime() throws Exception {
        var insert = mock(PreparedStatement.class);
        when(connection.prepareStatement(startsWith("INSERT"))).thenReturn(insert);

        var token = store.issue(family);

        assertThat(RefreshTokenStore.hash(RAW)).isEqualTo(HASH);
        assertThat(token.raw()).matches("[A-Za-z0-9_-]{43}");
        assertThat(Base64.getUrlDecoder().decode(token.raw())).hasSize(32);
        assertThat(token.masked()).isEqualTo(token.raw().substring(0, 6) + "…");
        verify(insert).setObject(1, token.id());
        verify(insert).setObject(2, family);
        verify(insert).setObject(3, null);
        verify(insert).setString(4, RefreshTokenStore.hash(token.raw()));
        verify(insert).setObject(5, NOW);
        verify(insert).setObject(6, NOW.plusMinutes(15));
        verify(insert).executeUpdate();
        verify(insert).close();
        verifyNoMoreInteractions(insert);
    }

    @Test
    void returnsUnknownWhenTheDigestDoesNotExist() throws Exception {
        var rows = stubLookup();
        when(rows.next()).thenReturn(false);

        assertThat(store.rotate(RAW).outcome()).isEqualTo(Outcome.UNKNOWN);

        verify(connection).prepareStatement(startsWith("SELECT"));
        verifyNoMoreInteractions(connection);
    }

    @Test
    void doesNotIssueAChildAfterLosingTheConditionalUpdate() throws Exception {
        stubToken(Status.ACTIVE, NOW.plusMinutes(5));
        var update = mock(PreparedStatement.class);
        when(connection.prepareStatement(RefreshTokenStore.MARK_ROTATED)).thenReturn(update);
        when(update.executeUpdate()).thenReturn(0);

        var result = store.rotate(RAW);

        assertThat(result.outcome()).isEqualTo(Outcome.CONCURRENT_LOSER);
        assertThat(result.child()).isNull();
        assertThat(result.updatedRows()).isZero();
        verify(update).setObject(1, id);
        verify(connection).prepareStatement(startsWith("SELECT"));
        verify(connection).prepareStatement(RefreshTokenStore.MARK_ROTATED);
        verifyNoMoreInteractions(connection);
    }

    @Test
    void treatsAnExpiredRotatedTokenAsReuse() throws Exception {
        stubToken(Status.ROTATED, NOW.minusMinutes(1));
        var update = mock(PreparedStatement.class);
        when(connection.prepareStatement(startsWith("UPDATE lab_sec_refresh_token SET status='REVOKED'")))
                .thenReturn(update);
        when(update.executeUpdate()).thenReturn(2);

        var result = store.rotate(RAW);

        assertThat(result.outcome()).isEqualTo(Outcome.REUSE_DETECTED);
        assertThat(result.updatedRows()).isEqualTo(2);
        verify(update).setObject(1, family);
    }

    private ResultSet stubLookup() throws Exception {
        var lookup = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement(startsWith("SELECT"))).thenReturn(lookup);
        when(lookup.executeQuery()).thenReturn(rows);
        return rows;
    }

    private void stubToken(Status status, OffsetDateTime expiresAt) throws Exception {
        var rows = stubLookup();
        when(rows.next()).thenReturn(true);
        when(rows.getObject("id", UUID.class)).thenReturn(id);
        when(rows.getObject("family_id", UUID.class)).thenReturn(family);
        when(rows.getString("status")).thenReturn(status.name());
        when(rows.getObject("expires_at", OffsetDateTime.class)).thenReturn(expiresAt);
    }
}
