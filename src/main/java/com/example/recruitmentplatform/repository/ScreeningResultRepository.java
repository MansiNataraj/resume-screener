package com.example.recruitmentplatform.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.recruitmentplatform.entity.ScreeningResult;

public interface ScreeningResultRepository extends JpaRepository<ScreeningResult, Long> {

    /** Most recent screening result for a candidate against a given job description. */
    @Query("SELECT r FROM ScreeningResult r WHERE r.candidate.id = :candidateId "
            + "AND r.jobDescription.id = :jobDescriptionId ORDER BY r.screenedAt DESC LIMIT 1")
    Optional<ScreeningResult> findLatestScreeningResult(
            @Param("candidateId") Long candidateId, @Param("jobDescriptionId") Long jobDescriptionId);
}
