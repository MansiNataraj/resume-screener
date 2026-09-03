package com.example.recruitmentplatform.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.example.recruitmentplatform.dto.CandidateCreateRequest;
import com.example.recruitmentplatform.dto.CandidateResponse;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.exception.CandidateNotFoundException;
import com.example.recruitmentplatform.exception.InvalidFileException;
import com.example.recruitmentplatform.exception.JobDescriptionNotFoundException;
import com.example.recruitmentplatform.exception.ResumeNotFoundException;
import com.example.recruitmentplatform.repository.CandidateRepository;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;

/**
 * Handles resume upload, storage and candidate retrieval.
 * Resumes are stored on the local filesystem; only the file's path and
 * name are stored in PostgreSQL.
 */
@Service
public class CandidateService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5MB
    private static final String PDF_CONTENT_TYPE = "application/pdf";

    private final CandidateRepository candidateRepository;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final Path uploadDirectory;

    public CandidateService(
            CandidateRepository candidateRepository,
            JobDescriptionRepository jobDescriptionRepository,
            @Value("${app.upload.dir:uploads/resumes}") String uploadDir) {
        this.candidateRepository = candidateRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.uploadDirectory = Path.of(uploadDir);
        createUploadDirectoryIfMissing();
    }

    public CandidateResponse uploadCandidate(Long jobId, CandidateCreateRequest request) {
        JobDescription jobDescription = jobDescriptionRepository.findById(jobId)
                .orElseThrow(() -> new JobDescriptionNotFoundException(jobId));

        MultipartFile resumeFile = request.getResume();
        validateResumeFile(resumeFile);

        String storedFileName = storeResumeFile(resumeFile);

        Candidate candidate = new Candidate();
        candidate.setName(request.getName());
        candidate.setEmail(request.getEmail());
        candidate.setPhone(request.getPhone());
        candidate.setResumeFileName(resumeFile.getOriginalFilename());
        candidate.setResumeFilePath(uploadDirectory.resolve(storedFileName).toString());
        candidate.setJobDescription(jobDescription);

        Candidate saved = candidateRepository.save(candidate);
        return toResponse(saved);
    }

    public List<CandidateResponse> getCandidatesForJobDescription(Long jobId) {
        if (!jobDescriptionRepository.existsById(jobId)) {
            throw new JobDescriptionNotFoundException(jobId);
        }

        return candidateRepository.findByJobDescriptionId(jobId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public CandidateResponse getCandidateById(Long id) {
        return toResponse(findCandidateOrThrow(id));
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

    private Candidate findCandidateOrThrow(Long id) {
        return candidateRepository.findById(id)
                .orElseThrow(() -> new CandidateNotFoundException(id));
    }

    private void validateResumeFile(MultipartFile resumeFile) {
        if (resumeFile == null || resumeFile.isEmpty()) {
            throw new InvalidFileException("Resume file must not be empty");
        }

        if (!PDF_CONTENT_TYPE.equals(resumeFile.getContentType())) {
            throw new InvalidFileException("Only PDF resumes are supported");
        }

        if (resumeFile.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new InvalidFileException("Resume file must not exceed 5MB");
        }
    }

    private String storeResumeFile(MultipartFile resumeFile) {
        String storedFileName = UUID.randomUUID() + ".pdf";
        Path destination = uploadDirectory.resolve(storedFileName);

        try {
            Files.copy(resumeFile.getInputStream(), destination);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to store resume file", e);
        }

        return storedFileName;
    }

    private void createUploadDirectoryIfMissing() {
        try {
            Files.createDirectories(uploadDirectory);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create upload directory: " + uploadDirectory, e);
        }
    }

    private CandidateResponse toResponse(Candidate candidate) {
        return new CandidateResponse(
                candidate.getId(),
                candidate.getName(),
                candidate.getEmail(),
                candidate.getPhone(),
                candidate.getResumeFileName(),
                candidate.getJobDescription().getId(),
                candidate.getJobDescription().getTitle(),
                candidate.getCreatedAt(),
                candidate.getUpdatedAt()
        );
    }
}
