package com.example.recruitmentplatform.service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.example.recruitmentplatform.concurrency.BulkScreeningWorkerPool;
import com.example.recruitmentplatform.dto.BulkCandidateMeta;
import com.example.recruitmentplatform.dto.ScreeningBatchResponse;
import com.example.recruitmentplatform.dto.ScreeningResponse;
import static com.example.recruitmentplatform.entity.Enums.AuditAction;
import com.example.recruitmentplatform.entity.Candidate;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.ScreeningBatch;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidRequestException;
import com.example.recruitmentplatform.security.CurrentUserService;
import com.example.recruitmentplatform.util.InMemoryMultipartFile;

/**
 * Producer/consumer pipeline for bulk resume processing, now organized
 * around an explicit ScreeningBatch job instead of a single blocking
 * request:
 *
 * <pre>
 * HTTP request (producer)
 *   -> ScreeningBatch created (PENDING), one task queued per resume
 *   -> returns immediately with {batchId, status: PENDING}
 *
 * batchCoordinatorExecutor thread (per batch)
 *   -> marks batch PROCESSING
 *   -> for each resume file: BulkScreeningWorkerPool.submit()
 *        = BlockingQueue.put() - blocks if the bounded queue is full
 *   -> worker threads: BlockingQueue.take() in a loop, run the task
 *        (store file -> extract text -> resolve contact -> find/create
 *        candidate -> record application -> AI screen)
 *   -> each task's finally block: ScreeningBatchService.recordItemResult
 *      (thread-safe progress update) then CountDownLatch.countDown() -
 *      always, whether the task succeeded or threw, so one bad resume
 *      (corrupt PDF, AI failure) can never leave the batch waiting
 *      forever or take the rest of the batch down with it
 *   -> CountDownLatch.await() on the coordinator thread blocks until
 *      every task has counted down, then the batch is finalized as
 *      COMPLETED / PARTIALLY_COMPLETED / FAILED
 * </pre>
 *
 * The BlockingQueue + worker pool + CountDownLatch mechanics are exactly
 * as before; what changed is that they now run on a dedicated
 * coordinator thread instead of the HTTP thread, so the recruiter gets a
 * batch id back immediately and polls GET /api/screenings/{id} for
 * progress instead of the request hanging until every resume is done.
 */
@Service
public class BulkUploadService {

    private static final Logger log = LoggerFactory.getLogger(BulkUploadService.class);
    private static final long AWAIT_TIMEOUT_MINUTES = 10;

    private final CandidateService candidateService;
    private final JobDescriptionService jobDescriptionService;
    private final ResumeTextExtractionService resumeTextExtractionService;
    private final ScreeningService screeningService;
    private final ScreeningBatchService screeningBatchService;
    private final BulkScreeningWorkerPool workerPool;
    private final ExecutorService batchCoordinatorExecutor;
    private final AuditService auditService;
    private final CurrentUserService currentUserService;

    public BulkUploadService(
            CandidateService candidateService,
            JobDescriptionService jobDescriptionService,
            ResumeTextExtractionService resumeTextExtractionService,
            ScreeningService screeningService,
            ScreeningBatchService screeningBatchService,
            BulkScreeningWorkerPool workerPool,
            ExecutorService batchCoordinatorExecutor,
            AuditService auditService,
            CurrentUserService currentUserService) {
        this.candidateService = candidateService;
        this.jobDescriptionService = jobDescriptionService;
        this.resumeTextExtractionService = resumeTextExtractionService;
        this.screeningService = screeningService;
        this.screeningBatchService = screeningBatchService;
        this.workerPool = workerPool;
        this.batchCoordinatorExecutor = batchCoordinatorExecutor;
        this.auditService = auditService;
        this.currentUserService = currentUserService;
    }

    /**
     * Creates the batch and hands it off to the coordinator pool. Returns
     * immediately - it does NOT wait for any resume to finish processing.
     */
    public ScreeningBatchResponse processBulkUpload(Long jobId, List<MultipartFile> resumes, List<BulkCandidateMeta> metadata) {
        if (resumes == null || resumes.isEmpty()) {
            throw new InvalidRequestException("At least one resume file must be provided");
        }

        JobDescription jobDescription = jobDescriptionService.getJobDescriptionEntity(jobId);

        // Read every file's bytes into memory NOW, on the request thread.
        // The MultipartFile objects Spring hands us are only backed by
        // valid data for the lifetime of THIS HTTP request - but bulk
        // processing runs on background worker threads, sometimes well
        // after this request has already returned 202 Accepted. Without
        // this buffering step, a worker thread reading the original
        // MultipartFile later would intermittently find its backing temp
        // file already cleaned up by the servlet container, and every
        // read would come back empty - not because the file was actually
        // empty, but because it was read too late. Buffering here, once,
        // while the request (and its multipart storage) is still alive,
        // is what makes the rest of the async pipeline safe.
        List<MultipartFile> bufferedResumes = resumes.stream().map(this::bufferInMemory).toList();

        ScreeningBatch batch = screeningBatchService.createBatch(jobDescription, bufferedResumes.size());

        Map<String, BulkCandidateMeta> metaByFileName = (metadata == null ? List.<BulkCandidateMeta>of() : metadata)
                .stream()
                .filter(m -> m.getFileName() != null)
                .collect(Collectors.toMap(BulkCandidateMeta::getFileName, m -> m, (a, b) -> a));

        // Capture the acting recruiter's identity now (on the request
        // thread, where SecurityContextHolder is populated) - the
        // coordinator/worker threads that run afterwards have no
        // Authentication in their own thread-local security context.
        String actor = currentUserService.getCurrentUserEmailOrNull();

        batchCoordinatorExecutor.submit(
            () -> runBatch(batch.getId(), 
            jobDescription, 
            bufferedResumes, 
            metaByFileName, 
            actor));

        return screeningBatchService.getBatch(batch.getId());
    }

