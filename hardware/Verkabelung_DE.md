# ESP32 + MAX30003 – Verkabelung

## Projekt

**Mad World Lab 73 – Open-Source-EKG-Monitor**

Hier dokumentieren wir die Verkabelung unseres ESP32 mit dem MAX30003-EKG-Sensor.

## Benötigte Bauteile

- ESP32-WROOM-32 DevKit (30 Pins)
- ProtoCentral MAX30003 ECG Breakout v3
- Breadboard (Steckplatine)
- Jumperkabel
- USB-C-Kabel für die Programmierung

## Anschlussbelegung

![Verkabelungsbild ESP32 und MAX30003](../images/verkabelung_DE.svg)

| MAX30003 | ESP32 | Kabelfarbe |
|---|---|---|
| GND | GND | Grün |
| VCC | 3V3 | Gelb |
| CS | GPIO 5 (D5) | Violett |
| SCK | GPIO 18 (D18) | Schwarz |
| MOSI | GPIO 23 (D23) | Weiß |
| MISO | GPIO 19 (D19) | Grau |
| INT2 | GPIO 17 (D17) | Blau |
| INTB | Nicht angeschlossen | – |

Die eingebaute blaue LED des ESP32 wird über **GPIO 2** gesteuert.

## SPI-Einstellungen

- SPI-Modus: 0
- SPI-Taktfrequenz: 1 MHz
- Bitreihenfolge: MSB zuerst
- Serieller Monitor: 115200 Baud

## Erster erfolgreicher Test

Die SPI-Kommunikation zwischen ESP32 und MAX30003 wurde erfolgreich getestet.

**Ausgelesene Sensor-Kennung:**

`0x513022`

**Ausgabe im seriellen Monitor:**

`SPI-Basistest: OK`

Die blaue LED auf dem ESP32 wird langsam heller und dunkler. Diese Sinusanimation zeigt an, dass der Kommunikationstest erfolgreich war.

Bei erkannten Kommunikationsfehlern zeigt die LED unterschiedliche Blinkmuster.

**Hinweis:** Diese Verkabelung ist unverändert für die aktuelle Firmware (`firmware/MadWorldLab73_V36/`) und die Android-App gültig. Die EKG-Messung und Herzschlagerkennung funktionieren im Test, sind aber **nicht medizinisch validiert**.

## Sicherheitshinweis

**Achtung: Experimenteller Prototyp – kein zugelassenes Medizinprodukt!**

Solange der ESP32 über USB mit einem Computer oder einem netzbetriebenen Gerät verbunden ist, dürfen keine EKG-Elektroden an einer Person angeschlossen werden.

Für Messungen am menschlichen Körper sind geeignete elektrische Schutzmaßnahmen und eine sichere Patiententrennung erforderlich. Batteriebetrieb allein garantiert keine ausreichende Sicherheit.

Dieses System darf nicht zur medizinischen Diagnose, Notfallüberwachung oder als lebenswichtiges Alarmsystem verwendet werden.

---

**Mad World Lab 73**

*Think it. Build it. Test it.*
