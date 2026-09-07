package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.CategorizedCandidatesResponse;
import com.example.recruitmentplatform.dto.RankedCandidateResponse;
import com.example.recruitmentplatform.dto.ReportResponse;
import com.example.recruitmentplatform.dto.TopNRequest;
import com.example.recruitmentplatform.service.RankingService;

import jakarta.validation.Valid;

/**
 * Ranking, top-N report generation, and SELECTED/REJECTED/OTHER_JOB_MATCH
 * categorization for a job description's applicants. All restricted to
 * the JD's owner.
 */
@RestController
public class RankingController {

    private final RankingService rankingService;

    public RankingController(RankingService rankingService) {
        this.rankingService = rankingService;
    }

    @GetMapping("/api/job-descriptions/{jobId}/ranking")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public List<RankedCandidateResponse> rankCandidates(@PathVariable Long jobId) {
        return rankingService.rankCandidates(jobId);
    }

    /**
     * Screens every applicant for this job description who hasn't already
     * been screened, then returns them ranked. A POST (not a GET) because
     * it can trigger AI calls and persist new ScreeningResult rows - this
     * is what backs the "Screen All Candidates" action in the UI.
     */
    @PostMapping("/api/job-descriptions/{jobId}/screening/screen-all")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public List<RankedCandidateResponse> screenAllCandidates(@PathVariable Long jobId) {
        return rankingService.screenAllAndRank(jobId);
    }

    @PostMapping("/api/job-descriptions/{jobId}/top-n")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public List<ReportResponse> generateTopNReports(@PathVariable Long jobId, @Valid @RequestBody TopNRequest request) {
        return rankingService.generateTopNReports(jobId, request.topN());
    }

    @GetMapping("/api/job-descriptions/{jobId}/categorization")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public CategorizedCandidatesResponse categorizeCandidates(@PathVariable Long jobId) {
        return rankingService.categorizeCandidates(jobId);
    }
}
