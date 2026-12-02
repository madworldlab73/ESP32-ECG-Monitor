[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# MadWorld EKG – Web App (version V18, test)

The web app runs **directly in the browser, with no installation**. Open the page, tap BLUETOOTH and connect to the ESP32 to try it out.

**Address:** https://madworldlab73.github.io/ESP32-ECG-Monitor/ (reachable once GitHub Pages is switched on for this repository: Settings > Pages > branch `main`, folder `/docs`)

> ## ⚠️ Important first
> - **Test app, not a medical device.** Not for diagnosis, monitoring or emergency alerts.
> - **No warning does not mean everything is fine.** The app does not detect heart defects or heart attacks.
> - **Do not connect electrodes to people while the electronics are connected to a PC by USB or without proven medical-grade electrical isolation.**

## How to try it

1. Switch on Bluetooth on your device. Use **Chrome or Edge** (Android, Windows, Mac, Linux). **Safari and iPhone do not work** because they do not support Web Bluetooth.
2. Open the page and tap **BLUETOOTH**. Choose `MadWorld-EKG` and pair.
3. At the top it says "Device: Sketch …". The app expects **sketch V34**. With the current firmware V36 a yellow note "App expects V34" appears. Measuring still works; the new functions of V35 and V36 (time stored in the device, catch-up) exist only in the Android app.
4. Choose the source: **Calibration** (the chip generates a square wave, 60/min, safe basic state), **Simulation** (the sketch generates an ECG at 72/min) or **Electrodes** (real measuring, with a safety prompt, battery operation only).
5. For longer measurements switch on **ALARM SOUND** and **SCREEN** (keeps the screen on), ideally while charging.

There is also a **demo mode** without a device that shows test data.

## What the web app can do

- Live ECG waveform, heart rate and key figures of the last 60 s.
- Assessment with a traffic light and reasons (rules of thumb on the beat intervals): very low or high heart rate, pauses of 2 s or more, irregular rhythm (also a pattern like atrial fibrillation, only a suspicion), premature beats, alternating pattern (bigeminy), disturbed signal.
- Intervals between heartbeats: history (tachogram), list of the last 14, all beats overlaid and aligned on the R wave.
- Alarm with sound and vibration, acknowledge.
- Recording, event memory (BOOT button on the device, the page fetches the event), list of recordings and events.
- System check, device information, electrode assignment, troubleshooting.
- Test field for playing back test cases (for testing only).

## Limits: why measuring stops when you close the page

This is a web page in the browser, not a real app. **If you close the page or switch apps, the Bluetooth connection drops**, and measuring does not continue in the background. When the screen goes off, Android may pause the page: display, sound, vibration and alarm then stand still. The SCREEN button keeps the screen on.

For permanent measuring in the background, even with the screen off, you need the **Android app** (see [`android/`](../android/README_EN.md)). It runs as a foreground service.

## Privacy

The page does not load any content from other servers. Measurements and recordings stay in the browser on your device. Note: a page published on GitHub Pages can be opened by anyone, but it contains only the app files, no measurement data.

## As an app on the home screen

Over https the page can be installed in Chrome (three-dot menu > "Install app" or "Add to home screen"). It then starts full screen and also without internet. It is still the web page with the limits listed above.

## Files

- `index.html`: the app (everything in one file)
- `manifest.webmanifest`, `sw.js`, `icon-*.png`: for installation and offline start

---

**Mad World Lab 73** – *Think it. Build it. Test it.*
