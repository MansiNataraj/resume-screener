package com.example.recruitmentplatform.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.EmailLog;
import static com.example.recruitmentplatform.entity.Enums.EmailStatus;
import static com.example.recruitmentplatform.entity.Enums.EmailType;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {
    List<EmailLog> findByCandidateId(Long candidateId);

    /**
     * Used to skip re-sending the same kind of email to the same candidate
     * about the same job description - e.g. so re-running "Email a
     * Category" a second time doesn't repeat-email everyone who already
     * got that message the first time.
     */
    boolean existsByCandidateIdAndJobDescription_IdAndEmailTypeAndStatus(
            Long candidateId, Long jobDescriptionId, EmailType emailType, EmailStatus status);
}
