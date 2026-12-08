# Display (OLED) am ESP32: Anleitung für Firmware V41

> **Sicherheit:** Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Das Display ist nur eine Anzeige, keine Diagnose. Keine Meldung heißt nicht, dass alles in Ordnung ist.

## Neu in V41

- **Temperatur-Verlauf mit „gestauchter“ Zeitachse, bis zu 7 Tage:** Rechts im Bild ist die Zeit fein, nach links wird jeder Bildpunkt immer gröber. Von rechts nach links: die letzten **10 Minuten**, dann bis **30 Minuten**, bis **1 Stunde**, bis **6 Stunden**, bis **24 Stunden**, bis **3 Tage** und bis **7 Tage**. Etwa die rechten zwei Drittel zeigen die letzten Stunden, das linke Drittel die Tage. Dafür speichert das Gerät in vier Stufen (alle 10 s, 1 min, 10 min, 1 h), zusammen nur etwa 1,1 KB Arbeitsspeicher. **Nach einem Neustart beginnt der Verlauf neu.**
- **Bildschirm TEMPERATUR:** unter den Zahlen steht jetzt dieselbe Grafik klein (kleine Marken unten an den Zeitgrenzen).
- **Bildschirm VERLAUF (Nr. 10 von 13):** die große Grafik über die ganze Breite mit gepunkteten Linien an den Zeitgrenzen und Beschriftung unten (10m, 1h, 6h, 1T, 7T), links die Temperaturskala (mindestens 0,5 °C Spanne). Oben im Kopf steht die aktuelle Temperatur. Die drei Zeilen aus V40 gibt es nicht mehr.
- **Ausreißer:** Werte **über 43,0 °C** kann eine Körpertemperatur nicht haben (Sensor in der Sonne, an der Heizung …). Sie kommen **nicht** in den Verlauf und nicht in Minimum/Maximum; der Aktuellwert wird mit dem Hinweis „über 43C unplausibel“ gezeigt. **Nach unten gibt es keine Grenze:** kalte Haut oder ein nicht angelegter Sensor (Raumtemperatur) sind erlaubt und werden angezeigt.
- **Bluetooth:** STEUER 8 liefert den Verlauf jetzt stufenweise (neue Pakete `0x13` Kopf, `0x14` Daten, `0x12` Ende), im Aktuellwert-Paket bedeutet Flags-Bit 2 „unplausibel“. Alte Apps (Web-App V20, Android 0.30 und älter) zeigen den Verlauf mit V41 **nicht** mehr an; Web-App V21 und Android-App 0.31 passen dazu.
- **Stand:** kompiliert, am Gerät noch nicht getestet (Sensor noch nicht angelötet). Die Berechnung der Grafik gibt es als Python-Referenz (`tasks/temp_v41/reference.py`); Web-App und Android-App werden dagegen geprüft. Die C++-Fassung im Sketch wurde nur kompiliert, **nicht** auf dem Rechner ausgeführt (kein Compiler vorhanden) und noch nicht auf dem Display gesehen.

## Neu in V40

- **Temperatur-Verlauf:** Das Gerät speichert alle 5 Minuten den Mittelwert der Temperatur, 864 Werte = **3 Tage**. Fehlt der Sensor zwischendurch, bleibt die Lücke leer, damit die Zeitachse stimmt. Der Verlauf liegt nur im Arbeitsspeicher: **nach einem Neustart beginnt er neu**.
- **Neuer Bildschirm VERLAUF (Nr. 10 von 13):** drei Zeilen untereinander. **Oben die letzten 3 Tage, in der Mitte 1 Tag, unten 6 Stunden;** rechts ist jeweils „jetzt“. Jede Zeile ist für sich auf ihren Bereich skaliert (mindestens 0,5 °C Spanne). Oben im Kopf steht die aktuelle Temperatur. Wer erst kurz läuft, sieht den Verlauf nur am rechten Rand der langen Zeilen.
- **Bluetooth:** neue Eigenschaft TEMP (`7d4b000b-5e6f-4a3b-9c1d-2f4e6a8b0c01`) mit der aktuellen Temperatur (1x pro Sekunde) und dem Verlauf zum Abrufen (Steuer-Befehl 8). Die Web-App V20 und die Android-App 0.28 lesen sie aus und zeigen dieselben drei Verläufe.
- **Speicherplatz:** Der Sketch selbst braucht nur etwa 54 KB; fast alles andere ist die Bluetooth-Bibliothek. Mit der Einstellung **Werkzeuge → Partition Scheme → „Minimal SPIFFS (1.9MB APP with OTA/128KB SPIFFS)“** stehen 1,9 MB statt 1,25 MB zur Verfügung: der Sketch belegt dann nur **62 %** statt 93 %. Die Datei `sketch.json` im Ordner wählt das automatisch. Die Einstellungen im Flash (NVS) bleiben dabei erhalten. Wirkt erst nach dem nächsten Hochladen.
- **Einstellung Rundlauf:** Wegen des neuen Bildschirms wird die Auswahl der Rundlauf-Bildschirme einmal auf den Standard zurückgesetzt (alle Messbildschirme sind im Rundlauf).
- **Stand:** kompiliert, am Gerät noch nicht getestet (Sensor noch nicht angelötet).

