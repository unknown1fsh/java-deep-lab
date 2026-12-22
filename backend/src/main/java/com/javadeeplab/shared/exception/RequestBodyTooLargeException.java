package com.javadeeplab.shared.exception;

import java.io.IOException;

/**
 * Thrown while a request body is read once it passes the configured size. Mapped to {@code 413} even when a message
 * converter wraps it (e.g. a chunked JSON body that has no {@code Content-Length} to reject up front).
 */
public class RequestBodyTooLargeException extends IOException {

    public RequestBodyTooLargeException(long maxBytes) {
        super("Request body exceeds " + maxBytes + " bytes");
    }
}
