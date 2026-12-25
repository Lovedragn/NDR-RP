package com.dellivery.ndr.safety;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateCatalogServiceTest {

    private final TemplateCatalogService catalog = new TemplateCatalogService();

    private static final List<String> ALL_LANGUAGES = List.of("en", "hi", "hinglish", "ta");

    private static final List<String> EIGHT_STARTERS = List.of(
            "TPL_ADDRESS_LANDMARK",
            "TPL_ADDRESS_PINCODE",
            "TPL_ADDRESS_INCOMPLETE",
            "TPL_COD_PREPAID_SWITCH",
            "TPL_COD_CASH_REATTEMPT",
            "TPL_DOOR_LOCKED",
            "TPL_CUSTOMER_UNAVAILABLE",
            "TPL_FUTURE_DELIVERY"
    );

    @Test
    void mapsFutureDeliveryAndThreeAddressVariants() {
        assertEquals("TPL_FUTURE_DELIVERY", catalog.starterTemplateKey("FUTURE_DELIVERY_REQUESTED", "Call me tomorrow"));

        String landmark = catalog.starterTemplateKey("ADDRESS_ISSUE", "Missing landmark near temple");
        String pincode = catalog.starterTemplateKey("ADDRESS_ISSUE", "Wrong pincode provided");
        String incomplete = catalog.starterTemplateKey("ADDRESS_ISSUE", "Incomplete flat number");

        assertEquals("TPL_ADDRESS_LANDMARK", landmark);
        assertEquals("TPL_ADDRESS_PINCODE", pincode);
        assertEquals("TPL_ADDRESS_INCOMPLETE", incomplete);
        assertEquals(3, Set.of(landmark, pincode, incomplete).size());
    }

    @Test
    void rendersAllStarterVariantsInAllFourLanguagesWithLocalizedStopFooterAndDistinctHinglish() {
        for (String key : EIGHT_STARTERS) {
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
    void providesDistinctHinglishForSecondaryAndExtraTemplates() {
        List<String> extraKeys = List.of("TPL_NOT_ORDERED_CHECK", "TPL_REFUSAL_CONFIRM");
        for (String key : extraKeys) {
            assertNotEquals(
                    catalog.renderStarter(key, "boAt", "AWB999", "en"),
                    catalog.renderStarter(key, "boAt", "AWB999", "hinglish"),
                    "Hinglish fell back to English for " + key
            );
        }

        assertNotEquals(catalog.optOutDisambiguation("en"), catalog.optOutDisambiguation("hinglish"));
        assertNotEquals(catalog.escalationClosing("en"), catalog.escalationClosing("hinglish"));
        assertNotEquals(catalog.slaReminder("boAt", "AWB999", "en"), catalog.slaReminder("boAt", "AWB999", "hinglish"));
        assertTrue(catalog.slaReminder("boAt", "AWB999", "hinglish").contains(catalog.stopFooter("hinglish")));
        assertNotEquals(catalog.unserviceablePincode("560034", "en"), catalog.unserviceablePincode("560034", "hinglish"));
    }
}
