package com.example.recruitmentplatform.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.recruitmentplatform.config.RecruitmentProperties;
import com.example.recruitmentplatform.dto.CategorizedCandidatesResponse;
import com.example.recruitmentplatform.dto.ScreeningResponse;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.CandidateJobApplication;
import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.entity.Enums.JobStatus;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;

/**
 * Verifies the core business logic that matters most: the match
 * threshold decides SELECTED vs. not, and a candidate who scores
 * MEANINGFULLY better (by at least otherJobMinScoreDifference points)
 * against a different active JD is routed to OTHER_JOB_MATCH instead of
 * REJECTED - while a small, noise-level difference is not enough to
 * bounce them to a different posting.
 */
class RankingServiceTest {

    private CandidateJobApplicationRepository applicationRepository;
    private JobDescriptionRepository jobDescriptionRepository;
    private ScreeningService screeningService;
    private ReportService reportService;
    private RankingService rankingService;

    private JobDescription originalJob;
    private JobDescription alternativeJob;

    @BeforeEach
    void setUp() {
        applicationRepository = mock(CandidateJobApplicationRepository.class);
        jobDescriptionRepository = mock(JobDescriptionRepository.class);
        screeningService = mock(ScreeningService.class);
        reportService = mock(ReportService.class);

        RecruitmentProperties properties = new RecruitmentProperties();
        properties.setMatchThreshold(65);
        properties.setOtherJobMinScoreDifference(10);

        rankingService = new RankingService(
                applicationRepository, jobDescriptionRepository, screeningService, reportService, properties);

        originalJob = new JobDescription();
        originalJob.setId(1L);
        originalJob.setTitle("Frontend Developer");
        originalJob.setStatus(JobStatus.ACTIVE);

        alternativeJob = new JobDescription();
        alternativeJob.setId(2L);
        alternativeJob.setTitle("Java Backend Developer");
        alternativeJob.setStatus(JobStatus.ACTIVE);

        when(jobDescriptionRepository.findById(1L)).thenReturn(java.util.Optional.of(originalJob));
        when(jobDescriptionRepository.findByStatusAndIdNot(JobStatus.ACTIVE, 1L)).thenReturn(List.of(alternativeJob));
    }

    private CandidateJobApplication applicationFor(long candidateId, String name, String email) {
        Candidate candidate = new Candidate();
        candidate.setId(candidateId);
        candidate.setName(name);
        candidate.setEmail(email);
        CandidateJobApplication application = new CandidateJobApplication();
        application.setCandidate(candidate);
        application.setJobDescription(originalJob);
        return application;
    }

    private ScreeningResponse screeningResponse(long candidateId, long jobId, int matchPercentage) {
        return new ScreeningResponse(candidateId, jobId, matchPercentage, "summary",
                List.of(), List.of(), "experience", "", "", List.of("strengths"), List.of("concerns"),
                Map.of(), "GOOD_MATCH", LocalDateTime.now());
    }

    @Test
    void categorizeCandidates_appliesThresholdAndFindsMeaningfullyBetterMatchElsewhere() {
        CandidateJobApplication selectedCandidate = applicationFor(1L, "Alice", "alice@example.com");
        CandidateJobApplication betterElsewhereCandidate = applicationFor(2L, "Bob", "bob@example.com");
        CandidateJobApplication rejectedCandidate = applicationFor(3L, "Carol", "carol@example.com");

        when(applicationRepository.findByJobDescriptionId(1L))
                .thenReturn(List.of(selectedCandidate, betterElsewhereCandidate, rejectedCandidate));

        when(screeningService.getExistingResult(1L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(1L, 1L, 80)));
        when(screeningService.getExistingResult(2L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(2L, 1L, 40)));
        when(screeningService.getExistingResult(3L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(3L, 1L, 30)));

        // Bob matches much better (+48) against the alternative JD -
        // categorization actively screens below-threshold candidates
        // against other active jobs to find this (the one deliberate
        // exception to "never screen without an explicit action").
        when(screeningService.getOrCreateScreeningResult(2L, 2L)).thenReturn(screeningResponse(2L, 2L, 88));
        // Carol doesn't match the alternative JD well either.
        when(screeningService.getOrCreateScreeningResult(3L, 2L)).thenReturn(screeningResponse(3L, 2L, 20));

        CategorizedCandidatesResponse result = rankingService.categorizeCandidates(1L);

        assertEquals(65, result.selectionThreshold());
        assertEquals(1, result.selected().size());
        assertEquals("Alice", result.selected().get(0).candidateName());

        assertEquals(1, result.otherJobMatches().size());
        assertEquals("Bob", result.otherJobMatches().get(0).candidateName());
        assertEquals(88, result.otherJobMatches().get(0).alternativeMatchPercentage());
        assertEquals("Java Backend Developer", result.otherJobMatches().get(0).alternativeJobTitle());

        assertEquals(1, result.rejected().size());
        assertEquals("Carol", result.rejected().get(0).candidateName());
    }

