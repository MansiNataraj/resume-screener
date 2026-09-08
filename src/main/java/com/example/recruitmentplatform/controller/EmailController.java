package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.BulkEmailRequest;
import com.example.recruitmentplatform.dto.EmailLogResponse;
import com.example.recruitmentplatform.dto.EmailRequest;
import com.example.recruitmentplatform.service.EmailService;
import com.example.recruitmentplatform.repository.EmailLogRepository;
import com.example.recruitmentplatform.entity.EmailLog;

import jakarta.validation.Valid;

/**
 * Recruiter-triggered candidate emails. Every send is explicit - nothing
 * here fires automatically off an AI score or categorization. Restricted
 * to a recruiter who can otherwise access the candidate (see
 * ResourceOwnershipService#canAccessCandidate).
 */
@RestController
@RequestMapping("/api/emails")
public class EmailController {

    private final EmailService emailService;
    private final EmailLogRepository emailLogRepository;

    public EmailController(EmailService emailService, EmailLogRepository emailLogRepository) {
        this.emailService = emailService;
        this.emailLogRepository = emailLogRepository;
    }

    @PostMapping
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.canAccessCandidate(#request.candidateId(), authentication)")
    public ResponseEntity<EmailLogResponse> sendEmail(@Valid @RequestBody EmailRequest request) {
        EmailLogResponse response = emailService.sendEmail(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Sends the same email to a whole list of candidates at once - the
     * Categorization tab uses this to email every candidate currently in a
     * given column (Selected/Hold/Rejected) without the recruiter having to
     * send one at a time. jobDescriptionId scopes both authorization (must
     * own that JD) and which candidateIds are actually honored (each must
     * have an application against it - see EmailService#sendBulkEmail).
     */
    @PostMapping("/bulk")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#request.jobDescriptionId(), authentication)")
    public ResponseEntity<List<EmailLogResponse>> sendBulkEmail(@Valid @RequestBody BulkEmailRequest request) {
        List<EmailLogResponse> responses = emailService.sendBulkEmail(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(responses);
    }

    @GetMapping("/candidates/{candidateId}")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.canAccessCandidate(#candidateId, authentication)")
    public List<EmailLogResponse> getEmailsForCandidate(@PathVariable Long candidateId) {
        return emailLogRepository.findByCandidateId(candidateId).stream()
                .map(this::toResponse)
                .toList();
    }

    private EmailLogResponse toResponse(EmailLog emailLog) {
        return new EmailLogResponse(
                emailLog.getId(),
                emailLog.getCandidate().getId(),
                emailLog.getRecipientEmail(),
                emailLog.getEmailType().name(),
                emailLog.getSubject(),
                emailLog.getStatus().name(),
                emailLog.getErrorMessage(),
                emailLog.getSentAt()
        );
    }
}
