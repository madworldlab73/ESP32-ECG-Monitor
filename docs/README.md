[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# MadWorld EKG – Web-App (Version V18, Test)

Die Web-App läuft **direkt im Browser, ohne Installation**. Du öffnest die Seite, tippst auf BLUETOOTH und verbindest dich mit dem ESP32 zum Ausprobieren.

**Adresse:** https://madworldlab73.github.io/ESP32-ECG-Monitor/ (erreichbar, sobald GitHub Pages für dieses Repository eingeschaltet ist: Settings > Pages > Branch `main`, Ordner `/docs`)

> ## ⚠️ Wichtig zuerst
> - **Test-App, kein Medizinprodukt.** Nicht zur Diagnose, Überwachung oder Notfallwarnung gedacht.
> - **Keine Warnung heißt nicht, dass alles in Ordnung ist.** Herzfehler und Herzinfarkt erkennt die App nicht.
> - **Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde.**

## So probierst du es aus

1. Bluetooth am Gerät einschalten. Browser **Chrome oder Edge** (Android, Windows, Mac, Linux) benutzen. **Safari und iPhone gehen nicht**, weil sie Web Bluetooth nicht unterstützen.
2. Die Seite öffnen und auf **BLUETOOTH** tippen. `MadWorld-EKG` wählen und koppeln.
3. Oben steht „Gerät: Sketch …“. Die App erwartet **Sketch V34**. Mit der aktuellen Firmware V36 steht dort ein gelber Hinweis „App erwartet V34“. Die Messung läuft trotzdem, die neuen Funktionen von V35 und V36 (Zeit im Gerät, Nachholen) gibt es nur in der Android-App.
4. Quelle wählen: **Kalibrierung** (Chip erzeugt ein Rechtecksignal, 60/min, sicherer Grundzustand), **Simulation** (der Sketch erzeugt ein EKG mit 72/min) oder **Elektroden** (echtes Messen, mit Sicherheitsabfrage, nur mit Batteriebetrieb).
5. Für längere Messungen **ALARMTON** und **BILDSCHIRM** einschalten (hält den Bildschirm an), am besten am Ladegerät.

Es gibt auch einen **Demo-Modus** ohne Gerät, der Testdaten anzeigt.

## Was die Web-App kann

- EKG-Kurve live, Herzfrequenz und Kennzahlen der letzten 60 s.
- Bewertung mit Ampel und Gründen (Faustregeln auf den Schlag-Abständen): sehr niedrige oder hohe Herzfrequenz, Pausen ab 2 s, unregelmäßiger Rhythmus (auch ein Muster wie bei Vorhofflimmern, nur ein Verdacht), vorzeitige Schläge, Wechselfolge (Bigeminus), gestörtes Signal.
- Abstände zwischen den Herzschlägen: Verlauf (Tachogramm), Liste der letzten 14, alle Schläge übereinander an der R-Zacke ausgerichtet.
- Alarm mit Ton und Vibration, Quittieren.
- Aufnahme, Situationsspeicher (BOOT-Taste am Gerät, die Seite holt das Ereignis ab), Liste der Aufnahmen und Ereignisse.
- Systemcheck, Geräteinformationen, Elektroden-Zuordnung, Fehlersuche.
- Testfeld zum Einspielen von Testfällen (nur zum Testen).

## Grenzen: Warum die Messung aufhört, wenn du die Seite schließt

Das ist eine Webseite im Browser, keine echte App. **Schließt du die Seite oder wechselst die App, bricht die Bluetooth-Verbindung ab**, und die Messung läuft nicht im Hintergrund weiter. Geht der Bildschirm aus, kann Android die Seite anhalten: dann stehen Anzeige, Ton, Vibration und Alarm. Der Knopf BILDSCHIRM hält den Bildschirm an.

Für dauerhaftes Messen im Hintergrund, auch bei ausgeschaltetem Bildschirm, brauchst du die **Android-App** (siehe [`android/`](../android/README.md)). Sie läuft als Vordergrunddienst.

## Datenschutz

Die Seite lädt keine Inhalte von anderen Servern nach. Messdaten und Aufnahmen bleiben im Browser auf deinem Gerät. Hinweis: Eine auf GitHub Pages veröffentlichte Seite ist öffentlich abrufbar, es sind aber nur die App-Dateien, keine Messdaten.

## Als App auf den Startbildschirm

Über https lässt sich die Seite in Chrome installieren (Menü mit den drei Punkten > „App installieren“ oder „Zum Startbildschirm hinzufügen“). Sie startet dann im Vollbild und auch ohne Internet. Das ist weiterhin die Web-Seite mit den oben genannten Grenzen.

## Dateien

- `index.html`: die App (alles in einer Datei)
- `manifest.webmanifest`, `sw.js`, `icon-*.png`: für Installation und Offline-Start

---

**Mad World Lab 73** – *Think it. Build it. Test it.*
