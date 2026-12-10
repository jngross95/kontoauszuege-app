---
name: fetch-bank-statements
description: Liest gespeicherte Kontoauszüge aus der lokalen Kontoauszüge-App über ihre JSON-APIs, auch wenn statt einer IBAN nur der Kontoname bekannt ist. Verwenden, wenn Kontoauszüge für ein Konto oder einen Zeitraum abgefragt werden sollen.
---

# Kontoauszüge über die lokale API abrufen

Dieser Skill liest bereits gespeicherte Kontoauszüge. Er löst einen vom Benutzer
genannten Kontonamen über die Bankkonten-API in eine IBAN auf und verwendet diese
IBAN für den Kontoauszug-Aufruf. Er startet keinen HBCI-Abruf bei der Bank.

## API-Grundlage

Die Anwendung läuft standardmäßig unter `http://localhost:8084`.

```text
GET /api/bank-accounts
GET /api/bank-statements?iban=<IBAN>&bookingDateRange=<ZEITRAUM>
```

Sende bei API-Aufrufen `Accept: application/json`. HTML in der Antwort bedeutet,
dass eine veraltete Anwendung läuft oder die API-Anfrage nicht vom
Spring-Controller verarbeitet wurde; nicht versuchen, HTML als Kontodaten zu
interpretieren.

## Ablauf

1. Ermittle den gewünschten Zeitraum.

   Unterstützte Formen sind `2025`, `2025-2026` und `3.2025-12.2026`. Ohne
   Benutzerangabe ist der Default `Vorjahr-AktuellesJahr`, zum Beispiel
   `2025-2026`.

2. Rufe alle Konten über `GET /api/bank-accounts` ab.

   Das Feld `name` enthält den Kontonamen und `iban` die zugehörige IBAN. Der
   Kontoname ist kein eigener Parameter der Kontoauszug-API.

3. Löse den angegebenen Kontonamen gegen das Feld `name` auf.

   - Vergleiche zuerst ohne Beachtung der Groß-/Kleinschreibung auf exakte
     Gleichheit nach dem Trimmen.
   - Falls es keinen exakten Treffer gibt, prüfe Teiltreffer im `name`.
   - Verwende die `iban` des Kontos, wenn genau ein Konto passt.
   - Frage nach, wenn mehrere Konten passen. Nenne dabei die Kontonamen und
     höchstens die letzten vier Stellen der jeweiligen IBAN.
   - Wenn nichts passt, nenne die verfügbaren Kontobezeichnungen und frage nach
     dem richtigen Kontonamen.

4. Rufe die Kontoauszüge mit der aufgelösten IBAN ab:

   ```http
   GET /api/bank-statements?iban=<IBAN>&bookingDateRange=<ZEITRAUM>
   Accept: application/json
   ```

   Wenn zusätzlich nach Empfänger, Auftraggeber oder Verwendungszweck gesucht
   werden soll, ergänze `filter=<SUCHBEGRIFF>`. Kodiere Parameter in URLs.

5. Melde Anzahl, Kontoname, IBAN-Endziffern und tatsächlich verwendeten Zeitraum.
   Gib die vollständige JSON-Antwort nur aus, wenn der Benutzer sie ausdrücklich
   anfordert.

## Beispiel

Für „Hole die Kontoauszüge vom Girokonto für 2025-2026“:

1. `GET /api/bank-accounts`
2. Das Konto mit dem passenden `name` auswählen und dessen `iban` verwenden.
3. `GET /api/bank-statements?iban=...&bookingDateRange=2025-2026` aufrufen.
4. Ergebnisse zusammenfassen.

Wenn mehrere Konten auf den Kontonamen passen, zuerst die Kandidaten mit
Kontoname und IBAN-Endziffern nennen und den Benutzer auswählen lassen.
