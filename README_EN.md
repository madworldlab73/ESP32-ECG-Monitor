[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

<p align="center">
  <img src="images/logo.png" alt="Mad World Lab 73 Logo" width="220">
</p>
## Our YouTube Channel

Follow the development of our projects, experiments and prototypes on YouTube.

[🎬 Mad World Lab 73 on YouTube](https://www.youtube.com/@madworldlab73)
# ESP32 ECG Monitor

### A Mad World Lab 73 Project

**Think it. Build it. Test it.**

An open-source experimental ECG monitoring project based on the ESP32 and the ProtoCentral MAX30003 sensor.

## New

- **Firmware V38:** live start with electrodes, new screens OVERLAY, STATISTICS and GAME (reaction game), pulsing heart, history of the intervals. Plus the OLED display (since V37) operated with the BOOT button only (1x next, 2x back, long = adjust, 3x record). [Firmware](firmware/README_EN.md)
- **Android app 0.27** with a ready-made APK and checksum (SHA-256). [App](android/README_EN.md)
- **Web app** to try in the browser without installation. [Web app](docs/README_EN.md)
- **Wiring** with a diagram, also for the display. [Wiring](hardware/WIRING_EN.md)

## Project Goal

The goal is to develop a compact, affordable ECG monitoring prototype with the following planned capabilities:

- ECG signal acquisition
- Heart-rate detection
- Visual heartbeat indication using an LED
- Long-term measurement and data logging
- Wireless communication
- Configurable alerts and notifications
- Expandable sensor integration

**Current status: Early prototype development.**

## Development Progress

| Feature | Status |
|---|---|
| ESP32 development environment | Completed |
| MAX30003 SPI communication, device ID `0x513022` | Completed |
| ECG acquisition and display | Working in tests (waveform in the Android app) |
| Heartbeat detection and beat intervals | Working, checked with test data and simulated cases |
| Wireless transmission (Bluetooth LE) | Working |
| Android app (waveform, rhythm analysis, alarms, recording) | Version 0.27, test version |
| Catch-up of missed data, time stored in the ESP32 | Working |
| Phone motion sensors compared with the ECG state | Test version |
| App languages | German, English, French, Spanish (machine translated, not everything checked) |
| OLED display with button menu, overlay, statistics, game (firmware V38) | Works on the device (display confirmed); the new V38 screens not all confirmed yet |
| Medical validation | **Not done** |

**Current status: Prototype under development, not a medical device.**

## Hardware

- ESP32-WROOM-32 DevKit
- ProtoCentral MAX30003 ECG Breakout v3
- Breadboard and jumper wires

## Project Files

- `firmware/` – Arduino source code; current version: `firmware/MadWorldLab73_V38/`
- `android/` – Android app (Kotlin, Android Studio), [📘 README](android/README_EN.md) with features, installation and checksum; ready-made APK in `android/releases/`
- `docs/` – web app to try in the browser without installation, [📘 README](docs/README_EN.md)
- `hardware/WIRING_EN.md` – Wiring and pin assignments
- [📘 Wiring Guide](hardware/WIRING_EN.md)

## Development Philosophy

This project documents the complete development process, including experiments, mistakes, improvements, and successful tests.

The goal is to make the development understandable and reproducible for other makers.

## Safety Notice

**Experimental prototype – not a certified medical device.**

Do not connect ECG electrodes to a person while the ESP32 is connected via USB to a computer or mains-powered equipment.

Human-connected ECG measurements require appropriate electrical protection and patient isolation. Battery operation alone is not proof of electrical safety.

Do not use this prototype for medical diagnosis, emergency alerts, or safety-critical monitoring.

## Open Source

This project is released under the MIT License.

## Created by

**Mad World Lab 73**

Electronics · 3D Printing · Robotics · AI · Experiments

*Think it. Build it. Test it.*
