package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.recruitmentplatform.dto.BulkCandidateMeta;
import com.example.recruitmentplatform.dto.ScreeningBatchResponse;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidRequestException;
import com.example.recruitmentplatform.service.BulkUploadService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Bulk resume upload - the concurrent processing path (BlockingQueue +
 * worker threads + CountDownLatch, see BulkUploadService), now modeled
 * as a real background job. This endpoint returns as soon as the
 * ScreeningBatch is created (status PENDING) - it does NOT wait for any
 * resume to be processed. Poll GET /api/screenings/{screeningId} (see
 * ScreeningBatchController) for progress.
 *
 * "candidatesJson" is optional: by default, candidate name/email/phone are
 * read automatically from each resume's text. It only exists so a caller
 * can explicitly override what would otherwise be auto-detected for one
 * or more files, matched to a metadata entry by original filename, e.g.:
 *
 *   candidatesJson = [
 *     {"fileName":"john.pdf","email":"john@x.com"}
 *   ]
 */
@RestController
public class BulkUploadController {

    private final BulkUploadService bulkUploadService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public BulkUploadController(BulkUploadService bulkUploadService) {
        this.bulkUploadService = bulkUploadService;
    }

    @PostMapping(value = "/api/job-descriptions/{jobId}/candidates/bulk", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public ResponseEntity<ScreeningBatchResponse> uploadBulk(
            @PathVariable Long jobId,
            @RequestParam("resumes") List<MultipartFile> resumes,
            @RequestParam(value = "candidatesJson", required = false) String candidatesJson) {

        List<BulkCandidateMeta> metadata = List.of();
        if (candidatesJson != null && !candidatesJson.isBlank()) {
            try {
                metadata = objectMapper.readValue(candidatesJson, new TypeReference<List<BulkCandidateMeta>>() {
                });
            } catch (Exception e) {
                throw new InvalidRequestException("candidatesJson is not valid JSON: " + e.getMessage());
            }
        }

        ScreeningBatchResponse response = bulkUploadService.processBulkUpload(jobId, resumes, metadata);
        // 202 Accepted: the batch has been queued, not completed.
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }
}
