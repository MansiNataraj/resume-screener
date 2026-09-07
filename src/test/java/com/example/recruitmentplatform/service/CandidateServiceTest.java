package com.example.recruitmentplatform.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.example.recruitmentplatform.audit.AuditService;
import com.example.recruitmentplatform.dto.CandidateApplicationResponse;
import com.example.recruitmentplatform.dto.CandidateCreateRequest;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.exception.InvalidFileException;
import com.example.recruitmentplatform.repository.CandidateJobApplicationRepository;
import com.example.recruitmentplatform.repository.CandidateRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.repository.ScreeningResultRepository;
import com.example.recruitmentplatform.security.CurrentUserService;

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

    @Test
    void uploadCandidate_acceptsPdfEvenWhenBrowserReportsOctetStream() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(1L);
        jobDescription.setTitle("Java Developer");
        when(jobDescriptionRepository.findById(1L)).thenReturn(Optional.of(jobDescription));
        when(resumeTextExtractionService.extractText(any())).thenReturn("Java developer with Spring experience");
        when(candidateRepository.findByEmail("jane@example.com")).thenReturn(Optional.empty());
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(invocation -> {
            Candidate candidate = invocation.getArgument(0);
            candidate.setId(42L);
            return candidate;
        });

        CandidateCreateRequest request = new CandidateCreateRequest();
        request.setName("Jane Doe");
        request.setEmail("jane@example.com");
        request.setPhone("555-0101");
        request.setResume(pdfFile("resume.pdf", "application/octet-stream"));

        CandidateApplicationResponse response = candidateService.uploadCandidate(1L, request);

        assertNotNull(response);
        assertEquals(42L, response.candidateId());
        assertEquals(1L, response.jobDescriptionId());
        verify(candidateRepository).save(any(Candidate.class));
        verify(applicationRepository).save(any());
    }

    @Test
    void uploadCandidate_rejectsFileWithoutPdfMagicBytes() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(1L);
        when(jobDescriptionRepository.findById(1L)).thenReturn(Optional.of(jobDescription));

        MockMultipartFile fakeFile = new MockMultipartFile(
                "resume", "resume.pdf", "application/pdf", "not a real pdf".getBytes(StandardCharsets.UTF_8));

        CandidateCreateRequest request = new CandidateCreateRequest();
        request.setName("Jane Doe");
        request.setEmail("jane@example.com");
        request.setResume(fakeFile);

        assertThrows(InvalidFileException.class, () -> candidateService.uploadCandidate(1L, request));
    }

    @Test
    void uploadCandidate_derivesNameAndEmailFromResumeTextWhenNotProvided() {
        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(1L);

        when(jobDescriptionRepository.findById(1L)).thenReturn(Optional.of(jobDescription));
        when(resumeTextExtractionService.extractText(any()))
                .thenReturn("Alex Morgan\nalex.morgan@example.com\n(555) 010-2000\n\nExperienced backend engineer.");
        when(candidateRepository.findByEmail("alex.morgan@example.com")).thenReturn(Optional.empty());
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(invocation -> {
            Candidate candidate = invocation.getArgument(0);
            candidate.setId(7L);
            return candidate;
        });

        // No name/email/phone supplied - the UI no longer collects them,
        // they must come from the resume text itself.
        CandidateCreateRequest request = new CandidateCreateRequest();
        request.setResume(pdfFile("resume.pdf", "application/pdf"));

        CandidateApplicationResponse response = candidateService.uploadCandidate(1L, request);

        assertEquals(7L, response.candidateId());
        assertEquals("alex.morgan@example.com", response.email());
        assertEquals("Alex Morgan", response.name());
    }

    @Test
    void uploadCandidate_reusesExistingCandidateByEmailAcrossJobs() {
        JobDescription jobA = new JobDescription();
        jobA.setId(1L);
        JobDescription jobB = new JobDescription();
        jobB.setId(2L);

        Candidate existing = new Candidate();
        existing.setId(99L);
        existing.setEmail("jane@example.com");

        when(jobDescriptionRepository.findById(1L)).thenReturn(Optional.of(jobA));
        when(jobDescriptionRepository.findById(2L)).thenReturn(Optional.of(jobB));
        when(candidateRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(existing));
        when(resumeTextExtractionService.extractText(any())).thenReturn("resume text");
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(applicationRepository.existsByCandidateIdAndJobDescriptionId(99L, 1L)).thenReturn(false);
        when(applicationRepository.existsByCandidateIdAndJobDescriptionId(99L, 2L)).thenReturn(false);

        CandidateCreateRequest request = new CandidateCreateRequest();
        request.setName("Jane Doe");
        request.setEmail("jane@example.com");
        request.setResume(pdfFile("resume.pdf", "application/pdf"));

        CandidateApplicationResponse first = candidateService.uploadCandidate(1L, request);
        CandidateApplicationResponse second = candidateService.uploadCandidate(2L, request);

        // Same candidate id is reused across two different job applications.
        assertEquals(first.candidateId(), second.candidateId());
        verify(applicationRepository, org.mockito.Mockito.times(2)).save(any());
    }
}
