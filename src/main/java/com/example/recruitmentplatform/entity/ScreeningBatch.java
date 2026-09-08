package com.example.recruitmentplatform.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import static com.example.recruitmentplatform.entity.Enums.ScreeningBatchStatus;

/**
 * Tracks one bulk-resume upload as a real, observable processing job
 * rather than a request that just blocks until every resume is done.
 *
 * A batch is created (PENDING) the instant the recruiter uploads files,
 * handed off to a coordinator thread which drives the existing
 * BlockingQueue/worker-pool/CountDownLatch pipeline (PROCESSING), and
 * updated to its final status once every resume has been attempted:
 * COMPLETED (all succeeded), PARTIALLY_COMPLETED (some failed, e.g. a
 * corrupt PDF), or FAILED (none succeeded). The recruiter polls
 * GET /api/screenings/{id} to watch processedResumes/successfulResumes/
 * failedResumes climb toward totalResumes.
 */
@Entity
@Table(name = "screening_batches")
@Getter
@Setter
@NoArgsConstructor
public class ScreeningBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_description_id", nullable = false)
    private JobDescription jobDescription;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ScreeningBatchStatus status = ScreeningBatchStatus.PENDING;

    @Column(name = "total_resumes", nullable = false)
    private int totalResumes;

    @Column(name = "processed_resumes", nullable = false)
    private int processedResumes = 0;

    @Column(name = "successful_resumes", nullable = false)
    private int successfulResumes = 0;

    @Column(name = "failed_resumes", nullable = false)
    private int failedResumes = 0;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
