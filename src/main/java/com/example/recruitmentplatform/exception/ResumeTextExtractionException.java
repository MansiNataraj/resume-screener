package com.example.recruitmentplatform.exception;

/**
 * Thrown when text cannot be extracted from a candidate's resume PDF -
 * either because the PDF has no extractable text, or because a candidate
 * is being screened before any text was ever extracted for them.
 */
public class ResumeTextExtractionException extends RuntimeException {

    public ResumeTextExtractionException(String message) {
        super(message);
    }
}
