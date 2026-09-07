package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.CandidateApplicationResponse;
import com.example.recruitmentplatform.dto.CandidateCreateRequest;
import com.example.recruitmentplatform.dto.CandidateDecisionRequest;
import com.example.recruitmentplatform.dto.CandidateResponse;
import com.example.recruitmentplatform.service.CandidateService;

import jakarta.validation.Valid;

/**
 * REST API for uploading resumes for a job description and retrieving
 * the resulting candidates. Upload is restricted to the JD's owner;
 * reads/decisions on a specific candidate are restricted to a recruiter
 * who owns at least one JD that candidate applied to - see
 * ResourceOwnershipService#canAccessCandidate for why a candidate (who
 * can legitimately apply to many recruiters' JDs) isn't owned outright.
 */
@RestController
public class CandidateController {

    private final CandidateService candidateService;

    public CandidateController(CandidateService candidateService) {
        this.candidateService = candidateService;
    }

    @PostMapping(value = "/api/job-descriptions/{jobId}/candidates", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public ResponseEntity<CandidateApplicationResponse> uploadCandidate(
            @PathVariable Long jobId,
            @Valid @ModelAttribute CandidateCreateRequest request) {
        CandidateApplicationResponse response = candidateService.uploadCandidate(jobId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/job-descriptions/{jobId}/candidates")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public List<CandidateApplicationResponse> getCandidatesForJobDescription(@PathVariable Long jobId) {
        return candidateService.getCandidatesForJobDescription(jobId);
    }

    @GetMapping("/api/candidates/{id}")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.canAccessCandidate(#id, authentication)")
    public CandidateResponse getCandidateById(@PathVariable Long id) {
        return candidateService.getCandidateById(id);
    }

    @GetMapping("/api/candidates/{id}/resume")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.canAccessCandidate(#id, authentication)")
    public ResponseEntity<Resource> downloadResume(@PathVariable Long id) {
        CandidateResponse candidate = candidateService.getCandidateById(id);
        Resource resume = candidateService.getResumeResource(id);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + candidate.resumeFileName() + "\"")
                .body(resume);
    }

    /**
     * Records the recruiter's own decision (SELECTED/HOLD/REJECTED/back
     * to PENDING_REVIEW) for this candidate's application to one JD. This
     * is the human-in-the-loop step: the AI's recommendation on
     * ScreeningResult is only ever a suggestion, never applied here
     * automatically.
     */
    @PutMapping("/api/candidates/{id}/decision")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#request.jobDescriptionId(), authentication)")
    public CandidateApplicationResponse recordDecision(
            @PathVariable Long id,
            @Valid @RequestBody CandidateDecisionRequest request) {
        return candidateService.recordDecision(id, request.jobDescriptionId(), request.decision(), request.notes());
    }
}
