package com.example.recruitmentplatform.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Fields a recruiter submits when creating or updating a job description.
 */
public record JobDescriptionRequest(

        @NotBlank(message = "Title must not be blank")
        String title,

        String department,

        @NotBlank(message = "Description must not be blank")
        String description,

        String requiredSkills,

        String preferredSkills,

        String responsibilities,

        @Min(value = 0, message = "Minimum experience cannot be negative")
        Integer minimumExperience,

        String location,

        String employmentType
) {
}
