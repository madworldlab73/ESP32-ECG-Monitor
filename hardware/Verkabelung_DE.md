[🇩🇪 Deutsch](Verkabelung_DE.md) | [🇬🇧 English](WIRING_EN.md)

# ESP32 + MAX30003 – Verkabelung

## Projekt

**Mad World Lab 73 – Open-Source-EKG-Monitor**

Diese Anleitung beschreibt genau den Aufbau, den wir verwenden: ein ESP32-Board und ein MAX30003-Breakout nebeneinander auf dem Breadboard, verbunden mit Jumperkabeln.

![Verkabelungsbild ESP32 und MAX30003](../images/verkabelung_DE.svg)

## Verwendete Bauteile

- **ESP32-WROOM-32 DevKit**, 30 Pins, mit USB-C-Buchse, BOOT- und EN-Taste, blauer LED (GPIO 2) und roter Strom-LED
- **ProtoCentral MAX30003 ECG Breakout V3** (Aufdruck `06/26`), mit 3,5-mm-Klinkenbuchse für das Elektrodenkabel
- Breadboard (Steckplatine)
- 7 Jumperkabel (Buchse auf Stift)
- USB-C-Kabel nur zum Programmieren

## Anschlussbelegung

| MAX30003 | ESP32 | GPIO | Kabelfarbe | Aufgabe |
|---|---|---|---|---|
| VCC | 3V3 | – | Gelb | Stromversorgung 3,3 V |
| GND | GND | – | Grün | Masse |
| CS | D5 | 5 | Violett | Chip-Auswahl (SPI) |
| SCK | D18 | 18 | Schwarz | SPI-Takt |
| MOSI | D23 | 23 | Weiß | Daten vom ESP32 zum Chip (Befehle, Einstellungen) |
| MISO | D19 | 19 | Grau | Daten vom Chip zum ESP32 (Kennung, **alle EKG-Messwerte**) |
| INT2 | D17 | 17 | Blau | Interrupt-Ausgang 2 |
| INTB | – | – | – | **nicht angeschlossen** (der Sketch benutzt nur INT2) |

Alle sieben benutzten Pins liegen auf **einer Seite** des ESP32 (die Reihe `3V3, GND, D15, D2, D4, D16, D17, D5, D18, D19, D21, RX0, TX0, D22, D23`). Die Leitungen kreuzen sich im Bild, weil die Pinreihenfolge an beiden Platinen verschieden ist.

> **Wichtig: MISO immer an D19 stecken.** Bei unserem Aufbau funktioniert MISO auch an D21, die beiden Pins scheinen auf unserem Board elektrisch verbunden zu sein (Ursache nicht geprüft, vermutlich Lötbrücke oder Eigenheit des Nachbau-Boards). Der Sketch liest an GPIO 19. Ohne MISO-Leitung erscheint nur eine Nulllinie.

## ESP32-Board im Überblick

Das Bild zeigt alle 30 Pins. Nicht angeschlossen und im Sketch nicht benutzt sind alle Pins außer den oben genannten.

| Teil | Beschreibung |
|---|---|
| **BOOT-Taste** | GPIO 0. Zum Flashen gedrückt halten. Im Sketch ab V32 speichert ein Druck ein Ereignis (60 s davor, 30 s danach). |
| **EN-Taste** | Reset / Enable. Startet den ESP32 neu. |
| **Blaue LED** | GPIO 2. Im Sketch zeigt sie die EKG-Kurve (Helligkeit) bzw. Fehlermuster. |
| **Rote LED (PWR)** | Zeigt, dass das Board Strom hat. |
| **USB-C** | Programmieren und serieller Monitor. Beim Messen am Menschen nicht angesteckt lassen, siehe Sicherheitshinweis. |
| **RX0 / TX0** | GPIO 3 / 1, serielle Verbindung zum USB-Chip. Nicht benutzen. |
| **D21 / D22** | I²C-Standardpins, bei uns frei. |
| **D34, D35, VP, VN** | Nur Eingänge (kein Ausgang möglich). |
| **VIN** | Stromeingang des Boards (5 V). Hier nichts anschließen, solange USB steckt. |

## MAX30003-Breakout im Überblick

