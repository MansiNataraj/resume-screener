package com.example.recruitmentplatform.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
    @Query("select case when count(e) > 0 then true else false end from EmailLog e "
            + "where e.candidate.id = :candidateId and e.jobDescription.id = :jobDescriptionId "
            + "and e.emailType = :emailType and e.status = :status")
    boolean alreadySent(
            @Param("candidateId") Long candidateId,
            @Param("jobDescriptionId") Long jobDescriptionId,
            @Param("emailType") EmailType emailType,
            @Param("status") EmailStatus status);
}
