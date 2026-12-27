package com.dellivery.ndr.safety;

import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deterministic zero-AI opt-out detection. Always executes BEFORE Human Takeover checks
 * and BEFORE any AI model call.
 */
@Service
public class StopDetectionService {

    private static final Logger log = LoggerFactory.getLogger(StopDetectionService.class);
    private static final Set<String> EXACT_STOP_TOKENS = Set.of(
            "stop", "unsubscribe", "optout", "opt-out", "opt out",
            "stopall", "stop messages", "stop messaging", "stop sms", "stop whatsapp",
            "band karo", "message band karo", "msg band karo", "mat bhejo",
            "रोकें", "बंद करो", "मैसेज बंद करो", "संदेश बंद करो",
            "நிறுத்து", "நிறுத்தவும்", "செய்தி வேண்டாம்"
    );

    private static final Pattern COMBINED_STOP_PATTERN = Pattern.compile(
            "\\b(stop\\s+messaging(\\s+me)?|stop\\s+texting(\\s+me)?|stop\\s+sending(\\s+messages)?|"
                    + "do\\s+not\\s+message(\\s+me)?|don'?t\\s+message(\\s+me)?|unsubscribe\\s+me|opt\\s*-?\\s*out|"
                    + "message\\s+band\\s+karo|msg\\s+band\\s+karo|message\\s+mat\\s+bhejo)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern REFUSAL_HINT_PATTERN = Pattern.compile(
            "\\b(cancel(\\s+my)?\\s+(order|shipment|delivery|parcel)|refuse|don'?t\\s+want(\\s+it)?|"
                    + "do\\s+not\\s+want|return\\s+it|send\\s+(it\\s+)?back|nahi\\s+chahiye|order\\s+cancel)\\b",
            Pattern.CASE_INSENSITIVE
    );

    public boolean isExplicitOptOut(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return false;
        }
        String normalized = rawText.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[!.,?;:\"'`~]+", " ")
                .replaceAll("\\s+", " ")
                .trim();

        if (EXACT_STOP_TOKENS.contains(normalized)) {
            log.info("[SAFETY] Explicit STOP token matched");
            return true;
        }
        // Single-word STOP prefix/suffix check e.g. "STOP please"
        if (normalized.equals("stop pls") || normalized.equals("stop please") || normalized.startsWith("stop ")) {
            if (normalized.length() <= 18 && !normalized.contains("trying") && !normalized.contains("delivery")) {
                log.info("[SAFETY] Explicit STOP prefix matched");
                return true;
            }
        }
        boolean matched = COMBINED_STOP_PATTERN.matcher(normalized).find();
        if (matched) {
            log.info("[SAFETY] Combined STOP pattern matched");
        }
        return matched;
    }

    public boolean containsRefusalHint(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return false;
        }
        return REFUSAL_HINT_PATTERN.matcher(rawText).find()
                || rawText.contains("रद्द")
                || rawText.contains("ரத்து");
    }
}
