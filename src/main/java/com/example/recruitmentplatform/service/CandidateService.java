package com.example.recruitmentplatform.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.recruitmentplatform.aspect.Audited;
import com.example.recruitmentplatform.dto.CandidateApplicationResponse;
import com.example.recruitmentplatform.dto.CandidateCreateRequest;
import com.example.recruitmentplatform.dto.CandidateResponse;
import static com.example.recruitmentplatform.entity.Enums.AuditAction;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.CandidateJobApplication;
import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.entity.Enums.RecruiterDecision;
import com.example.recruitmentplatform.entity.ScreeningResult;
import static com.example.recruitmentplatform.exception.ApiExceptions.CandidateNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidFileException;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidRequestException;
import static com.example.recruitmentplatform.exception.ApiExceptions.JobDescriptionNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.ResumeNotFoundException;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.CandidateRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.repository.ScreeningResultRepository;
import com.example.recruitmentplatform.security.CurrentUserService;

/**
 * Handles resume upload, storage, text extraction, candidate/JD
 * application bookkeeping, and the recruiter's final decision on each
 * application. AI screening itself lives in ScreeningService - this class
 * only deals with candidate data, files, and the human decision.
 *
 * A candidate is identified by email: uploading a resume for an email that
 * already exists updates that candidate's profile/resume (their most
 * recent resume) and simply adds a new application if they're applying to
 * a JD they haven't applied to before. This is what lets one candidate
 * apply to multiple job descriptions over time.
 *
 * Candidate name/email/phone are, by default, read automatically from the
 * resume text (see resolveContact) rather than typed in manually - a
 * caller may still supply overrides (e.g. a future manual-correction
 * flow), but the Thymeleaf UI does not collect them.
 */
