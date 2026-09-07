package com.example.recruitmentplatform.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.ScreeningResponse;
import com.example.recruitmentplatform.service.ScreeningService;

/**
 * Triggers AI screening of one candidate against one job description.
 * Restricted to the owner of that job description, since each call can
 * invoke a paid AI API (screening results are cached/persisted so repeat
 * requests don't).
 */
@RestController
public class ScreeningController {

    private final ScreeningService screeningService;

    public ScreeningController(ScreeningService screeningService) {
        this.screeningService = screeningService;
    }

    @PostMapping("/api/candidates/{candidateId}/screen")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobDescriptionId, authentication)")
    public ScreeningResponse screenCandidate(
            @PathVariable Long candidateId,
            @RequestParam Long jobDescriptionId,
            @RequestParam(required = false, defaultValue = "false") boolean force) {
        return force
                ? screeningService.rescreenCandidate(candidateId, jobDescriptionId)
                : screeningService.getOrCreateScreeningResult(candidateId, jobDescriptionId);
    }
}
