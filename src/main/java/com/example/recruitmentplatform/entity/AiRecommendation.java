package com.example.recruitmentplatform.entity;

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
