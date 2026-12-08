# Build on a 7 x 5 cm perfboard (wiring guide)

![Perfboard build](../images/build_perfboard_7x5_EN.svg)

Board landscape (7 cm wide, 5 cm high, 27 x 19 holes at 2.54 mm). **The ESP32 sits on the right**, the left stays free (columns 3 to 12, rows 4 to 18, about 25 x 38 mm) for the modules, so they do not overhang the edge. The antenna end of the ESP32 overhangs the bottom edge by about 7 mm, which is normal.

> **Safety:** Do not connect electrodes to people while the electronics is connected to a PC via USB or no suitable medical electrical isolation has been proven. Prototype, not a medical product, no diagnosis.

## Parts
- Perfboard 7 x 5 cm (single-hole grid)
- 2 socket strips 1x15 for the ESP32 (30-pin board)
- Socket strips: 1x8 (J1 for MAX30003), 2x 1x4 (J2 display, J3 AS6221)
- Insulated wire in several colours, solder, multimeter

## Order
1. Lay the ESP32 on the board and mark the holes of both socket strips. The row distance is **assumed to be 9 hole pitches (22.9 mm). Measure it!** USB end at the top, ESP32 on the right.
2. Solder the 1x15 strips: one corner pin first, align, then the rest.
3. Solder J1, J2, J3 as in the picture.
4. Wires on the back: GND and 3V3 first, then I2C (yellow, blue), SPI last.
5. Check with a multimeter: there must be **no** continuity between 3V3 and GND.
6. Only then plug in the modules. First test on the PC with no electrodes on a person.

## Wiring
| From | To ESP32 |
|---|---|
| J1 VCC | 3V3 |
| J1 GND | GND |
| J1 CS | D5 |
| J1 SCK | D18 |
| J1 MOSI | D23 |
| J1 MISO | D19 (**not** D21) |
| J1 INT2 | D17 |
| J1 INTB | not connected |
| J2/J3 SCL | D26 |
| J2/J3 SDA | D25 |
| J2/J3 VCC | 3V3 |
| J2/J3 GND | GND |

J2 and J3 sit at the top edge; the four rails above are, from top to bottom, SDA, SCL, GND, 3V3. So plug the modules in **with VCC at the bottom**.

## Not confirmed
- The row distance of the ESP32 and the pin order of the display and the AS6221 were not measured on your parts.
- The sizes of the MAX30003 board and the AS6221 were not measured: check first that they fit into the free area on the left.
- Not built and not tested, only drawn.
