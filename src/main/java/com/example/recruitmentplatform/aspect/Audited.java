package com.example.recruitmentplatform.aspect;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static com.example.recruitmentplatform.entity.Enums.AuditAction;

/**
 * Marks a service method whose successful completion should produce one
 * AuditLog row, via AuditLoggingAspect. Used for events whose action is
 * fixed by which method ran (creating a JD is always JD_CREATED); a
 * method whose action depends on runtime data (e.g. recording a
 * recruiter decision, which can be SELECTED, HOLD, or REJECTED) calls
 * AuditService directly instead - annotating every branch with a
 * different fixed action would be more confusing than just logging it
 * explicitly at the point that already knows the outcome.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audited {
    AuditAction action();

    String resourceType();
}