| Teil | Beschreibung |
|---|---|
| **MAX30003** | Der EKG-Chip (quadratischer Chip links oben auf der Platine). |
| **Zweiter Chip, 20 Pins** | Auf der Platine neben dem MAX30003, Typ von uns noch nicht ausgelesen. |
| **Kleiner Chip, 6 Pins** | Neben dem CS-Pin, Typ von uns noch nicht ausgelesen. |
| **3,5-mm-Klinkenbuchse** | Hier kommt das Elektrodenkabel hinein. |
| **Pads `ECGN`** | Zwei Anschlusspads für Elektroden, auf unseren Fotos beide mit `ECGN` beschriftet. |
| **VCM** | Pad für die Gleichtakt-Referenz. |
| **Anschlussleiste (8 Pins)** | `INTB, INT2, MISO, MOSI, SCK, CS, VCC, GND` (von oben nach unten, wenn die Beschriftung lesbar ist). |

## Display (optional, ab Firmware V37)

Ein 1,3-Zoll-OLED (SH1106, 128 x 64, I²C) kann zusätzlich angeschlossen werden. Es zeigt die Messwerte und wird mit der BOOT-Taste bedient.

![Verkabelung mit Display](../images/verkabelung_mit_Display_DE.svg)

| Display | ESP32 | GPIO | Kabelfarbe (Vorschlag) |
|---|---|---|---|
| VCC | 3V3 (mit dem MAX30003 teilen, z. B. über eine Breadboard-Reihe) | – | Gelb |
| GND | GND (rechte Pinreihe) | – | Grün |
| SCK (= SCL) | D26 | 26 | Orange |
| SDA | D25 | 25 | Braun |

> **Nicht D21/D22 benutzen** (das wären die üblichen I²C-Pins): Bei unserem Board ist D21 mit D19 (MISO) verbunden, das würde die EKG-Messung stören.

Bedienung und Einstellungen: [`firmware/MadWorldLab73_V42/ANLEITUNG_Display_DE.md`](../firmware/MadWorldLab73_V42/ANLEITUNG_Display_DE.md)

## Temperatursensor (optional, ab Firmware V39)

Der Temperatursensor **ProtoCentral AS6221 Wearable Body Temperature Sensor** (PC-MED-0441, I²C) misst die Hauttemperatur. Er hat ein Kabel mit weißem 4-Pin-Stecker, den wir abschneiden; die vier Adern werden direkt (über Jumperkabel) an den ESP32 gelötet. Er hängt am **gleichen I²C-Bus wie das Display**: Alle Teile teilen sich dieselben vier Leitungen.

![Verkabelung mit Temperatursensor](../images/verkabelung_Temperatursensor_DE.svg)

| AS6221 (Ader) | ESP32 | GPIO |
|---|---|---|
| rot = 3,3 V | 3V3 (gemeinsam mit MAX30003 und Display) | – |
| schwarz = GND | GND | – |
| gelb = SCL (Takt) | D26 | 26 |
| blau = SDA (Daten) | D25 | 25 |

> Die Aderfarben folgen der Qwiic-Norm, für genau diesen Sensor sind sie **nicht bestätigt**. Vor dem Einschalten mit dem Bild vergleichen: Vertauschtes Plus/Minus kann den Sensor zerstören. **Nicht D21/D22 benutzen** (siehe oben). Der Sensor ist in der Firmware seit V39 vorbereitet, **am Gerät noch nicht bestätigt**.

Das Gesamtbild mit MAX30003, Display und Temperatursensor zusammen: [verkabelung_komplett_DE.svg](../images/verkabelung_komplett_DE.svg)

![Verkabelung komplett](../images/verkabelung_komplett_DE.svg)

## Aufbau auf Lochrasterplatine (7 x 5 cm)

Wer den Aufbau fest verlöten möchte: Auf einer Lochrasterplatine von 7 x 5 cm (ESP32 rechts, links Platz für MAX30003, Display und Temperatursensor) gibt es ein eigenes Bild und eine Schritt-für-Schritt-Anleitung:

**[Lochraster-Aufbau mit Verdrahtungsanleitung](Lochraster_Aufbau_DE.md)**

![Aufbau auf Lochraster 7 x 5 cm](../images/aufbau_Lochraster_7x5_DE.svg)

## Elektroden am Körper

![Elektroden am Körper, vorne und hinten](../images/elektroden_Koerper_DE.svg)

