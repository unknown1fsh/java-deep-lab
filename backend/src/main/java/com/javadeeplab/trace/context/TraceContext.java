package com.javadeeplab.trace.context;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import lombok.Getter;
import lombok.Setter;

/**
 * Per-request trace state. Lives in a ThreadLocal ({@link TraceContextHolder}) and therefore is only visible to the
 * request thread. {@link #fork()} hands a worker-thread view to {@code @Async} boundaries (TE-03): identity and the
 * atomic counters are shared so ordering survives, while the mutable stacks stay thread-confined.
 */
@Getter
public class TraceContext {

    private static final Pattern TRACE_ID = Pattern.compile("[0-9a-f]{32}");
    private static final String INVALID_TRACE_ID = "0".repeat(32);

    private final String traceId;
    private final String labSessionId;
    private final String laboratoryId;
    private final String scenarioId;
    private final Instant startedAt = Instant.now();
    private final Deque<String> spanStack = new ArrayDeque<>();
    private final Deque<String> transactionStack = new ArrayDeque<>();

    // Shared with forks so sequence numbers, SQL counts and transaction ids stay unique per trace.
    private AtomicInteger sequence = new AtomicInteger();
    private AtomicInteger sqlCount = new AtomicInteger();
    private AtomicInteger transactionCounter = new AtomicInteger();

    @Setter
    private Locale locale = Locale.ENGLISH;

    @Setter
    private String httpMethod;

    @Setter
    private String path;

    public TraceContext(String labSessionId, String laboratoryId, String scenarioId) {
        this(UUID.randomUUID().toString().replace("-", ""), labSessionId, laboratoryId, scenarioId);
    }

    /**
     * A context that reuses an existing trace id, e.g. the OpenTelemetry trace of the same request (TE-04), so the
     * learning trace and the Jaeger trace share one id. Falls back to a random id when {@code traceId} is not 32
     * lowercase hex characters (both id formats use that shape) or is the all-zero id of a no-op span.
     */
    public static TraceContext withTraceId(
            String traceId, String labSessionId, String laboratoryId, String scenarioId) {
        if (traceId == null || !TRACE_ID.matcher(traceId).matches() || INVALID_TRACE_ID.equals(traceId)) {
            return new TraceContext(labSessionId, laboratoryId, scenarioId);
        }
        return new TraceContext(traceId, labSessionId, laboratoryId, scenarioId);
    }

    private TraceContext(String traceId, String labSessionId, String laboratoryId, String scenarioId) {
        this.traceId = traceId;
        this.labSessionId = labSessionId;
        this.laboratoryId = laboratoryId;
        this.scenarioId = scenarioId;
    }

    /**
     * A worker-thread view of this context for async task execution (TE-03).
     * <ul>
     *   <li><b>Shared:</b> trace identity and the atomic counters — event ordering stays unique and monotonic
     *       across the request thread and every worker.</li>
     *   <li><b>Seeded:</b> the fork's span stack starts with the span that was active when the task was
     *       submitted, so the worker's events become children of the submitting span (deterministic parent).</li>
     *   <li><b>Not inherited:</b> the transaction stack — a Spring transaction never crosses an async
     *       boundary, and the request thread's {@code ArrayDeque}s are not thread-safe by design.</li>
     * </ul>
     */
    TraceContext fork() {
        TraceContext view = new TraceContext(traceId, labSessionId, laboratoryId, scenarioId);
        view.sequence = sequence;
        view.sqlCount = sqlCount;
        view.transactionCounter = transactionCounter;
        view.locale = locale;
        view.httpMethod = httpMethod;
        view.path = path;
        String submittingSpan = spanStack.peek();
        if (submittingSpan != null) {
            view.spanStack.push(submittingSpan);
        }
        return view;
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
