package com.example.recruitmentplatform.exception;

/**
 * Thrown when a candidate is looked up by an id that doesn't exist.
 */
public class CandidateNotFoundException extends RuntimeException {

    public CandidateNotFoundException(Long id) {
        super("Candidate not found with id: " + id);
    }
}
