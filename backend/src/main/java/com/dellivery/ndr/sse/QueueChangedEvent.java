package com.dellivery.ndr.sse;

/**
 * Lightweight signal published on NDR queue state transitions so the SSE
 * publisher can coalesce and push an updated shared queue snapshot without
 * blocking worker threads or introducing a circular bean dependency.
 */
public record QueueChangedEvent(Reason reason) {

    public enum Reason {
        ENQUEUE,
        ENQUEUE_BATCH,
        PAUSE_TOGGLE,
        SKIP_DUPLICATE,
        WORKER_CLAIM,
        WORKER_RETRY,
        WORKER_COMPLETED,
        WORKER_FAILED
    }
}
