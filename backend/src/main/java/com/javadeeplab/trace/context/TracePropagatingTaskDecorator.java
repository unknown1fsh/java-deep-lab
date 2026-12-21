package com.javadeeplab.trace.context;

import java.util.Locale;
import java.util.Map;

import org.slf4j.MDC;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.task.TaskDecorator;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Carries the request context across a thread boundary (TE-03): the forked {@link TraceContext} (trace id, lab
 * session, submitting span, shared event counters), the SLF4J {@link MDC} map, the {@link SecurityContext} and the
 * Spring {@link Locale}.
 * <p>
 * Everything is captured on the <b>submitting</b> thread when the task is handed to the executor, so the parent span
 * is frozen at submission time — deterministic even when the request unwinds before the worker starts. The worker
 * gets its values set before the task runs and <b>everything is cleared afterwards</b>: pooled threads are reused,
 * and a leftover context would leak one request's trace into the next task (verified by test).
 * <p>
 * Works unchanged for platform-thread pools and virtual threads: the decorator only touches ThreadLocals around
 * the task, whatever thread the executor happens to run it on.
 */
public final class TracePropagatingTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable delegate) {
        TraceContext asyncView =
                TraceContextHolder.current().map(TraceContext::fork).orElse(null);
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        SecurityContext securityContext = SecurityContextHolder.getContext();
        Locale locale = LocaleContextHolder.getLocale();

        return () -> {
            if (asyncView != null) {
                TraceContextHolder.set(asyncView);
            }
            if (mdc != null) {
                MDC.setContextMap(mdc);
            }
            SecurityContextHolder.setContext(securityContext);
            LocaleContextHolder.setLocale(locale);
            try {
                delegate.run();
            } finally {
                TraceContextHolder.clear();
                MDC.clear();
                SecurityContextHolder.clearContext();
                LocaleContextHolder.resetLocaleContext();
            }
        };
    }
}