| Kabelfarbe | Anschluss am MAX30003 | Platz am Körper (Standard, vorne) |
|---|---|---|
| **Grün** | ECGP (positiver Eingang, LA) | links, unter dem Schlüsselbein, nahe der Schulter (2. Zwischenrippenraum, Mitte des Schlüsselbeins) |
| **Gelb** | ECGN (negativer Eingang, RA) | rechts, unter dem Schlüsselbein, nahe der Schulter (2. Zwischenrippenraum, Mitte des Schlüsselbeins) |
| **Rot** | RL (Referenz) | rechter Unterbauch, etwas unter dem Nabel (Linie senkrecht unter der Mitte des Schlüsselbeins) |

- **Standard ist vorne auf der Brust.** Die Elektroden kommen auf die Vorderseite des Körpers, die Skizze zeigt sie durchgezogen. Vorne gesehen liegt die rechte Körperseite des Menschen links im Bild.
- **Rücken (gestrichelt) ist nur eine Alternative.** Ein EKG lässt sich im Prinzip auch vom oberen Rücken ableiten, die Kurvenform sieht dann aber anders aus (Größe und Richtung der Ausschläge können abweichen). Das haben wir **nicht** getestet.
- **Quellen:** Diese Plätze nennt der Hersteller ProtoCentral für genau dieses Board (LA unter dem linken, RA unter dem rechten Schlüsselbein nahe der Schulter, RL am unteren rechten Bauch). Sie entsprechen auch der üblichen Brustplatzierung (RA/LA unter den Schlüsselbeinen, RL rechter Unterbauch, z. B. Philips, Medtronic). Bei klassischen 3-Kanal-Monitoren sitzt die dritte Elektrode links unten (LL), bei uns ist RL nur die Referenz, denn das Board misst nur eine Ableitung (Lead I).
- **Hautstelle:** Haut sauber, nicht direkt über Haaren, Sehnen oder großen Muskeln. Der Brustmuskel ist in Ordnung, der Deltamuskel (Schulter) erzeugt Bewegungsstörungen.
- Die Zuordnung der Farben wurde mit der Firmware V24 gemessen (jede Leitung einzeln auf GND gelegt). Die Beschriftung an der Klinkenbuchse haben wir **nicht** überprüft. Dass ECGP der linken Seite (LA) entspricht, stammt von der Herstellerseite von ProtoCentral.
- Der Hersteller nennt andere Farben (LA rot, RA schwarz, RL grün) und weist darauf hin, dass die Farben je nach Lieferant variieren. **Bei einem anderen Kabel zuerst nachmessen**, die Farbe allein ist nicht verlässlich.
- Der Elektrodenabfall-Alarm ist nicht zuverlässig: Er meldete bei offenen Leitungen nur in einem Teil der Messungen. Er ersetzt keinen Blick auf den Sitz der Elektroden.
- **Sicherheit:** Elektroden nur anschließen, wenn der ESP32 **nicht** über USB mit einem PC verbunden ist (siehe Sicherheitshinweis unten).

## SPI-Einstellungen

- SPI-Modus: 0
- SPI-Taktfrequenz: 1 MHz
- Bitreihenfolge: MSB zuerst
- Serieller Monitor: 115200 Baud

## Stand und Test

Die SPI-Kommunikation wurde erfolgreich getestet. Die ausgelesene Sensor-Kennung ist `0x513022`.

Mit der aktuellen Firmware (`firmware/MadWorldLab73_V42/`) und der Android-App (`android/`) funktionieren EKG-Messung und Herzschlagerkennung im Test. Sie sind **nicht medizinisch validiert**.

## Sicherheitshinweis

**Achtung: Experimenteller Prototyp – kein zugelassenes Medizinprodukt!**

Solange der ESP32 über USB mit einem Computer oder einem netzbetriebenen Gerät verbunden ist, dürfen keine EKG-Elektroden an einer Person angeschlossen werden.

Für Messungen am menschlichen Körper sind geeignete elektrische Schutzmaßnahmen und eine sichere Patiententrennung erforderlich. Batteriebetrieb allein garantiert keine ausreichende Sicherheit.

Dieses System darf nicht zur medizinischen Diagnose, Notfallüberwachung oder als lebenswichtiges Alarmsystem verwendet werden.

---

**Mad World Lab 73**

*Think it. Build it. Test it.*
