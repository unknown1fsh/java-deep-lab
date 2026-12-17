package com.javadeeplab.trace.context;

import java.util.Optional;

/**
 * ThreadLocal holder. The servlet filter sets it at request start and ALWAYS clears it in {@code finally}:
 * Tomcat reuses threads, so a forgotten ThreadLocal would leak one request's trace into another.
 */
public final class TraceContextHolder {

    private static final ThreadLocal<TraceContext> CURRENT = new ThreadLocal<>();

    private TraceContextHolder() {
    }

    public static Optional<TraceContext> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static void set(TraceContext context) {
        CURRENT.set(context);
    }

    public static void clear() {
        CURRENT.remove();
    }
}
