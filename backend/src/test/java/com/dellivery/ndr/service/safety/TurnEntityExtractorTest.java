package com.dellivery.ndr.service.safety;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnEntityExtractorTest {

    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 26);

    @Test
    void extractsIsoRelativeAndWeekdayDates() {
        assertEquals("2026-12-29", TurnEntityExtractor.extractDate("deliver on 2026-12-29", SATURDAY));
        assertEquals("2026-12-28", TurnEntityExtractor.extractDate("parso bhej do", SATURDAY));
        assertEquals("2026-12-27", TurnEntityExtractor.extractDate("tomorrow please", SATURDAY));
        assertEquals("2026-12-26", TurnEntityExtractor.extractDate("aaj deliver karo", SATURDAY));
        assertEquals("2026-12-28", TurnEntityExtractor.extractDate("next monday", SATURDAY));
        assertNull(TurnEntityExtractor.extractDate("no date here", SATURDAY));
    }

    @Test
    void extractsSlotsFromKeywordsAndTimes() {
        assertEquals("morning", TurnEntityExtractor.extractSlot("subah 9 baje"));
        assertEquals("afternoon", TurnEntityExtractor.extractSlot("around 2:30 pm"));
        assertEquals("evening", TurnEntityExtractor.extractSlot("at 18:00 please"));
        assertNull(TurnEntityExtractor.extractSlot("at 3:00 am"));
        assertTrue(TurnEntityExtractor.mentionsNight("raat ko"));
        assertFalse(TurnEntityExtractor.mentionsNight("morning slot"));
    }

    @Test
    void extractsBareAndInlineIndianPincodesOnly() {
        assertEquals("560034", TurnEntityExtractor.extractBarePincode("  560034  "));
        assertNull(TurnEntityExtractor.extractBarePincode("pin 560034"));
        assertEquals("110001", TurnEntityExtractor.extractInlinePincode("move to 110001 please"));
        assertNull(TurnEntityExtractor.extractInlinePincode("order 0123456"));
    }
}
