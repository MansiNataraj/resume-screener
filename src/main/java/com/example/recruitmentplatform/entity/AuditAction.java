package com.example.recruitmentplatform.entity;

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
