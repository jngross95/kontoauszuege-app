package com.example.kontoauszuege.controller;

import com.example.kontoauszuege.config.StatementMonthRangeConverter;
import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.StatementMonthRange;
import com.example.kontoauszuege.service.BankStatementService;
import org.junit.jupiter.api.Test;
import org.springframework.format.support.FormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BankStatementApiWebTest {

    @Test
    void exposesStatementsWithQueryParameters() throws Exception {
        StatementMonthRange range = StatementMonthRange.parse("2024-2025");
        BankStatementService service = new BankStatementService(null, null, null) {
            @Override
            public List<BankStatementDataObject> getStatements(
                    String filter, String iban, StatementMonthRange bookingDateRange) {
                assertEquals("Miete", filter);
                assertEquals("DE123", iban);
                assertEquals(range, bookingDateRange);
                return List.of(new BankStatementDataObject());
            }
        };
        MockMvc mockMvc = mockMvc(service);

        mockMvc.perform(get("/api/bank-statements")
                        .param("filter", "Miete")
                        .param("iban", "DE123")
                        .param("bookingDateRange", "2024-2025"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    void rejectsInvalidBookingDateRange() throws Exception {
        MockMvc mockMvc = mockMvc(new BankStatementService(null, null, null));

        mockMvc.perform(get("/api/bank-statements")
                        .param("bookingDateRange", "ungültig"))
                .andExpect(status().isBadRequest());
    }

    private static MockMvc mockMvc(BankStatementService service) {
        FormattingConversionService conversionService = new FormattingConversionService();
        conversionService.addConverter(new StatementMonthRangeConverter());
        return MockMvcBuilders.standaloneSetup(new BankStatementApi(service))
                .setConversionService(conversionService)
                .build();
    }
}
