[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# ESP32 Firmware

Arduino-Programme für den EKG-Monitor (ESP32-WROOM-32 + MAX30003). Ordner mit der aktuellen Version: **`MadWorldLab73_V42/`** (V42: wie V41, aber Chip-Kennung (INFO-Register) nur in den fest definierten Bits geprüft; gestufter Temperaturverlauf bis 7 Tage mit AS6221, noch nicht alles am Gerät bestätigt; V38 bleibt als Vorgänger).

> **Sicherheit:** Test-Prototyp, kein Medizinprodukt. Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Keine Warnung heißt nicht, dass alles in Ordnung ist.

## Neu in V38

- **Start live:** Das Gerät startet jetzt in der Betriebsart **Elektroden** (nicht mehr in der Kalibrierung). Einstellbar unter „Start-Quelle". **Achtung:** Bisher war die Kalibrierung der sichere Grundzustand beim Start. Beim Start zeigt das Display 2,5 s lang „Keine Elektroden am Körper mit USB!".
- **Neue Bildschirme:** ÜBERLAGERT (die letzten 8 Herzschläge übereinander an der R-Zacke), STATISTIK (Mittel, Min/Max, SDNN, RMSSD), SPIEL (Reaktionsspiel mit Anzeige in Millisekunden). Jetzt 11 Bildschirme.
- **Herz** wird mit jedem Schlag größer und dann wieder kleiner (Herzform bleibt).
- **ABSTÄNDE** zeigt jetzt den Verlauf der Abstände (oben Maximum, unten Minimum, passt sich an).
- Blinkender Punkt in der Kopfzeile, wenn eine Aufnahme läuft.
- **Stand:** kompiliert und auf den ESP32 geflasht, MAX30003, Display, Bluetooth und Start mit Elektroden laufen laut Serial Monitor. Wie die neuen Bildschirme und das Spiel am Display aussehen, ist noch nicht bestätigt.
- Anleitung: [`MadWorldLab73_V42/ANLEITUNG_Display_DE.md`](MadWorldLab73_V42/ANLEITUNG_Display_DE.md)

## Neu in V37 (OLED-Display)

- **OLED-Display** (1,3 Zoll, SH1106, 128 x 64, I²C) mit 8 Bildschirmen: Herz, Kurve, Abstände, Status, Zähler, Uhr, Hilfe, Einstellungen.
- **Bedienung mit nur einer Taste (BOOT):** 1x kurz = nächster Bildschirm, 2x kurz = zurück, lang = auswählen und einstellen, 3x kurz = Aufnahme starten (Situationsspeicher).
- **Einstellbar (im Flash gespeichert):** Display aus nach 15 s bis 5 min oder immer an, automatischer Rundlauf durch die Bildschirme oder nur einen Bildschirm anzeigen, Helligkeit, Drehen, Sprache Deutsch/English.
- Anschluss: VCC an 3V3, GND an GND, SCK an **D26**, SDA an **D25**. Siehe [Verkabelung mit Display](../hardware/Verkabelung_DE.md).
- Ohne Display verhält sich der ESP32 wie V36.
- Messung, Bluetooth und App-Schnittstelle sind gegenüber V36 unverändert.
- **Stand:** am Gerät geprüft, das Display läuft (SH1106, Verkabelung siehe Verkabelungsseite).

## Versionen

| Version | Neu |
|---|---|
| **V38** | Start live mit Elektroden, Bildschirme ÜBERLAGERT, STATISTIK, SPIEL, pulsierendes Herz, Verlauf der Abstände |
| V37 | OLED-Display, Bedienung mit der BOOT-Taste, Einstellungen |
| V36 | Datum und Uhrzeit, im Flash gesichert (die App setzt die Zeit) |
| V35 | Rhythmus-Protokoll, Marker, automatische Ereignisse, Nachholen beim Verbinden |
| V34 und früher | Bluetooth, Situationsspeicher, Erkennung der Herzschläge |

Die genaue Liste steht **ganz oben im Kopfkommentar jeder `.ino`-Datei**: Dort steht immer die neueste Version zuerst, mit allem, was neu ist.

Die ältere Testdatei `MAX30003_SPI_Test.ino` prüft nur die SPI-Verbindung zum Chip.

## Hochladen

Arduino IDE oder `arduino-cli`, Board **ESP32 Dev Module**, ESP32-Kern 4.0.0, Bibliothek *ProtoCentral MAX30003*. Nach dem Hochladen den ESP32 neu starten. Der Programmspeicher ist zu 92 % belegt.
