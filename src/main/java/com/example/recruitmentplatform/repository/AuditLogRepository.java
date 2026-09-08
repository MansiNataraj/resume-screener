package com.example.recruitmentplatform.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
