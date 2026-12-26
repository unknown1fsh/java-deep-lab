package com.javadeeplab.shared.exception;

import java.util.Locale;

import org.springframework.http.HttpStatus;

/** Stable, documented API error codes (docs/tr/API_GUIDELINES.md). */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Validation failed"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Malformed request"),
    INVALID_SORT_PROPERTY(HttpStatus.BAD_REQUEST, "Invalid sort property"),
    AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid credentials"),
    AUTH_ACCOUNT_UNAVAILABLE(HttpStatus.UNAUTHORIZED, "Account unavailable"),
    AUTH_REQUIRED(HttpStatus.UNAUTHORIZED, "Authentication required"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Access denied"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),
    PRODUCT_SKU_ALREADY_EXISTS(HttpStatus.CONFLICT, "Product SKU already exists"),
    PRODUCT_VERSION_CONFLICT(HttpStatus.CONFLICT, "Product was modified by someone else"),
    DATA_INTEGRITY_VIOLATION(HttpStatus.CONFLICT, "Data integrity violation"),
    JVM_LAB_BUSY(HttpStatus.CONFLICT, "Another JVM lab process is running"),
    VIRTUAL_THREADS_LAB_BUSY(HttpStatus.CONFLICT, "Another virtual threads experiment is running"),
    LABORATORY_NOT_RESETTABLE(HttpStatus.BAD_REQUEST, "Laboratory cannot be reset"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
    REQUEST_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Request too large"),
    KEYCLOAK_LAB_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Local Keycloak unavailable"),
    PROTECTION_MODE(HttpStatus.SERVICE_UNAVAILABLE, "Temporarily protected"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error");

    private final HttpStatus status;
    private final String title;

    ErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    public String typeUri() {
        // Locale.ROOT: with a Turkish default locale "I".toLowerCase() is "ı" (dotless) → "auth-requıred".
        return "https://javadeeplab.dev/problems/"
                + name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
