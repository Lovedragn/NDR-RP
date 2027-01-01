package com.dellivery.ndr.entity.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NdrReasonCodeTest {

    @Test
    void containsExactlySixCanonicalValues() {
        assertEquals(6, NdrReasonCode.values().length);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CUSTOMER_NOT_REACHABLE",
            "customer_not_reachable",
            "  Customer_Not_Reachable  ",
            "COD_NOT_READY",
            "cod_not_ready",
            "CUSTOMER_REFUSED",
            "customer_refused",
            "FUTURE_DELIVERY_REQUESTED",
            "future_delivery_requested",
            "ADDRESS_ISSUE",
            "address_issue"
    })
    void normalizesFiveKnownCodesWithoutRequiringRawAudit(String raw) {
        NdrReasonCode resolved = NdrReasonCode.fromRaw(raw);
        assertEquals(raw.trim().toUpperCase(), resolved.name());
        assertEquals(resolved.name(), NdrReasonCode.normalize(raw));
        assertFalse(NdrReasonCode.needsRawAudit(raw));
    }

    @Test
    void preservesExplicitOthersReasonWithoutRawAudit() {
        assertEquals(NdrReasonCode.OTHERS_REASON, NdrReasonCode.fromRaw("others_reason"));
        assertFalse(NdrReasonCode.needsRawAudit("OTHERS_REASON"));
        assertFalse(NdrReasonCode.needsRawAudit("  others_reason "));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "CUSTOMER_UNAVAILABLE",
            "NO_ANSWER",
            "DOOR_LOCKED",
            "CASH_NOT_READY",
            "INCORRECT_ADDRESS",
            "WRONG_ADDRESS",
            "NOT_ORDERED",
            "FAKE_ORDER",
            "REFUSED",
            "GENERAL",
            "SOME_UNKNOWN_CARRIER_CODE"
    })
    void mapsBlankUnknownAndLegacyAliasesToOthersReasonWithRawAudit(String raw) {
        assertEquals(NdrReasonCode.OTHERS_REASON, NdrReasonCode.fromRaw(raw));
        assertEquals("OTHERS_REASON", NdrReasonCode.normalize(raw));
        assertTrue(NdrReasonCode.needsRawAudit(raw));
    }

    @Test
    void mapsNullToOthersReasonWithRawAudit() {
        assertEquals(NdrReasonCode.OTHERS_REASON, NdrReasonCode.fromRaw(null));
        assertEquals("OTHERS_REASON", NdrReasonCode.normalize(null));
        assertTrue(NdrReasonCode.needsRawAudit(null));
    }
}
