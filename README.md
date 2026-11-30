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
| SPI-Kommunikation mit MAX30003 | Erfolgreich getestet |
| Sensor-ID `0x513022` ausgelesen | Erledigt |
| Sanft pulsierende ESP32-LED | Funktioniert |
| EKG-Messwerte erfassen | Noch nicht bestätigt |
| Herzschlagerkennung | Geplant |
| Drahtlose Datenübertragung | Geplant |
| Alarmsystem | Geplant |

**Projektstatus: Frühe Prototypenentwicklung**

## Verwendete Hardware

- ESP32-WROOM-32 DevKit
- ProtoCentral MAX30003 ECG Breakout v3
- Breadboard
- Verbindungskabel

## Projektdateien

- `firmware/` – Arduino-Programme und Testversionen
- `hardware/Verkabelung_DE.md` – Verkabelung und Pinbelegung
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