## Neu in V39

- **Temperatursensor AS6221** (ProtoCentral, I²C) am selben Bus wie das Display: SDA = D25, SCL = D26, 3V3, GND. Adresse laut Datenblatt 0x48. Das Kabel hat einen weißen Qwiic-Stecker, den wir abgeschnitten haben; die Adern werden direkt an Jumperkabel gelötet (Bild: `Verkabelungsbild/mit_Temperatur/`).
- **Neuer Bildschirm TEMPERATUR:** Temperatur groß (zwei Nachkommastellen), Minimum und Maximum seit dem Start und ein Verlauf (ab V41: die gestauchte Grafik, siehe oben; bis V40: die letzten gut 5 Minuten). Ohne Sensor steht „kein Sensor“ mit Hinweis. Jetzt 12 Bildschirme.
- Der Sensor misst die **Hauttemperatur an der Messstelle**. Das ist **keine Fiebermessung** und kein Medizinprodukt.
- **Noch nicht enthalten:** Temperatur in der Android-App, der Web-App und im Rhythmus-Protokoll. Die Bluetooth-Schnittstelle ist unverändert.
- **Stand:** kompiliert, am Gerät noch nicht getestet (Sensor noch nicht angelötet). Die Aderfarben (Qwiic-Norm: schwarz GND, rot 3,3 V, blau SDA, gelb SCL) sind für diesen Sensor nicht bestätigt.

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

## Bildschirme (13)

1. **HERZ:** Herzfrequenz groß, das Herz wird mit jedem Schlag größer und dann sanft wieder kleiner (ohne Signal nur der Umriss), darunter die Meldung (ELEKTRODE AB, ÜBERSTEUERT, KEIN SIGNAL oder „keine Meldung"), die Quelle und die Uhrzeit. Ein blinkender Punkt oben zeigt, dass eine Aufnahme läuft.
2. **ÜBERLAGERT:** die letzten 8 Herzschläge übereinander an der R-Zacke ausgerichtet, der neueste dicker.
3. **KURVE:** EKG live mit Schlagmarken, Fenster 1, 2 oder 4 Sekunden.
4. **ABSTÄNDE:** Verlauf der Abstände zwischen den Schlägen (Tachogramm) der letzten bis zu 100 Schläge. Oben steht das Maximum, unten das Minimum in ms, die Höhe passt sich selbst an.
5. **STATISTIK:** Mittel, Minimum/Maximum der Frequenz, Abstände (RR), SDNN, RMSSD und Anzahl der Schläge. Das sind reine Rechenwerte, keine Diagnose.
6. **STATUS:** Quelle, Bluetooth, Elektrode, Signal, Aufnahme, Version, Laufzeit.
7. **ZÄHLER:** Auffälligkeiten seit dem Start: vorzeitige Schläge, Pausen, zu schnell, zu langsam, Elektrode ab, übersteuert.
8. **UHR:** Uhrzeit und Datum (die Zeit setzt die Android-App beim Verbinden), Zeitzone einstellbar.
9. **TEMPERATUR:** Temperatur des angeschlossenen Sensors AS6221 mit Minimum, Maximum und Verlauf (Hauttemperatur, keine Fiebermessung).
10. **VERLAUF:** Temperatur bis zu 7 Tage in einer Grafik mit gestauchter Zeitachse (rechts fein = jetzt, links grob), Zeitmarken unten.
11. **SPIEL:** Reaktionsspiel (siehe unten). Lang drücken startet es.
12. **HILFE:** die Tastenbelegung.
13. **EINSTELLUNGEN:** Übersicht der Einstellungen.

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
- Der Programmspeicher ist mit dem Standard-Partitionsschema zu etwa 93 % belegt, mit „Minimal SPIFFS“ zu 62 %.
- Stand V41: kompiliert (62 % mit „Minimal SPIFFS“), **am Gerät noch nicht getestet**; V39 ebenfalls nicht. V38 lief am Gerät (Messung, Display, Bluetooth, Start mit Elektroden); wie die neuen Bildschirme von V38 aussehen, ist noch nicht bestätigt.
