package com.example.recruitmentplatform.exception;

/**
 * Thrown when registering with an email address that's already in use.
 */
public class DuplicateEmailException extends RuntimeException {
    public DuplicateEmailException(String email) {
        super("An account with email " + email + " already exists");
    }
}
