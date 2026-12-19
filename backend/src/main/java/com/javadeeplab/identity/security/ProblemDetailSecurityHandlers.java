package com.javadeeplab.identity.security;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ProblemDetailFactory;
import com.javadeeplab.shared.i18n.RequestLocaleResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

/**
 * 401/403 produced inside the security filter chain (before DispatcherServlet) never reach
 * {@code @RestControllerAdvice}; these handlers give them the same RFC 9457 body.
 * The bearer delegates keep the standard {@code WWW-Authenticate: Bearer ...} header.
 */
@Component
public class ProblemDetailSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final BearerTokenAuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();
    private final BearerTokenAccessDeniedHandler bearerDeniedHandler = new BearerTokenAccessDeniedHandler();
    private final ObjectMapper objectMapper;
    private final ProblemDetailFactory problems;

    public ProblemDetailSecurityHandlers(ObjectMapper objectMapper, ProblemDetailFactory problems) {
        this.objectMapper = objectMapper;
        this.problems = problems;
    }

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        bearerEntryPoint.commence(request, response, authException);
        String detail = request.getHeader("Authorization") == null
                ? "Authentication is required: send 'Authorization: Bearer <token>'"
                : "The bearer token is invalid or expired";
        write(
                response,
                problems.create(
                        ErrorCode.AUTH_REQUIRED,
                        ErrorCode.AUTH_REQUIRED.status(),
                        detail,
                        request.getRequestURI(),
                        RequestLocaleResolver.resolve(request)));
    }

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        bearerDeniedHandler.handle(request, response, accessDeniedException);
        write(
                response,
                problems.create(
                        ErrorCode.ACCESS_DENIED,
                        ErrorCode.ACCESS_DENIED.status(),
                        "You do not have permission to access this resource",
                        request.getRequestURI(),
                        RequestLocaleResolver.resolve(request)));
    }

    private void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
