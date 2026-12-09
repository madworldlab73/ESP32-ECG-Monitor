[🇩🇪 Deutsch](Verkabelung_DE.md) | [🇬🇧 English](WIRING_EN.md)

# ESP32 + MAX30003 – Wiring Guide

## Project

**Mad World Lab 73 – Open-source ECG monitor**

This guide describes exactly the build we use: an ESP32 board and a MAX30003 breakout side by side on a breadboard, connected with jumper wires.

![Wiring diagram ESP32 and MAX30003](../images/wiring_EN.svg)

## Parts

- **ESP32-WROOM-32 DevKit**, 30 pin, with USB-C socket, BOOT and EN buttons, blue LED (GPIO 2) and red power LED
- **ProtoCentral MAX30003 ECG Breakout V3** (marking `06/26`), with a 3.5 mm jack for the electrode cable
- Breadboard
- 7 jumper wires (female to male)
- USB-C cable for programming only

## Pin Connections

| MAX30003 | ESP32 | GPIO | Wire colour | Purpose |
|---|---|---|---|---|
| VCC | 3V3 | – | Yellow | 3.3 V power |
| GND | GND | – | Green | Ground |
| CS | D5 | 5 | Purple | Chip select (SPI) |
| SCK | D18 | 18 | Black | SPI clock |
| MOSI | D23 | 23 | White | Data from ESP32 to the chip (commands, settings) |
| MISO | D19 | 19 | Gray | Data from the chip to the ESP32 (device ID, **all ECG samples**) |
| INT2 | D17 | 17 | Blue | Interrupt output 2 |
| INTB | – | – | – | **Not connected** (the sketch only uses INT2) |

All seven used pins are on **one side** of the ESP32 (the row `3V3, GND, D15, D2, D4, D16, D17, D5, D18, D19, D21, RX0, TX0, D22, D23`). The wires cross in the diagram because the pin order of the two boards is different.

> **Important: always plug MISO into D19.** On our build MISO also works on D21; the two pins seem to be electrically connected on our board (cause not checked, probably a solder bridge or a quirk of the clone board). The sketch reads on GPIO 19. Without the MISO wire only a flat line is shown.

## ESP32 board overview

The diagram shows all 30 pins. Every pin except the ones listed above is not connected and not used by the sketch.

| Part | Description |
|---|---|
| **BOOT button** | GPIO 0. Hold it while flashing. In the sketch (from V32) a press saves an event (60 s before, 30 s after). |
| **EN button** | Reset / enable. Restarts the ESP32. |
| **Blue LED** | GPIO 2. In the sketch it shows the ECG waveform (brightness) or error patterns. |
| **Red LED (PWR)** | Shows that the board has power. |
| **USB-C** | Programming and serial monitor. Do not leave it connected when measuring on a person, see the safety notice. |
| **RX0 / TX0** | GPIO 3 / 1, serial link to the USB chip. Do not use. |
| **D21 / D22** | Default I²C pins, free in our build. |
| **D34, D35, VP, VN** | Input only (cannot be outputs). |
| **VIN** | Power input of the board (5 V). Connect nothing here while USB is plugged in. |

## MAX30003 breakout overview

| Part | Description |
|---|---|
| **MAX30003** | The ECG chip (square chip at the top left of the board). |
| **Second chip, 20 pins** | Next to the MAX30003, type not yet read by us. |
| **Small chip, 6 pins** | Next to the CS pin, type not yet read by us. |
| **3.5 mm jack** | The electrode cable plugs in here. |
| **`ECGN` pads** | Two connection pads for electrodes, both marked `ECGN` on our photos. |
| **VCM** | Pad for the common-mode reference. |
| **Header (8 pins)** | `INTB, INT2, MISO, MOSI, SCK, CS, VCC, GND` (top to bottom, when the silkscreen is readable). |

## Display (optional, from firmware V37)

A 1.3 inch OLED (SH1106, 128 x 64, I²C) can be connected in addition. It shows the readings and is operated with the BOOT button.

![Wiring with display](../images/wiring_with_display_EN.svg)

| Display | ESP32 | GPIO | Wire colour (suggestion) |
|---|---|---|---|
| VCC | 3V3 (share with the MAX30003, e.g. via a breadboard row) | – | Yellow |
| GND | GND (right pin row) | – | Green |
| SCK (= SCL) | D26 | 26 | Orange |
| SDA | D25 | 25 | Brown |

> **Do not use D21/D22** (the usual I²C pins): on our board D21 is connected to D19 (MISO), which would disturb the ECG measurement.

Operation and settings: [`firmware/MadWorldLab73_V42/GUIDE_Display_EN.md`](../firmware/MadWorldLab73_V42/GUIDE_Display_EN.md)

