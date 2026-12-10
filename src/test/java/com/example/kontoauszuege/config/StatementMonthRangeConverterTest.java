package com.example.kontoauszuege.config;

import com.example.kontoauszuege.model.StatementMonthRange;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StatementMonthRangeConverterTest {

    private final StatementMonthRangeConverter converter = new StatementMonthRangeConverter();

    @Test
    void convertsQueryParameterToRange() {
        StatementMonthRange range = converter.convert("2024-2025");

        assertEquals("2024-2025", range.formatYearRange());
    }

    @Test
    void rejectsInvalidQueryParameter() {
        assertThrows(IllegalArgumentException.class, () -> converter.convert("ungültig"));
    }
}
