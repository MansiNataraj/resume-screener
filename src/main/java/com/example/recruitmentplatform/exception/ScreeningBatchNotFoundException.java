package com.example.recruitmentplatform.exception;

public class ScreeningBatchNotFoundException extends RuntimeException {
    public ScreeningBatchNotFoundException(Long id) {
        super("Screening batch not found with id: " + id);
    }
}
