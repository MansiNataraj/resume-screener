package com.example.recruitmentplatform.service;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.ai.AiScreeningResult;
import com.example.recruitmentplatform.ai.AiScreeningService;
import com.example.recruitmentplatform.dto.ScreeningResponse;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.ScreeningResult;
import com.example.recruitmentplatform.exception.ResumeTextExtractionException;
import com.example.recruitmentplatform.repository.ScreeningResultRepository;

/**
 * Orchestrates AI screening: fetches the candidate/JD, calls the AI model,
 * persists the structured result, and caches it so the same candidate/JD
 * pair isn't re-screened (an AI API call that costs money) on every view.
 *
 * This is also the app's main cost-control point: getOrCreateScreeningResult
 * and screenIfNeeded both check the DATABASE for an existing result before
 * ever calling the AI - not just the in-memory cache - so a cold cache
 * after a restart still can't trigger a duplicate paid call for a pair
 * that's already been screened. RankingService's cross-JD "other job
 * match" search reuses the exact same entry point, so re-checking a
 * candidate against several other JDs never re-screens a pair it already
 * has an answer for either.
 *
 * Two entry points a caller chooses between:
 *  - getOrCreateScreeningResult: returns a persisted result if one already
 *    exists, otherwise screens once and persists+caches it.
 *  - rescreenCandidate: always calls the AI fresh (e.g. the recruiter
 *    explicitly asked for an updated evaluation, or the resume changed)
 *    and overwrites the cached entry via @CachePut.
 */
@Service
public class ScreeningService {

    private final CandidateService candidateService;
    private final JobDescriptionService jobDescriptionService;
    private final ScreeningResultRepository screeningResultRepository;
    private final AiScreeningService aiScreeningService;

    public ScreeningService(
            CandidateService candidateService,
            JobDescriptionService jobDescriptionService,
            ScreeningResultRepository screeningResultRepository,
            AiScreeningService aiScreeningService) {
        this.candidateService = candidateService;
        this.jobDescriptionService = jobDescriptionService;
        this.screeningResultRepository = screeningResultRepository;
        this.aiScreeningService = aiScreeningService;
    }

    @Cacheable(value = "screeningResults", key = "#candidateId + '-' + #jobDescriptionId")
    public ScreeningResponse getOrCreateScreeningResult(Long candidateId, Long jobDescriptionId) {
        Optional<ScreeningResult> existing = screeningResultRepository
                .findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(candidateId, jobDescriptionId);

        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        return runScreeningAndPersist(candidateId, jobDescriptionId);
    }

    @CachePut(value = "screeningResults", key = "#candidateId + '-' + #jobDescriptionId")
    public ScreeningResponse rescreenCandidate(Long candidateId, Long jobDescriptionId) {
        return runScreeningAndPersist(candidateId, jobDescriptionId);
    }

    /**
     * Pure read - returns a persisted result if one exists, never triggers
     * an AI call. This is what ranking/categorization use to stay
     * read-only: viewing a job's Candidates or Categorization tab must
     * never silently screen anyone. Only an explicit action (the Screen
     * button, "Screen All", or an upload's own screening step - none of
     * which exist anymore at upload time) should ever call the AI.
     */
    public Optional<ScreeningResponse> getExistingResult(Long candidateId, Long jobDescriptionId) {
        return screeningResultRepository
                .findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(candidateId, jobDescriptionId)
                .map(this::toResponse);
    }

    /**
     * Used by bulk processing - screens and persists without going through
     * the @Cacheable proxy (self-invocation from within the same bean
     * wouldn't apply the proxy/cache anyway), but still keeps the same
     * "check for an existing result first" behavior to avoid rescreening a
     * candidate who was already screened for this JD in an earlier batch.
     */
    public ScreeningResponse screenIfNeeded(Long candidateId, Long jobDescriptionId) {
        return screeningResultRepository
                .findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(candidateId, jobDescriptionId)
                .map(this::toResponse)
                .orElseGet(() -> runScreeningAndPersist(candidateId, jobDescriptionId));
    }

    // Deliberately NOT @Transactional: this is only ever called via
    // self-invocation from the other public methods on this same bean
    // (getOrCreateScreeningResult/rescreenCandidate/screenIfNeeded), so a
    // @Transactional annotation here would silently do nothing - Spring's
    // proxy-based AOP (which both @Transactional and @Cacheable rely on)
    // only intercepts calls that come in through the bean's proxy from
    // OUTSIDE the class, never internal `this.` calls. It persists a
    // single ScreeningResult row, which is already atomic as one INSERT.
    private ScreeningResponse runScreeningAndPersist(Long candidateId, Long jobDescriptionId) {
        Candidate candidate = candidateService.getCandidateEntity(candidateId);
        JobDescription jobDescription = jobDescriptionService.getJobDescriptionEntity(jobDescriptionId);

        if (candidate.getResumeText() == null || candidate.getResumeText().isBlank()) {
            throw new ResumeTextExtractionException(
                    "Candidate has no extracted resume text available for screening");
        }

        AiScreeningResult aiResult = aiScreeningService.screenCandidate(jobDescription, candidate.getResumeText());

        ScreeningResult screeningResult = new ScreeningResult();
        screeningResult.setCandidate(candidate);
        screeningResult.setJobDescription(jobDescription);
        screeningResult.setMatchPercentage(aiResult.matchPercentage());
        screeningResult.setSummary(aiResult.summary());
        screeningResult.setMatchingSkills(joinList(aiResult.matchingSkills()));
        screeningResult.setMissingSkills(joinList(aiResult.missingSkills()));
        screeningResult.setRelevantExperience(aiResult.relevantExperience());
        screeningResult.setExperienceGap(aiResult.experienceGap());
        screeningResult.setEducationMatch(aiResult.educationMatch());
        screeningResult.setStrengths(joinList(aiResult.strengths()));
        screeningResult.setConcerns(joinList(aiResult.concerns()));
        screeningResult.setEvidence(aiResult.evidence());
        screeningResult.setRecommendation(aiResult.recommendation());

        ScreeningResult saved = screeningResultRepository.save(screeningResult);
        return toResponse(saved);
    }

    private String joinList(List<String> values) {
        return values == null ? "" : String.join("; ", values);
    }

    // Splits on either ";" or "," so this reads correctly whether the
    // column was written by the current joinList (";") or by an older
    // version of this service that joined skills with ", ".
    private List<String> splitList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("[;,]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private ScreeningResponse toResponse(ScreeningResult result) {
        return new ScreeningResponse(
                result.getCandidate().getId(),
                result.getJobDescription().getId(),
                result.getMatchPercentage(),
                result.getSummary(),
                splitList(result.getMatchingSkills()),
                splitList(result.getMissingSkills()),
                result.getRelevantExperience(),
                result.getExperienceGap(),
                result.getEducationMatch(),
                splitList(result.getStrengths()),
                splitList(result.getConcerns()),
                result.getEvidence(),
                result.getRecommendation() != null ? result.getRecommendation().name() : null,
                result.getScreenedAt()
        );
    }
}
