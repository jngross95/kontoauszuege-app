package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankStatementDataObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupTest {

    @TempDir
    Path tempDirectory;

    @Test
    void writesStatementsPerAccountAndMonthInAscendingOrder() throws Exception {
        BankStatementService bankStatementService = new BankStatementService(null, null, null) {
            @Override
            public List<BankStatementDataObject> getAllStatements() {
                return List.of(
                        statement("DE22 2222", "later-january", 2024, 1, 20),
                        statement("DE11 1111", "february", 2024, 2, 3),
                        statement("DE22 2222", "earlier-january", 2024, 1, 2));
            }
        };
        ObjectMapper objectMapper = new ObjectMapper();
        Backup backup = new Backup(bankStatementService, objectMapper);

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
    }

    private static BankStatementDataObject statement(
            String iban, String buchungsId, int year, int month, int day) {
        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setIban(iban);
        statement.setBuchungsId(buchungsId);
        statement.setBuchungsdatum(Date.from(LocalDate.of(year, month, day)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()));
        return statement;
    }
}