@Service
public class CandidateService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5MB
    private static final byte[] PDF_MAGIC_BYTES = "%PDF-".getBytes();

    private final CandidateRepository candidateRepository;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final CandidateJobApplicationRepository applicationRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ResumeTextExtractionService resumeTextExtractionService;
    private final ResumeContactExtractor resumeContactExtractor = new ResumeContactExtractor();
    private final AuditService auditService;
    private final CurrentUserService currentUserService;
    private final Path uploadDirectory;

    public CandidateService(
            CandidateRepository candidateRepository,
            JobDescriptionRepository jobDescriptionRepository,
            CandidateJobApplicationRepository applicationRepository,
            ScreeningResultRepository screeningResultRepository,
            ResumeTextExtractionService resumeTextExtractionService,
            AuditService auditService,
            CurrentUserService currentUserService,
            @Value("${app.upload.resumes-dir:uploads/resumes}") String uploadDir) {
        this.candidateRepository = candidateRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.applicationRepository = applicationRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.resumeTextExtractionService = resumeTextExtractionService;
        this.auditService = auditService;
        this.currentUserService = currentUserService;
        this.uploadDirectory = Path.of(uploadDir);
        createDirectoryIfMissing(uploadDirectory);
    }

    /**
     * Contact details resolved for a candidate: whatever was explicitly
     * supplied, filled in from the resume text for anything left blank.
     */
    public record ResolvedContact(String name, String email, String phone) {
    }

    /**
     * Uploads (or re-uploads) a resume for a candidate applying to a JD.
     * Finds the candidate by email if they already exist, otherwise
     * creates a new candidate profile.
     *
     * @Transactional because this is two writes that must succeed or fail
     * together: the candidate row (new or updated) and the
     * CandidateJobApplication join row. Leaving the candidate saved but
     * the application missing (or vice versa) would be a silently broken
     * "applied to this JD" state.
     */
    @Transactional
    @CacheEvict(value = "screeningResults", key = "#result.candidateId() + '-' + #result.jobDescriptionId()")
    @Audited(action = AuditAction.RESUME_UPLOADED, resourceType = "CANDIDATE")
    public CandidateApplicationResponse uploadCandidate(Long jobId, CandidateCreateRequest request) {
        JobDescription jobDescription = jobDescriptionRepository.findById(jobId)
                .orElseThrow(() -> new JobDescriptionNotFoundException(jobId));

        MultipartFile resumeFile = request.getResume();
        validateResumeFile(resumeFile);

        Path storedFilePath = storeResumeFile(resumeFile);
        String resumeText = resumeTextExtractionService.extractText(storedFilePath);

        ResolvedContact contact = resolveContact(resumeText, request.getName(), request.getEmail(), request.getPhone());

        Candidate candidate = findOrCreateCandidate(contact.name(), contact.email(), contact.phone());
        Candidate savedCandidate = saveResumeForCandidate(
                candidate, contact.name(), contact.phone(), resumeFile.getOriginalFilename(),
                storedFilePath, resumeText);

        ensureApplication(savedCandidate, jobDescription);

        return toApplicationResponse(savedCandidate, jobDescription);
    }

    /**
     * Resolves a candidate's name/email/phone: any explicitly-provided
     * value wins, otherwise it's read from the resume text. An email is
     * required one way or another (it's how candidates are deduplicated
     * across job descriptions) - if none is supplied and none can be
     * found in the resume, this throws rather than silently guessing.
     * If no name can be determined either, falls back to the local part
     * of the email address so the candidate still has a usable label.
     */
    public ResolvedContact resolveContact(String resumeText, String overrideName, String overrideEmail, String overridePhone) {
        ResumeContactExtractor.ExtractedContact extracted = resumeContactExtractor.extract(resumeText);

        String email = firstNonBlank(overrideEmail, extracted.email());
        if (email == null || email.isBlank()) {
            throw new InvalidRequestException(
                    "Could not detect a candidate email address in this resume. "
                            + "Make sure the candidate's email address appears as text in the resume "
                            + "(not only inside an image or a header/footer PDF viewers can't extract).");
        }

        String name = firstNonBlank(overrideName, extracted.name());
        if (name == null || name.isBlank()) {
            int atIndex = email.indexOf('@');
            name = atIndex > 0 ? email.substring(0, atIndex) : email;
        }

        String phone = firstNonBlank(overridePhone, extracted.phone());

        return new ResolvedContact(name, email, phone);
    }

    private static String firstNonBlank(String preferred, String fallback) {
        return (preferred != null && !preferred.isBlank()) ? preferred : fallback;
    }

    /**
     * Finds an existing candidate by email or creates a bare one. Used by
     * both the single-upload flow above and the bulk upload worker tasks.
     */
    public Candidate findOrCreateCandidate(String name, String email, String phone) {
        return candidateRepository.findByEmail(email).orElseGet(() -> {
            Candidate candidate = new Candidate();
            candidate.setName(name);
            candidate.setEmail(email);
            candidate.setPhone(phone);
            return candidate;
        });
    }

    /**
     * Applies a resume upload's fields to a candidate and saves it. Shared
     * by the single-upload flow and the bulk upload worker tasks.
     */
    public Candidate saveResumeForCandidate(
            Candidate candidate, String name, String phone, String originalFileName,
            Path storedPath, String resumeText) {
        candidate.setName(name);
        candidate.setPhone(phone);
        candidate.setResumeFileName(originalFileName);
        candidate.setResumeFilePath(storedPath.toString());
        candidate.setResumeText(resumeText);
        return candidateRepository.save(candidate);
    }

    public void ensureApplication(Candidate candidate, JobDescription jobDescription) {
        boolean alreadyApplied = applicationRepository.existsByCandidateIdAndJobDescriptionId(
                candidate.getId(), jobDescription.getId());
        if (!alreadyApplied) {
            CandidateJobApplication application = new CandidateJobApplication();
            application.setCandidate(candidate);
            application.setJobDescription(jobDescription);
            applicationRepository.save(application);
        }
    }

    public List<CandidateApplicationResponse> getCandidatesForJobDescription(Long jobId) {
        JobDescription jobDescription = jobDescriptionRepository.findById(jobId)
                .orElseThrow(() -> new JobDescriptionNotFoundException(jobId));

        return applicationRepository.findByJobDescriptionId(jobId)
                .stream()
                .map(app -> toApplicationResponse(app.getCandidate(), jobDescription, app))
                .toList();
    }

    public CandidateResponse getCandidateById(Long id) {
        return toResponse(findCandidateOrThrow(id));
    }

    public Candidate getCandidateEntity(Long id) {
        return findCandidateOrThrow(id);
    }

    public Resource getResumeResource(Long id) {
        Candidate candidate = findCandidateOrThrow(id);
        Path resumePath = Path.of(candidate.getResumeFilePath());

        if (!Files.exists(resumePath)) {
            throw new ResumeNotFoundException(id);
        }

        try {
            return new UrlResource(resumePath.toUri());
        } catch (IOException e) {
            throw new ResumeNotFoundException(id);
        }
    }

    /**
     * Records the recruiter's own decision for one candidate/JD
     * application - the actual, authoritative outcome, as opposed to the
     * AI's recommendation on ScreeningResult. Ownership of the JD is
     * enforced by the controller's @PreAuthorize, not here.
     *
     * The audit action here is intentionally recorded with a direct
     * AuditService call rather than the generic @Audited annotation: the
     * action code would need to vary (SELECTED vs. REJECTED vs. HOLD)
     * based on the decision itself, which the fixed-action annotation
     * can't express - this is exactly the case where a manual audit call
     * is clearer than forcing it through AOP.
     */
    @Transactional
    public CandidateApplicationResponse recordDecision(Long candidateId, Long jobDescriptionId, String decisionValue, String notes) {
        RecruiterDecision decision = parseDecision(decisionValue);

        CandidateJobApplication application = applicationRepository
                .findByCandidateIdAndJobDescriptionId(candidateId, jobDescriptionId)
                .orElseThrow(() -> new InvalidRequestException(
                        "Candidate " + candidateId + " has no application for job description " + jobDescriptionId));

        application.setRecruiterDecision(decision);
        application.setDecisionAt(LocalDateTime.now());
        application.setRecruiterNotes(notes);
        CandidateJobApplication saved = applicationRepository.save(application);

        auditService.record(
                currentUserService.getCurrentUserEmailOrNull(),
                AuditAction.CANDIDATE_DECISION_RECORDED,
                "CANDIDATE",
                candidateId,
                "Decision " + decision + " for candidate " + candidateId + " on JD " + jobDescriptionId);

        return toApplicationResponse(saved.getCandidate(), saved.getJobDescription(), saved);
    }

    private RecruiterDecision parseDecision(String value) {
        try {
            return RecruiterDecision.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Unknown decision: " + value
                    + " (expected one of PENDING_REVIEW, SELECTED, HOLD, REJECTED)");
        }
    }

    /**
     * Validates a resume file the same way the upload endpoint does,
     * without persisting anything. Used by the bulk upload path so a bad
     * file in a batch fails fast with a clear per-item message.
     */
    public void validateResumeFile(MultipartFile resumeFile) {
        if (resumeFile == null || resumeFile.isEmpty()) {
            throw new InvalidFileException("Resume file must not be empty");
        }

        if (resumeFile.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new InvalidFileException("Resume file must not exceed 5MB");
        }

        if (!looksLikePdf(resumeFile)) {
            throw new InvalidFileException("Only PDF resumes are supported");
        }
    }

    public Path storeResumeFile(MultipartFile resumeFile) {
        // A random, server-generated filename - never derived from the
        // client-supplied original filename - so nothing about a
        // recruiter's upload (including "../../etc/passwd"-style names)
        // can influence the on-disk path. The original filename is only
        // ever used as a display label (Candidate#resumeFileName), never
        // as part of a filesystem path.
        String storedFileName = UUID.randomUUID() + ".pdf";
        Path destination = uploadDirectory.resolve(storedFileName);

        try {
            Files.copy(resumeFile.getInputStream(), destination);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to store resume file", e);
        }

        return destination;
    }

    /**
     * Determines whether a file is really a PDF by reading its magic
     * bytes ("%PDF-") rather than trusting only the filename extension or
     * the client-supplied content type header, either of which can be
     * wrong or missing.
     */
    private boolean looksLikePdf(MultipartFile resumeFile) {
        byte[] header = new byte[PDF_MAGIC_BYTES.length];
        try (var inputStream = resumeFile.getInputStream()) {
            int read = inputStream.read(header);
            if (read < PDF_MAGIC_BYTES.length) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }

        for (int i = 0; i < PDF_MAGIC_BYTES.length; i++) {
            if (header[i] != PDF_MAGIC_BYTES[i]) {
                return false;
            }
        }
        return true;
    }

    private void createDirectoryIfMissing(Path directory) {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create directory: " + directory, e);
        }
    }

    private Candidate findCandidateOrThrow(Long id) {
        return candidateRepository.findById(id)
                .orElseThrow(() -> new CandidateNotFoundException(id));
    }

    private CandidateResponse toResponse(Candidate candidate) {
        return new CandidateResponse(
                candidate.getId(),
                candidate.getName(),
                candidate.getEmail(),
                candidate.getPhone(),
                candidate.getResumeFileName(),
                candidate.getCreatedAt(),
                candidate.getUpdatedAt()
        );
    }

    private CandidateApplicationResponse toApplicationResponse(Candidate candidate, JobDescription jobDescription) {
        Optional<CandidateJobApplication> application = applicationRepository
                .findByCandidateIdAndJobDescriptionId(candidate.getId(), jobDescription.getId());
        return toApplicationResponse(candidate, jobDescription, application.orElse(null));
    }

    private CandidateApplicationResponse toApplicationResponse(
            Candidate candidate, JobDescription jobDescription, CandidateJobApplication application) {
        Optional<ScreeningResult> latestScreening = screeningResultRepository
                .findFirstByCandidateIdAndJobDescriptionIdOrderByScreenedAtDesc(candidate.getId(), jobDescription.getId());

        return new CandidateApplicationResponse(
                candidate.getId(),
                candidate.getName(),
                candidate.getEmail(),
                candidate.getPhone(),
                jobDescription.getId(),
                jobDescription.getTitle(),
                application != null ? application.getAppliedAt() : null,
                latestScreening.map(ScreeningResult::getMatchPercentage).orElse(null),
                latestScreening.map(r -> r.getRecommendation() != null ? r.getRecommendation().name() : null).orElse(null),
                application != null && application.getRecruiterDecision() != null
                        ? application.getRecruiterDecision().name() : null,
                application != null ? application.getDecisionAt() : null,
                application != null ? application.getRecruiterNotes() : null
        );
    }
}
