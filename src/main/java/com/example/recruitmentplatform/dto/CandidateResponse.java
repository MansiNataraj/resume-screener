package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

/**
 * Candidate profile data returned to the client - not tied to any single
 * job description (see CandidateApplicationResponse for the per-JD view).
 */
public record CandidateResponse(
        Long id,
        String name,
        String email,
        String phone,
        String resumeFileName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
