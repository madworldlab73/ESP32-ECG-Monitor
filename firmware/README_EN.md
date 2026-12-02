[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# ESP32 Firmware

Arduino programs for the ECG monitor (ESP32-WROOM-32 + MAX30003). Folder with the current version: **`MadWorldLab73_V37/`**.

> **Safety:** Test prototype, not a medical device. Do not connect electrodes to people while the electronics are connected to a PC by USB or without proven medical-grade electrical isolation. No warning does not mean everything is fine.

## New in V37 (OLED display)

- **OLED display** (1.3 inch, SH1106, 128 x 64, I²C) with 8 screens: heart, wave, intervals, status, counters, clock, help, settings.
- **Operation with a single button (BOOT):** 1x short = next screen, 2x short = back, long = select and adjust, 3x short = start recording (event memory).
- **Adjustable (stored in flash):** display off after 15 s up to 5 min or always on, automatic rotation through the screens or show only one screen, brightness, rotation, language German/English.
- Wiring: VCC to 3V3, GND to GND, SCK to **D26**, SDA to **D25**. See [wiring with display](../hardware/WIRING_EN.md).
- Without a display the ESP32 behaves like V36.
- Measurement, Bluetooth and the app interface are unchanged compared with V36.
- **State:** compiled and flashed to the ESP32, the MAX30003 and Bluetooth work. The **display has not yet been tested on the device** (it was not found at the first start, the wiring is being checked).
- Guide: [`MadWorldLab73_V37/GUIDE_Display_EN.md`](MadWorldLab73_V37/GUIDE_Display_EN.md)

## Versions

| Version | New |
|---|---|
| **V37** | OLED display, operation with the BOOT button, settings |
| V36 | Date and time stored in flash (the app sets the time) |
| V35 | Rhythm log, markers, automatic events, catch-up on connect |
| V34 and earlier | Bluetooth, event memory, heartbeat detection |

The full list is at the **very top of the header comment of every `.ino` file**: the newest version is always first, with everything that is new.

The older test file `MAX30003_SPI_Test.ino` only checks the SPI connection to the chip.

## Uploading

Arduino IDE or `arduino-cli`, board **ESP32 Dev Module**, ESP32 core 4.0.0, library *ProtoCentral MAX30003*. Restart the ESP32 after uploading. Program memory is 92 % used.
