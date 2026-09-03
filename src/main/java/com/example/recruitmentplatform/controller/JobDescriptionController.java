package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.JobDescriptionRequest;
import com.example.recruitmentplatform.dto.JobDescriptionResponse;
import com.example.recruitmentplatform.service.JobDescriptionService;

import jakarta.validation.Valid;

/**
 * REST API for recruiters to create and manage job descriptions.
 */
@RestController
@RequestMapping("/api/job-descriptions")
public class JobDescriptionController {

    private final JobDescriptionService jobDescriptionService;

    public JobDescriptionController(JobDescriptionService jobDescriptionService) {
        this.jobDescriptionService = jobDescriptionService;
    }

    @PostMapping
    public ResponseEntity<JobDescriptionResponse> createJobDescription(
            @Valid @RequestBody JobDescriptionRequest request) {
        JobDescriptionResponse response = jobDescriptionService.createJobDescription(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public List<JobDescriptionResponse> getAllJobDescriptions() {
        return jobDescriptionService.getAllJobDescriptions();
    }

    @GetMapping("/{id}")
    public JobDescriptionResponse getJobDescriptionById(@PathVariable Long id) {
        return jobDescriptionService.getJobDescriptionById(id);
    }

    @PutMapping("/{id}")
    public JobDescriptionResponse updateJobDescription(
            @PathVariable Long id,
            @Valid @RequestBody JobDescriptionRequest request) {
        return jobDescriptionService.updateJobDescription(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteJobDescription(@PathVariable Long id) {
        jobDescriptionService.deleteJobDescription(id);
        return ResponseEntity.noContent().build();
    }
}