    /**
     * Copies one uploaded file's bytes into an in-memory MultipartFile
     * that no longer depends on the original HTTP request. If the read
     * itself fails (a genuinely unreadable upload), the file is buffered
     * as empty rather than the whole batch request failing - it will then
     * fail validation for that one item exactly like any other bad
     * resume, preserving the same per-file task isolation as everything
     * else in this pipeline.
     */
    private MultipartFile bufferInMemory(MultipartFile file) {
        try {
            return new InMemoryMultipartFile(file.getName(), file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (IOException e) {
            log.warn("Could not read uploaded file {} on the request thread - it will fail validation as empty",
                    file.getOriginalFilename(), e);
            return new InMemoryMultipartFile(file.getName(), file.getOriginalFilename(), file.getContentType(), new byte[0]);
        }
    }

    private void runBatch(
            Long batchId, JobDescription jobDescription, List<MultipartFile> resumes,
            Map<String, BulkCandidateMeta> metaByFileName, String actor) {
        try {
            screeningBatchService.markProcessing(batchId);
            auditService.record(actor, AuditAction.SCREENING_STARTED, "SCREENING_BATCH", batchId,
                    "Started screening " + resumes.size() + " resume(s) for JD \"" + jobDescription.getTitle() + "\"");

            CountDownLatch latch = new CountDownLatch(resumes.size());

            for (MultipartFile file : resumes) {
                BulkCandidateMeta meta = metaByFileName.get(file.getOriginalFilename());
                workerPool.submit(
                    () -> processOneResume(jobDescription, 
                        file, 
                        meta, 
                        latch, 
                        batchId));
            }

            awaitCompletion(latch);
            screeningBatchService.markCompleted(batchId);
            auditService.record(actor, AuditAction.SCREENING_COMPLETED, "SCREENING_BATCH", batchId,
                    "Finished batch " + batchId);
        } catch (Exception e) {
            log.error("Screening batch {} failed to coordinate", batchId, e);
            screeningBatchService.markFailed(batchId, e.getMessage());
        }
    }

    private void processOneResume(
            JobDescription jobDescription, MultipartFile file, BulkCandidateMeta meta,
            CountDownLatch latch, Long batchId) {
        String fileName = file.getOriginalFilename();
        boolean success = false;
        try {
            candidateService.validateResumeFile(file);
            Path storedPath = candidateService.storeResumeFile(file);
            String resumeText = resumeTextExtractionService.extractText(storedPath);

            CandidateService.ResolvedContact contact = candidateService.resolveContact(
                    resumeText,
                    meta != null ? meta.getName() : null,
                    meta != null ? meta.getEmail() : null,
                    meta != null ? meta.getPhone() : null);

            Candidate candidate = candidateService.findOrCreateCandidate(contact.name(), contact.email(), contact.phone());
            Candidate saved = candidateService.saveResumeForCandidate(
                    candidate, contact.name(), contact.phone(), fileName, storedPath, resumeText);

            candidateService.ensureApplication(saved, jobDescription);

            // Deliberately NOT screened here - upload only stores the
            // resume and creates the application. The candidate sits at
            // "not yet screened" until the recruiter explicitly screens
            // them (per-candidate Screen button, or "Screen All"), so
            // nothing about uploading resumes ever triggers a paid AI call
            // on its own.
            success = true;
            log.debug("Bulk upload item succeeded for file {} - stored and awaiting screening", fileName);
        } catch (Exception e) {
            log.warn("Bulk upload item failed for file {}: {}", fileName, e.getMessage());
        } finally {
            // Thread-safe progress update, then the latch - in that order,
            // so by the time the coordinator's await() returns, every
            // worker's progress update has already happened-before it
            // (CountDownLatch's own happens-before guarantee covers the
            // countDown()->await() edge; program order covers the rest).
            screeningBatchService.recordItemResult(batchId, success);
            latch.countDown();
        }
    }

    private void awaitCompletion(CountDownLatch latch) {
        try {
            boolean completed = latch.await(AWAIT_TIMEOUT_MINUTES, TimeUnit.MINUTES);
            if (!completed) {
                log.warn("Bulk upload did not fully complete within {} minutes", AWAIT_TIMEOUT_MINUTES);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for bulk upload to complete", e);
        }
    }
}
