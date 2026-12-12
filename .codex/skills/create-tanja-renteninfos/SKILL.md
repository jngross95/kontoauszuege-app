---
name: create-tanja-renteninfos
description: Erstellt für TanjaGross je gewünschtem Jahr einen druckfertigen RentenInfo-Bericht im A4-Querformat mit Beiträgen, Einzel- und Gesamtsummen. Verwenden, wenn jährliche Rentenübersichten für TanjaGross als LibreOffice-Calc-Dateien erstellt werden sollen.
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

Jede Datei enthält:

1. Einen Titel `RentenInfo TanjaGross – <JAHR>`, ein Feld für den
   Berichtszeitraum und einen Hinweis auf die Datenquelle.
2. Für jedes der vier Produkte eine eigene Tabelle mit Produktname,
   Vertragsnummer, Datum, gezahltem Beitrag und Bankreferenz. Die letzte Zeile
   enthält die Beiträge des Produkts im Jahr als Summe.
3. Nach den vier Produkttabellen eine Zusammenfassung mit einer Zeile je
   Versicherung und ihrem Jahresbeitrag.
4. Als letzte Zeile der Zusammenfassung die Gesamtsumme aller
   Rentenbeiträge des Jahres.

Verwende echte Calc-Formeln:

- Produktsumme: `=SUM(...)` über die Beitragszellen der jeweiligen Tabelle.
- Jahresbeiträge in der Zusammenfassung: Verweis auf die jeweilige
  Produktsumme.
- Gesamtsumme: `=SUM(...)` über die vier Jahresbeiträge.

## Drucklayout

- Seitenformat A4 und Querformat.
- Schwarze Schrift, weiße oder helle graue Flächen und gut sichtbare Linien;
  keine Darstellung, die bei einem Schwarzweiß-Laserdrucker verschwindet.
- Die vier Produkttabellen kompakt anordnen, gefolgt von der
  Zusammenfassungstabelle.
- Tabellenüberschriften fett, Produktnamen größer und Summenzeilen deutlich
  hervorgehoben.
- In der Regel eine Seite pro Jahr. Bei mehr als zwölf Buchungen in einem
  Produkt darf der Bericht auf weitere A4-Querseiten umbrechen, ohne die
  Schrift unter 8 Punkt zu verkleinern.
- Druckbereich so setzen, dass keine leeren Calc-Arbeitsflächen mitgedruckt
  werden.

## Prüfung und Übergabe

Prüfe vor der Übergabe:

- Für jedes angeforderte Jahr existiert eine gültige `.ods`-Datei.
- Alle vier Versicherungstabellen und die Zusammenfassung sind vorhanden.
- Jede Produktsumme entspricht den gelisteten Beiträgen.
- Die Gesamtsumme entspricht der Summe der vier Jahresbeiträge.
- Die LibreOffice-Darstellung ist A4-Querformat und ohne abgeschnittene
  Tabellen oder Summenzeilen.

Melde anschließend die erstellten Dateien, die berücksichtigten Jahre und die
Gesamtsumme je Jahr. Nenne fehlende Daten oder Produkte ohne Buchungen
ausdrücklich.
