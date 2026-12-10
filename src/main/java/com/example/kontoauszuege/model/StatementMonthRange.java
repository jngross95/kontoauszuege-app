package com.example.kontoauszuege.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Date;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Inklusiver, monatsgenauer Zeitraum für das Buchungsdatum von Kontoauszügen.
 */
public record StatementMonthRange(YearMonth from, YearMonth to) {

    private static final Pattern RANGE_PATTERN = Pattern.compile(
            "^\\s*(\\d{1,2})\\.(\\d{4})\\s*-\\s*(\\d{1,2})\\.(\\d{4})\\s*$");

    public StatementMonthRange {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("Der Startmonat darf nicht nach dem Endmonat liegen.");
        }
    }

    public static StatementMonthRange currentDefault() {
        return defaultFor(YearMonth.now());
    }

    public static StatementMonthRange defaultFor(YearMonth currentMonth) {
        Objects.requireNonNull(currentMonth, "currentMonth");
        return new StatementMonthRange(
                YearMonth.of(currentMonth.getYear() - 1, 1),
                YearMonth.of(currentMonth.getYear(), 12));
    }

    public static StatementMonthRange parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Bitte einen Zeitraum angeben.");
        }

        Matcher matcher = RANGE_PATTERN.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Format: Monat.Jahr-Monat.Jahr, z. B. 1.2024-12.2026.");
        }

        YearMonth from;
        YearMonth to;
        try {
            int fromMonth = Integer.parseInt(matcher.group(1));
            int fromYear = Integer.parseInt(matcher.group(2));
            int toMonth = Integer.parseInt(matcher.group(3));
            int toYear = Integer.parseInt(matcher.group(4));
            from = YearMonth.of(fromYear, fromMonth);
            to = YearMonth.of(toYear, toMonth);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Monat muss zwischen 1 und 12 liegen.", ex);
        }

        return new StatementMonthRange(from, to);
    }

    public boolean contains(Date bookingDate) {
        if (bookingDate == null) {
            return false;
        }

        LocalDate date = Instant.ofEpochMilli(bookingDate.getTime())
                .atZone(ZoneId.systemDefault())
                .toLocalDate();
        LocalDate firstDay = from.atDay(1);
        LocalDate lastDay = to.atEndOfMonth();
        return !date.isBefore(firstDay) && !date.isAfter(lastDay);
    }

    public String format() {
        return from.getMonthValue() + "." + from.getYear()
                + "-" + to.getMonthValue() + "." + to.getYear();
    }
}
