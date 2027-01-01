package com.dellivery.ndr.entity.domain;

import java.util.Locale;

/**
 * Canonical 6-value NDR reason code set used across ingestion, queue deduplication,
 * template selection, demo trigger, and ops analytics.
 */
public enum NdrReasonCode {
    CUSTOMER_NOT_REACHABLE,
    COD_NOT_READY,
    CUSTOMER_REFUSED,
    FUTURE_DELIVERY_REQUESTED,
    ADDRESS_ISSUE,
    OTHERS_REASON;

    /**
     * Resolves an incoming raw reason code (case-insensitive) to a canonical enum value.
     * Any missing, blank, or non-canonical value maps to {@link #OTHERS_REASON}.
     */
    public static NdrReasonCode fromRaw(String raw) {
        String normalized = normalizeToken(raw);
        if (normalized == null) {
            return OTHERS_REASON;
        }
        for (NdrReasonCode code : values()) {
            if (code.name().equals(normalized)) {
                return code;
            }
        }
        return OTHERS_REASON;
    }

    /**
     * Returns true when {@code raw} matches {@link #OTHERS_REASON} only because it was
     * missing, blank, or not one of the 6 canonical values (i.e. raw value must be audited).
     */
    public static boolean needsRawAudit(String raw) {
        String normalized = normalizeToken(raw);
        if (normalized == null) {
            return true;
        }
        return !OTHERS_REASON.name().equals(normalized) && fromRaw(normalized) == OTHERS_REASON;
    }

    /**
     * Returns the canonical string name for an incoming raw reason code.
     */
    public static String normalize(String raw) {
        return fromRaw(raw).name();
    }

    private static String normalizeToken(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }
}
