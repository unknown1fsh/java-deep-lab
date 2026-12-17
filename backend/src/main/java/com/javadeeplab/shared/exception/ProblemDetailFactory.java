package com.javadeeplab.shared.exception;

import java.net.URI;
import java.time.Instant;

import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Builds RFC 9457 problem details with the project's extension members (errorCode, traceId, timestamp). */
public final class ProblemDetailFactory {

    private ProblemDetailFactory() {
    }

    public static ProblemDetail create(ErrorCode code, String detail, String instance) {
        return create(code, code.status(), detail, instance);
    }

    public static ProblemDetail create(ErrorCode code, HttpStatusCode status, String detail, String instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(code.typeUri()));
        problem.setTitle(code.title());
        if (instance != null) {
            problem.setInstance(URI.create(instance));
        }
        problem.setProperty("errorCode", code.name());
        problem.setProperty("traceId", MDC.get("traceId"));
        problem.setProperty("timestamp", Instant.now().toString());
        return problem;
    }
}
