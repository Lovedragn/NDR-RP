package com.dellivery.ndr.service.safety;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure in-process extractor for dates, delivery slots, and 6-digit Indian pincodes
 * from redacted customer text.
 */
public final class TurnEntityExtractor {

    private static final Pattern ISO_DATE = Pattern.compile("(20\\d{2}-\\d{2}-\\d{2})");
    private static final Pattern PINCODE_INLINE = Pattern.compile("(?<!\\d)([1-9]\\d{5})(?!\\d)");
    private static final Pattern PINCODE_ONLY = Pattern.compile("^\\s*([1-9]\\d{5})\\s*$");
    private static final Pattern DAY_AFTER_TOMORROW_WORD = Pattern.compile(
            "\\b(day\\s*after\\s*tomor+o+w?|parso|parsoon)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOMORROW_WORD = Pattern.compile("\\b(tomor+o+w?|kal)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TODAY_WORD = Pattern.compile("\\b(today|aaj)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NIGHT_WORD = Pattern.compile("\\b(night|noght|nite|raat)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEEKDAY_WORD = Pattern.compile(
            "\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_12H = Pattern.compile(
            "\\b(1[0-2]|0?[1-9])(?::([0-5]\\d))?\\s*(am|pm)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_24H = Pattern.compile(
            "\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b");

    private TurnEntityExtractor() {}

    public static String extractDate(String text, LocalDate todayIst) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher m = ISO_DATE.matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        if (DAY_AFTER_TOMORROW_WORD.matcher(text).find()) {
            return todayIst.plusDays(2).toString();
        }
        if (TOMORROW_WORD.matcher(text).find()) {
            return todayIst.plusDays(1).toString();
        }
        if (TODAY_WORD.matcher(text).find()) {
            return todayIst.toString();
        }
        Matcher weekdayMatcher = WEEKDAY_WORD.matcher(text);
        if (weekdayMatcher.find()) {
            DayOfWeek target = DayOfWeek.valueOf(weekdayMatcher.group(1).toUpperCase(Locale.ROOT));
            int daysAhead = (target.getValue() - todayIst.getDayOfWeek().getValue() + 7) % 7;
            return todayIst.plusDays(daysAhead).toString();
        }
        return null;
    }

    public static String extractSlot(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("morning") || lower.contains("subah")) return "morning";
        if (lower.contains("afternoon") || lower.contains("dopahar")) return "afternoon";
        if (lower.contains("evening") || lower.contains("shaam")) return "evening";

        Matcher m12 = TIME_12H.matcher(lower);
        if (m12.find()) {
            int hour = Integer.parseInt(m12.group(1));
            String meridiem = m12.group(3).toLowerCase(Locale.ROOT);
            int hour24 = (hour % 12) + ("pm".equals(meridiem) ? 12 : 0);
            return hourToSlot(hour24);
        }

        Matcher m24 = TIME_24H.matcher(lower);
        if (m24.find()) {
            int hour24 = Integer.parseInt(m24.group(1));
            return hourToSlot(hour24);
        }
        return null;
    }

    public static boolean mentionsNight(String text) {
        return text != null && NIGHT_WORD.matcher(text).find();
    }

    public static String extractBarePincode(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = PINCODE_ONLY.matcher(text);
        return m.matches() ? m.group(1) : null;
    }

    public static String extractInlinePincode(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = PINCODE_INLINE.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static String hourToSlot(int hour24) {
        if (hour24 >= 6 && hour24 <= 11) return "morning";
        if (hour24 >= 12 && hour24 <= 15) return "afternoon";
        if (hour24 >= 16 && hour24 <= 21) return "evening";
        return null;
    }
}
