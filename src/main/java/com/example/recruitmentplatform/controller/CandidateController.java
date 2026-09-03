package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.CandidateCreateRequest;
import com.example.recruitmentplatform.dto.CandidateResponse;
import com.example.recruitmentplatform.service.CandidateService;

import jakarta.validation.Valid;

/**
 * REST API for uploading resumes for a job description and retrieving
 * the resulting candidates.
 */
@RestController
public class CandidateController {

    private final CandidateService candidateService;

    public CandidateController(CandidateService candidateService) {
        this.candidateService = candidateService;
    }

    @PostMapping(value = "/api/job-descriptions/{jobId}/candidates", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CandidateResponse> uploadCandidate(
            @PathVariable Long jobId,
            @Valid @ModelAttribute CandidateCreateRequest request) {
        CandidateResponse response = candidateService.uploadCandidate(jobId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/job-descriptions/{jobId}/candidates")
    public List<CandidateResponse> getCandidatesForJobDescription(@PathVariable Long jobId) {
        return candidateService.getCandidatesForJobDescription(jobId);
    }

    @GetMapping("/api/candidates/{id}")
    public CandidateResponse getCandidateById(@PathVariable Long id) {
        return candidateService.getCandidateById(id);
    }

    @GetMapping("/api/candidates/{id}/resume")
    public ResponseEntity<Resource> downloadResume(@PathVariable Long id) {
        CandidateResponse candidate = candidateService.getCandidateById(id);
        Resource resume = candidateService.getResumeResource(id);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + candidate.resumeFileName() + "\"")
                .body(resume);
    }
}
