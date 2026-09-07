package com.example.recruitmentplatform.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.recruitmentplatform.concurrency.BulkScreeningWorkerPool;

/**
 * Wires up the two thread pools the bulk-upload pipeline uses, and why
 * they're separate:
 *
 *  - bulkScreeningWorkerPool: the fixed-size, BlockingQueue-backed pool
 *    that actually does the per-resume work (store file, extract text,
 *    call the AI). Sized by recruitment.worker-count /
 *    recruitment.queue-capacity - bounded deliberately, so a huge batch
 *    applies backpressure instead of spawning unlimited threads or
 *    accepting unlimited queued work.
 *
 *  - batchCoordinatorExecutor: a small, separate pool whose only job is
 *    to run the "submit all tasks, then CountDownLatch.await() for the
 *    batch to finish, then mark it COMPLETED" coordination logic (see
 *    BulkUploadService#runBatch) off the HTTP request thread. Without
 *    this, the controller would have to block the request thread on the
 *    whole batch to return a final status - the entire point of the
 *    ScreeningBatch model is that the recruiter gets an id back
 *    immediately and polls for progress instead. Kept tiny (2 threads):
 *    it only ever blocks on a latch, it doesn't do any of the actual
 *    (CPU/IO/AI-call-heavy) resume work itself, so there's no reason for
 *    it to be as large as the worker pool.
 */
@Configuration
public class AsyncConfig {

    @Bean(destroyMethod = "shutdown")
    public BulkScreeningWorkerPool bulkScreeningWorkerPool(RecruitmentProperties properties) {
        return new BulkScreeningWorkerPool(properties.getWorkerCount(), properties.getQueueCapacity());
    }

    @Bean(destroyMethod = "shutdown")
    public ExecutorService batchCoordinatorExecutor() {
        AtomicInteger counter = new AtomicInteger(0);
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "batch-coordinator-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
        return Executors.newFixedThreadPool(2, threadFactory);
    }
}
