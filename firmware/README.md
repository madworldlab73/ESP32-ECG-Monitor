[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# ESP32 Firmware

Arduino-Programme für den EKG-Monitor (ESP32-WROOM-32 + MAX30003). Ordner mit der aktuellen Version: **`MadWorldLab73_V37/`**.

> **Sicherheit:** Test-Prototyp, kein Medizinprodukt. Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Keine Warnung heißt nicht, dass alles in Ordnung ist.

## Neu in V37 (OLED-Display)

- **OLED-Display** (1,3 Zoll, SH1106, 128 x 64, I²C) mit 8 Bildschirmen: Herz, Kurve, Abstände, Status, Zähler, Uhr, Hilfe, Einstellungen.
- **Bedienung mit nur einer Taste (BOOT):** 1x kurz = nächster Bildschirm, 2x kurz = zurück, lang = auswählen und einstellen, 3x kurz = Aufnahme starten (Situationsspeicher).
- **Einstellbar (im Flash gespeichert):** Display aus nach 15 s bis 5 min oder immer an, automatischer Rundlauf durch die Bildschirme oder nur einen Bildschirm anzeigen, Helligkeit, Drehen, Sprache Deutsch/English.
- Anschluss: VCC an 3V3, GND an GND, SCK an **D26**, SDA an **D25**. Siehe [Verkabelung mit Display](../hardware/Verkabelung_DE.md).
- Ohne Display verhält sich der ESP32 wie V36.
- Messung, Bluetooth und App-Schnittstelle sind gegenüber V36 unverändert.
- **Stand:** kompiliert und auf den ESP32 geflasht, der MAX30003 und Bluetooth laufen. Das **Display ist am Gerät noch nicht getestet** (es wurde beim ersten Start noch nicht gefunden, die Verkabelung wird geprüft).
- Anleitung: [`MadWorldLab73_V37/ANLEITUNG_Display_DE.md`](MadWorldLab73_V37/ANLEITUNG_Display_DE.md)

## Versionen

| Version | Neu |
|---|---|
| **V37** | OLED-Display, Bedienung mit der BOOT-Taste, Einstellungen |
| V36 | Datum und Uhrzeit, im Flash gesichert (die App setzt die Zeit) |
| V35 | Rhythmus-Protokoll, Marker, automatische Ereignisse, Nachholen beim Verbinden |
| V34 und früher | Bluetooth, Situationsspeicher, Erkennung der Herzschläge |

Die genaue Liste steht **ganz oben im Kopfkommentar jeder `.ino`-Datei**: Dort steht immer die neueste Version zuerst, mit allem, was neu ist.

Die ältere Testdatei `MAX30003_SPI_Test.ino` prüft nur die SPI-Verbindung zum Chip.

## Hochladen

Arduino IDE oder `arduino-cli`, Board **ESP32 Dev Module**, ESP32-Kern 4.0.0, Bibliothek *ProtoCentral MAX30003*. Nach dem Hochladen den ESP32 neu starten. Der Programmspeicher ist zu 92 % belegt.
