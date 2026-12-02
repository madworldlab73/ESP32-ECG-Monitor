# Display (OLED) am ESP32: Anleitung für Firmware V38

> **Sicherheit:** Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Das Display ist nur eine Anzeige, keine Diagnose. Keine Meldung heißt nicht, dass alles in Ordnung ist.

## Neu in V38

- **Start mit Elektroden (live):** Das Gerät startet jetzt in der Betriebsart Elektroden, nicht mehr in der Kalibrierung. Einstellbar unter „Start-Quelle". **Achtung:** Bisher war der Start in der Kalibrierung der sichere Grundzustand. Beim Start steht 2,5 s lang „Keine Elektroden am Körper mit USB!" auf dem Display. Die Regel bleibt: keine Elektroden an Menschen, solange USB am PC steckt.
- **Neuer Bildschirm ÜBERLAGERT:** die letzten 8 Herzschläge übereinander, an der R-Zacke ausgerichtet.
- **Herz** wird mit jedem Schlag größer und dann wieder kleiner (Herzform bleibt).
- **ABSTÄNDE** zeigt jetzt den **Verlauf** der Abstände (oben Maximum, unten Minimum, passt sich an).
- **Neuer Bildschirm STATISTIK** und **neuer Bildschirm SPIEL** (Reaktionsspiel).

## Bauteil

1,3-Zoll-OLED, 128 x 64 Pixel, I²C, Chip **SH1106**, 4 Pins (VCC, GND, SCK, SDA), Adresse 0x3C (die Firmware probiert auch 0x3D).

## Anschluss

| Display | ESP32 | Farbe (Vorschlag) |
|---|---|---|
| VCC | 3V3 (mit dem MAX30003 teilen, z. B. über eine Breadboard-Reihe) | Gelb |
| GND | GND (rechte Pinreihe) | Grün |
| SCK (= SCL) | D26 (GPIO 26) | Orange |
| SDA | D25 (GPIO 25) | Braun |

**Nicht D21/D22 benutzen:** Bei unserem Board ist D21 mit D19 (MISO) verbunden. Das würde die EKG-Messung stören. Deshalb liegt das Display auf GPIO 25 und 26. Siehe Bild `Verkabelungsbild/mit_OLED/verkabelung_DE.svg`.

Ist kein Display angeschlossen, verhält sich der ESP32 wie bisher (jeder Druck auf BOOT startet den Situationsspeicher).

## Bedienung mit einer Taste (BOOT)

| Druck | Beim Blättern | In den Einstellungen |
|---|---|---|
| **1x kurz** | nächster Bildschirm | Wert ändern |
| **2x kurz** | zurück (vorheriger Bildschirm) | fertig, speichern |
| **lang** (0,7 s) | Bildschirm auswählen: Einstellungen öffnen | nächster Punkt (nach dem letzten: fertig) |
| **3x kurz** | **Aufnahme starten** (Situationsspeicher: 60 s davor, danach bis 2 min), überall möglich | dasselbe |

Ist das Display aus, weckt der erste Druck es nur auf. Die Ausnahme ist 3x kurz: Das startet sofort die Aufnahme.

## Bildschirme (11)

