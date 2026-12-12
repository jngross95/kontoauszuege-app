package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.model.BankContactDataObject;
import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.DocumentDataObject;
import com.example.kontoauszuege.model.UeberweisungDataObject;
import com.example.kontoauszuege.service.DataAccess.DataAccessService;
import com.example.kontoauszuege.service.DataAccess.DataObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectWriter;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

@Service
public class Backup {

    private static final Logger log = LoggerFactory.getLogger(Backup.class);

    public enum RestoreCategory {
        KONTOAUSZUEGE("Kontoauszüge"),
        DOKUMENTE("Dokumente"),
        UEBERWEISUNGEN("Überweisungen"),
        BANKKONTAKTE("Bankkontakte"),
        BANKKONTEN("Bankkonten");

        private final String label;

        RestoreCategory(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private final BankStatementService bankStatementService;
    private final DocumentService documentService;
    private final UeberweisungService ueberweisungService;
    private final BankContactService bankContactService;
    private final BankAccountService bankAccountService;
    private final DataAccessService dataAccessService;
    private final ObjectMapper objectMapper;
    private final ObjectWriter jsonWriter;

    public Backup(BankStatementService bankStatementService,
                  DocumentService documentService,
                  UeberweisungService ueberweisungService,
                  BankContactService bankContactService,
                  BankAccountService bankAccountService,
                  DataAccessService dataAccessService,
                  ObjectMapper objectMapper) {
        this.bankStatementService = bankStatementService;
        this.documentService = documentService;
        this.ueberweisungService = ueberweisungService;
        this.bankContactService = bankContactService;
        this.bankAccountService = bankAccountService;
        this.dataAccessService = dataAccessService;
        this.objectMapper = objectMapper;
        DefaultPrettyPrinter prettyPrinter = new DefaultPrettyPrinter();
        prettyPrinter.indentArraysWith(DefaultIndenter.SYSTEM_LINEFEED_INSTANCE);
        this.jsonWriter = objectMapper.writer().with(prettyPrinter);
    }

    public void backup() throws IOException {
        backup(Path.of(System.getProperty("user.home"), ".jbanking"));
    }

    @Transactional
    public void restaurieren(Set<RestoreCategory> auswahl) throws IOException {
        restaurieren(auswahl, Path.of(System.getProperty("user.home"), ".jbanking"));
    }

    @Transactional
    void restaurieren(Set<RestoreCategory> auswahl, Path jbankingDirectory) throws IOException {
        if (auswahl == null || auswahl.isEmpty()) {
            return;
        }

        Path backupDirectory = jbankingDirectory.resolve("backup");
        if (!Files.isDirectory(backupDirectory)) {
            throw new IOException("Backup-Verzeichnis nicht gefunden: " + backupDirectory);
        }

        if (auswahl.contains(RestoreCategory.KONTOAUSZUEGE)) {
            restoreStatements(backupDirectory.resolve("statements"));
        }
        if (auswahl.contains(RestoreCategory.DOKUMENTE)) {
            restoreDocuments(backupDirectory.resolve("documents"));
        }
        if (auswahl.contains(RestoreCategory.UEBERWEISUNGEN)) {
            restoreUeberweisungen(backupDirectory.resolve("ueberweisungen"));
        }
        if (auswahl.contains(RestoreCategory.BANKKONTAKTE)) {
            restoreBankContacts(backupDirectory.resolve("bank-contacts.json"));
        }
        if (auswahl.contains(RestoreCategory.BANKKONTEN)) {
            restoreBankAccounts(backupDirectory.resolve("accounts.json"));
        }
    }

    void backup(Path jbankingDirectory) throws IOException {
        Path backupDirectory = jbankingDirectory.resolve("backup");
        backupStatements(backupDirectory.resolve("statements"));
        backupDocuments(backupDirectory.resolve("documents"));
        backupUeberweisungen(backupDirectory.resolve("ueberweisungen"));
        writeJson(backupDirectory.resolve("bank-contacts.json"),
                bankContactService.getAllBankContacts());
        writeJson(backupDirectory.resolve("accounts.json"),
                bankAccountService.getAllBankAccounts());
    }

    private void backupStatements(Path statementsDirectory) throws IOException {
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

        for (Map.Entry<String, Map<YearMonth, List<BankStatementDataObject>>> accountEntry
                : statementsByAccountAndMonth.entrySet()) {
            Path accountDirectory = statementsDirectory.resolve(accountEntry.getKey());

            for (Map.Entry<YearMonth, List<BankStatementDataObject>> monthEntry
                    : accountEntry.getValue().entrySet()) {
                List<BankStatementDataObject> statements = monthEntry.getValue();
                statements.sort(Comparator
                        .comparing(BankStatementDataObject::getBuchungsdatum)
                        .thenComparing(BankStatementDataObject::getBuchungsId,
                                Comparator.nullsLast(Comparator.naturalOrder())));

                YearMonth yearMonth = monthEntry.getKey();
                writeJson(accountDirectory.resolve(monthFileName(yearMonth)), statements);
            }
        }
    }

    private void backupDocuments(Path documentsDirectory) throws IOException {
        Map<YearMonth, List<DocumentDataObject>> documentsByMonth = new TreeMap<>();
        for (DocumentDataObject document : documentService.getAllDocuments()) {
            if (document == null) {
                continue;
            }
            LocalDate documentDate = documentDate(document);
            if (documentDate == null) {
                continue;
            }
            documentsByMonth.computeIfAbsent(YearMonth.from(documentDate), ignored -> new ArrayList<>())
                    .add(document);
        }

        for (Map.Entry<YearMonth, List<DocumentDataObject>> monthEntry : documentsByMonth.entrySet()) {
            List<DocumentDataObject> documents = monthEntry.getValue();
            documents.sort(Comparator
                    .comparing(this::documentDate,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(DocumentDataObject::getFileName,
                            Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
            writeJson(documentsDirectory.resolve(monthFileName(monthEntry.getKey())), documents);
        }
    }

    private void backupUeberweisungen(Path ueberweisungenDirectory) throws IOException {
        Map<YearMonth, List<UeberweisungDataObject>> ueberweisungenByMonth = new TreeMap<>();
        for (UeberweisungDataObject ueberweisung : ueberweisungService.findAll()) {
            if (ueberweisung == null) {
                continue;
            }
            LocalDateTime created = ueberweisungDate(ueberweisung);
            if (created == null) {
                continue;
            }
            ueberweisungenByMonth.computeIfAbsent(YearMonth.from(created), ignored -> new ArrayList<>())
                    .add(ueberweisung);
        }

        for (Map.Entry<YearMonth, List<UeberweisungDataObject>> monthEntry
                : ueberweisungenByMonth.entrySet()) {
            List<UeberweisungDataObject> ueberweisungen = monthEntry.getValue();
            ueberweisungen.sort(Comparator
                    .comparing(this::ueberweisungDate,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(UeberweisungDataObject::getPk,
                            Comparator.nullsLast(Comparator.naturalOrder())));
            writeJson(ueberweisungenDirectory.resolve(monthFileName(monthEntry.getKey())),
                    ueberweisungen);
        }
    }

    private LocalDate documentDate(DocumentDataObject document) {
        if (document.getDatum() != null) {
            return document.getDatum();
        }
        if (document.getFileModifyDate() != null) {
            return document.getFileModifyDate()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
        }
        if (document.getEntity() != null && document.getEntity().getDate() != null) {
            return document.getEntity().getDate().toLocalDate();
        }
        return null;
    }

    private LocalDateTime ueberweisungDate(UeberweisungDataObject ueberweisung) {
        if (ueberweisung.getEntity() == null || ueberweisung.getEntity().getDate() == null) {
            return null;
        }
        return ueberweisung.getEntity().getDate();
    }

    private void restoreDocuments(Path documentsDirectory) throws IOException {
        if (!Files.isDirectory(documentsDirectory)) {
            return;
        }
        replaceAll(DocumentDataObject.class,
                readJsonFiles(documentsDirectory, DocumentDataObject[].class));
    }

    private void restoreStatements(Path statementsDirectory) throws IOException {
        if (!Files.isDirectory(statementsDirectory)) {
            return;
        }

        for (BankStatementDataObject restored : readJsonFiles(
                statementsDirectory, BankStatementDataObject[].class)) {
            String pk = bankStatementService.buildStatementPk(restored);
            restored.setPk(pk);

            dataAccessService.findByPk(pk, BankStatementDataObject.class)
                    .ifPresentOrElse(existing -> {
                        if (statementChanged(existing, restored)) {
                            restored.setEntity(existing.getEntity());
                            dataAccessService.update(restored);
                            log.info("Kontoauszug aktualisiert: pk={}", pk);
                        }
                    }, () -> {
                        dataAccessService.insert(restored);
                        log.info("Kontoauszug hinzugefügt: pk={}", pk);
                    });
        }
    }

    private boolean statementChanged(
            BankStatementDataObject existing, BankStatementDataObject restored) {
        return !Objects.equals(existing.getBuchungsId(), restored.getBuchungsId())
                || !Objects.equals(normalizeIban(existing.getIban()), normalizeIban(restored.getIban()))
                || !sameDate(existing.getBuchungsdatum(), restored.getBuchungsdatum())
                || !sameDate(existing.getWertstellungsdatum(), restored.getWertstellungsdatum())
                || !sameString(existing.getGeschaeftsvorfall(), restored.getGeschaeftsvorfall())
                || !sameString(existing.getEmpfaenger(), restored.getEmpfaenger())
                || !sameString(existing.getEmpfaengerUltm(), restored.getEmpfaengerUltm())
                || !sameString(existing.getEmpfaengerKontoNr(), restored.getEmpfaengerKontoNr())
                || !sameString(existing.getEmpfaengerBLZ(), restored.getEmpfaengerBLZ())
                || !sameString(existing.getVerwendungszweck(), restored.getVerwendungszweck())
                || !sameDecimal(existing.getBetrag(), restored.getBetrag())
                || !sameDecimal(existing.getSaldo(), restored.getSaldo());
    }

    private boolean sameDate(java.util.Date existing, java.util.Date restored) {
        if (existing == null || restored == null) {
            return existing == restored;
        }
        return existing.getTime() == restored.getTime();
    }

    private boolean sameString(String existing, String restored) {
        return Objects.equals(defaultString(existing), defaultString(restored));
    }

    private boolean sameDecimal(BigDecimal existing, BigDecimal restored) {
        if (existing == null || restored == null) {
            return existing == restored;
        }
        return existing.compareTo(restored) == 0;
    }

    private void restoreUeberweisungen(Path ueberweisungenDirectory) throws IOException {
        if (!Files.isDirectory(ueberweisungenDirectory)) {
            return;
        }
        replaceAll(UeberweisungDataObject.class,
                readJsonFiles(ueberweisungenDirectory, UeberweisungDataObject[].class));
    }

    private void restoreBankContacts(Path contactsFile) throws IOException {
        if (!Files.isRegularFile(contactsFile)) {
            return;
        }
        replaceAll(BankContactDataObject.class,
                List.of(readJson(contactsFile, BankContactDataObject[].class)));
    }

    private void restoreBankAccounts(Path accountsFile) throws IOException {
        if (!Files.isRegularFile(accountsFile)) {
            return;
        }
        replaceAll(BankAccountDataObject.class,
                List.of(readJson(accountsFile, BankAccountDataObject[].class)));
    }

    private <T> List<T> readJsonFiles(
            Path directory, Class<T[]> arrayType) throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.walk(directory)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString()
                            .toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted()
                    .toList();
        }

        List<T> values = new ArrayList<>();
        for (Path file : files) {
            for (T restored : readJson(file, arrayType)) {
                values.add(restored);
            }
        }
        return values;
    }

    private <T> T[] readJson(Path file, Class<T[]> arrayType) throws IOException {
        try {
            return objectMapper.readValue(file.toFile(), arrayType);
        } catch (RuntimeException ex) {
            throw new IOException("Fehler beim Lesen der Sicherung: " + file, ex);
        }
    }

    private <T extends DataObject> void replaceAll(Class<T> type, List<T> restored) {
        for (T existing : dataAccessService.getAll(type)) {
            dataAccessService.delete(existing);
        }
        for (T value : restored) {
            dataAccessService.insert(value);
        }
    }

    private String monthFileName(YearMonth yearMonth) {
        return yearMonth.getYear() + "."
                + String.format(Locale.ROOT, "%02d", yearMonth.getMonthValue())
                + ".json";
    }

    private void writeJson(Path backupFile, Object value) throws IOException {
        Files.createDirectories(backupFile.getParent());
        String json = jsonWriter.writeValueAsString(value)
                + System.lineSeparator();
        Files.writeString(backupFile, json, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE);
    }

    private String normalizeIban(String iban) {
        if (iban == null) {
            return "";
        }
        return iban.trim().replace(" ", "").toUpperCase(Locale.ROOT);
    }

    private String defaultString(String value) {
        return Objects.toString(value, "");
    }
}
