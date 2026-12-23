package com.javadeeplab.shared.exception;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Central translation of exceptions to RFC 9457 {@link ProblemDetail} responses.
 * Technical details (SQL, stack traces) are never sent to the client — only to the log and the trace (sanitized).
 */
// Runs before Spring's built-in ProblemDetailsExceptionHandler so our trace-aware handlers win.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String SKU_CONSTRAINT = "uk_product_sku";

    private final TraceRecorder recorder;
    private final ProblemDetailFactory problems;

    public GlobalExceptionHandler(TraceRecorder recorder, ProblemDetailFactory problems) {
        this.recorder = recorder;
        this.problems = problems;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<Map<String, Object>> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toFieldError)
                .toList();
        recorder.record(TraceRecorder.event(
                        EventType.VALIDATION,
                        Layer.VALIDATION,
                        "Bean Validation failed: " + fieldErrors.size() + " field error(s)")
                .status(TraceStatus.FAILED)
                .className(ex.getParameter().getContainingClass().getName())
                .methodName(
                        ex.getParameter().getMethod() == null
                                ? null
                                : ex.getParameter().getMethod().getName())
                .annotation("@Valid")
                .outputSummary(recorder.sanitizer().summarize(fieldErrors))
                .data(Map.of("fieldErrors", fieldErrors))
                .explanation(TraceText.get("validation.failed"))
                .educationalNote(TraceText.get("validation.failFast")));
        ProblemDetail problem = problems.create(
                ErrorCode.VALIDATION_FAILED, "Request body contains invalid fields", request.getRequestURI());
        problem.setProperty("fieldErrors", fieldErrors);
        return respond(problem, ex);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleMethodValidation(
            HandlerMethodValidationException ex, HttpServletRequest request) {
        return respond(
                problems.create(ErrorCode.VALIDATION_FAILED, "Request parameters are invalid", request.getRequestURI()),
                ex);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ProblemDetail> handleMalformed(Exception ex, HttpServletRequest request) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof RequestBodyTooLargeException tooLarge) {
                return respond(
                        problems.create(ErrorCode.REQUEST_TOO_LARGE, tooLarge.getMessage(), request.getRequestURI()),
                        ex);
            }
        }
        return respond(
                problems.create(ErrorCode.MALFORMED_REQUEST, "Request could not be read", request.getRequestURI()), ex);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusiness(BusinessException ex, HttpServletRequest request) {
        return respond(problems.create(ex.getErrorCode(), ex.getMessage(), request.getRequestURI()), ex);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        // Same message for unknown user and wrong password: no user enumeration.
        ErrorCode code = ex instanceof AccountStatusException
                ? ErrorCode.AUTH_ACCOUNT_UNAVAILABLE
                : ErrorCode.AUTH_INVALID_CREDENTIALS;
        return respond(problems.create(code, code.title(), request.getRequestURI()), ex);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return respond(
                problems.create(
                        ErrorCode.ACCESS_DENIED,
                        "You do not have permission to perform this operation",
                        request.getRequestURI()),
                ex);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(
            OptimisticLockingFailureException ex, HttpServletRequest request) {
        return respond(
                problems.create(
                        ErrorCode.PRODUCT_VERSION_CONFLICT,
                        "The resource was modified concurrently. Reload and retry.",
                        request.getRequestURI()),
                ex);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        String constraint = constraintName(ex);
        ProblemDetail problem = SKU_CONSTRAINT.equalsIgnoreCase(constraint)
                ? problems.create(
                        ErrorCode.PRODUCT_SKU_ALREADY_EXISTS,
                        "A product with this SKU already exists",
                        request.getRequestURI())
                : problems.create(
                        ErrorCode.DATA_INTEGRITY_VIOLATION,
                        "The request violates a data integrity rule",
                        request.getRequestURI());
        if (constraint != null) {
            problem.setProperty("constraint", constraint);
        }
        return respond(problem, ex);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return respond(
                problems.create(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "No endpoint " + request.getMethod() + " " + request.getRequestURI(),
                        request.getRequestURI()),
                ex);
    }

    /** Framework-level status signals (e.g. an unknown trace id) keep their status instead of becoming a 500. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatus(ResponseStatusException ex, HttpServletRequest request) {
        ErrorCode code = ex.getStatusCode().value() == 404
                ? ErrorCode.RESOURCE_NOT_FOUND
                : ex.getStatusCode().is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL_ERROR;
        // A server error's reason may describe internals; only client errors echo it.
        String detail = ex.getStatusCode().is4xxClientError() && ex.getReason() != null ? ex.getReason() : code.title();
        ResponseEntity<ProblemDetail> response =
                respond(problems.create(code, ex.getStatusCode(), detail, request.getRequestURI()), ex);
        return ResponseEntity.status(response.getStatusCode())
                .headers(ex.getHeaders())
                .body(response.getBody());
    }

    /**
     * The client went away (closed tab, reconnecting SSE stream). The response is no longer usable, so there is
     * nothing to write: answering with a ProblemDetail would fail again on a {@code text/event-stream} response.
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleClientGone(AsyncRequestNotUsableException ex, HttpServletRequest request) {
        log.debug("Client disconnected from {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(
                problems.create(
                        ErrorCode.INTERNAL_ERROR,
                        "An unexpected error occurred. Use the traceId to find details in the logs.",
                        request.getRequestURI()),
                ex);
    }

    private ResponseEntity<ProblemDetail> respond(ProblemDetail problem, Exception ex) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("exception", ex.getClass().getName());
        data.put("status", problem.getStatus());
        data.put(
                "errorCode",
                problem.getProperties() == null ? null : problem.getProperties().get("errorCode"));
        recorder.record(TraceRecorder.event(
                        EventType.EXCEPTION,
                        Layer.DISPATCHER,
                        ex.getClass().getSimpleName() + " → " + problem.getStatus())
                .status(TraceStatus.FAILED)
                .className(GlobalExceptionHandler.class.getName())
                .methodName("handle")
                .annotation("@RestControllerAdvice")
                .outputSummary(problem.getDetail())
                .data(data)
                .explanation(TraceText.get("exception.mapping"))
                .educationalNote(TraceText.get("exception.logs")));
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    private static Map<String, Object> toFieldError(FieldError error) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("field", error.getField());
        map.put("message", error.getDefaultMessage());
        map.put("rejectedValue", error.getRejectedValue());
        return map;
    }

    private static String constraintName(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
            current = current.getCause();
        }
        return null;
    }
}
