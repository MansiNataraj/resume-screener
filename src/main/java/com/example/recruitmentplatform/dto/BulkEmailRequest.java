package com.example.recruitmentplatform.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * Sends the same email to every candidate in a list at once - used by the
 * Categorization tab's "Email everyone in this column" action, so the
 * recruiter doesn't have to look up and send to each candidate id one by
 * one.
 *
 * jobDescriptionId is required (not optional, unlike EmailRequest) because
 * it doubles as the authorization scope: the endpoint only allows sending
 * to candidates the recruiter can already see for that job description.
 */
public record BulkEmailRequest(
        @NotEmpty(message = "candidateIds must contain at least one id")
        List<Long> candidateIds,

        @NotNull(message = "jobDescriptionId must be provided")
        Long jobDescriptionId,

        @NotBlank(message = "emailType must be provided")
        String emailType,

        String customMessage
) {
}
