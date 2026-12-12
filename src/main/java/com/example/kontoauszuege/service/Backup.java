package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankStatementDataObject;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

@Service
public class Backup {

    private final BankStatementService bankStatementService;
    private final ObjectMapper objectMapper;

    public Backup(BankStatementService bankStatementService, ObjectMapper objectMapper) {
        this.bankStatementService = bankStatementService;
        this.objectMapper = objectMapper;
    }

    public void backup() throws IOException {
        backup(Path.of(System.getProperty("user.home"), ".jbanking"));
    }

    void backup(Path jbankingDirectory) throws IOException {
        Map<String, Map<YearMonth, List<BankStatementDataObject>>> statementsByAccountAndMonth =
                new TreeMap<>();

        for (BankStatementDataObject statement : bankStatementService.getAllStatements()) {
            if (statement == null || statement.getBuchungsdatum() == null) {
                continue;
            }

            String iban = normalizeIban(statement.getIban());
            if (iban.isBlank()) {
                continue;
            }

            YearMonth yearMonth = YearMonth.from(statement.getBuchungsdatum()
                    .toInstant()
                    .atZone(ZoneId.systemDefault()));
            statementsByAccountAndMonth
                    .computeIfAbsent(iban, ignored -> new TreeMap<>())
                    .computeIfAbsent(yearMonth, ignored -> new ArrayList<>())
                    .add(statement);
        }

        Path statementsDirectory = jbankingDirectory.resolve("backup").resolve("statements");
        for (Map.Entry<String, Map<YearMonth, List<BankStatementDataObject>>> accountEntry
                : statementsByAccountAndMonth.entrySet()) {
            Path accountDirectory = statementsDirectory.resolve(accountEntry.getKey());
            Files.createDirectories(accountDirectory);

            for (Map.Entry<YearMonth, List<BankStatementDataObject>> monthEntry
                    : accountEntry.getValue().entrySet()) {
                List<BankStatementDataObject> statements = monthEntry.getValue();
                statements.sort(Comparator
                        .comparing(BankStatementDataObject::getBuchungsdatum)
                        .thenComparing(BankStatementDataObject::getBuchungsId,
                                Comparator.nullsLast(Comparator.naturalOrder())));

                YearMonth yearMonth = monthEntry.getKey();
                String fileName = yearMonth.getYear() + "."
                        + String.format(Locale.ROOT, "%02d", yearMonth.getMonthValue())
                        + ".json";
                Path backupFile = accountDirectory.resolve(fileName);
                String json = objectMapper.writeValueAsString(statements);
                Files.writeString(backupFile, json, StandardCharsets.UTF_8);
            }
        }
    }

    private String normalizeIban(String iban) {
        if (iban == null) {
            return "";
        }
        return iban.trim().replace(" ", "").toUpperCase(Locale.ROOT);
    }
}
