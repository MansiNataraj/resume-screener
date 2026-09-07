package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.JobDescriptionRequest;
import com.example.recruitmentplatform.dto.JobDescriptionResponse;
import com.example.recruitmentplatform.service.JobDescriptionService;

import jakarta.validation.Valid;

/**
 * REST API for recruiters to create and manage job descriptions.
 * Read access requires any authenticated user (JDs are shared reference
 * data every recruiter can see, e.g. to know what else is open when
 * evaluating an "other job match"); write access is restricted to
 * recruiters AND, for update/delete, to the JD's own owner - see
 * ResourceOwnershipService.
 */
@RestController
@RequestMapping("/api/job-descriptions")
public class JobDescriptionController {

    private final JobDescriptionService jobDescriptionService;

    public JobDescriptionController(JobDescriptionService jobDescriptionService) {
        this.jobDescriptionService = jobDescriptionService;
    }

    @PostMapping
    @PreAuthorize("hasRole('RECRUITER')")
    public ResponseEntity<JobDescriptionResponse> createJobDescription(
            @Valid @RequestBody JobDescriptionRequest request) {
        JobDescriptionResponse response = jobDescriptionService.createJobDescription(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public List<JobDescriptionResponse> getAllJobDescriptions(
            @RequestParam(value = "activeOnly", required = false, defaultValue = "false") boolean activeOnly) {
        return activeOnly
                ? jobDescriptionService.getActiveJobDescriptions()
                : jobDescriptionService.getAllJobDescriptions();
    }

    @GetMapping("/{id}")
    public JobDescriptionResponse getJobDescriptionById(@PathVariable Long id) {
        return jobDescriptionService.getJobDescriptionById(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#id, authentication)")
    public JobDescriptionResponse updateJobDescription(
            @PathVariable Long id,
            @Valid @RequestBody JobDescriptionRequest request) {
        return jobDescriptionService.updateJobDescription(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#id, authentication)")
    public ResponseEntity<Void> deactivateJobDescription(@PathVariable Long id) {
        jobDescriptionService.deactivateJobDescription(id);
        return ResponseEntity.noContent().build();
    }
}
