package com.javadeeplab.shared.exception;

import java.net.URI;
import java.time.Instant;
import java.util.Locale;

import org.slf4j.MDC;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/** Builds RFC 9457 problem details with the project's extension members (errorCode, traceId, timestamp). */
@Component
public final class ProblemDetailFactory {

    private final MessageSource messages;

    public ProblemDetailFactory(MessageSource messages) {
        this.messages = messages;
    }

    public ProblemDetail create(ErrorCode code, String detail, String instance) {
        return create(code, code.status(), detail, instance);
    }

    public ProblemDetail create(ErrorCode code, HttpStatusCode status, String detail, String instance) {
        return create(code, status, detail, instance, LocaleContextHolder.getLocale());
    }

    public ProblemDetail create(ErrorCode code, HttpStatusCode status, String detail, String instance, Locale locale) {
        String key = "problem." + code.name();
        String localizedDetail = Locale.ENGLISH.getLanguage().equals(locale.getLanguage())
                ? detail
                : messages.getMessage(key + ".detail", null, detail, locale);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, localizedDetail);
        problem.setType(URI.create(code.typeUri()));
        problem.setTitle(messages.getMessage(key + ".title", null, code.title(), locale));
        if (instance != null) {
            problem.setInstance(URI.create(instance));
        }
        problem.setProperty("errorCode", code.name());
        problem.setProperty("traceId", MDC.get("traceId"));
        problem.setProperty("timestamp", Instant.now().toString());
        return problem;
    }
}
