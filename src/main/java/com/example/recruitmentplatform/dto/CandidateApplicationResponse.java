package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

/**
 * A candidate as they relate to one specific job description - used when
 * listing applicants for a JD. Includes the latest AI match percentage
 * (if screened) plus the recruiter's own decision, which is what's
 * actually authoritative - see RankingService for why AI ranking alone
 * never marks anyone SELECTED.
 */
public record CandidateApplicationResponse(
        Long candidateId,
        String name,
        String email,
        String phone,
        Long jobDescriptionId,
        String jobDescriptionTitle,
        LocalDateTime appliedAt,
        Integer latestMatchPercentage,
        String aiRecommendation,
        String recruiterDecision,
        LocalDateTime decisionAt,
        String recruiterNotes
) {
}
