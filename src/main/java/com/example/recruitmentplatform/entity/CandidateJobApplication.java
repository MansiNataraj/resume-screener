package com.example.recruitmentplatform.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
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
import jakarta.persistence.UniqueConstraint;

import static com.example.recruitmentplatform.entity.Enums.RecruiterDecision;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Records that a candidate applied to (had a resume submitted for) a
 * specific job description. This is the many-to-many link between
 * Candidate and JobDescription - a candidate can have many applications,
 * a JD can have many applicants.
 */
@Entity
@Table(name = "candidate_job_applications",
        uniqueConstraints = @UniqueConstraint(columnNames = {"candidate_id", "job_description_id"}))
@Getter
@Setter
@NoArgsConstructor
public class CandidateJobApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_description_id", nullable = false)
    private JobDescription jobDescription;

    @Column(name = "applied_at", nullable = false, updatable = false)
    private LocalDateTime appliedAt;

    /**
     * The recruiter's own call on this candidate for this JD - separate
     * from (and always the authoritative decision over) the AI's
     * recommendation stored on ScreeningResult. Every NEW application
     * starts PENDING_REVIEW (the Java-level default below) until a
     * recruiter explicitly records a decision via
     * CandidateService#recordDecision.
     *
     * Deliberately NOT nullable=false at the column level: this field was
     * added after the table already had rows in it, and a NOT NULL column
     * can't be added to a populated table without a value for the
     * existing rows - Hibernate's ddl-auto=update would (silently, from a
     * log warning easy to miss) fail to add the column at all, which is
     * exactly the bug this comment replaced. Existing rows read back as
     * null here; toApplicationResponse() treats that the same as
     * PENDING_REVIEW rather than assuming non-null.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "recruiter_decision")
    private RecruiterDecision recruiterDecision = RecruiterDecision.PENDING_REVIEW;

    @Column(name = "decision_at")
    private LocalDateTime decisionAt;

    @Column(name = "recruiter_notes", columnDefinition = "TEXT")
    private String recruiterNotes;

    @PrePersist
    protected void onCreate() {
        this.appliedAt = LocalDateTime.now();
    }
}
