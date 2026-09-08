package com.example.recruitmentplatform.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitmentplatform.aspect.Audited;
import com.example.recruitmentplatform.dto.ReportResponse;
import static com.example.recruitmentplatform.entity.Enums.AuditAction;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.CandidateJobApplication;
import com.example.recruitmentplatform.entity.CandidateReport;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.ScreeningResult;
import static com.example.recruitmentplatform.exception.ApiExceptions.ReportNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.ResumeTextExtractionException;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.CandidateReportRepository;
import com.example.recruitmentplatform.repository.ScreeningResultRepository;

/**
 * Generates a one-page PDF screening report for a candidate/JD pair,
 * using PDFBox to write the content directly (no external template
 * engine needed for this simple a layout).
 *
 * Reports are only generated on request (e.g. for the recruiter's chosen
 * top N), never automatically for every candidate - AI screening is
 * cheap to persist as a row, but a PDF per candidate would be wasted
 * work for the rejected majority.
 */
@Service
public class ReportService {

    private static final float MARGIN = 50;
    private static final float LINE_HEIGHT = 16;
    private static final int WRAP_WIDTH = 95;

    private final CandidateReportRepository candidateReportRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final CandidateJobApplicationRepository applicationRepository;
    private final CandidateService candidateService;
    private final JobDescriptionService jobDescriptionService;
    private final Path reportsDirectory;

    public ReportService(
            CandidateReportRepository candidateReportRepository,
            ScreeningResultRepository screeningResultRepository,
            CandidateJobApplicationRepository applicationRepository,
            CandidateService candidateService,
            JobDescriptionService jobDescriptionService,
            @Value("${app.upload.reports-dir:uploads/reports}") String reportsDir) {
        this.candidateReportRepository = candidateReportRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.applicationRepository = applicationRepository;
        this.candidateService = candidateService;
        this.jobDescriptionService = jobDescriptionService;
        this.reportsDirectory = Path.of(reportsDir);
        try {
            Files.createDirectories(reportsDirectory);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create reports directory: " + reportsDirectory, e);
        }
    }

    @Transactional
    @Audited(action = AuditAction.REPORT_GENERATED, resourceType = "CANDIDATE_REPORT")
    public ReportResponse generateReport(Long candidateId, Long jobDescriptionId) {
        Candidate candidate = candidateService.getCandidateEntity(candidateId);
        JobDescription jobDescription = jobDescriptionService.getJobDescriptionEntity(jobDescriptionId);

        ScreeningResult screeningResult = screeningResultRepository
                .findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(candidateId, jobDescriptionId)
                .orElseThrow(() -> new ResumeTextExtractionException(
                        "Candidate must be screened for this job description before a report can be generated"));

        CandidateJobApplication application = applicationRepository
                .findByCandidateIdAndJobDescriptionId(candidateId, jobDescriptionId)
                .orElse(null);

        Path pdfPath = reportsDirectory.resolve(UUID.randomUUID() + ".pdf");
        writePdf(pdfPath, candidate, jobDescription, screeningResult, application);

        CandidateReport report = new CandidateReport();
        report.setCandidate(candidate);
        report.setJobDescription(jobDescription);
        report.setScreeningResult(screeningResult);
        report.setFilePath(pdfPath.toString());
        CandidateReport saved = candidateReportRepository.save(report);

        return toResponse(saved);
    }

    public CandidateReport getReportEntity(Long id) {
        return candidateReportRepository.findById(id)
                .orElseThrow(() -> new ReportNotFoundException(id));
    }

    public Resource getReportFile(Long id) {
        CandidateReport report = getReportEntity(id);
        Path path = Path.of(report.getFilePath());
        try {
            return new UrlResource(path.toUri());
        } catch (IOException e) {
            throw new ReportNotFoundException(id);
        }
    }

    public List<ReportResponse> getReportsForJobDescription(Long jobDescriptionId) {
        return candidateReportRepository.findByJobDescriptionId(jobDescriptionId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private void writePdf(Path path, Candidate candidate, JobDescription jobDescription,
                          ScreeningResult result, CandidateJobApplication application) {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);

            List<String> lines = buildReportLines(candidate, jobDescription, result, application);

            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                var boldFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
                float y = page.getMediaBox().getHeight() - MARGIN;

                content.setFont(boldFont, 16);
                content.beginText();
                content.newLineAtOffset(MARGIN, y);
                content.showText("Candidate Screening Report");
                content.endText();
                y -= LINE_HEIGHT * 2;

                content.setFont(font, 11);
                for (String line : lines) {
                    if (y < MARGIN) {
                        break; // single-page report; content beyond this is truncated
                    }
                    content.beginText();
                    content.newLineAtOffset(MARGIN, y);
                    content.showText(sanitize(line));
                    content.endText();
                    y -= LINE_HEIGHT;
                }
            }

            document.save(path.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to generate PDF report", e);
        }
    }

