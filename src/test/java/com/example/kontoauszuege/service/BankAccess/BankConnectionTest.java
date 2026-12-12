package com.example.kontoauszuege.service.BankAccess;

import org.junit.jupiter.api.Test;
import org.kapott.hbci.GV_Result.GVRKUms;
import org.kapott.hbci.structures.Konto;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class BankConnectionTest {

    @Test
    void usesCustomerRefAsBuchungsIdWhenPresent() {
        var buchung = new GVRKUms.UmsLine();
        buchung.customerref = "  customer-ref-123  ";

        assertEquals("customer-ref-123", BankConnection.buildBuchungsId(buchung));
    }

    @Test
    void createsFallbackBuchungsIdFromDateUsageAndRecipientIbanHash() {
        var buchung = new GVRKUms.UmsLine();
        buchung.customerref = null;
        buchung.bdate = date(2026, 5, 1);
        buchung.usage = List.of("Zeile 1", "Zeile 2");
        buchung.other = new Konto();
        buchung.other.iban = "DE89370400440532013000";

        assertEquals(
                "2026-05-01-c2fd0867aaee2f018c4b068de03ac9d7ff5e5d9bee1d7591af4e169e572a7945",
                BankConnection.buildBuchungsId(buchung));
    }

    @Test
    void createsFallbackBuchungsIdWhenCustomerRefIsBlank() {
        var buchung = new GVRKUms.UmsLine();
        buchung.customerref = "   ";
        buchung.bdate = date(2026, 5, 2);
        buchung.usage = List.of();

        assertEquals(
                "2026-05-02-01ba4719c80b6fe911b091a7c05124b64eeece964e09c058ef8f9805daca546b",
                BankConnection.buildBuchungsId(buchung));
    }

    @Test
    void recipientIbanChangesFallbackBuchungsId() {
        var usage = List.of("Miete Juni 2026");

        assertNotEquals(
                BankConnection.buildFallbackBuchungsId(
                        date(2026, 5, 15), usage, "DE02700100800619340002"),
                BankConnection.buildFallbackBuchungsId(
                        date(2026, 5, 15), usage, "DE89370400440532013000"));
    }

    private static Date date(int year, int month, int day) {
        return Date.from(LocalDate.of(year, month, day)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant());
    }
}
