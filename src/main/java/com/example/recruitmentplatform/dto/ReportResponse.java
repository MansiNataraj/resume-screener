package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

public record ReportResponse(
        Long id,
        Long candidateId,
        String candidateName,
        Long jobDescriptionId,
        String jobDescriptionTitle,
        Integer matchPercentage,
        LocalDateTime generatedAt
) {
}
