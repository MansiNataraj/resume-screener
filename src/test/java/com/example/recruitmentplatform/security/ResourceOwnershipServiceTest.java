package com.example.recruitmentplatform.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.CandidateReportRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.repository.ScreeningBatchRepository;

/**
 * Unit tests for the resource-level authorization checks that back every
 * ownership-based @PreAuthorize expression in the controllers. These
 * don't go through Spring Security's filter chain (see
 * SecurityIntegrationTest for that) - they isolate just the boolean
 * ownership logic itself.
 */
class ResourceOwnershipServiceTest {

    private final JobDescriptionRepository jobDescriptionRepository = mock(JobDescriptionRepository.class);
    private final CandidateJobApplicationRepository applicationRepository = mock(CandidateJobApplicationRepository.class);
    private final CandidateReportRepository candidateReportRepository = mock(CandidateReportRepository.class);
    private final ScreeningBatchRepository screeningBatchRepository = mock(ScreeningBatchRepository.class);

    private final ResourceOwnershipService service = new ResourceOwnershipService(
            jobDescriptionRepository, applicationRepository, candidateReportRepository, screeningBatchRepository);

    private Authentication authAs(String email) {
        return new UsernamePasswordAuthenticationToken(email, null);
    }

    @Test
    void isJobDescriptionOwner_trueWhenRepositoryConfirmsOwnership() {
        when(jobDescriptionRepository.existsByIdAndOwner_Email(1L, "owner@example.com")).thenReturn(true);
        assertTrue(service.isJobDescriptionOwner(1L, authAs("owner@example.com")));
    }

    @Test
    void isJobDescriptionOwner_falseForADifferentRecruiter() {
        when(jobDescriptionRepository.existsByIdAndOwner_Email(1L, "someone-else@example.com")).thenReturn(false);
        assertFalse(service.isJobDescriptionOwner(1L, authAs("someone-else@example.com")));
    }

    @Test
    void canAccessCandidate_trueWhenCandidateAppliedToAnOwnedJd() {
        when(applicationRepository.existsByCandidateIdAndJobDescription_Owner_Email(5L, "owner@example.com")).thenReturn(true);
        assertTrue(service.canAccessCandidate(5L, authAs("owner@example.com")));
    }

    @Test
    void canAccessCandidate_falseWhenNoApplicationAgainstAnOwnedJd() {
        when(applicationRepository.existsByCandidateIdAndJobDescription_Owner_Email(5L, "someone-else@example.com")).thenReturn(false);
        assertFalse(service.canAccessCandidate(5L, authAs("someone-else@example.com")));
    }

    @Test
    void ownershipChecks_falseWhenAuthenticationIsNull() {
        assertFalse(service.isJobDescriptionOwner(1L, null));
        assertFalse(service.canAccessCandidate(1L, null));
        assertFalse(service.isReportOwner(1L, null));
        assertFalse(service.isScreeningBatchOwner(1L, null));
    }
}
