---
name: create-tanja-renteninfos
description: Erstellt für TanjaGross je gewünschtem Jahr einen druckfertigen RentenInfo-Bericht im A4-Hochformat mit Beiträgen, Einzel- und Gesamtsummen. Verwenden, wenn jährliche Rentenübersichten für TanjaGross als LibreOffice-Calc-Dateien erstellt werden sollen.
---

# RentenInfos für TanjaGross erstellen

## Pflichtangaben

- Wenn der Benutzer keine Jahre genannt hat, frage zuerst, für welche Jahre die
  RentenInfos erstellt werden sollen. Warte auf die Antwort und beginne erst
  danach mit Datensuche und Dateierstellung.
- Akzeptiere einzelne Jahre, Listen und zusammenhängende Bereiche. Entferne
  Duplikate und sortiere die Jahre aufsteigend.
- Wenn kein Zielordner genannt ist, lege die Dateien im aktuellen
  Arbeitsverzeichnis unter `RentenInfos_TanjaGross/` ab.

## Datenbasis

1. Lies
   [find-tanja-pension-contributions](../find-tanja-pension-contributions/SKILL.md)
   vollständig. Seine Vertragstabelle ist für Generali-Rürup,
   Generali-RentePur, Riester und Ergo maßgeblich.
2. Lies
   [fetch-bank-statements](../fetch-bank-statements/SKILL.md)
   vollständig und verwende die dort beschriebene lokale Kontoauszug-API.
3. Durchsuche ohne Kontoangabe alle gespeicherten Konten. Suche jedes Produkt
   getrennt mit seinem exakten Suchbegriff aus dem Tanja-Skill.
4. Zähle ausschließlich ausgehende Beitragszahlungen. Positive Rückzahlungen
   zählen nicht als Beitrag, sofern der Benutzer nichts anderes verlangt.
   Entferne doppelte Buchungen anhand von Konto, Buchungs-ID, Datum und Betrag.
5. Stelle gezahlte Beiträge als positive Eurobeträge dar und sortiere sie je
   Produkt nach Buchungsdatum aufsteigend.
6. Wenn ein Produkt im Jahr keine Buchung hat, lasse seine Tabelle trotzdem
   bestehen, weise „keine Beiträge gefunden“ aus und setze die Summe auf
   `0,00 €`. Erfinde keine fehlenden Zahlungen.

## Aufbau je Jahr

Erstelle genau eine LibreOffice-Calc-Datei im Format `.ods` pro angefordertem
Jahr:

```text
RentenInfo_TanjaGross_<JAHR>.ods
```

Verwende vorzugsweise den mitgelieferten Generator
[scripts/create_renteninfos.py](scripts/create_renteninfos.py); führe ihn aus
dem Skill-Verzeichnis aus:

```bash
python3 scripts/create_renteninfos.py --years 2022 2023 \
  --output-dir RentenInfos_TanjaGross
```

Das Skript fragt die Kontoauszug-API ab, erzeugt die Calc-Dateien, verwendet
echte Summenformeln und prüft Produkt- sowie Gesamtsummen. Es benötigt Zugriff
auf die lokale API und LibreOffice. Wenn sich die Vertragsdaten im
Tanja-Skill ändern, aktualisiere die `PRODUCTS`-Konstante im Skript vor der
Verwendung.

Jede Datei enthält:

1. Einen Titel `RentenInfo TanjaGross – <JAHR>`, ein Feld für den
   Berichtszeitraum und einen Hinweis auf die Datenquelle.
2. Direkt nach Titel und Berichtskopf die Zusammenfassung mit einer Zeile je
   Versicherung und ihrem Jahresbeitrag. Die letzte Zeile der Zusammenfassung
   enthält die Gesamtsumme aller Rentenbeiträge des Jahres.