    private List<String> buildReportLines(Candidate candidate, JobDescription jobDescription,
                                          ScreeningResult result, CandidateJobApplication application) {
        List<String> lines = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        lines.add("Candidate: " + candidate.getName() + " (" + candidate.getEmail() + ")");
        lines.add("Job Description: " + jobDescription.getTitle()
                + (jobDescription.getDepartment() != null ? " - " + jobDescription.getDepartment() : ""));
        lines.add("Screened at: " + result.getScreenedAt().format(fmt));
        lines.add("Match Percentage: " + result.getMatchPercentage() + "%");
        lines.add("AI Recommendation: " + (result.getRecommendation() != null ? result.getRecommendation().name() : "N/A")
                + " (a screening aid, not the final decision)");
        if (application != null) {
            String decision = application.getRecruiterDecision() != null
                    ? application.getRecruiterDecision().name() : "PENDING_REVIEW";
            lines.add("Recruiter Decision: " + decision
                    + (application.getDecisionAt() != null ? " at " + application.getDecisionAt().format(fmt) : ""));
        }
        lines.add("");
        lines.addAll(wrapSection("Summary", result.getSummary()));
        lines.add("");
        lines.addAll(wrapSection("Matching Skills", result.getMatchingSkills()));
        lines.add("");
        lines.addAll(wrapSection("Missing Skills", result.getMissingSkills()));
        lines.add("");
        lines.addAll(wrapSection("Relevant Experience", result.getRelevantExperience()));
        lines.add("");
        lines.addAll(wrapSection("Experience Gap", result.getExperienceGap()));
        lines.add("");
        lines.addAll(wrapSection("Education Match", result.getEducationMatch()));
        lines.add("");
        lines.addAll(wrapSection("Strengths", result.getStrengths()));
        lines.add("");
        lines.addAll(wrapSection("Concerns", result.getConcerns()));
        lines.add("");
        lines.addAll(wrapEvidence(result.getEvidence()));
        if (application != null && application.getRecruiterNotes() != null && !application.getRecruiterNotes().isBlank()) {
            lines.add("");
            lines.addAll(wrapSection("Recruiter Notes", application.getRecruiterNotes()));
        }
        lines.add("");
        lines.add("Note: This is an AI-generated screening aid to assist the recruiter.");
        lines.add("It is not an objective or final hiring decision.");
        return lines;
    }

    private List<String> wrapEvidence(Map<String, String> evidence) {
        List<String> lines = new ArrayList<>();
        lines.add("Evidence:");
        if (evidence == null || evidence.isEmpty()) {
            lines.add("  (none)");
            return lines;
        }
        for (Map.Entry<String, String> entry : evidence.entrySet()) {
            for (String rawLine : (entry.getKey() + ": " + entry.getValue()).split("\n")) {
                lines.addAll(wrap(rawLine, WRAP_WIDTH));
            }
        }
        return lines;
    }

    private List<String> wrapSection(String title, String content) {
        List<String> lines = new ArrayList<>();
        lines.add(title + ":");
        if (content == null || content.isBlank()) {
            lines.add("  (none)");
            return lines;
        }
        for (String rawLine : content.split("\n")) {
            lines.addAll(wrap(rawLine, WRAP_WIDTH));
        }
        return lines;
    }

    private List<String> wrap(String text, int width) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            if (current.length() + word.length() + 1 > width) {
                result.add("  " + current);
                current = new StringBuilder();
            }
            if (!current.isEmpty()) {
                current.append(" ");
            }
            current.append(word);
        }
        if (!current.isEmpty()) {
            result.add("  " + current);
        }
        return result.isEmpty() ? List.of("  ") : result;
    }

    private String sanitize(String text) {
        // PDFBox's base-14 fonts (WinAnsiEncoding) can't render arbitrary
        // Unicode - strip anything outside the printable ASCII range.
        return text.replaceAll("[^\\x20-\\x7E]", "?");
    }

    private ReportResponse toResponse(CandidateReport report) {
        return new ReportResponse(
                report.getId(),
                report.getCandidate().getId(),
                report.getCandidate().getName(),
                report.getJobDescription().getId(),
                report.getJobDescription().getTitle(),
                report.getScreeningResult().getMatchPercentage(),
                report.getGeneratedAt()
        );
    }
}
