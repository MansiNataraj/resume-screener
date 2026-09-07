package com.example.recruitmentplatform.exception;

/**
 * Generic 400 for a request that fails a business-rule check that doesn't
 * warrant its own dedicated exception type (e.g. an invalid topN value,
 * an unknown email type).
 */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
