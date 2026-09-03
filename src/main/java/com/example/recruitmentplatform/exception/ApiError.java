package com.example.recruitmentplatform.exception;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Simple, consistent shape for error responses returned by the API.
 * `fieldErrors` is only populated for validation failures.
 */
public record ApiError(
        LocalDateTime timestamp,
        int status,
        String error,
        String message,
        Map<String, String> fieldErrors
) {
}
