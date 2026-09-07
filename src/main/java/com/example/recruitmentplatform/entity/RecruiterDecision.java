package com.example.recruitmentplatform.entity;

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
