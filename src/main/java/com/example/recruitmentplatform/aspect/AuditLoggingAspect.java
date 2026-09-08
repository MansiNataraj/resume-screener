package com.example.recruitmentplatform.aspect;

import java.lang.reflect.Method;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.example.recruitmentplatform.security.CurrentUserService;
import com.example.recruitmentplatform.service.AuditService;

/**
 * Cross-cutting audit logging for the small, fixed set of recruiter
 * actions annotated {@code @Audited} (JD create/update/deactivate,
 * resume upload, screening batch start/complete, email sent, report
 * generated). Without this, every one of those service methods would
 * need its own "who did this and what did it affect" logging call -
 * exactly the kind of repeated, incidental code AOP is meant to pull out
 * of business logic.
 *
 * This aspect deliberately does NOT try to be a generic reflection
 * framework: it only recognizes a handful of common accessor method
 * names (getId/id, getCandidateId, getJobDescriptionId) when looking for
 * a resource id on the method's return value, and similarly for a short
 * human-readable label (getTitle/title, getCandidateName). When a
 * result's shape doesn't match any of those, the audit row is still
 * written with resourceId/label left null rather than failing the
 * underlying business operation - auditing must never be able to break
 * the feature it's observing.
 */
@Aspect
@Component
public class AuditLoggingAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditLoggingAspect.class);

    private static final String[] ID_ACCESSORS = {"getId", "id", "getCandidateId", "candidateId"};
    private static final String[] LABEL_ACCESSORS = {"getTitle", "title", "getCandidateName", "candidateName", "getEmail", "email"};

    private final AuditService auditService;
    private final CurrentUserService currentUserService;

    public AuditLoggingAspect(AuditService auditService, CurrentUserService currentUserService) {
        this.auditService = auditService;
        this.currentUserService = currentUserService;
    }

    @AfterReturning(pointcut = "@annotation(audited)", returning = "result")
    public void logAuditedAction(JoinPoint joinPoint, Audited audited, Object result) {
        try {
            String actor = currentUserService.getCurrentUserEmailOrNull();
            Long resourceId = tryInvokeForLong(result, ID_ACCESSORS);
            if (resourceId == null) {
                resourceId = firstLongArgument(joinPoint);
            }
            String label = tryInvokeForString(result, LABEL_ACCESSORS);

            String message = ((MethodSignature) joinPoint.getSignature()).getMethod().getName()
                    + (label != null ? " - " + label : "");

            auditService.record(actor, audited.action(), audited.resourceType(), resourceId, message);
        } catch (Exception e) {
            // Never let audit logging itself break the request it's observing.
            log.warn("Failed to write audit log for {}: {}", joinPoint.getSignature(), e.getMessage());
        }
    }

    private Long firstLongArgument(JoinPoint joinPoint) {
        for (Object arg : joinPoint.getArgs()) {
            if (arg instanceof Long l) {
                return l;
            }
        }
        return null;
    }

    private Long tryInvokeForLong(Object target, String[] methodNames) {
        Object value = tryInvoke(target, methodNames);
        return value instanceof Long l ? l : null;
    }

    private String tryInvokeForString(Object target, String[] methodNames) {
        Object value = tryInvoke(target, methodNames);
        return value instanceof String s ? s : null;
    }

    private Object tryInvoke(Object target, String[] methodNames) {
        if (target == null) {
            return null;
        }
        for (String methodName : methodNames) {
            try {
                Method method = target.getClass().getMethod(methodName);
                return method.invoke(target);
            } catch (Exception ignored) {
                // Not present on this type - try the next candidate accessor.
            }
        }
        return null;
    }
}
