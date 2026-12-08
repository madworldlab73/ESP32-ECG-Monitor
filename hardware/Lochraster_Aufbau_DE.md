# Aufbau auf Lochrasterplatine 7 x 5 cm (Verdrahtungsanleitung)

![Aufbau Lochraster](../images/aufbau_Lochraster_7x5_DE.svg)

Platine quer (7 cm breit, 5 cm hoch, 27 x 19 Löcher bei 2,54 mm). **Der ESP32 sitzt rechts**, links bleibt eine freie Fläche (Spalten 3 bis 12, Zeilen 4 bis 18, etwa 25 x 38 mm) für die Module, damit sie nicht über den Rand ragen. Das Antennenende des ESP32 ragt unten etwa 7 mm über den Rand, das ist normal.

> **Sicherheit:** Keine Elektroden an Menschen anschließen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Prototyp, kein Medizinprodukt, keine Diagnose.

## Teile
- Lochrasterplatine 7 x 5 cm (Einzelloch-Raster)
- 2 Buchsenleisten 1x15 für den ESP32 (30-Pin-Board)
- Buchsenleisten: 1x8 (J1 für MAX30003), 2x 1x4 (J2 Display, J3 AS6221)
- isolierter Schaltdraht in mehreren Farben, Lötzinn, Multimeter

## Reihenfolge
1. ESP32 auflegen und die Löcher beider Buchsenleisten anzeichnen. Der Abstand der zwei Reihen ist hier mit **9 Lochabständen angenommen (22,9 mm). Nachmessen!** USB-Seite oben, ESP32 rechts.
2. Buchsenleisten 1x15 einlöten: erst einen Eckpin, ausrichten, dann den Rest.
3. J1, J2, J3 einlöten wie im Bild.
4. Drähte auf der Rückseite: zuerst GND und 3V3, dann I2C (gelb, blau), zuletzt SPI.
5. Mit dem Multimeter prüfen: zwischen 3V3 und GND darf **kein** Durchgang sein.
6. Erst danach die Module aufstecken. Ersten Test am PC ohne Elektroden an Menschen.

## Verdrahtung (Positionen: Spalte, Zeile)
| Von | nach ESP32 |
|---|---|
| J1 VCC | 3V3 |
| J1 GND | GND |
| J1 CS | D5 |
| J1 SCK | D18 |
| J1 MOSI | D23 |
| J1 MISO | D19 (**nicht** D21) |
| J1 INT2 | D17 |
| J1 INTB | nicht angeschlossen |
| J2/J3 SCL | D26 |
| J2/J3 SDA | D25 |
| J2/J3 VCC | 3V3 |
| J2/J3 GND | GND |

J2 und J3 liegen oben am Rand, die vier Schienen darüber sind von oben nach unten SDA, SCL, GND, 3V3. Module deshalb **mit VCC unten** einstecken.

## Nicht bestätigt
- Der Lochabstand der ESP32-Reihen und die Pin-Reihenfolge von Display und AS6221 sind nicht an deinem Material gemessen.
- Die Größen von MAX30003-Board und AS6221 sind nicht gemessen: erst prüfen, ob sie in die freie Fläche links passen.
- Aufbau nicht gebaut und nicht getestet, nur gezeichnet.
