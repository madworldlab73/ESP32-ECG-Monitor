# ESP32 + MAX30003 – Wiring Guide

## Hardware

- ESP32-WROOM-32 DevKit (30-pin)
- ProtoCentral MAX30003 ECG Breakout v3
- Breadboard
- Jumper wires
- USB-C cable (for development only)

## Pin Connections

![Wiring diagram ESP32 and MAX30003](../images/wiring_EN.svg)

| MAX30003 Pin | ESP32 Pin | GPIO | Wire Color |
|---|---|---|---|
| GND | GND | — | Green |
| VCC | 3V3 | — | Yellow |
| CS | D5 | GPIO 5 | Purple |
| SCK | D18 | GPIO 18 | Black |
| MOSI | D23 | GPIO 23 | White |
| MISO | D19 | GPIO 19 | Gray |
| INT2 | D17 | GPIO 17 | Blue |
| INTB | Not connected | — | — |

## SPI Configuration

- SPI mode: 0
- SPI clock: 1 MHz
- Bit order: MSB first
- Serial monitor: 115200 baud

## First Successful Test

The ESP32 successfully communicated with the MAX30003 over SPI.

Observed device information register:

`0x513022`

Serial monitor output:

`SPI-Basistest: OK`

The onboard ESP32 LED (GPIO 2) uses a smooth breathing animation to indicate successful communication.

Note: This wiring is unchanged for the current firmware (`firmware/MadWorldLab73_V36/`) and the Android app. ECG acquisition and heartbeat detection work in tests but are **not medically validated**.

## Safety Warning

**Experimental hardware – not a medical device.**

Do not connect ECG electrodes to a person while the ESP32 is connected by USB to a computer or mains-powered equipment.

Human-connected ECG measurements require appropriate electrical protection and patient isolation. Battery operation alone does not establish medical electrical safety.

Do not use this prototype for diagnosis, emergency alerts, or medical monitoring.
