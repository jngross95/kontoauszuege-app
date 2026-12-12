package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.Entity;
import com.example.kontoauszuege.model.StatementMonthRange;
import com.example.kontoauszuege.service.BankAccess.KontoBuchung;
import com.example.kontoauszuege.service.DataAccess.DataAccessService;
import com.example.kontoauszuege.service.DataAccess.DataObject;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BankStatementServiceTest {

    @Test
    void mapsBuchungsIdFromKontoBuchung() {
        KontoBuchung buchung = new KontoBuchung();
        buchung.BuchungsId = "2026-05-01-fallback-hash";

        BankStatementDataObject statement = new BankStatementService(null, null, null)
                .toDataObject("DE89370400440532013000", buchung);

        assertEquals("2026-05-01-fallback-hash", statement.getBuchungsId());
    }

    @Test
    void buildsStatementPkFromNormalizedIbanAndBuchungsId() {
        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setIban("de89 3704 0044 0532 0130 00");
        statement.setBuchungsId("  customer-ref-123  ");

        String pk = new BankStatementService(null, null, null).buildStatementPk(statement);

        assertEquals("DE89370400440532013000|customer-ref-123", pk);
    }

    @Test
    void receiveStmtsSkipsAccountsThatAreOffline() throws Exception {
        BankAccountDataObject account = new BankAccountDataObject();
        account.setIban("DE78763500001061365707");
        account.setBic("BYLADEM1ERH");

        DataAccessService dataAccessService = new DataAccessService(null, null) {
            @Override
            public <T extends DataObject> List<T> getAll(Class<T> type) {
                return List.of();
            }
        };
        BankAccountService bankAccountService = new BankAccountService(null) {
            @Override
            public List<BankAccountDataObject> getAllBankAccounts() {
                return List.of(account);
            }
        };
        AtomicBoolean contactsRequested = new AtomicBoolean(false);
        BankContactService bankContactService = new BankContactService(null) {
            @Override
            public List<com.example.kontoauszuege.model.BankContactDataObject> getAllBankContacts() {
                contactsRequested.set(true);
                return List.of();
            }
        };
        BankStatementService service = new BankStatementService(
                dataAccessService, bankAccountService, bankContactService);

        service.receiveStmts(null, null);

        assertFalse(contactsRequested.get());
    }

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

    @Test
    void importsAllJsonArraysFromImportDirectory(@TempDir Path tempDirectory) throws IOException {
        Path importDirectory = tempDirectory.resolve(".jbanking").resolve("import");
        Files.createDirectories(importDirectory);
        Files.writeString(importDirectory.resolve("a.json"), "[{\"id\":1}]");
        Files.writeString(importDirectory.resolve("b.JSON"), "[{\"id\":2},{\"id\":3}]");
        Files.writeString(importDirectory.resolve("ignored.txt"), "[{\"id\":4}]");

        List<Integer> importedIds = new ArrayList<>();
        DataAccessService dataAccessService = new DataAccessService(null, null) {
            @Override
            public <T extends DataObject> List<T> getAll(Class<T> type) {
                return List.of();
            }
        };
        BankAccountService bankAccountService = new BankAccountService(null) {
            @Override
            public List<BankAccountDataObject> getAllBankAccounts() {
                return List.of();
            }
        };
        BankStatementService service = new BankStatementService(
                dataAccessService, bankAccountService, null) {
            @Override
            public void ImportStmt(JsonObject stmt) {
                importedIds.add(stmt.get("id").getAsInt());
            }
        };

        String originalUserHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tempDirectory.toString());
            service.Import();
        } finally {
            System.setProperty("user.home", originalUserHome);
        }

        assertEquals(List.of(1, 2, 3), importedIds);
    }

    @Test
    void importStmtMapsStatementSkipsDuplicateAndStopsAfterOldestBooking(@TempDir Path tempDirectory)
            throws IOException {
        Path importDirectory = tempDirectory.resolve(".jbanking").resolve("import");
        Files.createDirectories(importDirectory);
        Files.writeString(importDirectory.resolve("Importkonto.json"), """
                [
                  {
                    "OwnrAcctIBAN": "DE78763500001061365707",
                    "OwnrAcctBIC": "BYLADEM1ERH",
                    "BookgDt": "2019-06-17",
                    "ValDt": "2019-06-17",
                    "Amt": "100.00",
                    "CdtDbtInd": "CRDT",
                    "BookgTxt": "Vorher",
                    "RmtInf": "Vorher",
                    "RmtdNm": "Jürgen Gross",
                    "RmtdAcctIBAN": "DE57762500000009005273",
                    "RmtdAcctBIC": "BYLADEM1SFU"
                  },
                  {
                    "OwnrAcctIBAN": "DE78763500001061365707",
                    "OwnrAcctBIC": "BYLADEM1ERH",
                    "BookgDt": "2019-06-18",
                    "ValDt": "2019-06-18",
                    "Amt": "100.00",
                    "CdtDbtInd": "CRDT",
                    "BookgTxt": "Start",
                    "RmtInf": "Start",
                    "BankRef": "BANK-REF-START",
                    "RmtdNm": "Jürgen Gross",
                    "RmtdAcctIBAN": "DE57762500000009005273",
                    "RmtdAcctBIC": "BYLADEM1SFU"
                  },
                  {
                    "OwnrAcctIBAN": "DE78763500001061365707",
                    "OwnrAcctBIC": "BYLADEM1ERH",
                    "BookgDt": "2019-06-18",
                    "ValDt": "2019-06-19",
                    "Amt": "100.00",
                    "CdtDbtInd": "DBIT",
                    "BookgTxt": "Miete",
                    "RmtInf": "Miete Dezember",
                    "BankRef": "BANK-REF-123",
                    "RmtdNm": "Vermieter",
                    "RmtdUltmtNm": "Vermieter GmbH",
                    "RmtdAcctIBAN": "DE11111111111111111111",
                    "RmtdAcctBIC": "TESTDEFFXXX"
                  },
                  {
                    "OwnrAcctIBAN": "DE78763500001061365707",
                    "OwnrAcctBIC": "BYLADEM1ERH",
                    "BookgDt": "2019-06-19",
                    "ValDt": "2019-06-19",
                    "Amt": "25.00",
                    "CdtDbtInd": "DBIT",
                    "BookgTxt": "Nachfolger",
                    "RmtInf": "Nicht importieren",
                    "RmtdNm": "Bank",
                    "RmtdAcctIBAN": "DE22222222222222222222",
                    "RmtdAcctBIC": "TESTDEFFXXX"
                  }
                ]
                """);

        BankStatementDataObject existing = statement(1, LocalDate.of(2019, 6, 18));
        existing.setIban("DE78763500001061365707");
        existing.setBuchungsId("BANK-REF-START");
        existing.setEmpfaengerKontoNr("DE57762500000009005273");
        existing.setVerwendungszweck("Start");
        List<BankStatementDataObject> insertedStatements = new ArrayList<>();
        List<BankAccountDataObject> createdAccounts = new ArrayList<>();
        Set<String> existingPks = new HashSet<>(
                Set.of("DE78763500001061365707|BANK-REF-START"));

        DataAccessService dataAccessService = new DataAccessService(null, null) {
            @Override
            public <T extends DataObject> List<T> getAll(Class<T> type) {
                if (type == BankStatementDataObject.class) {
                    @SuppressWarnings("unchecked")
                    List<T> result = (List<T>) List.of(existing);
                    return result;
                }
                return List.of();
            }

            @Override
            public boolean existsByPk(String pk) {
                return existingPks.contains(pk);
            }

            @Override
            public <T extends DataObject> T insert(T obj) {
                if (obj instanceof BankStatementDataObject statement) {
                    insertedStatements.add(statement);
                    existingPks.add(statement.getPk());
                }
                return obj;
            }
        };
        BankAccountService bankAccountService = new BankAccountService(null) {
            @Override
            public List<BankAccountDataObject> getAllBankAccounts() {
                return List.of();
            }

            @Override
            public BankAccountDataObject addBankAccount(BankAccountDataObject account) {
                createdAccounts.add(account);
                return account;
            }
        };
        BankStatementService service = new BankStatementService(
                dataAccessService, bankAccountService, null);

        String originalUserHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", tempDirectory.toString());
            service.Import();
        } finally {
            System.setProperty("user.home", originalUserHome);
        }

        assertEquals(List.of(LocalDate.of(2019, 6, 17), LocalDate.of(2019, 6, 18)),
                insertedStatements.stream()
                        .map(statement -> statement.getBuchungsdatum().toInstant()
                                .atZone(ZoneId.systemDefault()).toLocalDate())
                        .toList());
        BankStatementDataObject imported = insertedStatements.stream()
                .filter(statement -> "Miete Dezember".equals(statement.getVerwendungszweck()))
                .findFirst()
                .orElseThrow();
        BankStatementDataObject importedWithoutBankRef = insertedStatements.stream()
                .filter(statement -> "Vorher".equals(statement.getVerwendungszweck()))
                .findFirst()
                .orElseThrow();
        assertFalse(importedWithoutBankRef.getBuchungsId().isBlank());
        assertEquals("DE78763500001061365707|" + importedWithoutBankRef.getBuchungsId(),
                importedWithoutBankRef.getPk());
        assertEquals("DE78763500001061365707", imported.getIban());
        assertEquals(LocalDate.of(2019, 6, 18), imported.getBuchungsdatum().toInstant()
                .atZone(ZoneId.systemDefault()).toLocalDate());
        assertEquals(LocalDate.of(2019, 6, 19), imported.getWertstellungsdatum().toInstant()
                .atZone(ZoneId.systemDefault()).toLocalDate());
        assertEquals("Miete", imported.getGeschaeftsvorfall());
        assertEquals("BANK-REF-123", imported.getBuchungsId());
        assertEquals("Vermieter", imported.getEmpfaenger());
        assertEquals("Vermieter GmbH", imported.getEmpfaengerUltm());
        assertEquals("DE11111111111111111111", imported.getEmpfaengerKontoNr());
        assertEquals("TESTDEFFXXX", imported.getEmpfaengerBLZ());
        assertEquals(0, new BigDecimal("-100.00").compareTo(imported.getBetrag()));
        assertEquals("Miete Dezember", imported.getVerwendungszweck());

        assertEquals(1, createdAccounts.size());
        BankAccountDataObject account = createdAccounts.getFirst();
        assertEquals("Importkonto", account.getName());
        assertEquals("DE78763500001061365707", account.getIban());
        assertEquals("BYLADEM1ERH", account.getBic());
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
