package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * API response for a candidate screening request - the AI screening
 * result plus which candidate and job description it applies to.
 *
 * Note: matchPercentage/recommendation are an AI-generated screening aid,
 * not an objective or final hiring decision - see
 * CandidateApplicationResponse#recruiterDecision for the recruiter's own
 * (authoritative) call.
 */
public record ScreeningResponse(
        Long candidateId,
        Long jobDescriptionId,
        Integer matchPercentage,
        String summary,
        List<String> matchingSkills,
        List<String> missingSkills,
        String relevantExperience,
        String experienceGap,
        String educationMatch,
        List<String> strengths,
        List<String> concerns,
        Map<String, String> evidence,
        String recommendation,
        LocalDateTime screenedAt
) {
}
