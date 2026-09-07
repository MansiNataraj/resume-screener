package com.example.recruitmentplatform.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.EmailLog;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {
    List<EmailLog> findByCandidateId(Long candidateId);
}
