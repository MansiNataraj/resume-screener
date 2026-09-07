package com.example.recruitmentplatform.entity;

/**
 * Lifecycle of one bulk-resume screening batch. PENDING means the batch
 * row exists but the coordinator thread hasn't picked it up yet;
 * PROCESSING means resumes are actively being worked through the
 * BlockingQueue/worker-pool pipeline. PARTIALLY_COMPLETED distinguishes
 * "some resumes failed" from a clean COMPLETED, without treating the
 * whole batch as a failure over one bad PDF.
 */
public enum ScreeningBatchStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED
}
