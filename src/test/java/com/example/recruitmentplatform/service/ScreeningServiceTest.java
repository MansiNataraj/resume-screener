package com.example.recruitmentplatform.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.recruitmentplatform.ai.AiScreeningResult;
import com.example.recruitmentplatform.ai.AiScreeningService;
import com.example.recruitmentplatform.entity.AiRecommendation;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.ScreeningResult;
import com.example.recruitmentplatform.repository.ScreeningResultRepository;

import java.util.List;
import java.util.Map;

/**
 * Verifies the cost-control behavior the "screeningResults" cache exists
 * for: getOrCreateScreeningResult must never call the (paid) AI service
 * a second time for a candidate/JD pair that's already been screened.
 *
 * This is a plain unit test (no Spring context), so it does NOT exercise
 * the actual @Cacheable proxy/in-memory cache itself - that requires a
 * running ApplicationContext, since Spring's caching is applied via a
 * runtime proxy around the bean. What this DOES verify is the more
 * important underlying guarantee: getOrCreateScreeningResult checks the
 * database for an existing result BEFORE ever calling the AI, which is
 * what makes duplicate-call avoidance work correctly even on a cold
 * cache (e.g. right after an app restart) - the cache is a second,
 * faster layer on top of this, not the only thing preventing a repeat
 * charge.
 */
class ScreeningServiceTest {

    private CandidateService candidateService;
    private JobDescriptionService jobDescriptionService;
    private ScreeningResultRepository screeningResultRepository;
    private AiScreeningService aiScreeningService;
    private ScreeningService screeningService;

    @BeforeEach
    void setUp() {
        candidateService = mock(CandidateService.class);
        jobDescriptionService = mock(JobDescriptionService.class);
        screeningResultRepository = mock(ScreeningResultRepository.class);
        aiScreeningService = mock(AiScreeningService.class);
        screeningService = new ScreeningService(candidateService, jobDescriptionService, screeningResultRepository, aiScreeningService);
    }

    private Candidate candidateWithResumeText() {
        Candidate candidate = new Candidate();
        candidate.setId(1L);
        candidate.setName("Alex");
        candidate.setEmail("alex@example.com");
        candidate.setResumeText("Experienced Java developer.");
        return candidate;
    }

    @Test
    void getOrCreateScreeningResult_reusesExistingResultWithoutCallingAiAgain() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(10L);

        ScreeningResult existing = new ScreeningResult();
        existing.setCandidate(candidateWithResumeText());
        existing.setJobDescription(jobDescription);
        existing.setMatchPercentage(77);
        existing.setMatchingSkills("Java");
        existing.setMissingSkills("");
        existing.setStrengths("Strong Java background");
        existing.setConcerns("");
        existing.setScreenedAt(LocalDateTime.now());

        when(screeningResultRepository.findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(1L, 10L))
                .thenReturn(Optional.of(existing));

        var response = screeningService.getOrCreateScreeningResult(1L, 10L);

        org.junit.jupiter.api.Assertions.assertEquals(77, response.matchPercentage());
        verify(aiScreeningService, never()).screenCandidate(any(), any());
    }

    @Test
    void getOrCreateScreeningResult_callsAiExactlyOnceWhenNoResultExistsYet() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(10L);
        Candidate candidate = candidateWithResumeText();

        when(screeningResultRepository.findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(1L, 10L))
                .thenReturn(Optional.empty());
        when(candidateService.getCandidateEntity(1L)).thenReturn(candidate);
        when(jobDescriptionService.getJobDescriptionEntity(10L)).thenReturn(jobDescription);
        when(aiScreeningService.screenCandidate(any(), any())).thenReturn(new AiScreeningResult(
                85, "Good fit", List.of("Java"), List.of(), "3 years", "", "",
                List.of("Strong fundamentals"), List.of(), Map.of("Java", "3 years building services"),
                AiRecommendation.STRONG_MATCH));
        when(screeningResultRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = screeningService.getOrCreateScreeningResult(1L, 10L);

        org.junit.jupiter.api.Assertions.assertEquals(85, response.matchPercentage());
        verify(aiScreeningService, times(1)).screenCandidate(any(), any());
    }
}
