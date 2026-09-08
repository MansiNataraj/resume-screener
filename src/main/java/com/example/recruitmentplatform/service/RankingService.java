package com.example.recruitmentplatform.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.config.RecruitmentProperties;
import com.example.recruitmentplatform.dto.CategorizedCandidatesResponse;
import com.example.recruitmentplatform.dto.OtherJobMatchResponse;
import com.example.recruitmentplatform.dto.RankedCandidateResponse;
import com.example.recruitmentplatform.dto.ReportResponse;
import com.example.recruitmentplatform.dto.ScreeningResponse;
import com.example.recruitmentplatform.entity.CandidateJobApplication;
import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.entity.Enums.JobStatus;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidRequestException;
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
     * Ranks every ALREADY-screened candidate who applied to this JD, from
     * highest to lowest match percentage. Deliberately read-only - a
     * candidate with no screening result yet is simply left out of the
     * list rather than being screened on the spot, so opening the
     * Candidates/Ranking/Categorization views can never trigger a paid AI
     * call. Screening only ever happens through an explicit action: the
     * per-candidate Screen button, or "Screen All" (see screenAllAndRank).
     */
    public List<RankedCandidateResponse> rankCandidates(Long jobDescriptionId) {
        List<CandidateJobApplication> applications = applicationRepository.findByJobDescriptionId(jobDescriptionId);

        List<ScreeningResponse> screenings = applications.stream()
                .map(app -> screeningService.getExistingResult(app.getCandidate().getId(), jobDescriptionId))
                .flatMap(Optional::stream)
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
     * The explicit, recruiter-triggered counterpart to rankCandidates:
     * screens every applicant who doesn't already have a result for this
     * JD (the one place that AI cost is deliberately paid up front), then
     * returns everyone ranked. Backs the "Screen All Candidates" button -
     * the only bulk-screening action left now that upload no longer
     * screens automatically.
     */
    public List<RankedCandidateResponse> screenAllAndRank(Long jobDescriptionId) {
        List<CandidateJobApplication> applications = applicationRepository.findByJobDescriptionId(jobDescriptionId);
        applications.forEach(app -> screeningService.screenIfNeeded(app.getCandidate().getId(), jobDescriptionId));
        return rankCandidates(jobDescriptionId);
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

    /**
     * Looks up the specific "other job match" (if any) for one candidate on
     * one job description - used by EmailService so an
     * ALTERNATIVE_ROLE_SUGGESTION email can name the actual alternative
     * role instead of speaking generically, and so the candidate can be
     * automatically applied to that role once the email goes out.
     */
    public Optional<OtherJobMatchResponse> findOtherJobMatch(Long jobDescriptionId, Long candidateId) {
        return categorizeCandidates(jobDescriptionId).otherJobMatches().stream()
                .filter(m -> m.candidateId().equals(candidateId))
                .findFirst();
    }

    // Actively screens the candidate against every other ACTIVE job to see
    // if one fits meaningfully better - this is the one deliberate
    // exception to "never screen without an explicit action": it only ever
    // runs for a candidate who ALREADY has a result for the job being
    // viewed (rankCandidates only hands findBetterMatch candidates it
    // found via getExistingResult), so it can't fire just from an upload
    // or from opening a job that hasn't been screened yet - it's scoped to
    // "this candidate was already screened here, now let's see if they fit
    // somewhere else better," which is the whole point of the feature.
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
