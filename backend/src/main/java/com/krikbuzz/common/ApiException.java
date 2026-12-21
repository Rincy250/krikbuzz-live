package com.krikbuzz.common;

import org.springframework.http.HttpStatus;

/** Throw this from any service to send a clean error to the client. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