1. **HERZ:** Herzfrequenz groß, das Herz wird mit jedem Schlag größer und dann sanft wieder kleiner (ohne Signal nur der Umriss), darunter die Meldung (ELEKTRODE AB, ÜBERSTEUERT, KEIN SIGNAL oder „keine Meldung"), die Quelle und die Uhrzeit. Ein blinkender Punkt oben zeigt, dass eine Aufnahme läuft.
2. **ÜBERLAGERT:** die letzten 8 Herzschläge übereinander an der R-Zacke ausgerichtet, der neueste dicker.
3. **KURVE:** EKG live mit Schlagmarken, Fenster 1, 2 oder 4 Sekunden.
4. **ABSTÄNDE:** Verlauf der Abstände zwischen den Schlägen (Tachogramm) der letzten bis zu 100 Schläge. Oben steht das Maximum, unten das Minimum in ms, die Höhe passt sich selbst an.
5. **STATISTIK:** Mittel, Minimum/Maximum der Frequenz, Abstände (RR), SDNN, RMSSD und Anzahl der Schläge. Das sind reine Rechenwerte, keine Diagnose.
6. **STATUS:** Quelle, Bluetooth, Elektrode, Signal, Aufnahme, Version, Laufzeit.
7. **ZÄHLER:** Auffälligkeiten seit dem Start: vorzeitige Schläge, Pausen, zu schnell, zu langsam, Elektrode ab, übersteuert.
8. **UHR:** Uhrzeit und Datum (die Zeit setzt die Android-App beim Verbinden), Zeitzone einstellbar.
9. **SPIEL:** Reaktionsspiel (siehe unten). Lang drücken startet es.
10. **HILFE:** die Tastenbelegung.
11. **EINSTELLUNGEN:** Übersicht der Einstellungen.

## Reaktionsspiel

Auf dem Bildschirm SPIEL **lang drücken**. Ein Ball fällt von links oben in einer Kurve zum Punkt unten in der Mitte (1,5 s). **Drücke genau in dem Moment, in dem er den Punkt erreicht.** Das Display zeigt die Abweichung in Millisekunden (minus = zu früh, plus = zu spät), deinen besten Wert und den Schnitt. Zu früh gedrückt (bevor der Ball fällt) oder verpasst wird gemeldet. **Lang halten beendet das Spiel.** Im Spiel zählt jeder Druck sofort. Die Anzeige braucht etwa 30 bis 60 ms, die angezeigte Zahl ist die Zeit zwischen Druck und rechnerischem Aufprall.

Das Display zeigt nur Buchstaben ohne Umlaute (AE statt Ä), weil die eingebaute Schrift nur ASCII kann.

## Einstellungen (im Flash gespeichert)

Auf jedem Bildschirm: **lang drücken** öffnet seine Einstellungen. Dort gibt es immer **„Im Rundlauf"** (Ja/Nein). Zusätzlich: Kurve **Zeitfenster**, Zähler **löschen**, Uhr **Zeitzone**.

Auf dem Bildschirm **EINSTELLUNGEN** (lang drücken):

| Punkt | Werte |
|---|---|
| Aus nach | immer an, 15 s, 30 s, 1 min, 5 min (Display schaltet sich nach der Zeit ohne Tastendruck ab) |
| Rundlauf | aus (nur ein Bildschirm bleibt), 5 s, 10 s, 30 s (wechselt selbst durch die Bildschirme, die im Rundlauf sind; SPIEL, HILFE und EINSTELLUNGEN sind nicht dabei) |
| Helligkeit | niedrig, mittel, hoch, max |
| Drehen 180 | Ja/Nein |
| Start-Bild | zuletzt gezeigter Bildschirm oder Herz |
| Start-Quelle | Elektroden (live, Standard) oder Kalibrierung; gilt ab dem nächsten Neustart |
| Alarm weckt | Ja/Nein: ein ausgeschaltetes Display geht bei PAUSE, ZU SCHNELL, ZU LANGSAM, ELEKTRODE AB, ÜBERSTEUERT wieder an |
| Sprache | Deutsch, English |
| Displaychip | SH1106 (unser Display), SSD1306 (falls das Bild um 2 Pixel verschoben aussieht) |
| Werkseinst. | alle Einstellungen zurücksetzen |

Werkseinstellung: Display aus nach 30 s, kein Rundlauf, Helligkeit mittel, Sprache Deutsch, Start-Quelle Elektroden.

**Hinweis OLED:** Bei „immer an" und einem stehenden Bild können OLED-Pixel einbrennen. Besser Rundlauf oder „Aus nach" verwenden.

## Technisches

- Eigener Treiber (keine Bibliothek nötig), 400 kHz I²C, das Bild wird seitenweise gesendet (je Seite etwa 3 ms), damit die Messung nicht blockiert.
- Die Messung, Bluetooth, das Rhythmus-Protokoll und die App-Schnittstelle sind gegenüber V36 unverändert.
- Der Programmspeicher ist zu 92 % belegt.
- Stand V38: geflasht, Messung, Display, Bluetooth und Start mit Elektroden laufen laut Serial Monitor. Wie die neuen Bildschirme und das Spiel aussehen, ist noch nicht bestätigt.
