package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.Entity;
import com.example.kontoauszuege.model.StatementMonthRange;
import com.example.kontoauszuege.service.DataAccess.DataAccessService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BankStatementServiceTest {

    @Test
    void filtersByBookingDateInclusive() {
        BankStatementDataObject before = statement(1, LocalDate.of(2023, 12, 31));
        BankStatementDataObject first = statement(2, LocalDate.of(2024, 1, 1));
        BankStatementDataObject last = statement(3, LocalDate.of(2026, 12, 31));
        BankStatementDataObject after = statement(4, LocalDate.of(2027, 1, 1));
        BankStatementDataObject withoutDate = statement(5, null);

        List<BankStatementDataObject> stored = List.of(before, first, last, after, withoutDate);
        BankStatementService service = new BankStatementService(
                new DataAccessService(null, null) {
                    @Override
                    public <T extends com.example.kontoauszuege.service.DataAccess.DataObject> List<T> getAll(Class<T> type) {
                        @SuppressWarnings("unchecked")
                        List<T> result = (List<T>) stored;
                        return result;
                    }
                },
                null,
                null);

        List<BankStatementDataObject> result = service.getStatements(
                "", null, StatementMonthRange.parse("1.2024-12.2026"));

        assertEquals(List.of(last, first), result);
    }

    private static BankStatementDataObject statement(long id, LocalDate bookingDate) {
        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setBuchungsdatum(bookingDate == null ? null : Date.from(
                bookingDate.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        statement.setEmpfaenger("");
        statement.setVerwendungszweck("");

        Entity entity = new Entity();
        entity.setId(id);
        statement.setEntity(entity);
        return statement;
    }
}
