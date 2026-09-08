package com.example.recruitmentplatform.dto;

import java.util.List;
import java.util.Map;

import static com.example.recruitmentplatform.entity.Enums.AiRecommendation;

/**
 * Structured result the AI model returns for one candidate/JD screening.
 * Spring AI maps the model's JSON response directly into this record -
 * no manual string parsing of the model's output.
 *
 * `evidence` is what makes the score explainable: a short map of
 * skill/topic -> a quote or close paraphrase of the actual resume text
 * that backs it up (for both matching and missing skills), so a
 * recruiter looking at "Java: 82%, matching" can see WHY, not just THAT.
 */
public record AiScreeningResult(
        Integer matchPercentage,
        String summary,
        List<String> matchingSkills,
        List<String> missingSkills,
        String relevantExperience,
        String experienceGap,
        String educationMatch,
        List<String> strengths,
        List<String> concerns,
        Map<String, String> evidence,
        AiRecommendation recommendation
) {
}
