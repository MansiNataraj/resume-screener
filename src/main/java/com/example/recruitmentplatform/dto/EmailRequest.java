package com.example.recruitmentplatform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record EmailRequest(
        @NotNull(message = "candidateId must be provided")
        Long candidateId,

        Long jobDescriptionId,

        @NotBlank(message = "emailType must be provided")
        String emailType,

        String customMessage
) {
}
