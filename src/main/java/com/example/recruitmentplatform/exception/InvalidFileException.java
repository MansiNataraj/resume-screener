package com.example.recruitmentplatform.exception;

/**
 * Thrown when an uploaded resume file fails validation
 * (wrong type, empty, missing, etc).
 */
public class InvalidFileException extends RuntimeException {

    public InvalidFileException(String message) {
        super(message);
    }
}
