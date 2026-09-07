package com.example.recruitmentplatform.entity;

/**
 * A single role: every registered user is a recruiter. There is
 * intentionally no separate admin role - this app never had a distinct
 * set of admin-only capabilities, so keeping two roles around only added
 * a confusing choice at registration with no functional difference.
 */
public enum Role {
    RECRUITER
}
