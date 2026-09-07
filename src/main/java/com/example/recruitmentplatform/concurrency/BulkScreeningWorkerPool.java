package com.example.recruitmentplatform.concurrency;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A small, explicit producer/consumer pool for bulk resume processing.
 *
 * This is deliberately built directly on BlockingQueue rather than handed
 * off to an ExecutorService, so the producer/consumer mechanics are
 * visible: submit() calls queue.put() (blocks if the bounded queue is
 * full - backpressure when a batch is larger than the queue capacity),
 * and each worker thread loops on queue.take() (blocks when there's
 * nothing to do, waking up as soon as work arrives).
 */
public class BulkScreeningWorkerPool {

    private static final Logger log = LoggerFactory.getLogger(BulkScreeningWorkerPool.class);

    private final BlockingQueue<Runnable> queue;
    private final List<Thread> workers = new ArrayList<>();
    private volatile boolean running = true;

    public BulkScreeningWorkerPool(int workerThreads, int queueCapacity) {
        this.queue = new ArrayBlockingQueue<>(queueCapacity);

        for (int i = 0; i < workerThreads; i++) {
            Thread worker = new Thread(this::runWorkerLoop, "bulk-screening-worker-" + i);
            worker.setDaemon(true);
            workers.add(worker);
            worker.start();
        }
        log.info("Started {} bulk screening worker threads (queue capacity {})", workerThreads, queueCapacity);
    }

    /**
     * Adds a task to the queue. Blocks (via BlockingQueue.put) if the
     * queue is currently full, applying natural backpressure instead of
     * accepting unbounded work.
     */
    public void submit(Runnable task) {
        try {
            queue.put(task);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while queuing bulk screening task", e);
        }
    }

    private void runWorkerLoop() {
        while (running) {
            try {
                Runnable task = queue.take();
                try {
                    task.run();
                } catch (Exception e) {
                    // A single failing task must never take down the worker
                    // thread - it just moves on to the next task.
                    log.error("Bulk screening task failed", e);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    public void shutdown() {
        running = false;
        workers.forEach(Thread::interrupt);
    }
}
