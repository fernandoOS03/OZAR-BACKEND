package com.zendov.core.exceptions;

import lombok.Getter;

/**
 * Excepción lanzada cuando una IP o cuenta excede el límite permitido de peticiones (HTTP 429).
 */
@Getter
public class RateLimitExceededException extends RuntimeException {
    private final long retryAfterSeconds;

    public RateLimitExceededException(String message) {
        this(message, 60);
    }

    public RateLimitExceededException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
