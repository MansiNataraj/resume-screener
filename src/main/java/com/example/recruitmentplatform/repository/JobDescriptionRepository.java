package com.example.recruitmentplatform.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.entity.Enums.JobStatus;

public interface JobDescriptionRepository extends JpaRepository<JobDescription, Long> {
    List<JobDescription> findByStatus(JobStatus status);
    List<JobDescription> findByStatusAndIdNot(JobStatus status, Long id);

    /** Used by ResourceOwnershipService for the @PreAuthorize ownership checks. */
    boolean existsByIdAndOwner_Email(Long id, String ownerEmail);

    /**
     * Legacy rows created before the owner column existed. Used only by
     * {@link com.example.recruitmentplatform.config.LegacyOwnerBackfillRunner}
     * to assign them to the single existing recruiter on startup.
     */
    List<JobDescription> findByOwnerIsNull();
}