3. Erst nach der Zusammenfassung für jedes der vier Produkte eine eigene
   Tabelle mit Produktname und
   Vertragsnummer als Überschrift. Die Datenspalten sind ausschließlich
   `Datum`, `Konto`, `Verwendungszweck` und `Betrag`. Die letzte Zeile enthält
   die Beiträge des Produkts im Jahr als Summe.

Verwende echte Calc-Formeln:

- Produktsumme: `=SUM(...)` über die Beitragszellen der jeweiligen Tabelle.
- Jahresbeiträge in der Zusammenfassung: Verweis auf die jeweilige
  Produktsumme.
- Gesamtsumme: `=SUM(...)` über die vier Jahresbeiträge.

## Drucklayout

- Seitenformat A4 und Hochformat.
- Ausschließlich für Schwarzweiß-Laserdrucker optimieren: schwarze Schrift,
  weiße oder helle graue Flächen und gut sichtbare schwarze oder graue Linien.
  Keine Farben oder feinen Tonwertflächen verwenden, die im SW-Druck
  verschwinden.
- Die vier Produkttabellen niemals nebeneinander setzen. Alle Tabellen strikt
  untereinander anordnen. Die Zusammenfassungstabelle steht zuerst, danach
  folgen die vier Produkttabellen.
- Jede Produkttabelle über die volle druckbare Breite der A4-Hochformatseite
  ziehen. Die Spalten exakt als `Datum`, `Konto`, `Verwendungszweck` und
  `Betrag` anlegen.
- Den `Verwendungszweck` möglichst einzeilig und lesbar halten. Technische
  Anhänge wie `EREF`, `MREF`, `CRED`, `IBAN` und `BIC` dürfen entfallen, sofern
  der fachliche Beitragstext erhalten bleibt.
- Keine Spalte und keine eigene Zeile für die Anzahl der Buchungen ausweisen.
  Die Buchungsanzahl ist für diese Auswertung nicht relevant.
- In der Zusammenfassung Versicherung und Vertragsnummer gemeinsam darstellen;
  die Jahresbeiträge stehen rechts in einer eigenen Betragsspalte.
- Das Buchungsdatum aus den API-Zeitstempeln nach `Europe/Berlin` umrechnen.
- Das Erstellungsdatum im Fußhinweis aus dem aktuellen Datum erzeugen, nicht
  fest in das Dokument schreiben.
- Tabellenüberschriften fett, Produktnamen größer und Summenzeilen deutlich
  hervorgehoben.
- Die Tabellen- und Datenzeilen mit 10 pt Schriftgröße setzen. Titel,
  Produktnamen sowie Summenzeilen dürfen größer sein.
- Die vier Vollbreiten-Tabellen dürfen sich über mehrere A4-Hochformatseiten
  erstrecken. Seitenumbrüche so setzen, dass eine Versicherungstabelle nicht
  getrennt wird; zwei vollständige Versicherungstabellen pro Hochformatseite sind ein
  bewährtes Layout. Die Schrift nicht unter 8 Punkt verkleinern.
- Druckbereich so setzen, dass keine leeren Calc-Arbeitsflächen mitgedruckt
  werden.

## Prüfung und Übergabe

Prüfe vor der Übergabe:

- Für jedes angeforderte Jahr existiert eine gültige `.ods`-Datei.
- Alle vier Versicherungstabellen und die Zusammenfassung sind vorhanden.
- Die Zusammenfassung steht im Calc-Blatt vor allen Produkttabellen.
- Jede Produktsumme entspricht den gelisteten Beiträgen.
- Die Gesamtsumme entspricht der Summe der vier Jahresbeiträge.
- Die LibreOffice-Darstellung ist A4-Hochformat und ohne abgeschnittene
  Tabellen oder Summenzeilen.

Melde anschließend die erstellten Dateien, die berücksichtigten Jahre und die
Gesamtsumme je Jahr. Nenne fehlende Daten oder Produkte ohne Buchungen
ausdrücklich.
