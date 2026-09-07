package com.example.recruitmentplatform.email;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitmentplatform.audit.AuditService;
import com.example.recruitmentplatform.audit.Audited;
import com.example.recruitmentplatform.dto.BulkEmailRequest;
import com.example.recruitmentplatform.dto.EmailLogResponse;
import com.example.recruitmentplatform.entity.AuditAction;
import com.example.recruitmentplatform.dto.EmailRequest;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.EmailLog;
import com.example.recruitmentplatform.entity.EmailStatus;
import com.example.recruitmentplatform.entity.EmailType;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.exception.InvalidRequestException;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.EmailLogRepository;
import com.example.recruitmentplatform.security.CurrentUserService;
import com.example.recruitmentplatform.service.CandidateService;
import com.example.recruitmentplatform.service.JobDescriptionService;

/**
 * Sends recruiter-triggered emails to candidates and logs every attempt.
 * Emails are only ever sent because a recruiter explicitly requested it
 * through the API - nothing here fires automatically off an AI score.
 *
 * For local development, point spring.mail.* (MAIL_HOST/MAIL_PORT env
 * vars) at a safe SMTP catcher like MailHog or Mailtrap instead of a real
 * provider, so nothing gets sent to real candidate inboxes while testing.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;
    private final EmailLogRepository emailLogRepository;
    private final CandidateService candidateService;
    private final JobDescriptionService jobDescriptionService;
    private final CandidateJobApplicationRepository applicationRepository;
    private final AuditService auditService;
    private final CurrentUserService currentUserService;
    private final String fromAddress;

    public EmailService(
            JavaMailSender mailSender,
            EmailLogRepository emailLogRepository,
            CandidateService candidateService,
            JobDescriptionService jobDescriptionService,
            CandidateJobApplicationRepository applicationRepository,
            AuditService auditService,
            CurrentUserService currentUserService,
            @Value("${app.mail.from:recruiting@example.com}") String fromAddress) {
        this.mailSender = mailSender;
        this.emailLogRepository = emailLogRepository;
        this.candidateService = candidateService;
        this.jobDescriptionService = jobDescriptionService;
        this.applicationRepository = applicationRepository;
        this.auditService = auditService;
        this.currentUserService = currentUserService;
        this.fromAddress = fromAddress;
    }

    /**
     * Sends the same email to every candidate id in the request that
     * actually has an application against jobDescriptionId - any id that
     * doesn't (a stale id, or one belonging to a different job) is quietly
     * skipped rather than trusted, since candidateIds comes straight from
     * the client. One candidate failing (bad address, mail server hiccup)
     * never stops the rest of the batch - each send is independent, mirroring
     * the same per-item isolation used for bulk resume screening.
     */
    @Transactional
    public List<EmailLogResponse> sendBulkEmail(BulkEmailRequest request) {
        List<EmailLogResponse> results = new ArrayList<>();
        for (Long candidateId : request.candidateIds()) {
            if (!applicationRepository.existsByCandidateIdAndJobDescriptionId(candidateId, request.jobDescriptionId())) {
                log.warn("Skipping bulk email to candidate {} - no application found for job description {}",
                        candidateId, request.jobDescriptionId());
                continue;
            }
            try {
                EmailRequest single = new EmailRequest(
                        candidateId, request.jobDescriptionId(), request.emailType(), request.customMessage());
                results.add(sendEmail(single));
            } catch (Exception e) {
                log.error("Bulk email to candidate {} failed before it could even be attempted: {}",
                        candidateId, e.getMessage(), e);
            }
        }

        long sent = results.stream().filter(r -> "SENT".equals(r.status())).count();
        auditService.record(currentUserService.getCurrentUserEmailOrNull(), AuditAction.EMAIL_SENT,
                "JOB_DESCRIPTION", request.jobDescriptionId(),
                "Bulk-sent " + request.emailType() + " email to " + results.size() + " candidate(s) ("
                        + sent + " succeeded, " + (results.size() - sent) + " failed)");

        return results;
    }

    // @Transactional so the EmailLog row (SENT or FAILED) is saved as a
    // single atomic write per attempt - the recruiter always gets an
    // accurate log of what was tried, even though the send itself never
    // throws out of this method (MailException is caught below).
    @Transactional
    @Audited(action = AuditAction.EMAIL_SENT, resourceType = "CANDIDATE")
    public EmailLogResponse sendEmail(EmailRequest request) {
        Candidate candidate = candidateService.getCandidateEntity(request.candidateId());
        EmailType emailType = resolveEmailType(request.emailType());

        JobDescription jobDescription = request.jobDescriptionId() != null
                ? jobDescriptionService.getJobDescriptionEntity(request.jobDescriptionId())
                : null;

        String subject = buildSubject(emailType, jobDescription);
        String body = buildBody(emailType, candidate, jobDescription, request.customMessage());

        EmailLog emailLog = new EmailLog();
        emailLog.setCandidate(candidate);
        emailLog.setRecipientEmail(candidate.getEmail());
        emailLog.setEmailType(emailType);
        emailLog.setSubject(subject);

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(candidate.getEmail());
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);

            emailLog.setStatus(EmailStatus.SENT);
        } catch (MailException e) {
            log.error("Failed to send {} email to {}: {}", emailType, candidate.getEmail(), e.getMessage(), e);
            emailLog.setStatus(EmailStatus.FAILED);
            emailLog.setErrorMessage(e.getMessage());
        }

        EmailLog saved = emailLogRepository.save(emailLog);
        return toResponse(saved);
    }

    private EmailType resolveEmailType(String value) {
        try {
            return EmailType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Unknown email type: " + value);
        }
    }

    private String buildSubject(EmailType type, JobDescription jobDescription) {
        String jobTitle = jobDescription != null ? jobDescription.getTitle() : "our open role";
        return switch (type) {
            case SELECTED_CANDIDATE -> "You've been selected to move forward - " + jobTitle;
            case NEXT_STAGE_INVITATION -> "Next steps in your application - " + jobTitle;
            case ALTERNATIVE_ROLE_SUGGESTION -> "A role that might be a great fit for you";
            case ASSESSMENT_INVITATION -> "Assessment invitation - " + jobTitle;
            case REJECTION -> "Update on your application - " + jobTitle;
        };
    }

    private String buildBody(EmailType type, Candidate candidate, JobDescription jobDescription, String customMessage) {
        String jobTitle = jobDescription != null ? jobDescription.getTitle() : "the role you applied for";
        StringBuilder body = new StringBuilder("Hi " + candidate.getName() + ",\n\n");

        switch (type) {
            case SELECTED_CANDIDATE -> body.append("Congratulations! You've been selected to move forward for ")
                    .append(jobTitle).append(". Our team will be in touch shortly with next steps.");
            case NEXT_STAGE_INVITATION -> body.append("We'd like to invite you to the next stage of the process for ")
                    .append(jobTitle).append(".");
            case ALTERNATIVE_ROLE_SUGGESTION -> body.append("We found another position that may be a better fit ")
                    .append("for your profile than the one you applied for. Would you be interested in discussing it?");
            case ASSESSMENT_INVITATION -> body.append("As the next step for ").append(jobTitle)
                    .append(", please complete the assessment we'll be sending separately.");
            case REJECTION -> body.append("Thank you for applying for ").append(jobTitle)
                    .append(". After careful review, we've decided to move forward with other candidates at this time.");
        }

        if (customMessage != null && !customMessage.isBlank()) {
            body.append("\n\n").append(customMessage);
        }

        body.append("\n\nBest regards,\nRecruiting Team");
        return body.toString();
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
