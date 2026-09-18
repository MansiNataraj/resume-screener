package com.example.recruitmentplatform.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidFileException;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.CandidateRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.repository.ScreeningResultRepository;
import com.example.recruitmentplatform.security.CurrentUserService;

/**
 * Exercises the shared per-file building blocks CandidateService exposes
 * (validateResumeFile, storeResumeFile, resolveContact,
 * findOrCreateCandidate, saveResumeForCandidate, ensureApplication)
 * directly, in the same sequence BulkUploadService.processOneResume calls
 * them - there is no separate single-upload orchestration method anymore,
 * a single resume is processed exactly the way one file in a bulk batch
 * is, so these tests exercise precisely the code path production traffic
 * actually uses.
 */
class CandidateServiceTest {

    private CandidateRepository candidateRepository;
    private JobDescriptionRepository jobDescriptionRepository;
    private CandidateJobApplicationRepository applicationRepository;
    private ScreeningResultRepository screeningResultRepository;
    private ResumeTextExtractionService resumeTextExtractionService;
    private AuditService auditService;
    private CurrentUserService currentUserService;
    private CandidateService candidateService;

    @BeforeEach
    void setUp() {
        candidateRepository = mock(CandidateRepository.class);
        jobDescriptionRepository = mock(JobDescriptionRepository.class);
        applicationRepository = mock(CandidateJobApplicationRepository.class);
        screeningResultRepository = mock(ScreeningResultRepository.class);
        resumeTextExtractionService = mock(ResumeTextExtractionService.class);
        auditService = mock(AuditService.class);
        currentUserService = mock(CurrentUserService.class);
        candidateService = new CandidateService(
                candidateRepository,
                jobDescriptionRepository,
                applicationRepository,
                screeningResultRepository,
                resumeTextExtractionService,
                auditService,
                currentUserService,
                "target/test-uploads/resumes"
        );
    }

    private MockMultipartFile pdfFile(String fileName, String declaredContentType) {
        return new MockMultipartFile(
                "resume",
                fileName,
                declaredContentType,
                "%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF".getBytes(StandardCharsets.ISO_8859_1)
        );
    }

    /** Mirrors BulkUploadService.processOneResume's call sequence for one file. */
    private Candidate processResume(MockMultipartFile file, JobDescription jobDescription,
                                     String overrideName, String overrideEmail, String overridePhone) {
        candidateService.validateResumeFile(file);
        Path storedPath = candidateService.storeResumeFile(file);
        String resumeText = resumeTextExtractionService.extractText(storedPath);

        CandidateService.ResolvedContact contact = candidateService.resolveContact(
                resumeText, overrideName, overrideEmail, overridePhone);

        Candidate candidate = candidateService.findOrCreateCandidate(contact.name(), contact.email(), contact.phone());
        Candidate saved = candidateService.saveResumeForCandidate(
                candidate, contact.name(), contact.phone(), file.getOriginalFilename(), storedPath, resumeText);

        candidateService.ensureApplication(saved, jobDescription);
        return saved;
    }

    @Test
    void processResume_acceptsPdfEvenWhenBrowserReportsOctetStream() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(1L);
        jobDescription.setTitle("Java Developer");

        when(resumeTextExtractionService.extractText(any())).thenReturn("Java developer with Spring experience");
        when(candidateRepository.findByEmail("jane@example.com")).thenReturn(Optional.empty());
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(invocation -> {
            Candidate candidate = invocation.getArgument(0);
            candidate.setId(42L);
            return candidate;
        });

        MockMultipartFile file = pdfFile("resume.pdf", "application/octet-stream");

        Candidate saved = processResume(file, jobDescription, "Jane Doe", "jane@example.com", "555-0101");

        assertEquals(42L, saved.getId());
        assertEquals("jane@example.com", saved.getEmail());
        verify(candidateRepository).save(any(Candidate.class));
        verify(applicationRepository).save(any());
    }

    @Test
    void validateResumeFile_rejectsFileWithoutPdfMagicBytes() {
        MockMultipartFile fakeFile = new MockMultipartFile(
                "resume", "resume.pdf", "application/pdf", "not a real pdf".getBytes(StandardCharsets.UTF_8));

        assertThrows(InvalidFileException.class, () -> candidateService.validateResumeFile(fakeFile));
    }

    @Test
    void processResume_derivesNameAndEmailFromResumeTextWhenNotProvided() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(1L);

        when(resumeTextExtractionService.extractText(any()))
                .thenReturn("Alex Morgan\nalex.morgan@example.com\n(555) 010-2000\n\nExperienced backend engineer.");
        when(candidateRepository.findByEmail("alex.morgan@example.com")).thenReturn(Optional.empty());
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(invocation -> {
            Candidate candidate = invocation.getArgument(0);
            candidate.setId(7L);
            return candidate;
        });

        // No name/email/phone supplied - the UI doesn't collect them,
        // they must come from the resume text itself.
        MockMultipartFile file = pdfFile("resume.pdf", "application/pdf");

        Candidate saved = processResume(file, jobDescription, null, null, null);

        assertEquals(7L, saved.getId());
        assertEquals("alex.morgan@example.com", saved.getEmail());
        assertEquals("Alex Morgan", saved.getName());
    }

    @Test
    void processResume_reusesExistingCandidateByEmailAcrossJobs() {
        JobDescription jobA = new JobDescription();
        jobA.setId(1L);
        JobDescription jobB = new JobDescription();
        jobB.setId(2L);

        Candidate existing = new Candidate();
        existing.setId(99L);
        existing.setEmail("jane@example.com");

        when(candidateRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(existing));
        when(resumeTextExtractionService.extractText(any())).thenReturn("resume text");
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(applicationRepository.existsByCandidateIdAndJobDescriptionId(99L, 1L)).thenReturn(false);
        when(applicationRepository.existsByCandidateIdAndJobDescriptionId(99L, 2L)).thenReturn(false);

        MockMultipartFile file = pdfFile("resume.pdf", "application/pdf");

        Candidate first = processResume(file, jobA, "Jane Doe", "jane@example.com", null);
        Candidate second = processResume(file, jobB, "Jane Doe", "jane@example.com", null);

        // Same candidate id is reused across two different job applications.
        assertEquals(first.getId(), second.getId());
        verify(applicationRepository, org.mockito.Mockito.times(2)).save(any());
    }
}
