---
name: find-tanja-pension-contributions
description: Ordnet Kontoauszugsbuchungen den Rentenversicherungen von Tanja anhand ihrer Vertragsnummern zu. Verwenden, wenn Beiträge zu Generali-Rürup, Generali-RentePur, Riester oder Ergo gesucht, zugeordnet oder zusammengefasst werden sollen.
---

# Rentenversicherungsbeiträge von Tanja finden

Diese Zuordnung ist maßgeblich:

| Produkt | Vertragsnummer | Suchbegriff in Kontoauszügen |
| --- | --- | --- |
| Generali-Rürup | `6.3903238.64` | `6.3903238.64` |
| Generali-RentePur | `4.1803793.41` | `4.1803793.41` |
| Riester | `LV-0001-0512-3252` | `0512-3252` |
| Ergo | `LV482093877` | `482093877` |

## Suche

1. Ermittle Zeitraum und gewünschte Produkte. Wenn kein Konto genannt ist, durchsuche
   alle gespeicherten Kontoauszüge.
2. Suche jedes gewünschte Produkt mit seinem exakten Suchbegriff als
   `filter`-Parameter. Verwende für mehrere Produkte jeweils eine eigene Suche;
   verknüpfe die Suchbegriffe nicht mit `&&`, da dies eine gemeinsame Buchung
   verlangen würde.
3. Nutze für das Abrufen und den Zeitraum den Skill `fetch-bank-statements`.
   Der Filter durchsucht Wertstellungsdatum, Empfänger und Verwendungszweck.
4. Ordne einen Treffer nur zu, wenn der produktspezifische Suchbegriff in der
   Buchung vorkommt. Anbieterbezeichnungen wie „Generali“, „Riester“ oder
   „Ergo“ allein reichen für eine Zuordnung nicht aus.
5. Ändere die Suchbegriffe nicht stillschweigend, insbesondere nicht deren
   Satzzeichen oder Bindestriche. Kennzeichne etwaige unsichere Treffer separat,
   statt sie einem Vertrag zuzuordnen.

## Ausgabe

Fasse die Treffer getrennt nach Produkt zusammen. Nenne je Buchung mindestens
Buchungsdatum, Betrag, Empfänger und Verwendungszweck sowie den erkannten
Suchbegriff. Melde Produkte ohne Treffer ausdrücklich als „keine Treffer“, damit
eine leere Ergebnismenge nicht mit einer nicht durchgeführten Suche verwechselt
wird.
