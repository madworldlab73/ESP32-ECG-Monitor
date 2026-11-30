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
| MAX30003 SPI communication | Verified |
| MAX30003 device information register | Verified: `0x513022` |
| ESP32 breathing LED animation | Completed |
| ECG acquisition | Not yet verified |
| Heart-rate detection | Planned |
| Wireless data transmission | Planned |
| Alarm system | Planned |

## Hardware

- ESP32-WROOM-32 DevKit
- ProtoCentral MAX30003 ECG Breakout v3
- Breadboard and jumper wires

## Project Files

- `firmware/` – Arduino source code
- `hardware/WIRING.md` – Wiring and pin assignments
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
