package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

public record EmailLogResponse(
        Long id,
        Long candidateId,
        String recipientEmail,
        String emailType,
        String subject,
        String status,
        String errorMessage,
        LocalDateTime sentAt
) {
}
