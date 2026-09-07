package com.example.recruitmentplatform.service;

import java.util.List;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitmentplatform.audit.Audited;
import com.example.recruitmentplatform.dto.JobDescriptionRequest;
import com.example.recruitmentplatform.dto.JobDescriptionResponse;
import com.example.recruitmentplatform.entity.AuditAction;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.JobStatus;
import com.example.recruitmentplatform.entity.User;
import com.example.recruitmentplatform.exception.JobDescriptionNotFoundException;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.security.CurrentUserService;

/**
 * Business logic for creating and managing job descriptions.
 * Converts between the JobDescription entity and its DTOs so the
 * controller never has to touch the entity directly.
 *
 * Individual JD lookups are cached ("jobDescriptions") since they're read
 * far more often (every screening, every ranking pass) than they change.
 * Any write invalidates the cache entry for that JD.
 *
 * Ownership: every JD created here is stamped with the currently
 * authenticated recruiter (CurrentUserService) as its owner. That's the
 * field ResourceOwnershipService/@PreAuthorize checks use to enforce that
 * a recruiter can only manage their own JDs (see controller/*
 * @PreAuthorize expressions).
 */
@Service
public class JobDescriptionService {

    private final JobDescriptionRepository jobDescriptionRepository;
    private final CurrentUserService currentUserService;

    public JobDescriptionService(JobDescriptionRepository jobDescriptionRepository, CurrentUserService currentUserService) {
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.currentUserService = currentUserService;
    }

    // @Transactional here covers a single logical write (one JD row);
    // it's listed explicitly (rather than relying on JpaRepository.save's
    // own implicit transaction) so the boundary is visible at the service
    // method that owns the business operation, matching the other writes
    // in this class.
    @Transactional
    @Audited(action = AuditAction.JD_CREATED, resourceType = "JOB_DESCRIPTION")
    public JobDescriptionResponse createJobDescription(JobDescriptionRequest request) {
        JobDescription jobDescription = new JobDescription();
        applyRequestToEntity(request, jobDescription);

        User owner = currentUserService.getCurrentUser();
        jobDescription.setOwner(owner);

        JobDescription saved = jobDescriptionRepository.save(jobDescription);
        return toResponse(saved);
    }

    public List<JobDescriptionResponse> getAllJobDescriptions() {
        return jobDescriptionRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public List<JobDescriptionResponse> getActiveJobDescriptions() {
        return jobDescriptionRepository.findByStatus(JobStatus.ACTIVE)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Cacheable(value = "jobDescriptions", key = "#id")
    public JobDescriptionResponse getJobDescriptionById(Long id) {
        return toResponse(findByIdOrThrow(id));
    }

    /**
     * Used internally by services that need the entity itself (e.g. for
     * AI screening) rather than the DTO.
     */
    public JobDescription getJobDescriptionEntity(Long id) {
        return findByIdOrThrow(id);
    }

    // Screening results scored against this JD's old requirements are no
    // longer trustworthy once the JD itself changes, so the whole
    // screeningResults cache is cleared. A blunt but simple invalidation -
    // affected DB rows aren't deleted, only the in-memory cache, so nothing
    // is lost and a fresh screen will simply be persisted as a new row.
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "jobDescriptions", key = "#id"),
            @CacheEvict(value = "screeningResults", allEntries = true)
    })
    @Audited(action = AuditAction.JD_UPDATED, resourceType = "JOB_DESCRIPTION")
    public JobDescriptionResponse updateJobDescription(Long id, JobDescriptionRequest request) {
        JobDescription jobDescription = findByIdOrThrow(id);
        applyRequestToEntity(request, jobDescription);

        JobDescription updated = jobDescriptionRepository.save(jobDescription);
        return toResponse(updated);
    }

    /**
     * JDs are deactivated rather than hard-deleted, since candidate
     * applications and screening results reference them - deleting one out
     * from under existing history would be destructive.
     */
    @Transactional
    @CacheEvict(value = "jobDescriptions", key = "#id")
    @Audited(action = AuditAction.JD_DELETED, resourceType = "JOB_DESCRIPTION")
    public void deactivateJobDescription(Long id) {
        JobDescription jobDescription = findByIdOrThrow(id);
        jobDescription.setStatus(JobStatus.INACTIVE);
        jobDescriptionRepository.save(jobDescription);
    }

    private JobDescription findByIdOrThrow(Long id) {
        return jobDescriptionRepository.findById(id)
                .orElseThrow(() -> new JobDescriptionNotFoundException(id));
    }

    private void applyRequestToEntity(JobDescriptionRequest request, JobDescription jobDescription) {
        jobDescription.setTitle(request.title());
        jobDescription.setDepartment(request.department());
        jobDescription.setDescription(request.description());
        jobDescription.setRequiredSkills(request.requiredSkills());
        jobDescription.setPreferredSkills(request.preferredSkills());
        jobDescription.setResponsibilities(request.responsibilities());
        jobDescription.setMinimumExperience(request.minimumExperience());
        jobDescription.setLocation(request.location());
        jobDescription.setEmploymentType(request.employmentType());
    }

    private JobDescriptionResponse toResponse(JobDescription jobDescription) {
        return new JobDescriptionResponse(
                jobDescription.getId(),
                jobDescription.getTitle(),
                jobDescription.getDepartment(),
                jobDescription.getDescription(),
                jobDescription.getRequiredSkills(),
                jobDescription.getPreferredSkills(),
                jobDescription.getResponsibilities(),
                jobDescription.getMinimumExperience(),
                jobDescription.getLocation(),
                jobDescription.getEmploymentType(),
                jobDescription.getStatus().name(),
                jobDescription.getCreatedAt(),
                jobDescription.getUpdatedAt()
        );
    }
}
