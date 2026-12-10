package com.example.kontoauszuege.controller;

import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.StatementMonthRange;
import com.example.kontoauszuege.service.BankStatementService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BankStatementApiTest {

    @Test
    void delegatesFilterParametersToService() {
        BankStatementDataObject statement = new BankStatementDataObject();
        StatementMonthRange[] receivedRange = new StatementMonthRange[1];
        BankStatementService service = new BankStatementService(null, null, null) {
            @Override
            public List<BankStatementDataObject> getStatements(
                    String filter, String iban, StatementMonthRange bookingDateRange) {
                assertEquals("test", filter);
                assertEquals("DE123", iban);
                receivedRange[0] = bookingDateRange;
                return List.of(statement);
            }
        };

        List<BankStatementDataObject> result = new BankStatementApi(service)
                .getStatements("test", "DE123", StatementMonthRange.parse("2024-2025"));

        assertEquals(List.of(statement), result);
        assertEquals("2024-2025", receivedRange[0].formatYearRange());
    }
}
