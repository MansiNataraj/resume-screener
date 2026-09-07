package com.example.recruitmentplatform.dto;

import java.time.LocalDateTime;

/**
 * Job description data returned to the client. Kept separate from the
 * entity so the API shape doesn't change every time the entity does.
 */
public record JobDescriptionResponse(
        Long id,
        String title,
        String department,
        String description,
        String requiredSkills,
        String preferredSkills,
        String responsibilities,
        Integer minimumExperience,
        String location,
        String employmentType,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
