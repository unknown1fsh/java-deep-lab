package com.javadeeplab.trace.service;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.javadeeplab.trace.instrumentation.TraceFilter;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceSummary;

/**
 * Who may read which traces.
 *
 * <p>In the local {@code education} profile every channel is readable, including {@code all} (Swagger and debugging).
 * With {@code lab.trace.session-isolation=true} (the {@code public-demo} profile) a lab session id works like a
 * bearer secret: only a long, private channel can be streamed, listed or cleared, a stored trace is served only to
 * the session that produced it, and the shared {@code all} and {@code anonymous} channels are closed.
 */
@Component
public class TraceAccessPolicy {

    private static final Pattern CHANNEL = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    /** A guessable session id would defeat isolation; the frontend sends 36 characters (128 random bits). */
    static final int MIN_PRIVATE_CHANNEL_LENGTH = 24;

    private final boolean sessionIsolation;
    private final TraceStore store;

    public TraceAccessPolicy(
            @Value("${lab.trace.session-isolation:false}") boolean sessionIsolation, TraceStore store) {
        this.sessionIsolation = sessionIsolation;
        this.store = store;
    }

    public boolean sessionIsolation() {
        return sessionIsolation;
    }

    /** The channel to stream, list or clear; 400 if it is malformed or, under isolation, not private. */
    public String readableChannel(String channel) {
        if (channel == null || !CHANNEL.matcher(channel).matches()) {
            throw invalidSession();
        }
        if (sessionIsolation && !isPrivate(channel)) {
            throw invalidSession();
        }
        return channel;
    }

    /** Listing without a session spans every visitor's traces, so isolation requires one. */
    public String listChannel(String channel) {
        if (channel == null) {
            if (sessionIsolation) {
                throw invalidSession();
            }
            return null;
        }
        return readableChannel(channel);
    }

    /**
     * Whether {@code session} may read the stored trace. Under isolation a trace of another session answers exactly
     * like a missing one, so trace ids cannot be probed.
     */
    public boolean canRead(String traceId, String session) {
        if (!sessionIsolation) {
            return true;
        }
        if (session == null || !CHANNEL.matcher(session).matches() || !isPrivate(session)) {
            return false;
        }
        return store.summary(traceId)
                .map(summary -> Objects.equals(summary.labSessionId(), session))
                .orElse(false);
    }

    /**
     * Under isolation the session id is the key to a visitor's traces, and an export is made to be shared: it leaves
     * without the session id, so posting it cannot hand out access to the visitor's other traces.
     */
    public List<TraceEvent> forExport(List<TraceEvent> events) {
        if (!sessionIsolation) {
            return events;
        }
        return events.stream()
                .map(event -> event.toBuilder().labSessionId(null).build())
                .toList();
    }

    public TraceSummary forExport(TraceSummary summary) {
        if (!sessionIsolation) {
            return summary;
        }
        return new TraceSummary(
                summary.traceId(),
                null,
                summary.laboratoryId(),
                summary.scenarioId(),
                summary.httpMethod(),
                summary.path(),
                summary.httpStatus(),
                summary.durationMicros(),
                summary.eventCount(),
                summary.sqlCount(),
                summary.startedAt(),
                summary.completed());
    }

    private static boolean isPrivate(String channel) {
        return channel.length() >= MIN_PRIVATE_CHANNEL_LENGTH
                && !TraceStreamService.ALL_CHANNEL.equals(channel)
                && !TraceFilter.ANONYMOUS_CHANNEL.equals(channel);
    }

    private static ResponseStatusException invalidSession() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid session id");
    }
}
