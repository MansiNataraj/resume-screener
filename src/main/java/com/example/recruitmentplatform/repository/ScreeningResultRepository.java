package com.example.recruitmentplatform.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.ScreeningResult;

public interface ScreeningResultRepository extends JpaRepository<ScreeningResult, Long> {

    Optional<ScreeningResult> findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(
            Long candidateId, Long jobDescriptionId);

    List<ScreeningResult> findByJobDescriptionIdOrderByScreenedAtDesc(Long jobDescriptionId);

    List<ScreeningResult> findByCandidateIdOrderByScreenedAtDesc(Long candidateId);
}
