package com.javadeeplab.shared.exception;

/**
 * Expected, domain-level failure. Unchecked on purpose: it crosses {@code @Transactional} boundaries and
 * triggers rollback by Spring's default rule (RuntimeException → rollback).
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
