package com.dellivery.ndr.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Idempotent lookup-code registrar for natural-VARCHAR PK lookup tables.
 * Ensures referenced codes exist before operational inserts/updates so new
 * codes auto-register once without schema edits or hardcoded SQL seeds.
 */
@Service
public class CodeLookupService {

    private final JdbcTemplate jdbcTemplate;

    public CodeLookupService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void ensureEventType(String code) {
        ensureCode("event_types", code);
    }

    public void ensureOutcomeType(String code) {
        ensureCode("outcome_types", code);
    }

    public void ensureActionType(String code) {
        ensureCode("action_types", code);
    }

    public void ensurePendingAction(String code) {
        ensureCode("pending_actions", code);
    }

    public void ensureOperationType(String code) {
        ensureCode("operation_types", code);
    }

    public void ensureEscalationReason(String code) {
        ensureCode("escalation_reasons", code);
    }

    public void ensureAiClassification(String code) {
        ensureCode("ai_classifications", code);
    }

    public void ensureBrandCode(String brandCode) {
        if (brandCode == null || brandCode.isBlank()) {
            return;
        }
        String value = brandCode.trim();
        String label = defaultLabel(value);
        try {
            jdbcTemplate.update(
                    "INSERT INTO brand_configs (brand_code, brand_name) SELECT ?, ? WHERE NOT EXISTS (SELECT 1 FROM brand_configs WHERE brand_code = ?)",
                    value, label, value
            );
        } catch (DuplicateKeyException ignored) {
            // Concurrent insert registered the same brand first.
        }
    }

    public void ensureNdrReason(String reasonCode) {
        if (reasonCode == null || reasonCode.isBlank()) {
            return;
        }
        String value = reasonCode.trim();
        String label = defaultLabel(value);
        try {
            jdbcTemplate.update(
                    "INSERT INTO ndr_reasons (code, label) SELECT ?, ? WHERE NOT EXISTS (SELECT 1 FROM ndr_reasons WHERE code = ?)",
                    value, label, value
            );
        } catch (DuplicateKeyException ignored) {
            // Concurrent insert registered the same reason code first.
        }
    }

    private static String defaultLabel(String code) {
        String[] parts = code.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(java.util.Locale.ROOT));
            }
        }
        return sb.isEmpty() ? code : sb.toString();
    }

    private void ensureCode(String table, String code) {
        if (code == null || code.isBlank()) {
            return;
        }
        String value = code.trim();
        try {
            jdbcTemplate.update(
                    "INSERT INTO " + table + " (code) SELECT ? WHERE NOT EXISTS (SELECT 1 FROM " + table + " WHERE code = ?)",
                    value, value
            );
        } catch (DuplicateKeyException ignored) {
            // Concurrent insert registered the same lookup code first.
        }
    }
}
