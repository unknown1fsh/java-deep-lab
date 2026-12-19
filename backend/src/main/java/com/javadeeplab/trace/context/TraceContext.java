package com.javadeeplab.trace.context;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import lombok.Getter;
import lombok.Setter;

/**
 * Per-request trace state. Lives in a ThreadLocal ({@link TraceContextHolder}) and therefore is only visible to the
 * request thread. Propagation to async threads / reactive pipelines is intentionally NOT done yet (BACKLOG TE-03);
 * the Concurrency lab will demonstrate exactly this limitation.
 */
@Getter
public class TraceContext {

    private final String traceId;
    private final String labSessionId;
    private final String laboratoryId;
    private final String scenarioId;
    private final Instant startedAt = Instant.now();
    private final AtomicInteger sequence = new AtomicInteger();
    private final AtomicInteger sqlCount = new AtomicInteger();
    private final AtomicInteger transactionCounter = new AtomicInteger();
    private final Deque<String> spanStack = new ArrayDeque<>();
    private final Deque<String> transactionStack = new ArrayDeque<>();

    @Setter
    private Locale locale = Locale.ENGLISH;

    @Setter
    private String httpMethod;

    @Setter
    private String path;

    public TraceContext(String labSessionId, String laboratoryId, String scenarioId) {
        this.traceId = UUID.randomUUID().toString().replace("-", "");
        this.labSessionId = labSessionId;
        this.laboratoryId = laboratoryId;
        this.scenarioId = scenarioId;
    }

    public int nextSequence() {
        return sequence.incrementAndGet();
    }

    public String newSpanId() {
        return Long.toHexString(UUID.randomUUID().getMostSignificantBits()).substring(0, 8);
    }

    public String currentSpanId() {
        return spanStack.peek();
    }

    public void pushSpan(String spanId) {
        spanStack.push(spanId);
    }

    public void popSpan(String spanId) {
        // Pop defensively: only remove if it is the expected span, otherwise remove it wherever it is.
        if (spanId.equals(spanStack.peek())) {
            spanStack.pop();
        } else {
            spanStack.remove(spanId);
        }
    }

    public String beginTransaction() {
        String txId = "TX-" + transactionCounter.incrementAndGet();
        transactionStack.push(txId);
        return txId;
    }

    public String currentTransactionId() {
        return transactionStack.peek();
    }

    public String endTransaction() {
        return transactionStack.isEmpty() ? null : transactionStack.pop();
    }
}
