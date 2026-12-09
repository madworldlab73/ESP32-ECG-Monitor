# Display (OLED) on the ESP32: guide for firmware V41

> **Safety:** Do not connect electrodes to people while the electronics are connected to a PC by USB or without proven medical-grade electrical isolation. The display is only an indicator, not a diagnosis. No alert does not mean everything is fine.

## New in V41

- **Temperature history with a "compressed" time axis, up to 7 days:** on the right of the picture time is fine, towards the left every pixel covers more and more time. From right to left: the last **10 minutes**, then up to **30 minutes**, **1 hour**, **6 hours**, **24 hours**, **3 days** and **7 days**. About the right two thirds show the last hours, the left third the days. The device stores it in four tiers (every 10 s, 1 min, 10 min, 1 h), only about 1.1 KB of RAM in total. **After a restart the history starts again.**
- **Screen TEMPERATURE:** below the numbers the same graph now appears small (small marks at the bottom at the time boundaries).
- **Screen TREND (no. 10 of 13):** the big graph across the full width with dotted lines at the time boundaries and labels below (10m, 1h, 6h, 1d, 7d), the temperature scale on the left (at least 0.5 °C span). The header shows the current temperature. The three lines from V40 are gone.
- **Outliers:** values **above 43.0 °C** cannot be a body temperature (sensor in the sun, on a heater ...). They are **not** stored in the history or in minimum/maximum; the current value is shown with the note "over 43C implausible". **There is no lower limit:** cold skin or a sensor that is not attached (room temperature) are allowed and shown.
- **Bluetooth:** control command 8 now delivers the history tier by tier (new packets `0x13` head, `0x14` data, `0x12` end); in the current-value packet flags bit 2 means "implausible". Old apps (web app V20, Android 0.30 and older) no longer show the history with V41; web app V21 and Android app 0.31 match.
- **State:** compiled, not yet tested on the device (sensor not soldered yet). The graph calculation exists as a Python reference (`tasks/temp_v41/reference.py`); the web app and the Android app are checked against it. The C++ version in the sketch was only compiled, **not** run on the PC (no compiler available) and not yet seen on the display.

## New in V40

- **Temperature history:** every 5 minutes the device stores the average temperature, 864 values = **3 days**. If the sensor is missing for a while, the gap stays empty so the time axis stays right. The history lives in RAM only: **after a restart it starts again**.
- **New screen TREND (no. 10 of 13):** three lines one below the other. **Top: the last 3 days, middle: 1 day, bottom: 6 hours;** the right edge is always "now". Each line is scaled to its own range (at least 0.5 °C span). The header shows the current temperature. A device that has only run briefly shows the history only at the right edge of the long lines.
- **Bluetooth:** new characteristic TEMP (`7d4b000b-5e6f-4a3b-9c1d-2f4e6a8b0c01`) with the current temperature (once per second) and the history on request (control command 8). The web app V20 and the Android app 0.28 read it and show the same three trends.
- **Flash space:** the sketch itself needs only about 54 KB; almost everything else is the Bluetooth library. With **Tools → Partition Scheme → "Minimal SPIFFS (1.9MB APP with OTA/128KB SPIFFS)"** 1.9 MB instead of 1.25 MB are available: the sketch then uses only **62 %** instead of 93 %. The `sketch.json` file in the folder selects it automatically. Settings in flash (NVS) are kept. It takes effect with the next upload.
- **Rotation setting:** because of the new screen, the choice of rotation screens is reset to the default once (all measurement screens are in the rotation).
- **State:** compiled, not yet tested on the device (sensor not soldered yet).

## New in V39

- **Temperature sensor AS6221** (ProtoCentral, I²C) on the same bus as the display: SDA = D25, SCL = D26, 3V3, GND. Address 0x48 according to the datasheet. The cable has a white Qwiic plug that we cut off; the wires are soldered directly to jumper cables (picture: `Verkabelungsbild/mit_Temperatur/`).
- **New screen TEMPERATURE:** temperature in large digits (two decimals), minimum and maximum since start and a history (from V41: the compressed graph, see above; up to V40: the last five minutes or so). Without a sensor it shows "no sensor" with a hint. Now 12 screens.
- The sensor measures the **skin temperature at the measuring spot**. This is **not a fever measurement** and not a medical device.
- **Not included yet:** temperature in the Android app, the web app and the rhythm log. The Bluetooth interface is unchanged.
- **State:** compiled, not yet tested on the device (sensor not soldered yet). The wire colours (Qwiic standard: black GND, red 3.3 V, blue SDA, yellow SCL) are not confirmed for this sensor.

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

## Screens (13)

1. **HEART:** heart rate in large digits, the heart grows with every beat and then shrinks gently (only the outline without signal), below it the message (LEAD OFF, OVERLOAD, NO SIGNAL or "no alert"), the source and the time. A blinking dot at the top shows that a recording is running.
2. **OVERLAY:** the last 8 heartbeats on top of each other aligned on the R wave, the newest one thicker.
3. **WAVE:** live ECG with beat marks, window of 1, 2 or 4 seconds.
4. **INTERVALS:** history of the intervals between beats (tachogram) of the last up to 100 beats. The maximum is on top, the minimum at the bottom in ms, the height adapts itself.
5. **STATISTICS:** mean, minimum/maximum of the rate, intervals (RR), SDNN, RMSSD and the number of beats. These are plain calculated values, not a diagnosis.
6. **STATUS:** source, Bluetooth, lead, signal, recording, version, run time.
7. **COUNTERS:** alerts since start: premature beats, pauses, too fast, too slow, lead off, overload.
8. **CLOCK:** time and date (the Android app sets the time when it connects), time zone adjustable.
9. **TEMPERATURE:** temperature of the connected AS6221 sensor with minimum, maximum and history (skin temperature, not a fever measurement).
10. **TREND:** temperature up to 7 days in one graph with a compressed time axis (right = fine = now, left = coarse), time marks below.
11. **GAME:** reaction game (see below). A long press starts it.
12. **HELP:** the button functions.
13. **SETTINGS:** overview of the settings.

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
- With the default partition scheme program memory is about 93 % used, with "Minimal SPIFFS" 62 %.
- State V41: compiled (62 % with "Minimal SPIFFS"), **not yet tested on the device**; neither is V39. V38 ran on the device (measurement, display, Bluetooth, electrodes start); how the new V38 screens look is not yet confirmed.
