# Display (OLED) am ESP32: Anleitung für Firmware V37

> **Sicherheit:** Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Das Display ist nur eine Anzeige, keine Diagnose. Keine Meldung heißt nicht, dass alles in Ordnung ist.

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

## Bildschirme

1. **HERZ:** Herzfrequenz groß, ein Herz blinkt mit jedem Schlag, darunter die Meldung (ELEKTRODE AB, ÜBERSTEUERT, KEIN SIGNAL oder „keine Meldung") und die Quelle (Kalibrierung, Simulation, Elektroden).
2. **KURVE:** EKG live mit Schlagmarken, Fenster 1, 2 oder 4 Sekunden.
3. **ABSTÄNDE:** die letzten 6 Abstände zwischen den Schlägen in ms, mit Balken.
4. **STATUS:** Quelle, Bluetooth, Elektrode, Signal, Aufnahme, Version, Laufzeit.
5. **ZÄHLER:** Auffälligkeiten seit dem Start: vorzeitige Schläge, Pausen, zu schnell, zu langsam, Elektrode ab, übersteuert.
6. **UHR:** Uhrzeit und Datum (die Zeit setzt die Android-App beim Verbinden; ohne App steht dort die zuletzt gesicherte Zeit, ungefähr), Zeitzone einstellbar.
7. **HILFE:** die Tastenbelegung.
8. **EINSTELLUNGEN:** Übersicht der Einstellungen.

Das Display zeigt nur Buchstaben ohne Umlaute (AE statt Ä), weil die eingebaute Schrift nur ASCII kann.

## Einstellungen (im Flash gespeichert)

Auf jedem Bildschirm: **lang drücken** öffnet seine Einstellungen. Dort gibt es immer **„Im Rundlauf"** (Ja/Nein). Zusätzlich: Kurve **Zeitfenster**, Zähler **löschen**, Uhr **Zeitzone**.

Auf dem Bildschirm **EINSTELLUNGEN** (lang drücken):

| Punkt | Werte |
|---|---|
| Aus nach | immer an, 15 s, 30 s, 1 min, 5 min (Display schaltet sich nach der Zeit ohne Tastendruck ab) |
| Rundlauf | aus (nur ein Bildschirm bleibt), 5 s, 10 s, 30 s (wechselt selbst durch die Bildschirme, die im Rundlauf sind) |
| Helligkeit | niedrig, mittel, hoch, max |
| Drehen 180 | Ja/Nein |
| Beim Start | zuletzt gezeigter Bildschirm oder Herz |
| Alarm weckt | Ja/Nein: ein ausgeschaltetes Display geht bei PAUSE, ZU SCHNELL, ZU LANGSAM, ELEKTRODE AB, ÜBERSTEUERT wieder an |
| Sprache | Deutsch, English |
| Displaychip | SH1106 (unser Display), SSD1306 (falls das Bild um 2 Pixel verschoben aussieht) |
| Werkseinst. | alle Einstellungen zurücksetzen |

Werkseinstellung: Display aus nach 30 s, kein Rundlauf, Helligkeit mittel, Sprache Deutsch.

**Hinweis OLED:** Bei „immer an" und einem stehenden Bild können OLED-Pixel einbrennen. Besser Rundlauf oder „Aus nach" verwenden.

## Technisches

- Eigener Treiber (keine Bibliothek nötig), 400 kHz I²C, das Bild wird seitenweise gesendet (je Seite etwa 3 ms), damit die Messung nicht blockiert.
- Die Messung, Bluetooth, das Rhythmus-Protokoll und die App-Schnittstelle sind gegenüber V36 unverändert.
- Der Programmspeicher ist zu 92 % belegt.
- Stand: kompiliert, **am Gerät noch nicht getestet**.
