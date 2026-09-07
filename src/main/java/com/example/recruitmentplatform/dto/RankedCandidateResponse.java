package com.example.recruitmentplatform.dto;

public record RankedCandidateResponse(
        int rank,
        Long candidateId,
        String candidateName,
        String candidateEmail,
        Integer matchPercentage,
        String summary,
        String aiRecommendation
) {
}
