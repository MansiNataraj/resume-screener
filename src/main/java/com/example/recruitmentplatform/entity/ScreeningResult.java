package com.example.recruitmentplatform.entity;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import static com.example.recruitmentplatform.entity.Enums.AiRecommendation;


/**
 * The persisted result of one AI screening of a candidate against a job
 * description. Skill lists are stored as comma-separated text rather than
 * a separate join table - simple, readable, and good enough at this scale.
 * Multiple rows can exist for the same candidate/JD pair over time so that
 * screening history is preserved; the most recent row is the current one.
 */
@Entity
@Table(name = "screening_results")
@Getter
@Setter
@NoArgsConstructor
public class ScreeningResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_description_id", nullable = false)
    private JobDescription jobDescription;

    @Column(name = "match_percentage", nullable = false)
    private Integer matchPercentage;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(name = "matching_skills", columnDefinition = "TEXT")
    private String matchingSkills;

    @Column(name = "missing_skills", columnDefinition = "TEXT")
    private String missingSkills;

    @Column(name = "relevant_experience", columnDefinition = "TEXT")
    private String relevantExperience;

    @Column(columnDefinition = "TEXT")
    private String strengths;

    @Column(columnDefinition = "TEXT")
    private String concerns;

    @Column(name = "experience_gap", columnDefinition = "TEXT")
    private String experienceGap;

    @Column(name = "education_match", columnDefinition = "TEXT")
    private String educationMatch;

    /**
     * The AI's own suggested strength-of-match label. This is NOT the
     * final decision - see CandidateJobApplication#recruiterDecision for
     * that. Nullable because screening results persisted before this
     * field existed won't have one.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "recommendation")
    private AiRecommendation recommendation;

    /**
     * Short evidence quotes/paraphrases backing up individual matching or
     * missing skills, e.g. {"Java": "3 years building Spring Boot
     * services..."}. Stored as a single JSON column (see
     * StringMapConverter) rather than a separate evidence table - this is
     * what makes a match percentage explainable instead of a bare number.
     */
    @Convert(converter = StringMapConverter.class)
    @Column(columnDefinition = "TEXT")
    private Map<String, String> evidence = new LinkedHashMap<>();

    @Column(name = "screened_at", nullable = false, updatable = false)
    private LocalDateTime screenedAt;

    @PrePersist
    protected void onCreate() {
        this.screenedAt = LocalDateTime.now();
    }
}
