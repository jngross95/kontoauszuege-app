package com.example.kontoauszuege.service;

import com.example.kontoauszuege.model.BankAccountDataObject;
import com.example.kontoauszuege.model.BankContactDataObject;
import com.example.kontoauszuege.model.BankStatementDataObject;
import com.example.kontoauszuege.model.StatementMonthRange;
import com.example.kontoauszuege.service.BankAccess.BankConnection;
import com.example.kontoauszuege.service.BankAccess.DlgCallback;
import com.example.kontoauszuege.service.BankAccess.KontoBuchung;
import com.example.kontoauszuege.service.DataAccess.DataAccessService;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class BankStatementService {

    private static final Logger log = LoggerFactory.getLogger(BankStatementService.class);
    private final DataAccessService dataAccessService;
    private final BankAccountService bankAccountService;
    private final BankContactService bankContactService;
    private final Set<String> existingImportStatementKeys = new HashSet<>();
    private final Set<String> knownAccountIbans = new HashSet<>();
    private final Map<String, LocalDate> oldestImportBookingDates = new HashMap<>();
    private String currentImportAccountName;
    private static final String DATE_FORMAT = "dd.MM.yyyy";

    public BankStatementService(DataAccessService dataAccessService,
                                BankAccountService bankAccountService,
                                BankContactService bankContactService) {
        this.dataAccessService = dataAccessService;
        this.bankAccountService = bankAccountService;
        this.bankContactService = bankContactService;
    }

    public List<BankStatementDataObject> getAllStatements() {
        List<BankStatementDataObject> all = dataAccessService.getAll(BankStatementDataObject.class);
        if (all == null) return List.of();
        List<BankStatementDataObject> mutable = new ArrayList<>(all);
        mutable.sort(Comparator
            .comparing(BankStatementDataObject::getBuchungsdatum, Comparator.nullsFirst(Date::compareTo))
            .thenComparing(s -> s.getEntity().getId(), Comparator.nullsFirst(Comparator.naturalOrder()))
            .reversed());
        return mutable;
    }

    /**
     * Returns statements filtered by a search filter and/or a specific IBAN.
     * The filter supports multiple terms combined with '&&' (AND semantics).
     * The searchable fields are: Wertstellungsdatum (formatted), Empfänger (UI) and Verwendungszweck.
     */
    public List<BankStatementDataObject> getStatements(String filter, String iban) {
        return getStatements(filter, iban, null);
    }

    /**
     * Returns statements filtered by an optional search filter, IBAN and booking date range.
     */
    public List<BankStatementDataObject> getStatements(
            String filter, String iban, StatementMonthRange bookingDateRange) {
        List<String> tokens;
        if (filter == null || filter.isBlank()) {
            tokens = List.of();
        } else {
            tokens = java.util.Arrays.stream(filter.split("&&"))
                    .map(String::trim)
                    .filter(t -> !t.isBlank())
                    .map(String::toLowerCase)
                    .toList();
        }

        List<BankStatementDataObject> liste = getAllStatements().stream()
                .filter(s -> bookingDateRange == null || bookingDateRange.contains(s.getBuchungsdatum()))
                .filter(s -> {
                    if (tokens.isEmpty()) return true;
                    String datum = "";
                    if (s.getWertstellungsdatum() != null) {
                        try {
                            datum = new java.text.SimpleDateFormat(DATE_FORMAT).format(s.getWertstellungsdatum()).toLowerCase();
                        } catch (Exception ignored) {
                        }
                    }
                    String empfaenger = s.getEmpfaengerUI() == null ? "" : s.getEmpfaengerUI().toLowerCase();
                    String verwendung = s.getVerwendungszweck() == null ? "" : s.getVerwendungszweck().toLowerCase();
                    String str = datum + empfaenger + verwendung;
                    for (String tok : tokens) {
                        if (!str.contains(tok)) {
                            return false;
                        }
                    }
                    return true;
                })
                .toList();

        if (iban != null && !iban.isBlank()) {
            String norm = normalize(iban);
            liste = liste.stream()
                    .filter(s -> Objects.equals(norm, normalize(s.getIban())))
                    .toList();
        }

        return liste;
    }

    public BankStatementDataObject addStatement(BankStatementDataObject statement) {
        return dataAccessService.insert(statement);
    }

    public synchronized void Import() {
        Path importDirectory = Path.of(System.getProperty("user.home"), ".jbanking", "import");
        if (!Files.isDirectory(importDirectory)) {
            log.warn("Import-Verzeichnis existiert nicht: {}", importDirectory);
            return;
        }

        try {
            prepareImport();
        } catch (RuntimeException ex) {
            log.error("Fehler beim Vorbereiten des Imports", ex);
            return;
        }

        try (Stream<Path> files = Files.list(importDirectory)) {
            files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted()
                    .forEach(this::importFile);
        } catch (IOException ex) {
            log.error("Fehler beim Lesen des Import-Verzeichnisses: {}", importDirectory, ex);
        }
    }

    private void importFile(Path file) {
        log.info("ImportFile: {}", file);
        String fileName = file.getFileName().toString();
        currentImportAccountName = fileName.substring(0, fileName.length() - ".json".length());
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonArray()) {
                log.warn("Import-Datei enthält kein JSON-Array: {}", file);
                return;
            }

            for (JsonElement statement : root.getAsJsonArray()) {
                if (statement.isJsonObject()) {
                    ImportStmt(statement.getAsJsonObject());
                } else {
                    log.warn("Array-Element in {} ist kein JSON-Objekt und wird übersprungen", file);
                }
            }
        } catch (IOException | RuntimeException ex) {
            log.error("Fehler beim Import der Datei: {}", file, ex);
        } finally {
            currentImportAccountName = null;
        }
    }

    public void ImportStmt(JsonObject stmt) {
        try {
            BankStatementDataObject statement = createStatement(stmt);
            String statementKey = buildImportStatementKey(statement);
            if (existingImportStatementKeys.contains(statementKey)) {
                log.info("Buchung bereits vorhanden und wird übersprungen: {}", statementKey);
                return;
            }

            LocalDate oldestBookingDate = oldestImportBookingDates.get(normalize(statement.getIban()));
            LocalDate bookingDate = toLocalDate(statement.getBuchungsdatum());
            if (oldestBookingDate != null && bookingDate != null && bookingDate.isAfter(oldestBookingDate)) {
                log.info("Buchung ist neuer als die älteste vorhandene Buchung des Kontos und wird übersprungen: {}",
                        statementKey);
                return;
            }

            ensureAccountExists(statement.getIban(), getString(stmt, "OwnrAcctBIC"));
            addStatement(statement);
            existingImportStatementKeys.add(statementKey);
            log.info("Buchung importiert: {}", statementKey);
        } catch (RuntimeException ex) {
            log.error("Fehler beim Import einer Buchung: {}", stmt, ex);
        }
    }

    private void prepareImport() {
        existingImportStatementKeys.clear();
        oldestImportBookingDates.clear();
        for (BankStatementDataObject statement : getAllStatements()) {
            existingImportStatementKeys.add(buildImportStatementKey(statement));

            String iban = normalize(statement.getIban());
            LocalDate bookingDate = toLocalDate(statement.getBuchungsdatum());
            if (!iban.isBlank() && bookingDate != null) {
                oldestImportBookingDates.merge(
                        iban,
                        bookingDate,
                        (currentOldest, candidate) -> candidate.isBefore(currentOldest) ? candidate : currentOldest);
            }
        }

        knownAccountIbans.clear();
        List<BankAccountDataObject> accounts = bankAccountService.getAllBankAccounts();
        if (accounts != null) {
            accounts.stream()
                    .map(BankAccountDataObject::getIban)
                    .map(this::normalize)
                    .filter(iban -> !iban.isBlank())
                    .forEach(knownAccountIbans::add);
        }
    }

    private BankStatementDataObject createStatement(JsonObject stmt) {
        String iban = normalize(requiredString(stmt, "OwnrAcctIBAN"));
        String bookingDate = requiredString(stmt, "BookgDt");
        String valueDate = requiredString(stmt, "ValDt");
        String businessType = getString(stmt, "BookgTxt");

        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setIban(iban);
        statement.setBuchungsId(getString(stmt, "BankRef"));
        statement.setBuchungsdatum(parseImportDate(bookingDate, "BookgDt"));
        statement.setWertstellungsdatum(parseImportDate(valueDate, "ValDt"));
        statement.setGeschaeftsvorfall(businessType);
        statement.setEmpfaenger(getString(stmt, "RmtdNm"));
        statement.setEmpfaengerUltm(getString(stmt, "RmtdUltmtNm"));
        statement.setEmpfaengerKontoNr(getString(stmt, "RmtdAcctIBAN"));
        statement.setEmpfaengerBLZ(getString(stmt, "RmtdAcctBIC"));
        statement.setBetrag(parseImportAmount(stmt));
        statement.setVerwendungszweck(getString(stmt, "RmtInf"));
        return statement;
    }

    private BigDecimal parseImportAmount(JsonObject stmt) {
        BigDecimal amount = new BigDecimal(requiredString(stmt, "Amt"));
        String creditDebitIndicator = getString(stmt, "CdtDbtInd");
        if ("DBIT".equalsIgnoreCase(creditDebitIndicator)) {
            return amount.abs().negate();
        }
        if ("CRDT".equalsIgnoreCase(creditDebitIndicator)) {
            return amount.abs();
        }
        return amount;
    }

    private Date parseImportDate(String value, String field) {
        try {
            LocalDate date = LocalDate.parse(value);
            return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Ungültiges Datum in " + field + ": " + value, ex);
        }
    }

    private void ensureAccountExists(String iban, String bic) {
        String normalizedIban = normalize(iban);
        if (normalizedIban.isBlank() || knownAccountIbans.contains(normalizedIban)) {
            return;
        }

        BankAccountDataObject account = new BankAccountDataObject();
        account.setName(currentImportAccountName == null || currentImportAccountName.isBlank()
                ? normalizedIban
                : currentImportAccountName);
        account.setIban(normalizedIban);
        account.setBic(bic == null ? "" : bic.trim().toUpperCase(Locale.ROOT));
        bankAccountService.addBankAccount(account);
        knownAccountIbans.add(normalizedIban);
    }

    private String requiredString(JsonObject object, String field) {
        String value = getString(object, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException("Pflichtfeld fehlt: " + field);
        }
        return value;
    }

    private String getString(JsonObject object, String field) {
        JsonElement element = object.get(field);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }

    private String buildImportStatementKey(BankStatementDataObject statement) {
        return normalize(statement.getIban()) + "|" + toLocalDate(statement.getBuchungsdatum()) + "|"
                + defaultString(statement.getVerwendungszweck()).trim();
    }

    private LocalDate toLocalDate(Date date) {
        return date == null ? null : date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    public void receiveStmts(DlgCallback dlgCallback, String targetIban) throws Exception {
        String normTarget = (targetIban == null || targetIban.isBlank()) ? null : normalize(targetIban);

        List<BankStatementDataObject> bestehendeStatements = getAllStatements();
        List<BankAccountDataObject> konten = bankAccountService.getAllBankAccounts().stream()
                .filter(BankAccountDataObject::getIsOnline)
                .collect(java.util.stream.Collectors.toList());

        // If a specific IBAN was provided, only consider that account
        if (normTarget != null) {
            konten = konten.stream()
                    .filter(konto -> normTarget.equals(normalize(konto.getIban())))
                    .collect(java.util.stream.Collectors.toList());
        }

        if (konten.isEmpty()) {
            return;
        }

        List<BankContactDataObject> kontakte = bankContactService.getAllBankContacts();

        HashMap<String, BankStatementDataObject> vorhandeneKeys = new HashMap<String, BankStatementDataObject>();
        for (BankStatementDataObject statement : bestehendeStatements) {
            vorhandeneKeys.put(buildStatementKey(statement), statement);
        }

        Map<String, BankContactDataObject> kontaktNachBic = new HashMap<>();
        for (BankContactDataObject kontakt : kontakte) {
            String bic = normalize(kontakt.getBic());
            if (!bic.isBlank() && !kontaktNachBic.containsKey(bic)) {
                kontaktNachBic.put(bic, kontakt);
            }
        }

        Map<String, List<BankAccountDataObject>> kontenNachBic = konten.stream()
                .filter(konto -> !normalize(konto.getBic()).isBlank())
                .collect(java.util.stream.Collectors.groupingBy(konto -> normalize(konto.getBic())));

        for (Map.Entry<String, List<BankAccountDataObject>> entry : kontenNachBic.entrySet()) {
            String bic = entry.getKey();
            BankContactDataObject kontakt = kontaktNachBic.get(bic);
            if (kontakt == null) {
                continue;
            }

            try (BankConnection connection = new BankConnection(
                    kontakt.getName(),
                    kontakt.getBic(),
                    kontakt.getUser(),
                    kontakt.getBankPin(),
                    dlgCallback)) {
                connection.connect();

                for (BankAccountDataObject konto : entry.getValue()) {
                    String iban = normalize(konto.getIban());
                    if (iban.isBlank()) {
                        continue;
                    }

                    // Startdatum ermitteln: Maximum (Buchungsdatum) der bestehenden
                    // Statements dieses Kontos und davon eine Woche abziehen.
                    Date startDate = bestehendeStatements.stream()
                            .filter(s -> iban.equals(normalize(s.getIban())))
                            .map(BankStatementDataObject::getBuchungsdatum)
                            .filter(Objects::nonNull)
                            .max(Date::compareTo)
                            .orElse(null);

                    // Vom Startdatum 7 Tage abziehen (Instant)
                    if (startDate != null) {
                        startDate = Date.from(startDate.toInstant().minus(7, ChronoUnit.DAYS));
                    }

                    List<KontoBuchung> buchungen = connection.UmsaetzeAbholen(iban, startDate);
                    for (KontoBuchung buchung : buchungen) {
                        BankStatementDataObject statement = toDataObject(iban, buchung);
                        String key = buildStatementKey(statement);
                        if (vorhandeneKeys.containsKey(key)) {
                            continue;
                        }

                        dataAccessService.insert(statement);
                    }
                }
            }
        }
    }

    

    BankStatementDataObject toDataObject(String iban, KontoBuchung buchung) {
        BankStatementDataObject statement = new BankStatementDataObject();
        statement.setBuchungsId(defaultString(buchung.BuchungsId));
        statement.setIban(iban);
        statement.setBuchungsdatum(buchung.Buchungsdatum);
        statement.setWertstellungsdatum(buchung.Wertstellungsdatum);
        statement.setGeschaeftsvorfall(defaultString(buchung.Geschaeftsvorfall));
        statement.setEmpfaenger(defaultString(buchung.Empfaenger));
        statement.setEmpfaengerUltm(defaultString(buchung.EmpfaengerUltm));
        statement.setEmpfaengerKontoNr(defaultString(buchung.EmpfaengerKontoNr));
        statement.setEmpfaengerBLZ(defaultString(buchung.EmpfaengerBLZ));
        statement.setBetrag(defaultBigDecimal(buchung.Betrag));
        statement.setVerwendungszweck(defaultString(buchung.Verwendungszweck));
        statement.setSaldo(defaultBigDecimal(buchung.Saldo));
        return statement;
    }

    public void deleteStatementsByIban(String iban) {
        if (iban == null || iban.isBlank()) {
            return;
        }
        String normalizedIban = normalize(iban);
        List<BankStatementDataObject> allStatements = getAllStatements();
        for (BankStatementDataObject statement : allStatements) {
            if (normalizedIban.equals(normalize(statement.getIban()))) {
                dataAccessService.delete(statement);
            }
        }
    }

    public void deleteAccountAndStatements(BankAccountDataObject bankAccountDataObject) {
        if (bankAccountDataObject != null && bankAccountDataObject.getIban() != null) {
            deleteStatementsByIban(bankAccountDataObject.getIban());
        }
        dataAccessService.delete(bankAccountDataObject);
    }

    /**
     * Exports all statements to a spreadsheet file. The file is created in the system
     * temp directory and named kontoauszuege-<GUID>.xlsx (content is XLSX).
     * @return the created File
     */
    public java.io.File exportStatementsAsSpreadsheet(String filter, String activeIban) throws Exception {
        return exportStatementsAsSpreadsheet(filter, activeIban, null);
    }

    public java.io.File exportStatementsAsSpreadsheet(
            String filter, String activeIban, StatementMonthRange bookingDateRange) throws Exception {
        List<BankStatementDataObject> statements = getStatements(filter, activeIban, bookingDateRange);

        String uuid = java.util.UUID.randomUUID().toString();
        String filename = "kontoauszuege-" + uuid + ".xlsx";
        String tmpdir = System.getProperty("java.io.tmpdir");
        java.io.File outFile = new java.io.File(tmpdir, filename);

        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var sheet = wb.createSheet("Kontoauszuege");

            // header
            var header = sheet.createRow(0);
            String[] cols = new String[]{"IBAN","Buchungsdatum","Wertstellungsdatum","Geschäftsvorfall","Empfänger","EmpfängerKontoNr","EmpfängerBLZ","Betrag","Verwendungszweck","Saldo"};
            for (int i = 0; i < cols.length; i++) {
                header.createCell(i).setCellValue(cols[i]);
            }

            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(DATE_FORMAT);

            // create a numeric cell style for amounts to ensure numeric cells (no leading apostrophe in LibreOffice)
            var dataFormat = wb.createDataFormat();
            var numberStyle = wb.createCellStyle();
            numberStyle.setDataFormat(dataFormat.getFormat("#,##0.00"));

            int rowIdx = 1;
            for (BankStatementDataObject s : statements) {
                var row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(s.getIban() != null ? s.getIban() : "");
                row.createCell(1).setCellValue(s.getBuchungsdatum() != null ? df.format(s.getBuchungsdatum()) : "");
                row.createCell(2).setCellValue(s.getWertstellungsdatum() != null ? df.format(s.getWertstellungsdatum()) : "");
                row.createCell(3).setCellValue(s.getGeschaeftsvorfall() != null ? s.getGeschaeftsvorfall() : "");
                row.createCell(4).setCellValue(s.getEmpfaengerUI() != null ? s.getEmpfaengerUI() : "");
                row.createCell(5).setCellValue(s.getEmpfaengerKontoNr() != null ? s.getEmpfaengerKontoNr() : "");
                row.createCell(6).setCellValue(s.getEmpfaengerBLZ() != null ? s.getEmpfaengerBLZ() : "");

                var amountCell = row.createCell(7);
                if (s.getBetrag() != null) {
                    amountCell.setCellValue(s.getBetrag().doubleValue());
                } else {
                    amountCell.setCellValue(0.0);
                }
                amountCell.setCellStyle(numberStyle);

                row.createCell(8).setCellValue(s.getVerwendungszweck() != null ? s.getVerwendungszweck() : "");

                var saldoCell = row.createCell(9);
                if (s.getSaldo() != null) {
                    saldoCell.setCellValue(s.getSaldo().doubleValue());
                } else {
                    saldoCell.setCellValue(0.0);
                }
                saldoCell.setCellStyle(numberStyle);
            }

            // autosize columns (best effort)
            for (int i = 0; i < cols.length; i++) {
                try {
                    sheet.autoSizeColumn(i);
                } catch (Exception ignored) {
                }
            }

            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(outFile)) {
                wb.write(fos);
            }
        }

        return outFile;
    }

    private String buildStatementKey(BankStatementDataObject statement) {
        return String.join("|",
                normalize(statement.getIban()),
                String.valueOf(timeMillis(statement.getBuchungsdatum())),
                String.valueOf(timeMillis(statement.getWertstellungsdatum())),
                normalize(statement.getGeschaeftsvorfall()),
                normalize(statement.getEmpfaenger()),
                normalize(statement.getEmpfaengerKontoNr()),
                normalize(statement.getEmpfaengerBLZ()),
                normalize(statement.getVerwendungszweck()),
                normalizeBigDecimal(statement.getBetrag()),
                normalizeBigDecimal(statement.getSaldo()));
    }

    private long timeMillis(Date date) {
        return date == null ? 0L : date.getTime();
    }

    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replace(" ", "").toUpperCase(Locale.ROOT);
    }

    private String normalizeBigDecimal(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    private String defaultString(String value) {
        return Objects.toString(value, "");
    }

    private BigDecimal defaultBigDecimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
