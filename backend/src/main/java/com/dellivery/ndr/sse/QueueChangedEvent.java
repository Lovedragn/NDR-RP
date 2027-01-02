package com.dellivery.ndr.sse;

/**
 * Lightweight signal published on NDR queue state transitions so the SSE
 * publisher can coalesce and push an updated shared queue snapshot without
 * blocking worker threads or introducing a circular bean dependency.
 */
public record QueueChangedEvent(String reason) {
}
