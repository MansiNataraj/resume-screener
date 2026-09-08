package com.example.recruitmentplatform.exception;

/**
 * Container for this application's custom exception types.
 *
 * These are deliberately kept as plain, one-purpose RuntimeException
 * subclasses (that's the concept worth demonstrating: a dedicated
 * exception type per failure case, handled centrally by
 * {@link GlobalExceptionHandler}) - grouping them as nested static
 * classes in one file just avoids one tiny file per exception, without
 * changing what each type is or how it's thrown/caught. Call sites use
 * a static import (e.g. {@code import static
 * com.example.recruitmentplatform.exception.ApiExceptions.CandidateNotFoundException;})
 * so the unqualified name reads exactly as it did before.
 */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    /** Thrown when the AI screening call fails, times out, or returns a
     * response that can't be parsed into a valid AiScreeningResult. */
    public static class AiScreeningException extends RuntimeException {
        public AiScreeningException(String message) {
            super(message);
        }

        public AiScreeningException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Thrown when a candidate is looked up by an id that doesn't exist. */
    public static class CandidateNotFoundException extends RuntimeException {
        public CandidateNotFoundException(Long id) {
            super("Candidate not found with id: " + id);
        }
    }

    /** Thrown when registering with an email address that's already in use. */
    public static class DuplicateEmailException extends RuntimeException {
        public DuplicateEmailException(String email) {
            super("An account with email " + email + " already exists");
        }
    }

    public static class EmailSendException extends RuntimeException {
        public EmailSendException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Thrown when an uploaded resume file fails validation
     * (wrong type, empty, missing, etc). */
    public static class InvalidFileException extends RuntimeException {
        public InvalidFileException(String message) {
            super(message);
        }
    }

    /** Generic 400 for a request that fails a business-rule check that doesn't
     * warrant its own dedicated exception type (e.g. an invalid topN value,
     * an unknown email type). */
    public static class InvalidRequestException extends RuntimeException {
        public InvalidRequestException(String message) {
            super(message);
        }
    }

    /** Thrown when a job description is looked up by an id that doesn't exist. */
    public static class JobDescriptionNotFoundException extends RuntimeException {
        public JobDescriptionNotFoundException(Long id) {
            super("Job description not found with id: " + id);
        }
    }

    public static class ReportNotFoundException extends RuntimeException {
        public ReportNotFoundException(Long id) {
            super("Report not found with id: " + id);
        }
    }

    /** Thrown when a candidate exists but their resume file cannot be found
     * on disk (e.g. it was manually deleted from the uploads directory). */
    public static class ResumeNotFoundException extends RuntimeException {
        public ResumeNotFoundException(Long candidateId) {
            super("Resume file not found for candidate id: " + candidateId);
        }
    }

    /** Thrown when text cannot be extracted from a candidate's resume PDF -
     * either because the PDF has no extractable text, or because a candidate
     * is being screened before any text was ever extracted for them. */
    public static class ResumeTextExtractionException extends RuntimeException {
        public ResumeTextExtractionException(String message) {
            super(message);
        }
    }

    public static class ScreeningBatchNotFoundException extends RuntimeException {
        public ScreeningBatchNotFoundException(Long id) {
            super("Screening batch not found with id: " + id);
        }
    }
}
