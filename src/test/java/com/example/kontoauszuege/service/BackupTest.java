package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.model.BankContactDataObject;
import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.DocumentDataObject;
import com.example.kontoauszuege.model.Entity;
import com.example.kontoauszuege.model.UeberweisungDataObject;
import com.example.kontoauszuege.service.DataAccess.DataAccessService;
import com.example.kontoauszuege.service.DataAccess.DataObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupTest {

    @TempDir
    Path tempDirectory;

    @Test
    void writesStatementsPerAccountAndMonthInAscendingOrder() throws Exception {
        List<BankStatementDataObject> statements = List.of(
                statement("DE22 2222", "later-january", 2024, 1, 20),
                statement("DE11 1111", "february", 2024, 2, 3),
                statement("DE22 2222", "earlier-january", 2024, 1, 2));
        ObjectMapper objectMapper = new ObjectMapper();
        Backup backup = backup(statements, List.of(), List.of(), List.of(), List.of(), objectMapper);

        Path januaryBackup = tempDirectory.resolve(
                "backup/statements/DE222222/2024.01.json");
        Path februaryBackup = tempDirectory.resolve(
                "backup/statements/DE111111/2024.02.json");
        Files.createDirectories(januaryBackup.getParent());
        Files.writeString(januaryBackup, "vorhandener Inhalt");

        backup.backup(tempDirectory);

        assertTrue(Files.isRegularFile(januaryBackup));
        assertTrue(Files.isRegularFile(februaryBackup));
        assertFalse(Files.exists(tempDirectory.resolve(
                "backup/statements/DE222222/2024.02.json")));

        BankStatementDataObject[] januaryStatements = objectMapper.readValue(
                januaryBackup.toFile(), BankStatementDataObject[].class);
        assertEquals(List.of("earlier-january", "later-january"),
                java.util.Arrays.stream(januaryStatements)
                        .map(BankStatementDataObject::getBuchungsId)
                        .toList());

        String januaryJson = Files.readString(januaryBackup);
        String newline = System.lineSeparator();
        assertTrue(januaryJson.startsWith("[" + newline + "  {"), januaryJson);
        assertTrue(januaryJson.contains(newline + "  }," + newline + "  {"), januaryJson);
        assertTrue(januaryJson.endsWith(newline + "  }" + newline + "]" + newline), januaryJson);
        assertFalse(januaryJson.contains("vorhandener Inhalt"));
        assertPropertyOrder(januaryJson,
                "buchungsId", "iban", "buchungsdatum", "wertstellungsdatum",
                "geschaeftsvorfall", "empfaenger", "empfaengerUltm",
                "empfaengerKontoNr", "empfaengerBLZ", "verwendungszweck", "betrag", "saldo");
        assertFalse(januaryJson.contains("\"empfaengerUI\""));
    }

    @Test
    void writesDocumentsAndUeberweisungenPerMonthAndMasterData() throws Exception {
        DocumentDataObject januaryDocument = document("januar.pdf", LocalDate.of(2024, 1, 5));
        DocumentDataObject februaryDocument = document("februar.pdf", null);
        februaryDocument.setFileModifyDate(Instant.parse("2024-02-08T10:15:30Z"));

        UeberweisungDataObject januaryUeberweisung = ueberweisung(
                "transfer-january", "Empfänger Januar", LocalDateTime.of(2024, 1, 12, 9, 30));
        UeberweisungDataObject februaryUeberweisung = ueberweisung(
                "transfer-february", "Empfänger Februar", LocalDateTime.of(2024, 2, 14, 11, 45));

        BankContactDataObject contact = new BankContactDataObject();
        contact.setName("Hausbank");
        contact.setBic("TESTDEFFXXX");

        BankAccountDataObject account = new BankAccountDataObject();
        account.setName("Girokonto");
        account.setIban("DE11 1111");

        ObjectMapper objectMapper = new ObjectMapper();
        Backup backup = backup(
                List.of(),
                List.of(februaryDocument, januaryDocument),
                List.of(februaryUeberweisung, januaryUeberweisung),
                List.of(contact),
                List.of(account),
                objectMapper);

        backup.backup(tempDirectory);

        Path documentsJanuary = tempDirectory.resolve("backup/documents/2024.01.json");
        Path documentsFebruary = tempDirectory.resolve("backup/documents/2024.02.json");
        Path ueberweisungenJanuary = tempDirectory.resolve("backup/ueberweisungen/2024.01.json");
        Path ueberweisungenFebruary = tempDirectory.resolve("backup/ueberweisungen/2024.02.json");
        assertTrue(Files.isRegularFile(documentsJanuary));
        assertTrue(Files.isRegularFile(documentsFebruary));
        assertTrue(Files.isRegularFile(ueberweisungenJanuary));
        assertTrue(Files.isRegularFile(ueberweisungenFebruary));

        assertPropertyOrder(Files.readString(documentsJanuary),
                "fileName", "filePath", "state", "fileModifyDate", "datum");
        assertPropertyOrder(Files.readString(ueberweisungenJanuary),
                "status", "senderIban", "empfaenger", "empfaengerIban", "empfaengerBic",
                "verwendungszweck", "betrag", "instantPayment");

        DocumentDataObject[] januaryDocuments = objectMapper.readValue(
                documentsJanuary.toFile(), DocumentDataObject[].class);
        DocumentDataObject[] februaryDocuments = objectMapper.readValue(
                documentsFebruary.toFile(), DocumentDataObject[].class);
        assertEquals(List.of("januar.pdf"),
                java.util.Arrays.stream(januaryDocuments).map(DocumentDataObject::getFileName).toList());
        assertEquals(List.of("februar.pdf"),
                java.util.Arrays.stream(februaryDocuments).map(DocumentDataObject::getFileName).toList());

        UeberweisungDataObject[] januaryUeberweisungen = objectMapper.readValue(
                ueberweisungenJanuary.toFile(), UeberweisungDataObject[].class);
        UeberweisungDataObject[] februaryUeberweisungen = objectMapper.readValue(
                ueberweisungenFebruary.toFile(), UeberweisungDataObject[].class);
        assertEquals(List.of("Empfänger Januar"),
                java.util.Arrays.stream(januaryUeberweisungen)
                        .map(UeberweisungDataObject::getEmpfaenger)
                        .toList());
        assertEquals(List.of("Empfänger Februar"),
                java.util.Arrays.stream(februaryUeberweisungen)
                        .map(UeberweisungDataObject::getEmpfaenger)
                        .toList());

        BankContactDataObject[] contacts = objectMapper.readValue(
                tempDirectory.resolve("backup/bank-contacts.json").toFile(),
                BankContactDataObject[].class);
        BankAccountDataObject[] accounts = objectMapper.readValue(
                tempDirectory.resolve("backup/accounts.json").toFile(),
                BankAccountDataObject[].class);
        assertPropertyOrder(Files.readString(tempDirectory.resolve("backup/bank-contacts.json")),
                "name", "bic", "user", "bankPin");
        assertPropertyOrder(Files.readString(tempDirectory.resolve("backup/accounts.json")),
                "name", "bic", "iban", "orderIndex", "isOnline");
        assertEquals(List.of("Hausbank"),
                java.util.Arrays.stream(contacts).map(BankContactDataObject::getName).toList());
        assertEquals(List.of("Girokonto"),
                java.util.Arrays.stream(accounts).map(BankAccountDataObject::getName).toList());
    }

    @Test
    void restauriertKontoauszuegePerPkUndAktualisiertNurAenderungen() throws Exception {
        Path statementsDirectory = tempDirectory.resolve(
                ".jbanking/backup/statements/DE57762500000009005273");
        Files.createDirectories(statementsDirectory);

        BankStatementDataObject newStatement =
                statement("DE57762500000009005273", "new-booking", 2024, 1, 3);
        BankStatementDataObject unchanged =
                statement("DE57762500000009005273", "unchanged-booking", 2024, 1, 4);
        BankStatementDataObject changedBackup =
                statement("DE57762500000009005273", "changed-booking", 2024, 1, 5);
        changedBackup.setEmpfaenger("Neuer Empfänger");

        BankStatementDataObject unchangedExisting =
                statement("DE57762500000009005273", "unchanged-booking", 2024, 1, 4);
        BankStatementDataObject changedExisting =
                statement("DE57762500000009005273", "changed-booking", 2024, 1, 5);
        changedExisting.setEmpfaenger("Alter Empfänger");

        ObjectMapper objectMapper = new ObjectMapper();
        Files.writeString(statementsDirectory.resolve("2024.01.json"),
                objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(
                        List.of(newStatement, unchanged, changedBackup)));

        BankStatementService keyService = new BankStatementService(null, null, null);
        Map<String, BankStatementDataObject> existingByPk = new HashMap<>();
        for (BankStatementDataObject existing : List.of(unchangedExisting, changedExisting)) {
            String pk = keyService.buildStatementPk(existing);
            existing.setPk(pk);
            Entity entity = new Entity();
            entity.setPk(pk);
            existing.setEntity(entity);
            existingByPk.put(pk, existing);
        }

        List<BankStatementDataObject> inserted = new ArrayList<>();
        List<BankStatementDataObject> updated = new ArrayList<>();
        DataAccessService dataAccessService = new DataAccessService(null, objectMapper) {
            @Override
            public <T extends DataObject> Optional<T> findByPk(String pk, Class<T> type) {
                return Optional.ofNullable(type.cast(existingByPk.get(pk)));
            }

            @Override
            public <T extends DataObject> T insert(T obj) {
                if (obj instanceof BankStatementDataObject statement) {
                    inserted.add(statement);
                }
                return obj;
            }

            @Override
            public <T extends DataObject> T update(T obj) {
                if (obj instanceof BankStatementDataObject statement) {
                    updated.add(statement);
                }
                return obj;
            }
        };
        Backup backup = new Backup(
                keyService, null, null, null, null, dataAccessService, objectMapper);

        backup.restaurieren(
                Set.of(Backup.RestoreCategory.KONTOAUSZUEGE),
                tempDirectory.resolve(".jbanking"));

        assertEquals(List.of("new-booking"),
                inserted.stream().map(BankStatementDataObject::getBuchungsId).toList());
        assertEquals(List.of("changed-booking"),
                updated.stream().map(BankStatementDataObject::getBuchungsId).toList());
        BankStatementDataObject changed = updated.getFirst();
        assertEquals("Neuer Empfänger", changed.getEmpfaenger());
        assertEquals(existingByPk.get(changed.getPk()).getEntity(), changed.getEntity());
    }

    @Test
    void restauriertAusgewaehlteDatenOhneKontoauszuege() throws Exception {
        Path backupDirectory = tempDirectory.resolve(".jbanking/backup");
        Path documentsDirectory = backupDirectory.resolve("documents");
        Path ueberweisungenDirectory = backupDirectory.resolve("ueberweisungen");
        Files.createDirectories(documentsDirectory);
        Files.createDirectories(ueberweisungenDirectory);

        Files.writeString(documentsDirectory.resolve("2024.01.json"), """
                [{
                  "fileName": "dokument.pdf",
                  "filePath": "archiv",
                  "state": "ARCHIVED",
                  "datum": "2024-01-05"
                }]
                """);
        Files.writeString(ueberweisungenDirectory.resolve("2024.01.json"), """
                [{
                  "status": "NEW",
                  "senderIban": "DE11111111111111111111",
                  "empfaenger": "Empfänger",
                  "empfaengerIban": "DE22222222222222222222",
                  "empfaengerBic": "TESTDEFFXXX",
                  "verwendungszweck": "Restore-Test",
                  "betrag": 12.34,
                  "instantPayment": true
                }]
                """);
        Files.writeString(backupDirectory.resolve("bank-contacts.json"), """
                [{
                  "name": "Hausbank",
                  "bic": "TESTDEFFXXX",
                  "user": "kunde",
                  "bankPin": "1234"
                }]
                """);
        Files.writeString(backupDirectory.resolve("accounts.json"), """
                [{
                  "name": "Girokonto",
                  "bic": "TESTDEFFXXX",
                  "iban": "DE11111111111111111111",
                  "orderIndex": 1,
                  "isOnline": true
                }]
                """);

        List<DataObject> inserted = new ArrayList<>();
        List<DataObject> deleted = new ArrayList<>();
        ObjectMapper objectMapper = new ObjectMapper();
        DataAccessService dataAccessService = new DataAccessService(null, objectMapper) {
            @Override
            public <T extends DataObject> List<T> getAll(Class<T> type) {
                DataObject existing = null;
                if (type == DocumentDataObject.class) {
                    existing = new DocumentDataObject();
                } else if (type == UeberweisungDataObject.class) {
                    existing = new UeberweisungDataObject();
                } else if (type == BankContactDataObject.class) {
                    existing = new BankContactDataObject();
                } else if (type == BankAccountDataObject.class) {
                    existing = new BankAccountDataObject();
                }
                return existing == null ? List.of() : List.of(type.cast(existing));
            }

            @Override
            public <T extends DataObject> T insert(T obj) {
                inserted.add(obj);
                return obj;
            }

            @Override
            public void delete(DataObject obj) {
                deleted.add(obj);
            }
        };
        Backup backup = new Backup(
                null, null, null, null, null, dataAccessService, objectMapper);

        backup.restaurieren(
                EnumSet.allOf(Backup.RestoreCategory.class),
                tempDirectory.resolve(".jbanking"));

        assertEquals(4, inserted.size());
        assertEquals(4, deleted.size());
        assertTrue(inserted.stream().anyMatch(DocumentDataObject.class::isInstance));
        assertTrue(inserted.stream().anyMatch(UeberweisungDataObject.class::isInstance));
        assertTrue(inserted.stream().anyMatch(BankContactDataObject.class::isInstance));
        assertTrue(inserted.stream().anyMatch(BankAccountDataObject.class::isInstance));
    }

    private static void assertPropertyOrder(String json, String... propertyNames) {
        int previousPosition = -1;
        for (String propertyName : propertyNames) {
            int position = json.indexOf("\"" + propertyName + "\"");
            assertTrue(position >= 0, "Attribut fehlt im JSON: " + propertyName);
            assertTrue(position > previousPosition,
                    "Attribut steht an falscher Position: " + propertyName);
            previousPosition = position;
        }
    }

    private static Backup backup(List<BankStatementDataObject> statements,
                                 List<DocumentDataObject> documents,
                                 List<UeberweisungDataObject> ueberweisungen,
                                 List<BankContactDataObject> contacts,
                                 List<BankAccountDataObject> accounts,
                                 ObjectMapper objectMapper) {
        BankStatementService bankStatementService = new BankStatementService(null, null, null) {
            @Override
            public List<BankStatementDataObject> getAllStatements() {
                return statements;
            }
        };
        DocumentService documentService = new DocumentService(null, null) {
            @Override
            public List<DocumentDataObject> getAllDocuments() {
                return documents;
            }
        };
        UeberweisungService ueberweisungService = new UeberweisungService(null, null, null) {
            @Override
            public List<UeberweisungDataObject> findAll() {
                return ueberweisungen;
            }
        };
        BankContactService bankContactService = new BankContactService(null) {
            @Override
            public List<BankContactDataObject> getAllBankContacts() {
                return contacts;
            }
        };
        BankAccountService bankAccountService = new BankAccountService(null) {
            @Override
            public List<BankAccountDataObject> getAllBankAccounts() {
                return accounts;
            }
        };
        return new Backup(bankStatementService, documentService, ueberweisungService,
                bankContactService, bankAccountService, null, objectMapper);
    }

    private static BankStatementDataObject statement(
            String iban, String buchungsId, int year, int month, int day) {
        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setIban(iban);
        statement.setBuchungsId(buchungsId);
        Date bookingDate = Date.from(LocalDate.of(year, month, day)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant());
        statement.setBuchungsdatum(bookingDate);
        statement.setWertstellungsdatum(bookingDate);
        return statement;
    }

    private static DocumentDataObject document(String fileName, LocalDate datum) {
        DocumentDataObject document = new DocumentDataObject();
        document.setFileName(fileName);
        document.setDatum(datum);
        return document;
    }

    private static UeberweisungDataObject ueberweisung(
            String pk, String empfaenger, LocalDateTime created) {
        UeberweisungDataObject ueberweisung = new UeberweisungDataObject();
        ueberweisung.setPk(pk);
        ueberweisung.setEmpfaenger(empfaenger);
        Entity entity = new Entity();
        entity.setDate(created);
        ueberweisung.setEntity(entity);
        return ueberweisung;
    }
}
