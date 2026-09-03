package com.example.recruitmentplatform.exception;

/**
 * Thrown when a job description is looked up by an id that doesn't exist.
 */
public class JobDescriptionNotFoundException extends RuntimeException {

    public JobDescriptionNotFoundException(Long id) {
        super("Job description not found with id: " + id);
    }
}
