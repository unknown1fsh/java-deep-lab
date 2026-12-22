package com.javadeeplab.publicdemo.web;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ProblemDetailFactory;
import com.javadeeplab.shared.i18n.RequestLocaleResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

/** Writes an RFC 9457 problem from a servlet filter, where no controller advice runs. */
@Component
class ProblemResponseWriter {

    private final ObjectMapper objectMapper;
    private final ProblemDetailFactory problems;

    ProblemResponseWriter(ObjectMapper objectMapper, ProblemDetailFactory problems) {
        this.objectMapper = objectMapper;
        this.problems = problems;
    }

    void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code, String detail)
            throws IOException {
        ProblemDetail problem = problems.create(
                code, code.status(), detail, request.getRequestURI(), RequestLocaleResolver.resolve(request));
        // These responses end the chain before Spring Security adds its headers; keep the essential ones.
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
