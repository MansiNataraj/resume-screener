package com.example.recruitmentplatform.service;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitmentplatform.dto.ScreeningBatchResponse;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.ScreeningBatch;
import static com.example.recruitmentplatform.entity.Enums.ScreeningBatchStatus;
import static com.example.recruitmentplatform.exception.ApiExceptions.ScreeningBatchNotFoundException;
import com.example.recruitmentplatform.repository.ScreeningBatchRepository;

/**
 * Owns the ScreeningBatch row's lifecycle: created PENDING the instant a
 * bulk upload is accepted, flipped to PROCESSING once the coordinator
 * thread starts driving the worker pool, incremented once per resume as
 * worker threads finish (success or failure), and finalized to
 * COMPLETED/PARTIALLY_COMPLETED/FAILED once the batch's CountDownLatch
 * reaches zero.
 *
 * recordItemResult is called concurrently by multiple worker threads for
 * the same batch (one call per finished resume) - it is a synchronized
 * read-modify-write of the batch row, which is coarse-grained (it
 * serializes progress updates across ALL in-flight batches, not just the
 * one being updated) but simple and definitely race-free. At this
 * project's scale - a handful of concurrent recruiters, each running one
 * bulk upload at a time - that's not a real bottleneck; a per-batch lock
 * (e.g. a ConcurrentHashMap<Long, Object> of lock objects) would be the
 * next step if this needed to scale further.
 */
@Service
public class ScreeningBatchService {

    private final ScreeningBatchRepository screeningBatchRepository;

    public ScreeningBatchService(ScreeningBatchRepository screeningBatchRepository) {
        this.screeningBatchRepository = screeningBatchRepository;
    }

    @Transactional
    public ScreeningBatch createBatch(JobDescription jobDescription, int totalResumes) {
        ScreeningBatch batch = new ScreeningBatch();
        batch.setJobDescription(jobDescription);
        batch.setTotalResumes(totalResumes);
        batch.setStatus(ScreeningBatchStatus.PENDING);
        return screeningBatchRepository.save(batch);
    }

    @Transactional
    public void markProcessing(Long batchId) {
        ScreeningBatch batch = findOrThrow(batchId);
        batch.setStatus(ScreeningBatchStatus.PROCESSING);
        batch.setStartedAt(LocalDateTime.now());
        screeningBatchRepository.save(batch);
    }

    /**
     * Called once per resume, by whichever worker thread finished
     * processing it. Synchronized so concurrent workers updating the same
     * batch never lose an increment to a lost read-modify-write race.
     */
    @Transactional
    public synchronized void recordItemResult(Long batchId, boolean success) {
        ScreeningBatch batch = findOrThrow(batchId);
        batch.setProcessedResumes(batch.getProcessedResumes() + 1);
        if (success) {
            batch.setSuccessfulResumes(batch.getSuccessfulResumes() + 1);
        } else {
            batch.setFailedResumes(batch.getFailedResumes() + 1);
        }
        screeningBatchRepository.save(batch);
    }

    @Transactional
    public void markCompleted(Long batchId) {
        ScreeningBatch batch = findOrThrow(batchId);
        ScreeningBatchStatus finalStatus;
        if (batch.getFailedResumes() == 0) {
            finalStatus = ScreeningBatchStatus.COMPLETED;
        } else if (batch.getSuccessfulResumes() > 0) {
            finalStatus = ScreeningBatchStatus.PARTIALLY_COMPLETED;
        } else {
            finalStatus = ScreeningBatchStatus.FAILED;
        }
        batch.setStatus(finalStatus);
        batch.setCompletedAt(LocalDateTime.now());
        screeningBatchRepository.save(batch);
    }

    @Transactional
    public void markFailed(Long batchId, String errorMessage) {
        ScreeningBatch batch = findOrThrow(batchId);
        batch.setStatus(ScreeningBatchStatus.FAILED);
        batch.setErrorMessage(errorMessage);
        batch.setCompletedAt(LocalDateTime.now());
        screeningBatchRepository.save(batch);
    }

    public ScreeningBatchResponse getBatch(Long id) {
        return toResponse(findOrThrow(id));
    }

    public Page<ScreeningBatchResponse> getBatchesForOwner(String ownerEmail, Pageable pageable) {
        return screeningBatchRepository
                .findByJobDescription_Owner_EmailOrderByCreatedAtDesc(ownerEmail, pageable)
                .map(this::toResponse);
    }

    public Page<ScreeningBatchResponse> getBatchesForJobDescription(Long jobDescriptionId, Pageable pageable) {
        return screeningBatchRepository
                .findByJobDescriptionIdOrderByCreatedAtDesc(jobDescriptionId, pageable)
                .map(this::toResponse);
    }

    private ScreeningBatch findOrThrow(Long id) {
        return screeningBatchRepository.findById(id)
                .orElseThrow(() -> new ScreeningBatchNotFoundException(id));
    }

    private ScreeningBatchResponse toResponse(ScreeningBatch batch) {
        return new ScreeningBatchResponse(
                batch.getId(),
                batch.getJobDescription().getId(),
                batch.getStatus().name(),
                batch.getTotalResumes(),
                batch.getProcessedResumes(),
                batch.getSuccessfulResumes(),
                batch.getFailedResumes(),
                batch.getCreatedAt(),
                batch.getStartedAt(),
                batch.getCompletedAt()
        );
    }
}
