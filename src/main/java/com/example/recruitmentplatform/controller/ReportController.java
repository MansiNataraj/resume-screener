package com.example.recruitmentplatform.controller;

import java.util.List;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitmentplatform.dto.ReportResponse;
import com.example.recruitmentplatform.entity.CandidateReport;
import com.example.recruitmentplatform.service.ReportService;

/**
 * View/download previously generated candidate PDF reports. Listing is
 * restricted to the JD's owner; downloading one report is restricted to
 * the owner of the JD it was generated for (see
 * ResourceOwnershipService#isReportOwner).
 */
@RestController
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/api/job-descriptions/{jobId}/reports")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isJobDescriptionOwner(#jobId, authentication)")
    public List<ReportResponse> getReportsForJobDescription(@PathVariable Long jobId) {
        return reportService.getReportsForJobDescription(jobId);
    }

    @GetMapping("/api/reports/{id}/download")
    @PreAuthorize("hasRole('RECRUITER') and @resourceOwnershipService.isReportOwner(#id, authentication)")
    public ResponseEntity<Resource> downloadReport(@PathVariable Long id) {
        CandidateReport report = reportService.getReportEntity(id);
        Resource file = reportService.getReportFile(id);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"report-" + report.getCandidate().getId() + "-"
                                + report.getJobDescription().getId() + ".pdf\"")
                .body(file);
    }
}
