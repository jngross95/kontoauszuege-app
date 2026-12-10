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
 * Inklusiver, monats- oder jahresgenauer Zeitraum für das Buchungsdatum von Kontoauszügen.
 */
public record StatementMonthRange(YearMonth from, YearMonth to) {

    private static final Pattern MONTH_YEAR_PATTERN = Pattern.compile("^(\\d{1,2})\\.(\\d{4})$");
    private static final Pattern YEAR_PATTERN = Pattern.compile("^(\\d{4})$");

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

        String[] boundaries = value.trim().split("\\s*-\\s*", -1);
        if (boundaries.length > 2 || boundaries[0].isBlank()
                || (boundaries.length == 2 && boundaries[1].isBlank())) {
            throw invalidFormat();
        }

        YearMonth from = parseBoundary(boundaries[0], true);
        YearMonth to = parseBoundary(boundaries[boundaries.length - 1], false);
        return new StatementMonthRange(from, to);
    }

    private static YearMonth parseBoundary(String value, boolean start) {
        Matcher yearMatcher = YEAR_PATTERN.matcher(value);
        if (yearMatcher.matches()) {
            return YearMonth.of(Integer.parseInt(yearMatcher.group(1)), start ? 1 : 12);
        }

        Matcher monthYearMatcher = MONTH_YEAR_PATTERN.matcher(value);
        if (!monthYearMatcher.matches()) {
            throw invalidFormat();
        }

        int month = Integer.parseInt(monthYearMatcher.group(1));
        int year = Integer.parseInt(monthYearMatcher.group(2));
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("Monat muss zwischen 1 und 12 liegen.");
        }
        return YearMonth.of(year, month);
    }

    private static IllegalArgumentException invalidFormat() {
        return new IllegalArgumentException(
                "Format: Jahr oder Jahr-Jahr, alternativ Monat.Jahr-Monat.Jahr.");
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

    public String formatYearRange() {
        return from.getYear() + "-" + to.getYear();
    }
}
