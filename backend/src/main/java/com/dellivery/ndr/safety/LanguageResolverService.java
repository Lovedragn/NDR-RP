package com.dellivery.ndr.safety;

import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class LanguageResolverService {

    private static final Set<String> HINGLISH_MARKERS = Set.of(
            "kal", "aaj", "subah", "shaam", "dopahar", "baje", "nahi", "chahiye",
            "bhej", "karo", "karna", "mera", "meri", "ghar", "pata", "paise",
            "haan", "ji", "kripya", "raha", "hoon", "hain", "dedo", "dobara"
    );

    private static final Pattern DEVANAGARI = Pattern.compile("[\\u0900-\\u097F]");
    private static final Pattern TAMIL = Pattern.compile("[\\u0B80-\\u0BFF]");

    public String normalizePreferredLanguage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "en";
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        if (norm.startsWith("hi")) return "hi";
        if (norm.startsWith("ta")) return "ta";
        if (norm.equals("hinglish")) return "hinglish";
        if (norm.startsWith("en")) return "en";
        return "en";
    }

    public String detectReplyLanguage(String message, String currentConversationLanguage) {
        if (message == null || message.isBlank()) {
            return normalizePreferredLanguage(currentConversationLanguage);
        }
        if (TAMIL.matcher(message).find()) {
            return "ta";
        }
        if (DEVANAGARI.matcher(message).find()) {
            return "hi";
        }
        String[] tokens = message.toLowerCase(Locale.ROOT).replaceAll("[^a-z\\s]", " ").split("\\s+");
        int hits = 0;
        for (String t : tokens) {
            if (HINGLISH_MARKERS.contains(t)) {
                hits++;
            }
        }
        if (hits >= 2) {
            return "hinglish";
        }
        return normalizePreferredLanguage(currentConversationLanguage);
    }
}
