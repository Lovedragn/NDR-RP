package com.dellivery.ndr.entity.domain;

import java.util.List;
import java.util.Locale;

/**
 * Canonical supported customer languages (en, hi, ta) and display labels.
 * Normalizes incoming TMS values and removes legacy Hinglish by mapping it to Hindi.
 */
public final class LanguageSupport {

    public static final String EN = "en";
    public static final String HI = "hi";
    public static final String TA = "ta";

    public static final List<String> SUPPORTED = List.of(EN, HI, TA);

    private LanguageSupport() {}

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return EN;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (value.equals(HI) || value.startsWith("hi-") || value.equals("hindi") || value.equals("hinglish")) {
            return HI;
        }
        if (value.equals(TA) || value.startsWith("ta-") || value.equals("tamil")) {
            return TA;
        }
        if (value.equals(EN) || value.startsWith("en-") || value.equals("english")) {
            return EN;
        }
        return EN;
    }

    public static String label(String code) {
        return switch (normalize(code)) {
            case HI -> "हिन्दी";
            case TA -> "தமிழ்";
            default -> "English";
        };
    }

    public record LanguageOption(String code, String label) {}

    public static LanguageOption toOption(String code) {
        String normalized = normalize(code);
        return new LanguageOption(normalized, label(normalized));
    }
}