    @Test
    void categorizeCandidates_smallScoreDifferenceStaysRejected() {
        // Per the configured otherJobMinScoreDifference (10): 60% here vs.
        // 62% elsewhere is only +2 - not a meaningful enough improvement
        // to be routed to OTHER_JOB_MATCH instead of REJECTED.
        CandidateJobApplication candidate = applicationFor(1L, "Dana", "dana@example.com");
        when(applicationRepository.findByJobDescriptionId(1L)).thenReturn(List.of(candidate));

        when(screeningService.getExistingResult(1L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(1L, 1L, 60)));
        when(screeningService.getOrCreateScreeningResult(1L, 2L)).thenReturn(screeningResponse(1L, 2L, 62));

        CategorizedCandidatesResponse result = rankingService.categorizeCandidates(1L);

        assertEquals(0, result.otherJobMatches().size());
        assertEquals(1, result.rejected().size());
        assertEquals("Dana", result.rejected().get(0).candidateName());
    }

    @Test
    void rankCandidates_sortsHighestMatchFirst() {
        CandidateJobApplication low = applicationFor(1L, "Low Match", "low@example.com");
        CandidateJobApplication high = applicationFor(2L, "High Match", "high@example.com");

        when(applicationRepository.findByJobDescriptionId(1L)).thenReturn(List.of(low, high));
        when(screeningService.getExistingResult(1L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(1L, 1L, 50)));
        when(screeningService.getExistingResult(2L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(2L, 1L, 95)));

        var ranked = rankingService.rankCandidates(1L);

        assertEquals(2, ranked.size());
        assertEquals("High Match", ranked.get(0).candidateName());
        assertEquals(1, ranked.get(0).rank());
        assertEquals("Low Match", ranked.get(1).candidateName());
        assertTrue(ranked.get(0).matchPercentage() > ranked.get(1).matchPercentage());
    }

    @Test
    void rankCandidates_neverScreensAnyoneItself_unscreenedCandidatesAreJustLeftOut() {
        // rankCandidates must be pure read - a candidate with no existing
        // screening result is left out of the ranking rather than being
        // screened on the spot. Only screenAllAndRank (the explicit
        // "Screen All" action) is allowed to trigger new AI screenings.
        CandidateJobApplication screened = applicationFor(1L, "Screened", "screened@example.com");
        CandidateJobApplication notYetScreened = applicationFor(2L, "Waiting", "waiting@example.com");

        when(applicationRepository.findByJobDescriptionId(1L)).thenReturn(List.of(screened, notYetScreened));
        when(screeningService.getExistingResult(1L, 1L)).thenReturn(java.util.Optional.of(screeningResponse(1L, 1L, 70)));
        when(screeningService.getExistingResult(2L, 1L)).thenReturn(java.util.Optional.empty());

        var ranked = rankingService.rankCandidates(1L);

        assertEquals(1, ranked.size());
        assertEquals("Screened", ranked.get(0).candidateName());
        org.mockito.Mockito.verify(screeningService, org.mockito.Mockito.never())
                .getOrCreateScreeningResult(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
        org.mockito.Mockito.verify(screeningService, org.mockito.Mockito.never())
                .screenIfNeeded(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
    }
}
