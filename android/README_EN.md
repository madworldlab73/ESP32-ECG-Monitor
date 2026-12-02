[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# MadWorld EKG – Android App (version 0.27)

Android app for the home-built ECG monitor from Mad World Lab 73 (ESP32 + MAX30003). It shows the ECG over Bluetooth LE, analyses the rhythm, raises alarms, records, and catches up on missed data.

> ## ⚠️ Important first
> - **Test app, not a medical device.** Not for diagnosis, monitoring or emergency alerts. It does not detect heart defects or heart attacks.
> - **No warning does not mean everything is fine.**
> - **Do not connect electrodes to people while the electronics are connected to a PC by USB or without proven medical-grade electrical isolation.**
> - The app is a prototype. Errors are possible.

## Download and installation

The ready-made app is here: [`releases/MadWorldEKG-0.27.apk`](releases/MadWorldEKG-0.27.apk) (about 30 MB). On the file's page click **"Download raw file"** (down-arrow icon).

1. **Check the checksum** (see below) before you install the file.
2. Get the APK onto your phone and tap it. Android asks for permission to "install unknown apps". The app does not come from the Play Store, this is normal. Allow it only for the app you open the file with.
3. Android or Play Protect may warn that the developer is unknown. That is because the app is signed with Android's standard developer key (see "Limits").
4. On the first tap on BLUETOOTH Android asks for permissions:
   - Android 10 and 11: allow "Location" and switch on the phone's location switch (Android needs it for Bluetooth scanning).
   - Android 12 and newer: "Nearby devices". Android 13 and newer: "Notifications".
5. Allow "battery optimisation off", otherwise the manufacturer stops the app in the background.
6. Switch the ESP32 on, **first without electrodes**, tap BLUETOOTH and choose `MadWorld-EKG`. The chip "Device: Sketch V36 …" must be green.

Requirement: Android 10 or newer. Matches the firmware `firmware/MadWorldLab73_V36/`. With older sketches the app still runs, only without the newer functions (time stored in the device, catch-up).

## Checksum (SHA-256): is it the original file?

The file's checksum is in [`releases/SHA256SUMS.txt`](releases/SHA256SUMS.txt) and here:

```
f6e9045860b6a407c55c00b18289a05b33a09d2c2028abd0e23ae5637e36d619  MadWorldEKG-0.27.apk
```

To check:

- **Windows (PowerShell):** `Get-FileHash .\MadWorldEKG-0.27.apk -Algorithm SHA256`
- **Linux / Mac:** `sha256sum MadWorldEKG-0.27.apk`
- **Android:** with an app that computes the SHA-256 of files.

If the value shown matches the one above **character by character**, the file is the same one we uploaded. If it does not match, do not install it.

Honest about the limit: the checksum proves the file was not changed. But it sits in the same place as the file. Whoever could change this repository could change both. For more safety compare the value with a second source, for example our YouTube channel, or build the app yourself from the source code (`android/`). The app is signed with the generic Android debug key (certificate SHA-256 `2fed9bcb576035faee2fd4c042cd0637098f0f4dea84ffcbf12c959754416ae8`). Every developer has that key, so the signature does **not** prove the app comes from us. Only the checksum shows equality with our file.

## What the app can do

**Display**
- Live ECG waveform with heartbeat marks, a time axis and beat intervals in milliseconds. Swipe back with your finger (up to 60 s) and use **NOW** to return to the live view.
- Key figures: heart rate, intervals between beats (list and history), signal quality.
- Collapsible cards for a compact view.

**Analysis (rules of thumb, not a diagnosis)**
- Detects very low or high heart rate, pauses of 2 s or more, irregular rhythm, a suspicion of atrial fibrillation, premature beats, alternating pattern (bigeminy) and disturbed signal.
- Does **not** detect: heart defects, heart attack, circulation problems, heart blocks and many other disorders.

**Alarm**
- Technical alarms (electrode off, overload, no signal) and rhythm alarms only after several seconds, to reduce false alarms.
- High-priority notification, sound, vibration, acknowledge (2 min quiet). The sound must be switched on once (ALARM SOUND).
- **Night mode:** alarms stay silent but are saved in the alarm list.
- **Alarm list:** all alarms stay stored (newest first).

**Continuous operation and data**
- Runs as a foreground service with a notification even with the screen off and reconnects by itself after a dropout.
- Recording as CSV (folder `Download/MadWorldEKG`, files of 30 minutes each).
- **Event memory:** press the BOOT button on the ESP32, the app fetches the event (60 s before, up to 2 min after) and saves it.
- **Catch-up:** the device remembers beat intervals and markers even without the phone, the app fetches what is missing after connecting. The time is stored in the ESP32 (firmware V36).
- **History stays stored** (also after restarting the app).
- **Save complete history as one file** (new in 0.27): writes a single file `EKG_Gesamtverlauf.csv` with all beats, markers, alarms and the phone motion. Every save replaces the old file.

**Phone motion**
- The phone's accelerometer and gyroscope are compared with the ECG state (still, walking, moving). The phone is not a body sensor, it only shows the motion of the phone.

**Test field**
- Hidden, for testing only: plays invented fault scenarios and shows whether the system detects them.

**Languages**
- German, English, French, Spanish (Settings > Language). The translations are AI drafts, not checked by professionals. Export files and many log lines stay German.

## State of testing

- The calculation parts have unit tests, they pass.
- Version 0.26 was checked on a device (waveform, alarm, night mode, catch-up, motion, swiping back, English and French).
- **Version 0.27 is new and the "Save complete history as file" button has not yet been checked on a device.**
- Not checked: Spanish on a device, the motion detection thresholds with real walking or driving, real heart data over longer periods.

## Limits

- The alarm is not a replacement for monitoring. It only works while the service runs, the phone has a Bluetooth connection and the manufacturer does not stop the app. A buzzer on the ESP32 would be independent of the phone.
- The APK is signed with the Android debug key (not a Play Store release).
- A single-lead ECG only shows a small part of the picture.

## Build it yourself

Open the folder `android/` in Android Studio (Kotlin, Jetpack Compose, minSdk 29) and build. No additional libraries are needed. The version history is in [`VERSIONEN_Android-App.txt`](VERSIONEN_Android-App.txt) (German).

---

**Mad World Lab 73** – *Think it. Build it. Test it.*
