# Display (OLED) on the ESP32: guide for firmware V37

> **Safety:** Do not connect electrodes to people while the electronics are connected to a PC by USB or without proven medical-grade electrical isolation. The display is only an indicator, not a diagnosis. No alert does not mean everything is fine.

## Part

1.3 inch OLED, 128 x 64 pixels, I²C, chip **SH1106**, 4 pins (VCC, GND, SCK, SDA), address 0x3C (the firmware also tries 0x3D).

## Wiring

| Display | ESP32 | Colour (suggestion) |
|---|---|---|
| VCC | 3V3 (share with the MAX30003, e.g. via a breadboard row) | Yellow |
| GND | GND (right pin row) | Green |
| SCK (= SCL) | D26 (GPIO 26) | Orange |
| SDA | D25 (GPIO 25) | Brown |

**Do not use D21/D22:** on our board D21 is connected to D19 (MISO). That would disturb the ECG measurement. That is why the display is on GPIO 25 and 26. See the diagram `Verkabelungsbild/mit_OLED/wiring_EN.svg`.

If no display is connected the ESP32 behaves as before (every press on BOOT starts the event memory).

## Operation with one button (BOOT)

| Press | When browsing | In the settings |
|---|---|---|
| **1x short** | next screen | change value |
| **2x short** | back (previous screen) | done, save |
| **long** (0.7 s) | select screen: open its settings | next item (after the last one: done) |
| **3x short** | **start recording** (event memory: 60 s before, up to 2 min after), possible everywhere | same |

If the display is off, the first press only wakes it. The exception is 3x short: it starts the recording immediately.

## Screens

1. **HEART:** heart rate in large digits, a heart blinks with every beat, below it the message (LEAD OFF, OVERLOAD, NO SIGNAL or "no alert") and the source (calibration, simulation, electrodes).
2. **WAVE:** live ECG with beat marks, window of 1, 2 or 4 seconds.
3. **INTERVALS:** the last 6 intervals between beats in ms, with bars.
4. **STATUS:** source, Bluetooth, lead, signal, recording, version, run time.
5. **COUNTERS:** alerts since start: premature beats, pauses, too fast, too slow, lead off, overload.
6. **CLOCK:** time and date (the Android app sets the time when it connects; without the app the last saved time is shown, approximate), time zone adjustable.
7. **HELP:** the button functions.
8. **SETTINGS:** overview of the settings.

The display shows plain letters only because the built-in font is ASCII.

## Settings (stored in flash)

On every screen: **long press** opens its settings. There is always **"In rotation"** (Yes/No). In addition: wave **time window**, counters **clear**, clock **time zone**.

On the **SETTINGS** screen (long press):

| Item | Values |
|---|---|
| Off after | always on, 15 s, 30 s, 1 min, 5 min (the display switches off after that time without a button press) |
| Auto rotate | off (only one screen stays), 5 s, 10 s, 30 s (steps through the screens that are in the rotation by itself) |
| Brightness | low, medium, high, max |
| Rotate 180 | Yes/No |
| At start | last shown screen or heart |
| Alert wakes | Yes/No: a switched-off display turns on again for PAUSE, TOO FAST, TOO SLOW, LEAD OFF, OVERLOAD |
| Language | Deutsch, English |
| Display chip | SH1106 (our display), SSD1306 (if the picture looks shifted by 2 pixels) |
| Factory reset | reset all settings |

Factory defaults: display off after 30 s, no rotation, brightness medium, language German.

**OLED note:** with "always on" and a static picture, OLED pixels can burn in. Better use rotation or "Off after".

## Technical

- Own driver (no library needed), 400 kHz I²C, the picture is sent page by page (about 3 ms per page) so the measurement is not blocked.
- Measurement, Bluetooth, the rhythm log and the app interface are unchanged compared with V36.
- Program memory is 92 % used.
- State: compiled, **not yet tested on the device**.
