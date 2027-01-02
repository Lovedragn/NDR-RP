package com.dellivery.ndr.sse;

/**
 * Lightweight signal published when analytics-relevant data changes so the
 * Redis analytics summary cache can be evicted selectively and connected SSE
 * clients can refresh without polling or circular bean dependencies.
 */
public record AnalyticsDirtyEvent(Reason reason) {

    public enum Reason {
        NDR_INGESTED,
        OUTCOME_RECORDED,
        SHIPMENT_STATUS_UPDATED,
        AI_USAGE_LOGGED
    }
}
