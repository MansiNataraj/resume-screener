package com.example.recruitmentplatform.concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.example.recruitmentplatform.audit.AuditService;
import com.example.recruitmentplatform.dto.ScreeningBatchResponse;
import com.example.recruitmentplatform.dto.ScreeningResponse;
import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.ScreeningBatch;
import com.example.recruitmentplatform.security.CurrentUserService;
import com.example.recruitmentplatform.service.BulkUploadService;
import com.example.recruitmentplatform.service.CandidateService;
import com.example.recruitmentplatform.service.JobDescriptionService;
import com.example.recruitmentplatform.service.ResumeTextExtractionService;
import com.example.recruitmentplatform.service.ScreeningBatchService;
import com.example.recruitmentplatform.service.ScreeningService;

/**
 * Exercises the actual concurrency pipeline described in
 * BulkUploadService/BulkScreeningWorkerPool: a real bounded BlockingQueue,
 * a real fixed pool of worker threads, and a real CountDownLatch - only
 * the collaborators around the edges (candidate/JD/screening services,
 * batch progress tracking) are mocked.
 *
 * What this verifies, per the requirements a concurrency test for this
 * pipeline should cover:
 *  - all submitted tasks are eventually processed (latch reaches zero,
 *    the batch is marked completed - not left hanging)
 *  - a resume that fails validation does not prevent the OTHERS in the
 *    same batch from completing (task isolation)
 *  - the reported processed/successful/failed counts exactly match what
 *    actually happened, even though multiple worker threads are updating
 *    them concurrently
 *  - the pool can be shut down cleanly afterward
 */
class BulkUploadConcurrencyTest {

    private BulkScreeningWorkerPool workerPool;
    private ExecutorService batchCoordinatorExecutor;

    @AfterEach
    void tearDown() {
        if (workerPool != null) {
            workerPool.shutdown();
        }
        if (batchCoordinatorExecutor != null) {
            batchCoordinatorExecutor.shutdownNow();
        }
    }

