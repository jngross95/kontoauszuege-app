---
name: rententinfo
description: Erstellt für Tanja je Jahr eine RentenInfo-ODS und ein gemeinsames PDF, das zuerst die ODS-Inhalte und danach die markierten Kontoauszugsseiten zu Generali-Rürup, Generali-RentePur, Riester und Ergo enthält. Verwenden, wenn Rentenübersicht und zugehörige Kontoauszugsbelege in einem Lauf erzeugt werden sollen.
---

# Rententinfo für TanjaGross erstellen

Erzeuge je angefordertem Jahr zwei Dateien:

- `RentenInfo_TanjaGross_<JAHR>.ods`
- `RentenInfo_TanjaGross_<JAHR>.pdf`

Das PDF enthält diese Reihenfolge:

1. sämtliche gerenderten Seiten der ODS-Datei,
2. danach die chronologisch sortierten Kontoauszugsseiten,
3. gelb-rot markierte Buchungsblöcke für alle Rentenbeiträge.

## Pflichtangaben

Wenn keine Jahre genannt sind, frage zuerst nach den gewünschten Jahren.
Akzeptiere einzelne Jahre, Listen und Bereiche. Ohne anderen Zielordner
verwende `Rententinfo/`.

## Ausführung

Führe aus dem Projektverzeichnis aus:

```bash
python3 .codex/skills/rententinfo/scripts/generate_rententinfo.py \
  --years 2022 \
  --output-dir Rententinfo
```

Der Orchestrator führt beide eingebetteten Generatoren aus:

- `create_renteninfos.py` liest die lokale Kontoauszug-API und erstellt die
  ODS-Dateien.
- LibreOffice rendert jede ODS für das gemeinsame PDF.
- `extract_renteninfo_statements.py` wählt die passenden Seiten aus
  `/home/jngross/Dokumente/doc/tanja/bank/auszuege/`.
- `pypdf` hängt die Auszugsseiten hinter die gerenderten ODS-Seiten.

Bestehende Ergebnisdateien werden nur mit `--overwrite` ersetzt.

Der Lauf benötigt Zugriff auf die lokale API unter
`http://localhost:8084`, LibreOffice, `pdftotext`, `pdfinfo`, `pypdf` und
`reportlab`. Installiere fehlende Abhängigkeiten nicht ohne Freigabe.

## Inhalt der ODS

Die ODS enthält:

1. Titel, Berichtsjahr und Datenquellenhinweis,
2. zuerst die Zusammenfassung mit vier Versicherungsbeiträgen und
   Gesamtsumme,
3. danach die vier Produkttabellen in dieser Reihenfolge:
   Generali-Rürup, Generali-RentePur, Riester, Ergo.

Die Produkt- und Gesamtsummen müssen echte Calc-Formeln sein.

## Auswahl und Markierung der Kontoauszugsseiten

Eine Buchung wird nur akzeptiert, wenn Vertragssuchbegriff, Buchungsdatum,
Betrag und Konto-Endziffern gemeinsam passen.

- Lies die eigene Konten-IBAN aus dem Auszugs-PDF und entferne vor dem
  Vergleich alle Leerzeichen und Trennzeichen.
- Lies zusätzlich die Versicherungs-IBAN aus dem Buchungsblock.
- Brich bei fehlenden oder mehrdeutigen Zuordnungen ab.
- Nimm eine Seite nur einmal auf, auch wenn mehrere Rentenbuchungen darauf
  stehen.
- Markiere jeden vollständigen Buchungsblock gelb mit rotem Rahmen.
- Entferne Eröffnungs-, Schluss- und Übertragssalden aus dem PDF-Textinhalt,
  insbesondere `alter Kontostand vom ...`.
- Behalte die Beträge der eigentlichen Buchungen.
- Verändere keine Quell-PDFs.

Maßgebliche Vertragssuchbegriffe:

| Produkt | Suchbegriff |
| --- | --- |
| Generali-Rürup | `6.3903238.64` |
| Generali-RentePur | `4.1803793.41` |
| Riester | `0512-3252` |
| Ergo | `482093877` |

## Prüfung und Übergabe

Prüfe je Jahr:

- ODS und Gesamt-PDF sind gültig und vorhanden;
- die ODS enthält die Zusammenfassung vor allen Produkttabellen;
- Produkt- und Gesamtsummen stimmen;
- die ersten PDF-Seiten enthalten die ODS-Zusammenfassung;
- danach folgen ausschließlich die zugeordneten Auszugsseiten;
- alle Rentenbuchungen sind vollständig, eindeutig und markiert;
- keine Saldo-Texte oder Kontensalden sind im Auszugsteil verblieben.

Melde je Jahr Pfade, ODS-Gesamtsumme, Anzahl der Rentenbuchungen, Anzahl der
Auszugsseiten und die Gesamtseitenzahl des kombinierten PDFs.
