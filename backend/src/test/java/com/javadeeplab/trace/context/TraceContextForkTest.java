package com.javadeeplab.trace.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.Test;

/**
 * TE-03: {@link TraceContext#fork()} is the worker-thread view handed to async tasks. Identity and atomic counters
 * are shared; the mutable stacks are thread-confined and the transaction stack is not inherited.
 */
class TraceContextForkTest {

    @Test
    void forkSharesIdentityLocaleAndCounters() {
        TraceContext parent = new TraceContext("session-1", "lab-1", "scenario-1");
        parent.setLocale(Locale.of("tr"));
        parent.setHttpMethod("POST");
        parent.setPath("/api/v1/products");

        TraceContext fork = parent.fork();

        assertThat(fork.getTraceId()).isEqualTo(parent.getTraceId());
        assertThat(fork.getLabSessionId()).isEqualTo("session-1");
        assertThat(fork.getLaboratoryId()).isEqualTo("lab-1");
        assertThat(fork.getScenarioId()).isEqualTo("scenario-1");
        assertThat(fork.getLocale()).isEqualTo(Locale.of("tr"));
        assertThat(fork.getHttpMethod()).isEqualTo("POST");
        assertThat(fork.getPath()).isEqualTo("/api/v1/products");

        // Sequence numbers continue across both views instead of restarting per thread.
        int fromFork = fork.nextSequence();
        int fromParent = parent.nextSequence();
        assertThat(fromParent).isEqualTo(fromFork + 1);
    }

    @Test
    void forkSeedsItsSpanStackWithTheSubmittingSpanOnly() {
        TraceContext parent = new TraceContext("session-1", "lab-1", "scenario-1");
        String rootSpan = parent.newSpanId();
        parent.pushSpan(rootSpan);
        String submittingSpan = parent.newSpanId();
        parent.pushSpan(submittingSpan);

        TraceContext fork = parent.fork();

        // The worker becomes a child of the span that was active at submission — not the root.
        assertThat(fork.currentSpanId()).isEqualTo(submittingSpan);

        // Mutating the fork's stack never touches the request thread's stack.
        String workerSpan = fork.newSpanId();
        fork.pushSpan(workerSpan);
        assertThat(parent.currentSpanId()).isEqualTo(submittingSpan);
        fork.popSpan(workerSpan);
        assertThat(fork.currentSpanId()).isEqualTo(submittingSpan);
    }

    @Test
    void forkDoesNotInheritTheTransactionStack() {
        TraceContext parent = new TraceContext("session-1", "lab-1", "scenario-1");
        parent.beginTransaction();

        TraceContext fork = parent.fork();

        // A Spring transaction never crosses an async boundary.
        assertThat(fork.currentTransactionId()).isNull();
        // Transaction ids still come from the shared counter, so they stay unique per trace.
        assertThat(fork.beginTransaction()).isEqualTo("TX-2");
        assertThat(parent.currentTransactionId()).isEqualTo("TX-1");
    }
}