    @Test
    void bulkUpload_processesAllResumesConcurrentlyAndIsolatesFailures() throws InterruptedException {
        // A small, deliberately-bounded pool: 2 worker threads, a queue
        // capacity of 5 - big enough that this batch of 6 files exercises
        // real concurrent processing without exceeding the queue (which
        // would just mean the producer blocks in put(), not a failure).
        workerPool = new BulkScreeningWorkerPool(2, 5);
        batchCoordinatorExecutor = Executors.newSingleThreadExecutor();

        CandidateService candidateService = mock(CandidateService.class);
        JobDescriptionService jobDescriptionService = mock(JobDescriptionService.class);
        ResumeTextExtractionService resumeTextExtractionService = mock(ResumeTextExtractionService.class);
        ScreeningService screeningService = mock(ScreeningService.class);
        ScreeningBatchService screeningBatchService = mock(ScreeningBatchService.class);
        AuditService auditService = mock(AuditService.class);
        CurrentUserService currentUserService = mock(CurrentUserService.class);

        JobDescription jobDescription = new JobDescription();
        jobDescription.setId(1L);
        jobDescription.setTitle("Backend Engineer");

        when(jobDescriptionService.getJobDescriptionEntity(1L)).thenReturn(jobDescription);
        when(currentUserService.getCurrentUserEmailOrNull()).thenReturn("recruiter@example.com");

        ScreeningBatch batch = new ScreeningBatch();
        batch.setId(100L);
        batch.setJobDescription(jobDescription);
        batch.setTotalResumes(6);
        when(screeningBatchService.createBatch(eq(jobDescription), eq(6))).thenReturn(batch);
        when(screeningBatchService.getBatch(100L)).thenReturn(new ScreeningBatchResponse(
                100L, 1L, "PENDING", 6, 0, 0, 0, null, null, null));

        // Track processed/success/failure counts the same way the real
        // ScreeningBatchService would - via a thread-safe counter, since
        // multiple worker threads call this concurrently for this batch.
        AtomicInteger processed = new AtomicInteger(0);
        AtomicInteger successful = new AtomicInteger(0);
        AtomicInteger failed = new AtomicInteger(0);
        doAnswer(invocation -> {
            boolean success = invocation.getArgument(1);
            processed.incrementAndGet();
            if (success) {
                successful.incrementAndGet();
            } else {
                failed.incrementAndGet();
            }
            return null;
        }).when(screeningBatchService).recordItemResult(eq(100L), any(Boolean.class));

        // Released when the coordinator thread finalizes the batch -
        // this is how the test knows processing has actually finished,
        // instead of sleeping and hoping.
        CountDownLatch batchFinishedSignal = new CountDownLatch(1);
        doAnswer(invocation -> {
            batchFinishedSignal.countDown();
            return null;
        }).when(screeningBatchService).markCompleted(100L);

        List<MockMultipartFile> files = List.of(
                pdf("good1.pdf"), pdf("bad1.pdf"), pdf("good2.pdf"),
                pdf("bad2.pdf"), pdf("good3.pdf"), pdf("good4.pdf"));

        // "bad*.pdf" files fail validation; everything else proceeds
        // through the full pipeline to a successful screening.
        doAnswer(invocation -> {
            org.springframework.web.multipart.MultipartFile file = invocation.getArgument(0);
            if (file.getOriginalFilename().startsWith("bad")) {
                throw new com.example.recruitmentplatform.exception.InvalidFileException("Not a real PDF");
            }
            return null;
        }).when(candidateService).validateResumeFile(any());

        when(candidateService.storeResumeFile(any())).thenReturn(Path.of("uploads/resumes/fake.pdf"));
        when(resumeTextExtractionService.extractText(any())).thenReturn("Some resume text");
        when(candidateService.resolveContact(any(), any(), any(), any()))
                .thenReturn(new CandidateService.ResolvedContact("Test Candidate", "test@example.com", null));

        com.example.recruitmentplatform.entity.Candidate candidate = new com.example.recruitmentplatform.entity.Candidate();
        candidate.setId(42L);
        candidate.setEmail("test@example.com");
        when(candidateService.findOrCreateCandidate(any(), any(), any())).thenReturn(candidate);
        when(candidateService.saveResumeForCandidate(any(), any(), any(), any(), any(), any())).thenReturn(candidate);
        when(screeningService.screenIfNeeded(anyLong(), eq(1L)))
                .thenReturn(new ScreeningResponse(42L, 1L, 70, "ok", List.of(), List.of(), "", "", "",
                        List.of(), List.of(), java.util.Map.of(), "GOOD_MATCH", java.time.LocalDateTime.now()));

        BulkUploadService bulkUploadService = new BulkUploadService(
                candidateService, jobDescriptionService, resumeTextExtractionService, screeningService,
                screeningBatchService, workerPool, batchCoordinatorExecutor, auditService, currentUserService);

        ScreeningBatchResponse response = bulkUploadService.processBulkUpload(1L, List.copyOf(files), List.of());

        // The call returns immediately with the batch's initial (PENDING)
        // status - it must NOT have blocked until processing finished.
        assertEquals("PENDING", response.status());

        boolean finished = batchFinishedSignal.await(30, TimeUnit.SECONDS);
        assertTrue(finished, "Batch coordinator never reached markCompleted() within the timeout");

        // All 6 tasks were processed exactly once each - none lost, none
        // double-counted despite two workers running concurrently.
        assertEquals(6, processed.get());
        assertEquals(4, successful.get());
        assertEquals(2, failed.get());

        verify(screeningBatchService).markProcessing(100L);
        verify(screeningBatchService, never()).markFailed(eq(100L), any());
    }

    private MockMultipartFile pdf(String fileName) {
        return new MockMultipartFile("resumes", fileName, "application/pdf",
                "%PDF-1.4 fake content".getBytes(StandardCharsets.UTF_8));
    }
}
