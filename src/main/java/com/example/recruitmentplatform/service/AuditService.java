package com.example.recruitmentplatform.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.example.recruitmentplatform.entity.Enums.AuditAction;
import com.example.recruitmentplatform.entity.AuditLog;
import com.example.recruitmentplatform.repository.AuditLogRepository;

/**
 * Persists audit trail entries. A thin wrapper around the repository -
 * its only real job is to exist as a stable, mockable seam that both
 * AuditLoggingAspect (for fixed-action events) and services with
 * data-dependent actions (e.g. recording a recruiter decision) can call.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public void record(String actor, AuditAction action, String resourceType, Long resourceId, String message) {
        AuditLog log = new AuditLog();
        log.setActor(actor != null ? actor : "system");
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setMessage(message);
        auditLogRepository.save(log);
    }

    public Page<AuditLog> getRecentActionsForActor(String actor, Pageable pageable) {
        return auditLogRepository.findByActorOrderByTimestampDesc(actor, pageable);
    }
}
