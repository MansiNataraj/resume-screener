package com.example.recruitmentplatform.exception;

/**
 * Thrown when a candidate exists but their resume file cannot be found
 * on disk (e.g. it was manually deleted from the uploads directory).
 */
public class ResumeNotFoundException extends RuntimeException {

    public ResumeNotFoundException(Long candidateId) {
        super("Resume file not found for candidate id: " + candidateId);
    }
}
