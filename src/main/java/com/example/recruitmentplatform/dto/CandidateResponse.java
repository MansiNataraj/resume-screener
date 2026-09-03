package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

/**
 * Candidate data returned to the client.
 */
public record CandidateResponse(
        Long id,
        String name,
        String email,
        String phone,
        String resumeFileName,
        Long jobDescriptionId,
        String jobDescriptionTitle,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
