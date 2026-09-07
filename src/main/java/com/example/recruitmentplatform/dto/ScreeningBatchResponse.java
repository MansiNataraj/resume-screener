package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

/**
 * Progress/status view of one bulk-resume screening batch. Returned
 * immediately (status PENDING) when a batch is created, and again from
 * GET /api/screenings/{id} as the recruiter polls for progress.
 */
public record ScreeningBatchResponse(
        Long id,
        Long jobDescriptionId,
        String status,
        int totalResumes,
        int processedResumes,
        int successfulResumes,
        int failedResumes,
        LocalDateTime createdAt,
        LocalDateTime startedAt,
        LocalDateTime completedAt
) {
}
