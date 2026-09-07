package com.example.recruitmentplatform.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.CandidateReportRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.repository.ScreeningBatchRepository;

/**
 * Resource-level authorization checks, meant to be called from
 * {@code @PreAuthorize} SpEL expressions on controller methods, e.g.:
 *
 * <pre>{@code @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")}</pre>
 *
 * Kept as a handful of small, single-purpose boolean methods rather than
 * a generic permission framework - with one role and three resource
 * shapes (job description, candidate, report) in this app, a bigger
 * abstraction would be solving a problem this project doesn't have.
 *
 * A JobDescription has a direct owner. A Candidate does not (the same
 * candidate can legitimately apply to JDs owned by different recruiters),
 * so "can recruiter X see candidate Y" is defined as "candidate Y has at
 * least one application against a JD recruiter X owns." A CandidateReport
 * is authorized transitively through the JD it was generated for.
 */
@Service
public class ResourceOwnershipService {

    private final JobDescriptionRepository jobDescriptionRepository;
    private final CandidateJobApplicationRepository applicationRepository;
    private final CandidateReportRepository candidateReportRepository;
    private final ScreeningBatchRepository screeningBatchRepository;

    public ResourceOwnershipService(
            JobDescriptionRepository jobDescriptionRepository,
            CandidateJobApplicationRepository applicationRepository,
            CandidateReportRepository candidateReportRepository,
            ScreeningBatchRepository screeningBatchRepository) {
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.applicationRepository = applicationRepository;
        this.candidateReportRepository = candidateReportRepository;
        this.screeningBatchRepository = screeningBatchRepository;
    }

    public boolean isJobDescriptionOwner(Long jobDescriptionId, Authentication authentication) {
        if (jobDescriptionId == null || authentication == null) {
            return false;
        }
        return jobDescriptionRepository.existsByIdAndOwner_Email(jobDescriptionId, authentication.getName());
    }

    public boolean canAccessCandidate(Long candidateId, Authentication authentication) {
        if (candidateId == null || authentication == null) {
            return false;
        }
        return applicationRepository.existsByCandidateIdAndJobDescription_Owner_Email(candidateId, authentication.getName());
    }

    public boolean isReportOwner(Long reportId, Authentication authentication) {
        if (reportId == null || authentication == null) {
            return false;
        }
        return candidateReportRepository.existsByIdAndJobDescription_Owner_Email(reportId, authentication.getName());
    }

    public boolean isScreeningBatchOwner(Long batchId, Authentication authentication) {
        if (batchId == null || authentication == null) {
            return false;
        }
        return screeningBatchRepository.existsByIdAndJobDescription_Owner_Email(batchId, authentication.getName());
    }
}
