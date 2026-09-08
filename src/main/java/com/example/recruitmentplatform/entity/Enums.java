package com.example.recruitmentplatform.entity;

/**
 * Container for this application's small, single-purpose JPA-mapped
 * enums. None of these carries behavior or a distinct concept on its
 * own - grouping them here just avoids one tiny file per enum. Each
 * @Entity that stores one of these persists it with
 * {@code @Enumerated(EnumType.STRING)}, exactly as before; call sites use
 * a static import (e.g. {@code import static
 * com.example.recruitmentplatform.entity.Enums.JobStatus;}) so the
 * unqualified name reads exactly as it did before.
 */
public final class Enums {

    private Enums() {
    }

    /**
     * The AI's own suggested strength-of-match label, distinct from the
     * recruiter's final decision (see RecruiterDecision). This is a
     * screening aid: the recruiter, not the AI, makes the actual call.
     */
    public enum AiRecommendation {
        STRONG_MATCH,
        GOOD_MATCH,
        WEAK_MATCH,
        NOT_A_MATCH
    }

    /**
     * The fixed vocabulary of recruiter actions the audit log records. Kept
     * as an enum (rather than a free-text string) so every log row uses one
     * of a known, reportable set of event types.
     */
    public enum AuditAction {
        JD_CREATED,
        JD_UPDATED,
        JD_DELETED,
        RESUME_UPLOADED,
        SCREENING_STARTED,
        SCREENING_COMPLETED,
        CANDIDATE_DECISION_RECORDED,
        EMAIL_SENT,
        REPORT_GENERATED
    }

    public enum EmailStatus {
        SENT,
        FAILED
    }

    public enum EmailType {
        SELECTED_CANDIDATE,
        NEXT_STAGE_INVITATION,
        ALTERNATIVE_ROLE_SUGGESTION,
        ASSESSMENT_INVITATION,
        REJECTION
    }

    public enum JobStatus {
        ACTIVE,
        INACTIVE
    }

    /**
     * The recruiter's own decision for a candidate's application to one JD -
     * separate from (and always overriding) the AI's recommendation. Every
     * application starts PENDING_REVIEW; a recruiter explicitly moves it from
     * there.
     */
    public enum RecruiterDecision {
        PENDING_REVIEW,
        SELECTED,
        HOLD,
        REJECTED
    }

    /**
     * A single role: every registered user is a recruiter. There is
     * intentionally no separate admin role - this app never had a distinct
     * set of admin-only capabilities, so keeping two roles around only added
     * a confusing choice at registration with no functional difference.
     */
    public enum Role {
        RECRUITER
    }

    /**
     * Lifecycle of one bulk-resume screening batch. PENDING means the batch
     * row exists but the coordinator thread hasn't picked it up yet;
     * PROCESSING means resumes are actively being worked through the
     * BlockingQueue/worker-pool pipeline. PARTIALLY_COMPLETED distinguishes
     * "some resumes failed" from a clean COMPLETED, without treating the
     * whole batch as a failure over one bad PDF.
     */
    public enum ScreeningBatchStatus {
        PENDING,
        PROCESSING,
        COMPLETED,
        PARTIALLY_COMPLETED,
        FAILED
    }
}
