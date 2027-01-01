package com.dellivery.ndr.service.safety;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Strips phone numbers, emails, raw street addresses, and sensitive numeric identifiers
 * BEFORE any AI model call or persisted log write.
 */
@Service
public class PiiProtectionService {

    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)(?:\\+?91[\\s-]?)?[6-9]\\d{9}(?!\\d)");
    private static final Pattern GENERIC_LONG_NUMBER = Pattern.compile("(?<!\\d)\\d{10,16}(?!\\d)");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}");
    private static final Pattern ADDRESS_LINE_PATTERN = Pattern.compile(
            "(?i)\\b(flat|apt|apartment|house|h\\.no|door|plot|floor|tower|block|building|sector|phase|lane|road|rd|street|st|marg|colony|nagar|society|villa|gali)\\b[^,\\n]{0,60}"
    );
    private static final Pattern PINCODE_PATTERN = Pattern.compile("(?<!\\d)([1-9]\\d{5})(?!\\d)");

    public String redactForAiAndLogs(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String out = PHONE_PATTERN.matcher(input).replaceAll("[REDACTED_PHONE]");
        out = EMAIL_PATTERN.matcher(out).replaceAll("[REDACTED_EMAIL]");
        out = GENERIC_LONG_NUMBER.matcher(out).replaceAll("[REDACTED_ID]");
        out = ADDRESS_LINE_PATTERN.matcher(out).replaceAll("[REDACTED_ADDRESS]");
        out = PINCODE_PATTERN.matcher(out).replaceAll("[PINCODE]");
        return out.trim();
    }

    public String maskPhone(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return "******";
        }
        String digits = rawPhone.replaceAll("\\D", "");
        if (digits.length() < 4) {
            return "******";
        }
        return "******" + digits.substring(digits.length() - 4);
    }

    public String hashPhone(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String digits = rawPhone.replaceAll("\\D", "");
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(digits.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return null;
        }
    }
}
