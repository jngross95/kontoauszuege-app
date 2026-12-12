---
name: create-tanja-renteninfo-bank-statements
description: Erstellt für Tanja je RentenInfo-Jahr ein PDF mit den zugehörigen Kontoauszugsseiten, chronologisch sortiert und mit den Rentenbuchungen markiert. Verwenden, wenn aus den vorhandenen Kontoauszug-PDFs Belegseiten zu Generali-Rürup, Generali-RentePur, Riester oder Ergo zusammengeführt werden sollen.
---

# Kontoauszugsbelege zu Tanjas RentenInfos erstellen

Erzeuge aus den jährlichen RentenInfo-Dateien und den gespeicherten
Kontoauszug-PDFs genau ein Beleg-PDF pro Jahr. Übernimm je Rentenbuchung nur
die Kontoauszugsseite, auf der die Buchung tatsächlich steht. Wenn mehrere
Rentenbuchungen auf derselben Seite stehen, nimm die Seite nur einmal auf und
markiere alle zugehörigen Buchungen.

## Standardpfade

- RentenInfos: `RentenInfos_TanjaGross/RentenInfo_TanjaGross_<JAHR>.ods`
- Kontoauszüge:
  `/home/jngross/Dokumente/doc/tanja/bank/auszuege/<KONTO>/<JAHR>/`
- Ausgabe: `RentenInfo_TanjaGross_Kontoauszuege/`
- Dateiname:
  `RentenInfo_TanjaGross_<JAHR>_Kontoauszuege.pdf`

Wenn der Benutzer Jahre nennt, verarbeite nur diese. Ohne Jahresangabe
verarbeite alle passenden jährlichen RentenInfo-ODS-Dateien im
RentenInfo-Ordner.

## Ausführung

Führe aus dem Skill-Verzeichnis aus:

```bash
python3 scripts/extract_renteninfo_statements.py
```

Für eine Auswahl oder andere Pfade:

```bash
python3 scripts/extract_renteninfo_statements.py \
  --years 2022 2024 \
  --renteninfo-dir RentenInfos_TanjaGross \
  --statements-dir /home/jngross/Dokumente/doc/tanja/bank/auszuege \
  --output-dir RentenInfo_TanjaGross_Kontoauszuege
```

Das Skript überschreibt vorhandene Ergebnisdateien nur mit
`--overwrite`. Fehlt `pdftotext`, `pypdf` oder `reportlab`, melde die fehlende
Abhängigkeit und installiere nichts ohne Freigabe.

## Fachliche Regeln

1. Lies die Buchungszeilen aus den RentenInfo-ODS-Dateien. Maßgeblich sind
   Datum, Konto-Endziffern, Vertragssuchbegriff und Betrag.
2. Ordne eine Buchung einer Kontoauszugsseite nur zu, wenn alle vier Angaben
   zusammenpassen:
   - Vertragssuchbegriff,
   - Buchungsdatum als `TT.MM.`,
   - deutsch formatierter Betrag,
   - Konto-Endziffern.
3. Lies die eigene Konten-IBAN aus dem Seitenkopf des Kontoauszugs. Entferne
   vor dem Vergleich sämtliche Leerzeichen und sonstigen Trennzeichen.
   Die normalisierte IBAN muss auf die Konto-Endziffern aus der RentenInfo
   passen.
4. Lies innerhalb des Buchungsblocks zusätzlich die Versicherungs-IBAN aus dem
   PDF. Behalte sie im Prüfbericht. Eine fehlende oder nicht eindeutige
   Versicherungs-IBAN ist ein Fehler; rate keine Ersatz-IBAN.
5. Brich ab, wenn eine Buchung keiner oder mehreren Seiten eindeutig
   zugeordnet werden kann. Erzeuge keine unvollständigen Belegdateien.
6. Sortiere die eindeutigen Seiten nach dem frühesten zugehörigen
   Buchungsdatum. Bei gleichem Datum sortiere stabil nach Konto, Quelldatei
   und Seitenzahl.
7. Markiere den vollständigen Buchungsblock mit einer gut druckbaren
   gelben Fläche und einem roten Rahmen. Die Markierung muss nach dem
   Zusammenführen im PDF sichtbar und druckbar sein.
8. Entferne in der Ergebnis-PDF sämtliche Kontensalden. Dazu gehören
   Eröffnungs- und Schlusssalden, Überträge zwischen Blättern sowie der Text
   `alter Kontostand vom ...`. Entferne die Salden aus dem PDF-Textinhalt,
   nicht nur optisch durch eine weiße Fläche. Die Beträge der eigentlichen
   Buchungen, insbesondere der Rentenbeiträge, bleiben erhalten.
9. Verändere die Quelldateien nicht.

Die gegenwärtige Vertragstabelle lautet:

| Produkt | Vertragssuchbegriff |
| --- | --- |
| Generali-Rürup | `6.3903238.64` |
| Generali-RentePur | `4.1803793.41` |
| Riester | `0512-3252` |
| Ergo | `482093877` |

Wenn
[find-tanja-pension-contributions](../find-tanja-pension-contributions/SKILL.md)
geändert wird, aktualisiere vor der Ausführung die `PRODUCTS`-Konstante im
Skript.

## Übergabe

Prüfe nach dem Lauf:

- für jedes verarbeitete Jahr existiert genau eine gültige Ergebnis-PDF;
- jede Rentenbuchung ist genau einmal berücksichtigt;
- die Seiten sind chronologisch sortiert und enthalten keine Dubletten;
- Markierungen sitzen auf dem jeweiligen Buchungsblock;
- die Texte `alter Kontostand`, `neuer Kontostand`, `Übertrag von Blatt` und
  `Übertrag auf Blatt` sowie zugehörige Salden sind aus der Ergebnis-PDF
  entfernt, während Buchungsbeträge erhalten bleiben;
- Quell-PDFs sind unverändert.

Melde je Jahr Anzahl der Buchungen, eindeutigen Seiten, beteiligten Konten und
Versicherungs-IBANs sowie den Ausgabepfad. Nenne fehlende oder nicht eindeutige
Zuordnungen ausdrücklich.