## Temperature sensor (optional, from firmware V39)

The **ProtoCentral AS6221 Wearable Body Temperature Sensor** (PC-MED-0441, I²C) measures skin temperature. It has a cable with a white 4-pin plug that we cut off; the four wires are soldered directly (via jumper wires) to the ESP32. It sits on the **same I²C bus as the display**: all parts share the same four lines.

![Wiring with temperature sensor](../images/wiring_temperature_sensor_EN.svg)

| AS6221 (wire) | ESP32 | GPIO |
|---|---|---|
| red = 3.3 V | 3V3 (shared with MAX30003 and display) | – |
| black = GND | GND | – |
| yellow = SCL (clock) | D26 | 26 |
| blue = SDA (data) | D25 | 25 |

> The wire colours follow the Qwiic standard; for this exact sensor they are **not confirmed**. Compare with the diagram before powering on: reversed plus/minus can destroy the sensor. **Do not use D21/D22** (see above). The sensor is supported in the firmware since V39 but **not yet confirmed on the device**.

The complete diagram with MAX30003, display and temperature sensor together: [wiring_complete_EN.svg](../images/wiring_complete_EN.svg)

![Complete wiring](../images/wiring_complete_EN.svg)

## Build on perfboard (7 x 5 cm)

If you want to solder the build permanently: there is a diagram and a step-by-step guide for a 7 x 5 cm perfboard (ESP32 on the right, room on the left for MAX30003, display and temperature sensor):

**[Perfboard build with wiring guide](PERFBOARD_BUILD_EN.md)**

![Perfboard build 7 x 5 cm](../images/build_perfboard_7x5_EN.svg)

## Electrodes on the body

![Electrodes on the body, front and back](../images/electrodes_body_EN.svg)

| Cable colour | Connection at the MAX30003 | Place on the body (standard, front) |
|---|---|---|
| **Green** | ECGP (positive input, LA) | left, below the collarbone, near the shoulder (2nd intercostal space, mid-clavicular line) |
| **Yellow** | ECGN (negative input, RA) | right, below the collarbone, near the shoulder (2nd intercostal space, mid-clavicular line) |
| **Red** | RL (reference) | right lower abdomen, slightly below the navel (line straight below the middle of the collarbone) |

- **Standard is the front of the chest.** The electrodes go on the front of the body; the sketch shows them as solid circles. In the front view the person's right side is on the left of the picture.
- **The back (dashed) is only an alternative.** In principle an ECG can also be picked up from the upper back, but the waveform then looks different (size and direction of the deflections may differ). We have **not** tested this.
- **Sources:** The manufacturer ProtoCentral gives these places for exactly this board (LA below the left and RA below the right collarbone near the shoulder, RL on the lower right abdomen). They also match the usual chest placement (RA/LA below the collarbones, RL right lower abdomen, e.g. Philips, Medtronic). Classic 3-lead monitors put the third electrode at the lower left (LL); with us RL is only the reference, because the board measures a single lead (Lead I).
- **Skin site:** Clean skin, not directly over hair, tendons or large muscles. The pectoral muscle is fine, the deltoid (shoulder) causes motion artefacts.
- The colour assignment was measured with firmware V24 (each lead tied to GND one at a time). We did **not** verify the labelling at the jack. That ECGP corresponds to the left side (LA) comes from the manufacturer's page (ProtoCentral).
- The manufacturer uses other colours (LA red, RA black, RL green) and notes that colours vary by supplier. **With another cable, measure first**, the colour alone is not reliable.
- The lead-off alarm is not reliable: with open leads it reported only in part of the readings. It does not replace checking how the electrodes sit.
- **Safety:** only connect electrodes when the ESP32 is **not** connected to a PC via USB (see the safety note below).

## SPI Configuration

- SPI mode: 0
- SPI clock: 1 MHz
- Bit order: MSB first
- Serial monitor: 115200 baud

## Status and Test

SPI communication was tested successfully. The device information register reads `0x513022`.

With the current firmware (`firmware/MadWorldLab73_V42/`) and the Android app (`android/`), ECG acquisition and heartbeat detection work in tests. They are **not medically validated**.

## Safety Warning

**Experimental hardware – not a medical device.**

Do not connect ECG electrodes to a person while the ESP32 is connected by USB to a computer or mains-powered equipment.

Human-connected ECG measurements require appropriate electrical protection and patient isolation. Battery operation alone does not establish medical electrical safety.

Do not use this prototype for diagnosis, emergency alerts, or medical monitoring.

---

**Mad World Lab 73**

*Think it. Build it. Test it.*
