# Display (OLED) on the ESP32: guide for firmware V38

> **Safety:** Do not connect electrodes to people while the electronics are connected to a PC by USB or without proven medical-grade electrical isolation. The display is only an indicator, not a diagnosis. No alert does not mean everything is fine.

## New in V38

- **Start with electrodes (live):** the device now starts in the electrodes mode, no longer in calibration. Adjustable under "Start source". **Caution:** until now starting in calibration was the safe basic state. At startup the display shows "No electrodes on the body while on USB!" for 2.5 s. The rule stays: no electrodes on people while USB is connected to a PC.
- **New screen OVERLAY:** the last 8 heartbeats on top of each other, aligned on the R wave.
- **Heart** grows with every beat and then shrinks again (the heart shape stays).
- **INTERVALS** now shows the **history** of the intervals (maximum on top, minimum at the bottom, adapts itself).
- **New screen STATISTICS** and **new screen GAME** (reaction game).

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

## Screens (11)

1. **HEART:** heart rate in large digits, the heart grows with every beat and then shrinks gently (only the outline without signal), below it the message (LEAD OFF, OVERLOAD, NO SIGNAL or "no alert"), the source and the time. A blinking dot at the top shows that a recording is running.
2. **OVERLAY:** the last 8 heartbeats on top of each other aligned on the R wave, the newest one thicker.
3. **WAVE:** live ECG with beat marks, window of 1, 2 or 4 seconds.
4. **INTERVALS:** history of the intervals between beats (tachogram) of the last up to 100 beats. The maximum is on top, the minimum at the bottom in ms, the height adapts itself.
5. **STATISTICS:** mean, minimum/maximum of the rate, intervals (RR), SDNN, RMSSD and the number of beats. These are plain calculated values, not a diagnosis.
6. **STATUS:** source, Bluetooth, lead, signal, recording, version, run time.
7. **COUNTERS:** alerts since start: premature beats, pauses, too fast, too slow, lead off, overload.
8. **CLOCK:** time and date (the Android app sets the time when it connects), time zone adjustable.
9. **GAME:** reaction game (see below). A long press starts it.
10. **HELP:** the button functions.
11. **SETTINGS:** overview of the settings.

## Reaction game

On the GAME screen **hold the button**. A ball falls from the top left along a curve to the dot at the bottom centre (1.5 s). **Press exactly at the moment it reaches the dot.** The display shows the deviation in milliseconds (minus = too early, plus = too late), your best value and the average. Pressing too early (before the ball falls) or missing it is reported. **Holding the button ends the game.** In the game every press counts immediately. The display needs about 30 to 60 ms; the number shown is the time between the press and the calculated landing.

The display shows plain letters only because the built-in font is ASCII.

## Settings (stored in flash)

On every screen: **long press** opens its settings. There is always **"In rotation"** (Yes/No). In addition: wave **time window**, counters **clear**, clock **time zone**.

On the **SETTINGS** screen (long press):

| Item | Values |
|---|---|
| Off after | always on, 15 s, 30 s, 1 min, 5 min (the display switches off after that time without a button press) |
| Auto rotate | off (only one screen stays), 5 s, 10 s, 30 s (steps through the screens that are in the rotation by itself; GAME, HELP and SETTINGS are not included) |
| Brightness | low, medium, high, max |
| Rotate 180 | Yes/No |
| Start screen | last shown screen or heart |
| Start source | electrodes (live, default) or calibration; applies from the next restart |
| Alert wakes | Yes/No: a switched-off display turns on again for PAUSE, TOO FAST, TOO SLOW, LEAD OFF, OVERLOAD |
| Language | Deutsch, English |
| Display chip | SH1106 (our display), SSD1306 (if the picture looks shifted by 2 pixels) |
| Factory reset | reset all settings |

Factory defaults: display off after 30 s, no rotation, brightness medium, language German, start source electrodes.

**OLED note:** with "always on" and a static picture, OLED pixels can burn in. Better use rotation or "Off after".

## Technical

- Own driver (no library needed), 400 kHz I²C, the picture is sent page by page (about 3 ms per page) so the measurement is not blocked.
- Measurement, Bluetooth, the rhythm log and the app interface are unchanged compared with V36.
- Program memory is 92 % used.
- State V38: flashed; measurement, display, Bluetooth and the electrodes start work according to the serial monitor. How the new screens and the game look is not yet confirmed.
