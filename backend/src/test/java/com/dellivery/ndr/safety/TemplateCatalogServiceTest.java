package com.dellivery.ndr.safety;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateCatalogServiceTest {

    private final TemplateCatalogService catalog = new TemplateCatalogService();

    private static final List<String> ALL_LANGUAGES = List.of("en", "hi", "hinglish", "ta");

    private static final List<String> ALL_STARTERS = List.of(
            "TPL_ADDRESS_LANDMARK",
            "TPL_ADDRESS_PINCODE",
            "TPL_ADDRESS_INCOMPLETE",
            "TPL_COD_PREPAID_SWITCH",
            "TPL_COD_CASH_REATTEMPT",
            "TPL_DOOR_LOCKED",
            "TPL_CUSTOMER_UNAVAILABLE",
            "TPL_FUTURE_DELIVERY",
            "TPL_NOT_ORDERED_CHECK",
            "TPL_REFUSAL_CONFIRM",
            "TPL_OTHER_REASON"
    );

    @Test
    void mapsAllCanonicalReasonCodesDeterministicallyAndFallsBackLegacyAliases() {
        assertEquals("TPL_FUTURE_DELIVERY", catalog.starterTemplateKey("FUTURE_DELIVERY_REQUESTED", "Call me tomorrow"));

        String landmark = catalog.starterTemplateKey("ADDRESS_ISSUE", "Missing landmark near temple");
        String pincode = catalog.starterTemplateKey("ADDRESS_ISSUE", "Wrong pincode provided");
        String incomplete = catalog.starterTemplateKey("ADDRESS_ISSUE", "Incomplete flat number");
        assertEquals("TPL_ADDRESS_LANDMARK", landmark);
        assertEquals("TPL_ADDRESS_PINCODE", pincode);
        assertEquals("TPL_ADDRESS_INCOMPLETE", incomplete);
        assertEquals(3, Set.of(landmark, pincode, incomplete).size());

        assertEquals("TPL_COD_PREPAID_SWITCH", catalog.starterTemplateKey("COD_NOT_READY", "Asked for UPI link"));
        assertEquals("TPL_COD_CASH_REATTEMPT", catalog.starterTemplateKey("COD_NOT_READY", "Cash not available"));

        assertEquals("TPL_DOOR_LOCKED", catalog.starterTemplateKey("CUSTOMER_NOT_REACHABLE", "Door was locked"));
        assertEquals("TPL_CUSTOMER_UNAVAILABLE", catalog.starterTemplateKey("CUSTOMER_NOT_REACHABLE", "Phone switched off, no answer at door"));
        assertEquals("TPL_REFUSAL_CONFIRM", catalog.starterTemplateKey("CUSTOMER_REFUSED", "Refused at door"));
        assertEquals("TPL_REFUSAL_CONFIRM", catalog.starterTemplateKey("CUSTOMER_REFUSED", ""));
        assertEquals("TPL_NOT_ORDERED_CHECK", catalog.starterTemplateKey("CUSTOMER_REFUSED", "Customer says not ordered"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("OTHERS_REASON", ""));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey(null, null));

        // Legacy non-canonical aliases map to OTHERS_REASON neutral starter
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("INCORRECT_ADDRESS", "No landmark"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("WRONG_ADDRESS", "Missing house no"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("CASH_NOT_READY", "Asked for UPI link"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("DOOR_LOCKED", ""));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("CUSTOMER_UNAVAILABLE", "Door was locked"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("NO_ANSWER", "Phone ringing"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("NOT_ORDERED", ""));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("FAKE_ORDER", ""));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("REFUSED", ""));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("GENERAL", ""));
    }

    @Test
    void mapsAllNineSpecMatrixRowsDeterministically() {
        assertEquals("TPL_CUSTOMER_UNAVAILABLE", catalog.starterTemplateKey("CUSTOMER_NOT_REACHABLE", "Phone switched off, no answer at door"));
        assertEquals("TPL_COD_CASH_REATTEMPT", catalog.starterTemplateKey("COD_NOT_READY", "Customer did not have cash"));
        assertEquals("TPL_REFUSAL_CONFIRM", catalog.starterTemplateKey("CUSTOMER_REFUSED", "Refused at door"));
        assertEquals("TPL_NOT_ORDERED_CHECK", catalog.starterTemplateKey("CUSTOMER_REFUSED", "Customer says not ordered"));
        assertEquals("TPL_FUTURE_DELIVERY", catalog.starterTemplateKey("FUTURE_DELIVERY_REQUESTED", "Customer asked to come later"));
        assertEquals("TPL_ADDRESS_INCOMPLETE", catalog.starterTemplateKey("ADDRESS_ISSUE", "Address incomplete, house number missing"));
        assertEquals("TPL_ADDRESS_LANDMARK", catalog.starterTemplateKey("ADDRESS_ISSUE", "Could not locate, landmark needed"));
        assertEquals("TPL_ADDRESS_PINCODE", catalog.starterTemplateKey("ADDRESS_ISSUE", "Pincode mismatch"));
        assertEquals("TPL_OTHER_REASON", catalog.starterTemplateKey("OTHERS_REASON", "Courier weather delay"));
    }

    @Test
    void codCashReattemptOffersBothRescheduleAndPrepaidSwitchInAllLanguages() {
        for (String lang : ALL_LANGUAGES) {
            String rendered = catalog.renderStarter("TPL_COD_CASH_REATTEMPT", "Wakefit", "AWB123", lang)
                    .toLowerCase(Locale.ROOT);
            assertTrue(rendered.contains("upi") || rendered.contains("prepaid") || rendered.contains("online"),
                    "Missing prepaid/UPI option in TPL_COD_CASH_REATTEMPT / " + lang + ": " + rendered);
            assertTrue(rendered.contains("day") || rendered.contains("दिन") || rendered.contains("din") || rendered.contains("நாள்"),
                    "Missing reschedule day option in TPL_COD_CASH_REATTEMPT / " + lang + ": " + rendered);
        }
    }

    @Test
    void otherReasonStarterIsNeutralAndDistinctFromCustomerUnavailable() {
        for (String lang : ALL_LANGUAGES) {
            String other = catalog.renderStarter("TPL_OTHER_REASON", "Wakefit", "AWB123", lang);
            String unavailable = catalog.renderStarter("TPL_CUSTOMER_UNAVAILABLE", "Wakefit", "AWB123", lang);
            assertNotEquals(other, unavailable, "TPL_OTHER_REASON must not fall back to default missed-you starter for " + lang);
            String lower = other.toLowerCase(Locale.ROOT);
            assertFalse(lower.contains("missed you"), "Neutral TPL_OTHER_REASON must not guess missed delivery in " + lang);
        }
    }

    @Test
    void rendersAllStarterVariantsInAllFourLanguagesWithLocalizedStopFooterAndDistinctHinglish() {
        for (String key : ALL_STARTERS) {
            String english = catalog.renderStarter(key, "Wakefit", "AWB123", "en");
            for (String lang : ALL_LANGUAGES) {
                String rendered = catalog.renderStarter(key, "Wakefit", "AWB123", lang);
                assertTrue(rendered.contains(catalog.stopFooter(lang)),
                        "Missing localized STOP footer for " + key + " / " + lang + ": " + rendered);
                assertTrue(rendered.contains("Wakefit") && rendered.contains("AWB123"),
                        "Missing brand or AWB for " + key + " / " + lang);
                if ("hinglish".equals(lang)) {
                    assertNotEquals(english, rendered,
                            "Hinglish silently fell back to English for " + key);
                }
            }
        }
    }

    @Test
    void asksOnlyOnePrimaryQuestionAndAvoidsFalsePromisesOrMixedActions() {
        List<String> forbiddenPromises = List.of("right away", "immediately", "bring it back", "तुरंत", "உடனே");
        for (String key : ALL_STARTERS) {
            for (String lang : ALL_LANGUAGES) {
                String rendered = catalog.renderStarter(key, "boAt", "AWB999", lang);
                long questionMarks = rendered.chars().filter(ch -> ch == '?').count();
                assertEquals(1, questionMarks,
                        "Expected exactly 1 primary question in " + key + " / " + lang + ": " + rendered);

                String lower = rendered.toLowerCase(Locale.ROOT);
                for (String phrase : forbiddenPromises) {
                    assertFalse(lower.contains(phrase),
                            "Found false-promise phrase '" + phrase + "' in " + key + " / " + lang + ": " + rendered);
                }

                if ("TPL_COD_PREPAID_SWITCH".equals(key)) {
                    assertFalse(lower.contains("slot"),
                            "Prepaid switch starter must not mix scheduling slot question in " + lang + ": " + rendered);
                }
            }
        }
    }

    @Test
    void providesDistinctHinglishForSecondaryAndExtraTemplates() {
        List<String> extraKeys = List.of("TPL_NOT_ORDERED_CHECK", "TPL_REFUSAL_CONFIRM");
        for (String key : extraKeys) {
            assertNotEquals(
                    catalog.renderStarter(key, "boAt", "AWB999", "en"),
                    catalog.renderStarter(key, "boAt", "AWB999", "hinglish"),
                    "Hinglish fell back to English for " + key
            );
        }

        for (String lang : ALL_LANGUAGES) {
            assertFalse(catalog.optOutClosing(lang).isBlank());
            assertFalse(catalog.optOutDisambiguation(lang).isBlank());
            assertFalse(catalog.escalationClosing(lang).isBlank());
            assertTrue(catalog.slaReminder("boAt", "AWB999", lang).contains(catalog.stopFooter(lang)));
            assertTrue(catalog.unserviceablePincode("560034", lang).contains("560034"));
        }

        assertNotEquals(catalog.optOutDisambiguation("en"), catalog.optOutDisambiguation("hinglish"));
        assertNotEquals(catalog.escalationClosing("en"), catalog.escalationClosing("hinglish"));
        assertNotEquals(catalog.slaReminder("boAt", "AWB999", "en"), catalog.slaReminder("boAt", "AWB999", "hinglish"));
        assertNotEquals(catalog.unserviceablePincode("560034", "en"), catalog.unserviceablePincode("560034", "hinglish"));
        assertEquals("Please reply in text", catalog.nonTextReply());
    }

    @Test
    void handlesNullAndUnknownLanguageCodesAndBlankContextSafely() {
        assertEquals(catalog.stopFooter("en"), catalog.stopFooter(null));
        assertEquals(catalog.stopFooter("en"), catalog.stopFooter("fr"));
        assertEquals(catalog.stopFooter("hi"), catalog.stopFooter("hi"));
        assertEquals(catalog.stopFooter("ta"), catalog.stopFooter("ta"));
        assertEquals(catalog.stopFooter("hinglish"), catalog.stopFooter("hinglish"));

        String rendered = catalog.renderStarter("TPL_DOOR_LOCKED", null, " ", null);
        assertFalse(rendered.contains("null"));
        assertTrue(rendered.contains(catalog.stopFooter("en")));
    }

    @Test
    void rendersDistinctCopyForLandmarkVsPincodeAndPrepaidVsCashReattempt() {
        for (String lang : ALL_LANGUAGES) {
            assertNotEquals(
                    catalog.renderStarter("TPL_ADDRESS_LANDMARK", "Wakefit", "AWB123", lang),
                    catalog.renderStarter("TPL_ADDRESS_PINCODE", "Wakefit", "AWB123", lang),
                    "Landmark and Pincode starters must differ for " + lang
            );
            assertNotEquals(
                    catalog.renderStarter("TPL_COD_PREPAID_SWITCH", "Wakefit", "AWB123", lang),
                    catalog.renderStarter("TPL_COD_CASH_REATTEMPT", "Wakefit", "AWB123", lang),
                    "Prepaid switch and Cash reattempt starters must differ for " + lang
            );
        }
    }
}
