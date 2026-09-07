package com.example.recruitmentplatform.exception;

/**
 * Thrown when the AI screening call fails, times out, or returns a
 * response that can't be parsed into a valid AiScreeningResult.
 */
public class AiScreeningException extends RuntimeException {

    public AiScreeningException(String message) {
        super(message);
    }

    public AiScreeningException(String message, Throwable cause) {
        super(message, cause);
    }
}
