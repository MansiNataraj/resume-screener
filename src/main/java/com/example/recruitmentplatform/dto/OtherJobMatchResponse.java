package com.example.recruitmentplatform.dto;

public record OtherJobMatchResponse(
        Long candidateId,
        String candidateName,
        Long originalJobDescriptionId,
        String originalJobTitle,
        Integer originalMatchPercentage,
        Long alternativeJobDescriptionId,
        String alternativeJobTitle,
        Integer alternativeMatchPercentage,
        String explanation
) {
}
