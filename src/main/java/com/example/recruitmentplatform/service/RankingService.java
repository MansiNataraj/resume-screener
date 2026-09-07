package com.example.recruitmentplatform.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.config.RecruitmentProperties;
import com.example.recruitmentplatform.dto.CategorizedCandidatesResponse;
import com.example.recruitmentplatform.dto.OtherJobMatchResponse;
import com.example.recruitmentplatform.dto.RankedCandidateResponse;
import com.example.recruitmentplatform.dto.ReportResponse;
import com.example.recruitmentplatform.dto.ScreeningResponse;
import com.example.recruitmentplatform.entity.CandidateJobApplication;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.JobStatus;
import com.example.recruitmentplatform.exception.InvalidRequestException;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;

/**
 * Ranks candidates for a JD by AI match percentage, generates reports for
 * a recruiter-chosen top N, and categorizes every applicant into
 * SELECTED / REJECTED / OTHER_JOB_MATCH.
 *
 * Both the selection threshold and the other-job-match rule are
 * configuration-driven (RecruitmentProperties) rather than hardcoded:
 *  - matchThreshold: a candidate at/above this % on the JD they applied
 *    to is SELECTED-eligible.
 *  - otherJobMinScoreDifference: a below-threshold candidate is only
 *    routed to OTHER_JOB_MATCH (instead of REJECTED) if their best score
 *    against some other ACTIVE JD beats their current-JD score by at
 *    least this many points - e.g. with the default of 10, a candidate
 *    scoring 60% here and 74% elsewhere becomes OTHER_JOB_MATCH, but 60%
 *    here vs. 62% elsewhere stays REJECTED. Without this minimum, a
 *    handful of meaningless points of AI noise could bounce a candidate
 *    to a different posting for no real reason.
 */
@Service
public class RankingService {

    private final CandidateJobApplicationRepository applicationRepository;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final ScreeningService screeningService;
    private final ReportService reportService;
    private final RecruitmentProperties recruitmentProperties;

    public RankingService(
            CandidateJobApplicationRepository applicationRepository,
            JobDescriptionRepository jobDescriptionRepository,
            ScreeningService screeningService,
            ReportService reportService,
            RecruitmentProperties recruitmentProperties) {
        this.applicationRepository = applicationRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningService = screeningService;
        this.reportService = reportService;
        this.recruitmentProperties = recruitmentProperties;
    }

    /**
     * Ranks every candidate who applied to this JD, from highest to lowest
     * match percentage. Screens any applicant who hasn't been screened yet
     * (that AI call is unavoidable to know their score at all), but never
     * generates a report - that's a separate, explicit step.
     */
    public List<RankedCandidateResponse> rankCandidates(Long jobDescriptionId) {
        List<CandidateJobApplication> applications = applicationRepository.findByJobDescriptionId(jobDescriptionId);

        List<ScreeningResponse> screenings = applications.stream()
                .map(app -> screeningService.getOrCreateScreeningResult(app.getCandidate().getId(), jobDescriptionId))
                .sorted(Comparator.comparing(ScreeningResponse::matchPercentage).reversed())
                .toList();

        List<RankedCandidateResponse> ranked = new ArrayList<>();
        int rank = 1;
        for (ScreeningResponse s : screenings) {
            String candidateName = applications.stream()
                    .filter(a -> a.getCandidate().getId().equals(s.candidateId()))
                    .findFirst()
                    .map(a -> a.getCandidate().getName())
                    .orElse("Unknown");
            String candidateEmail = applications.stream()
                    .filter(a -> a.getCandidate().getId().equals(s.candidateId()))
                    .findFirst()
                    .map(a -> a.getCandidate().getEmail())
                    .orElse("");
            ranked.add(new RankedCandidateResponse(rank++, s.candidateId(), candidateName, candidateEmail,
                    s.matchPercentage(), s.summary(), s.recommendation()));
        }
        return ranked;
    }

    /**
     * Generates detailed PDF reports for the recruiter's chosen top N
     * candidates only - not the full applicant pool. This is a ranking
     * aid, not an automatic hiring action: nothing here marks anyone
     * SELECTED. The recruiter still records their own decision per
     * candidate via CandidateService#recordDecision.
     */
    public List<ReportResponse> generateTopNReports(Long jobDescriptionId, int topN) {
        if (topN < 1) {
            throw new InvalidRequestException("topN must be at least 1");
        }

        List<RankedCandidateResponse> ranked = rankCandidates(jobDescriptionId);
        return ranked.stream()
                .limit(topN)
                .map(r -> reportService.generateReport(r.candidateId(), jobDescriptionId))
                .toList();
    }

    /**
     * Buckets every applicant into SELECTED, REJECTED, or OTHER_JOB_MATCH.
     * For candidates below the threshold, other ACTIVE job descriptions are
     * checked for a stronger match (screening results are cached/persisted
     * per candidate/JD pair, so this cost is only ever paid once per pair).
     */
    public CategorizedCandidatesResponse categorizeCandidates(Long jobDescriptionId) {
        List<RankedCandidateResponse> ranked = rankCandidates(jobDescriptionId);
        JobDescription originalJob = jobDescriptionRepository.findById(jobDescriptionId)
                .orElseThrow(() -> new InvalidRequestException("Job description not found: " + jobDescriptionId));

        List<RankedCandidateResponse> selected = new ArrayList<>();
        List<RankedCandidateResponse> rejected = new ArrayList<>();
        List<OtherJobMatchResponse> otherJobMatches = new ArrayList<>();

        List<JobDescription> otherActiveJobs = jobDescriptionRepository
                .findByStatusAndIdNot(JobStatus.ACTIVE, jobDescriptionId);

        int matchThreshold = recruitmentProperties.getMatchThreshold();

        for (RankedCandidateResponse candidate : ranked) {
            if (candidate.matchPercentage() >= matchThreshold) {
                selected.add(candidate);
                continue;
            }

            OtherJobMatchResponse alternative = findBetterMatch(candidate, originalJob, otherActiveJobs);
            if (alternative != null) {
                otherJobMatches.add(alternative);
            } else {
                rejected.add(candidate);
            }
        }

        return new CategorizedCandidatesResponse(jobDescriptionId, matchThreshold, selected, rejected, otherJobMatches);
    }

    private OtherJobMatchResponse findBetterMatch(
            RankedCandidateResponse candidate, JobDescription originalJob, List<JobDescription> otherActiveJobs) {

        JobDescription bestJob = null;
        int bestScore = -1;

        for (JobDescription otherJob : otherActiveJobs) {
            ScreeningResponse result = screeningService.getOrCreateScreeningResult(candidate.candidateId(), otherJob.getId());
            if (result.matchPercentage() > bestScore) {
                bestScore = result.matchPercentage();
                bestJob = otherJob;
            }
        }

        int improvement = bestJob == null ? 0 : bestScore - candidate.matchPercentage();
        if (bestJob == null || improvement < recruitmentProperties.getOtherJobMinScoreDifference()) {
            return null;
        }

        String explanation = String.format(
                "%s scored %d%% against \"%s\" but %d%% against \"%s\" (+%d points) - a meaningfully better potential fit.",
                candidate.candidateName(), candidate.matchPercentage(), originalJob.getTitle(),
                bestScore, bestJob.getTitle(), improvement);

        return new OtherJobMatchResponse(
                candidate.candidateId(),
                candidate.candidateName(),
                originalJob.getId(),
                originalJob.getTitle(),
                candidate.matchPercentage(),
                bestJob.getId(),
                bestJob.getTitle(),
                bestScore,
                explanation
        );
    }
}
