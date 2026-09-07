package com.example.recruitmentplatform.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.CandidateReport;

public interface CandidateReportRepository extends JpaRepository<CandidateReport, Long> {
    List<CandidateReport> findByJobDescriptionId(Long jobDescriptionId);
    List<CandidateReport> findByCandidateIdAndJobDescriptionId(Long candidateId, Long jobDescriptionId);

    /** Used by ResourceOwnershipService to authorize a report download. */
    boolean existsByIdAndJobDescription_Owner_Email(Long id, String ownerEmail);
}
