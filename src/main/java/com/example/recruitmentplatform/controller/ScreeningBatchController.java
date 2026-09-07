package com.example.recruitmentplatform.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.ScreeningBatchResponse;
import com.example.recruitmentplatform.service.ScreeningBatchService;

/**
 * Read-side of the screening batch model: lets a recruiter poll a bulk
 * upload's progress (see BulkUploadController for where a batch is
 * created) or list their own past batches.
 */
@RestController
@RequestMapping("/api/screenings")
public class ScreeningBatchController {

    private final ScreeningBatchService screeningBatchService;

    public ScreeningBatchController(ScreeningBatchService screeningBatchService) {
        this.screeningBatchService = screeningBatchService;
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isScreeningBatchOwner(#id, authentication)")
    public ScreeningBatchResponse getBatch(@PathVariable Long id) {
        return screeningBatchService.getBatch(id);
    }

    @GetMapping
    @PreAuthorize("hasRole('RECRUITER')")
    public Page<ScreeningBatchResponse> getMyBatches(
            Authentication authentication,
            @PageableDefault(size = 10) Pageable pageable) {
        return screeningBatchService.getBatchesForOwner(authentication.getName(), pageable);
    }
}
