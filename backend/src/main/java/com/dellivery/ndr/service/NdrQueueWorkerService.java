package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class NdrQueueWorkerService implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(NdrQueueWorkerService.class);

    private final NdrQueueService queueService;
    private final AppProperties props;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executor;

    public NdrQueueWorkerService(NdrQueueService queueService, AppProperties props) {
        this.queueService = queueService;
        this.props = props;
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        queueService.resetStuckProcessingRows();

        if (!props.getQueue().isWorkersEnabled()) {
            log.info("NDR queue workers disabled (app.queue.workers-enabled=false)");
            return;
        }

        int workerCount = Math.max(1, props.getQueue().getWorkerThreads());
        long pollIntervalMs = Math.max(50L, props.getQueue().getPollIntervalMs());
        executor = Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("ndr-queue-worker-", 0).factory()
        );

        log.info("Starting {} virtual-thread NDR queue worker(s) (pollIntervalMs={})", workerCount, pollIntervalMs);
        for (int i = 0; i < workerCount; i++) {
            executor.submit(() -> runWorkerLoop(pollIntervalMs));
        }
    }

    private void runWorkerLoop(long pollIntervalMs) {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                boolean processed = queueService.drainOne();
                if (!processed) {
                    Thread.sleep(pollIntervalMs);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception ex) {
                log.warn("Unexpected error in NDR queue worker loop: {}", ex.getMessage());
                try {
                    Thread.sleep(pollIntervalMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        log.info("Stopped NDR queue workers");
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
