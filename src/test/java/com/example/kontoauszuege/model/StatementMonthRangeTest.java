package com.example.kontoauszuege.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatementMonthRangeTest {

    @Test
    void parsesAndFormatsMonthRange() {
        StatementMonthRange range = StatementMonthRange.parse("1.2024-12.2026");

        assertEquals(YearMonth.of(2024, 1), range.from());
        assertEquals(YearMonth.of(2026, 12), range.to());
        assertEquals("1.2024-12.2026", range.format());
    }

    @Test
    void parsesYearRange() {
        StatementMonthRange range = StatementMonthRange.parse("2024-2025");

        assertEquals(YearMonth.of(2024, 1), range.from());
        assertEquals(YearMonth.of(2025, 12), range.to());
    }

    @Test
    void parsesSingleYear() {
        StatementMonthRange range = StatementMonthRange.parse("2024");

        assertEquals(YearMonth.of(2024, 1), range.from());
        assertEquals(YearMonth.of(2024, 12), range.to());
    }

    @Test
    void parsesMixedYearAndMonthBoundaries() {
        StatementMonthRange range = StatementMonthRange.parse("3.2024-2025");

        assertEquals(YearMonth.of(2024, 3), range.from());
        assertEquals(YearMonth.of(2025, 12), range.to());
    }

    @Test
    void defaultRangeUsesPreviousAndCurrentYear() {
        StatementMonthRange range = StatementMonthRange.defaultFor(YearMonth.of(2026, 12));

        assertEquals("2025-2026", range.formatYearRange());
    }

    @Test
    void containsFirstAndLastDayOfRange() {
        StatementMonthRange range = StatementMonthRange.parse("2.2024-4.2025");

        assertTrue(range.contains(date(2024, 2, 1)));
        assertTrue(range.contains(date(2025, 4, 30)));
        assertFalse(range.contains(date(2024, 1, 31)));
        assertFalse(range.contains(date(2025, 5, 1)));
        assertFalse(range.contains(null));
    }

    @Test
    void rejectsInvalidOrReversedRange() {
        assertThrows(IllegalArgumentException.class, () -> StatementMonthRange.parse("13.2024-12.2026"));
        assertThrows(IllegalArgumentException.class, () -> StatementMonthRange.parse("12.2026-1.2024"));
        assertThrows(IllegalArgumentException.class, () -> StatementMonthRange.parse("2024."));
        assertThrows(IllegalArgumentException.class, () -> StatementMonthRange.parse("2024-"));
        assertThrows(IllegalArgumentException.class, () -> StatementMonthRange.parse("2024-2025-2026"));
    }

    private static Date date(int year, int month, int day) {
        return Date.from(LocalDate.of(year, month, day)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant());
    }
}
