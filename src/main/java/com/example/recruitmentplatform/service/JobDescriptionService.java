package com.example.recruitmentplatform.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.dto.JobDescriptionRequest;
import com.example.recruitmentplatform.dto.JobDescriptionResponse;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.exception.JobDescriptionNotFoundException;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;

/**
 * Business logic for creating and managing job descriptions.
 * Converts between the JobDescription entity and its DTOs so the
 * controller never has to touch the entity directly.
 */
@Service
public class JobDescriptionService {

    private final JobDescriptionRepository jobDescriptionRepository;

    public JobDescriptionService(JobDescriptionRepository jobDescriptionRepository) {
        this.jobDescriptionRepository = jobDescriptionRepository;
    }

    public JobDescriptionResponse createJobDescription(JobDescriptionRequest request) {
        JobDescription jobDescription = new JobDescription();
        applyRequestToEntity(request, jobDescription);

        JobDescription saved = jobDescriptionRepository.save(jobDescription);
        return toResponse(saved);
    }

    public List<JobDescriptionResponse> getAllJobDescriptions() {
        return jobDescriptionRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public JobDescriptionResponse getJobDescriptionById(Long id) {
        JobDescription jobDescription = findByIdOrThrow(id);
        return toResponse(jobDescription);
    }

    public JobDescriptionResponse updateJobDescription(Long id, JobDescriptionRequest request) {
        JobDescription jobDescription = findByIdOrThrow(id);
        applyRequestToEntity(request, jobDescription);

        JobDescription updated = jobDescriptionRepository.save(jobDescription);
        return toResponse(updated);
    }

    public void deleteJobDescription(Long id) {
        JobDescription jobDescription = findByIdOrThrow(id);
        jobDescriptionRepository.delete(jobDescription);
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
        jobDescription.setMinimumExperience(request.minimumExperience());
    }

    private JobDescriptionResponse toResponse(JobDescription jobDescription) {
        return new JobDescriptionResponse(
                jobDescription.getId(),
                jobDescription.getTitle(),
                jobDescription.getDepartment(),
                jobDescription.getDescription(),
                jobDescription.getRequiredSkills(),
                jobDescription.getMinimumExperience(),
                jobDescription.getCreatedAt(),
                jobDescription.getUpdatedAt()
        );
    }
}
