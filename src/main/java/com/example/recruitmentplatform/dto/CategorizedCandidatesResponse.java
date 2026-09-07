package com.example.recruitmentplatform.dto;

import java.util.List;

/**
 * The three logical buckets a recruiter reviews after screening every
 * applicant for a job description.
 */
public record CategorizedCandidatesResponse(
        Long jobDescriptionId,
        Integer selectionThreshold,
        List<RankedCandidateResponse> selected,
        List<RankedCandidateResponse> rejected,
        List<OtherJobMatchResponse> otherJobMatches
) {
}
