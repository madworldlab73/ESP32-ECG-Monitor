[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)
<p align="center">
  <img src="images/logo.png" alt="Mad World Lab 73 Logo" width="220">
</p>
## Unser YouTube-Kanal

Auf YouTube zeigen wir die Entwicklung unserer Projekte, Experimente und Prototypen.

[🎬 Mad World Lab 73 auf YouTube](https://www.youtube.com/@madworldlab73)
# ESP32 EKG-Monitor

### Ein Projekt von Mad World Lab 73

**Think it. Build it. Test it.**

Willkommen bei unserem Open-Source-Projekt!

Wir entwickeln einen eigenen EKG-Monitor auf Basis eines ESP32-Mikrocontrollers und des MAX30003-EKG-Sensors von ProtoCentral.

Dabei dokumentieren wir den gesamten Entwicklungsprozess – von den ersten Experimenten über die Programmierung bis zum fertigen Prototyp.

## Neu

- **Firmware V42:** wie V38, dazu gestufter Temperaturverlauf mit dem Sensor AS6221 (noch nicht am Gerät bestätigt) und eine Chip-Prüfung, die bei Nachbau-Chips nicht mehr fälschlich Alarm gibt. [Firmware](firmware/README.md)
- **Firmware V38:** Start live mit Elektroden, neue Bildschirme ÜBERLAGERT, STATISTIK und SPIEL (Reaktionsspiel), pulsierendes Herz, Verlauf der Abstände. Dazu das OLED-Display (seit V37) mit Bedienung nur über die BOOT-Taste (1x weiter, 2x zurück, lang einstellen, 3x Aufnahme). [Firmware](firmware/README.md)
- **Android-App 0.33** (EKG-Tagesdateien als EDF+, ZIP-Export) mit fertiger APK und Prüfsumme (SHA-256). [App](android/README.md)
- **Web-App** zum Ausprobieren im Browser ohne Installation. [Web-App](docs/README.md)
- **Verkabelung** mit Bild, auch für Display und Temperatursensor, plus Aufbau auf Lochrasterplatine (7 x 5 cm). [Verkabelung](hardware/Verkabelung_DE.md) · [Lochraster-Aufbau](hardware/Lochraster_Aufbau_DE.md)

## Unser Ziel

Wir möchten ein kompaktes, möglichst kostengünstiges und erweiterbares EKG-Monitoringsystem entwickeln.

Geplante Funktionen:

- Aufzeichnung und Darstellung von EKG-Signalen
- Erkennung der Herzfrequenz
- LED-Anzeige im Rhythmus des Herzschlags
- Langzeitaufzeichnung von Messdaten
- Drahtlose Datenübertragung
- Einstellbare Warnmeldungen und Benachrichtigungen
- Erweiterung um zusätzliche Sensoren

## Aktueller Entwicklungsstand

| Funktion | Status |
|---|---|
| ESP32 eingerichtet und programmiert | Erledigt |
| SPI-Kommunikation mit MAX30003, Sensor-ID `0x513022` | Erledigt |
| EKG-Messwerte erfassen und anzeigen | Funktioniert im Test (Kurve in der Android-App) |
| Herzschlagerkennung und Schlagabstände | Funktioniert, mit Testdaten und simulierten Fällen geprüft |
| Drahtlose Datenübertragung (Bluetooth LE) | Funktioniert |
| Android-App (Kurve, Rhythmus-Auswertung, Alarme, Aufnahme) | Version 0.27, Testversion |
| Nachholen verpasster Daten, Zeit im ESP32 gespeichert | Funktioniert |
| Handy-Bewegungssensoren zum Vergleich mit dem EKG-Zustand | Testversion |
| Sprachen der App | Deutsch, Englisch, Französisch, Spanisch (maschinell übersetzt, nicht alles geprüft) |
| OLED-Display mit Tasten-Menü, Überlagerung, Statistik, Spiel (Firmware V38) | Läuft am Gerät (Display bestätigt); neue Bildschirme von V38 noch nicht alle bestätigt |
| Medizinische Validierung | **Nicht erfolgt** |

**Projektstatus: Prototyp in Entwicklung, kein Medizinprodukt**

## Verwendete Hardware

- ESP32-WROOM-32 DevKit
- ProtoCentral MAX30003 ECG Breakout v3
- Breadboard
- Verbindungskabel

## Projektdateien

- `firmware/` – Arduino-Programme und Testversionen; aktueller Stand: `firmware/MadWorldLab73_V42/`
- `android/` – Android-App (Kotlin, Android Studio), [📘 README](android/README.md) mit Funktionen, Installation und Prüfsumme; fertige APK in `android/releases/`
- `docs/` – Web-App zum Ausprobieren im Browser ohne Installation, [📘 README](docs/README.md)
- `hardware/Verkabelung_DE.md` – Verkabelung und Pinbelegung (MAX30003, Display, Temperatursensor)
- `hardware/Lochraster_Aufbau_DE.md` – Aufbau auf Lochrasterplatine 7 x 5 cm mit Verdrahtungsanleitung
- [📘 Verkabelungsanleitung](hardware/Verkabelung_DE.md)

## Unsere Philosophie

Bei Mad World Lab 73 geht es nicht nur um fertige Geräte.

Wir zeigen auch die Experimente, Fehler, Rückschläge und Verbesserungen, die während der Entwicklung entstehen.

Alle Interessierten sollen unsere Projekte nachvollziehen, nachbauen und verbessern können.

## Sicherheitshinweis

**Dieses Projekt ist ein experimenteller Prototyp und kein zugelassenes Medizinprodukt.**

Solange der ESP32 über USB mit einem Computer oder netzbetriebenen Gerät verbunden ist, dürfen keine EKG-Elektroden an einer Person angeschlossen werden.

Für Messungen am Menschen sind geeignete elektrische Schutzmaßnahmen und eine sichere Patiententrennung erforderlich. Batteriebetrieb allein garantiert keine ausreichende Sicherheit.

Das System darf nicht zur medizinischen Diagnose, Notfallüberwachung oder als lebenswichtiges Alarmsystem eingesetzt werden.

## Open Source

Der Programmcode wird unter der MIT-Lizenz veröffentlicht.

Andere Entwickler sind eingeladen, sich an der Weiterentwicklung zu beteiligen.

## Über Mad World Lab 73

Wir experimentieren mit Elektronik, 3D-Druck, Robotik, künstlicher Intelligenz, Wissenschaft und ungewöhnlichen technischen Ideen.

**Think it. Build it. Test it.**
