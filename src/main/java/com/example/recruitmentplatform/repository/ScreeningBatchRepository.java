package com.example.recruitmentplatform.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.ScreeningBatch;

public interface ScreeningBatchRepository extends JpaRepository<ScreeningBatch, Long> {

    Page<ScreeningBatch> findByJobDescription_Owner_EmailOrderByCreatedAtDesc(String ownerEmail, Pageable pageable);

    Page<ScreeningBatch> findByJobDescriptionIdOrderByCreatedAtDesc(Long jobDescriptionId, Pageable pageable);

    boolean existsByIdAndJobDescription_Owner_Email(Long id, String ownerEmail);
}
