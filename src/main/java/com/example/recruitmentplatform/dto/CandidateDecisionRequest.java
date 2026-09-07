package com.example.recruitmentplatform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * A recruiter's final decision on a candidate's application to one JD.
 * This is what actually moves a candidate to SELECTED/HOLD/REJECTED -
 * the AI's recommendation (on ScreeningResult) is only ever a suggestion.
 */
public record CandidateDecisionRequest(
        @NotNull(message = "jobDescriptionId must be provided")
        Long jobDescriptionId,

        @NotBlank(message = "decision must be provided")
        String decision,

        String notes
) {
}
