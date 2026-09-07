package com.example.recruitmentplatform.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * How many top-ranked candidates the recruiter wants detailed reports for.
 */
public record TopNRequest(
        @NotNull(message = "topN must be provided")
        @Min(value = 1, message = "topN must be at least 1")
        Integer topN
) {
}
