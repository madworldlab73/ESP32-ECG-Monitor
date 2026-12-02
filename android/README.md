[🇩🇪 Deutsch](README.md) | [🇬🇧 English](README_EN.md)

# MadWorld EKG – Android-App (Version 0.27)

Android-App für den selbstgebauten EKG-Monitor von Mad World Lab 73 (ESP32 + MAX30003). Sie zeigt das EKG per Bluetooth LE, wertet den Rhythmus aus, alarmiert, zeichnet auf und holt verpasste Daten nach.

> ## ⚠️ Wichtig zuerst
> - **Test-App, kein Medizinprodukt.** Nicht zur Diagnose, Überwachung oder Notfallwarnung gedacht. Herzfehler und Herzinfarkt erkennt sie nicht.
> - **Keine Warnung heißt nicht, dass alles in Ordnung ist.**
> - **Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde.**
> - Die App ist ein Prototyp. Fehler sind möglich.

## Download und Installation

Die fertige App liegt hier: [`releases/MadWorldEKG-0.27.apk`](releases/MadWorldEKG-0.27.apk) (rund 30 MB). Auf der Seite der Datei auf **„Download raw file“** (Pfeil-nach-unten-Symbol) klicken.

1. **Prüfsumme prüfen** (siehe unten), bevor du die Datei installierst.
2. APK aufs Handy bringen und antippen. Android fragt nach der Erlaubnis „Installation aus unbekannten Quellen“. Die App kommt nicht aus dem Play Store, das ist normal. Erlaube es nur für die App, mit der du die Datei öffnest.
3. Android oder Play Protect kann warnen, dass der Entwickler unbekannt ist. Das liegt daran, dass die App mit dem Standard-Entwicklerschlüssel von Android signiert ist (siehe „Grenzen“).
4. Beim ersten Tippen auf BLUETOOTH fragt Android nach Berechtigungen:
   - Android 10 und 11: „Standort“ erlauben und den Standort-Schalter des Handys einschalten (Android braucht ihn zum Bluetooth-Suchen).
   - Android 12 und neuer: „Geräte in der Nähe“. Android 13 und neuer: „Benachrichtigungen“.
5. „Akku-Optimierung aus“ erlauben, sonst beendet der Hersteller die App im Hintergrund.
6. ESP32 einschalten, **zuerst ohne Elektroden**, BLUETOOTH antippen und `MadWorld-EKG` wählen. Der Chip „Gerät: Sketch V36 …“ muss grün sein.

Voraussetzung: Android 10 oder neuer. Passend zur Firmware `firmware/MadWorldLab73_V36/`. Mit älteren Sketches läuft die App weiter, nur ohne die neueren Funktionen (Zeit im Gerät, Nachholen).

## Prüfsumme (SHA-256): ist es die Originaldatei?

Die Prüfsumme der Datei steht in [`releases/SHA256SUMS.txt`](releases/SHA256SUMS.txt) und hier:

```
f6e9045860b6a407c55c00b18289a05b33a09d2c2028abd0e23ae5637e36d619  MadWorldEKG-0.27.apk
```

Prüfen:

- **Windows (PowerShell):** `Get-FileHash .\MadWorldEKG-0.27.apk -Algorithm SHA256`
- **Linux / Mac:** `sha256sum MadWorldEKG-0.27.apk`
- **Android:** mit einer App, die SHA-256 von Dateien berechnet.

Stimmt der angezeigte Wert **Zeichen für Zeichen** mit dem oben überein, ist die Datei dieselbe, die wir hochgeladen haben. Stimmt er nicht, installiere sie nicht.

Ehrlich zur Grenze: Die Prüfsumme beweist, dass die Datei nicht verändert wurde. Sie steht aber am selben Ort wie die Datei. Wer dieses Repository verändern könnte, könnte beides ändern. Für mehr Sicherheit vergleiche den Wert mit einer zweiten Quelle, zum Beispiel unserem YouTube-Kanal, oder baue die App selbst aus dem Quelltext (`android/`). Die Signatur der App benutzt den allgemeinen Android-Debug-Schlüssel (Zertifikat-SHA-256 `2fed9bcb576035faee2fd4c042cd0637098f0f4dea84ffcbf12c959754416ae8`). Den Schlüssel hat jeder Entwickler, die Signatur beweist also **nicht**, dass die App von uns stammt. Nur die Prüfsumme zeigt Gleichheit mit unserer Datei.

## Was die App kann

**Anzeigen**
- EKG-Kurve live, mit Herzschlag-Markierungen, Uhrzeit-Achse und Abständen in Millisekunden. Mit dem Finger zurückwischen (bis 60 s) und mit **JETZT** wieder zur Live-Anzeige.
- Kennzahlen: Herzfrequenz, Abstände zwischen den Schlägen (Liste und Verlauf), Signalgüte.
- Zuklappbare Karten für eine kompakte Ansicht.

**Auswertung (Faustregeln, keine Diagnose)**
- Erkennt sehr niedrige oder hohe Herzfrequenz, Pausen ab 2 s, unregelmäßigen Rhythmus, einen Verdacht auf Vorhofflimmern, vorzeitige Schläge, Wechselfolge (Bigeminus) und gestörtes Signal.
- Erkennt **nicht**: Herzfehler, Herzinfarkt, Durchblutungsstörungen, Herzblöcke und viele andere Störungen.

**Alarm**
- Technische Alarme (Elektrode ab, Übersteuerung, kein Signal) und Rhythmus-Alarme erst nach mehreren Sekunden, damit es weniger Fehlalarme gibt.
- Benachrichtigung mit hoher Priorität, Ton, Vibration, Quittieren (2 min Ruhe). Der Ton muss einmal eingeschaltet werden (ALARMTON).
- **Nachtruhe:** Alarme bleiben still, werden aber in der Alarmliste gespeichert.
- **Alarmliste:** Alle Alarme bleiben gespeichert (neueste zuerst).

**Dauerbetrieb und Daten**
- Läuft als Vordergrunddienst mit Benachrichtigung auch bei ausgeschaltetem Bildschirm und verbindet sich nach einem Abbruch von selbst neu.
- Aufnahme als CSV (Ordner `Download/MadWorldEKG`, Dateien zu je 30 Minuten).
- **Situationsspeicher:** BOOT-Taste am ESP32 drücken, die App holt das Ereignis ab (60 s davor, danach bis zu 2 min) und speichert es.
- **Nachholen:** Das Gerät merkt sich Schlagabstände und Marker auch ohne Handy, die App holt nach dem Verbinden nach, was fehlt. Die Zeit wird im ESP32 gespeichert (Firmware V36).
- **Verlauf bleibt gespeichert** (auch nach App-Neustart).
- **Gesamtverlauf als Datei speichern** (neu in 0.27): schreibt eine einzige Datei `EKG_Gesamtverlauf.csv` mit allen Schlägen, Markern, Alarmen und der Handy-Bewegung. Jedes Speichern ersetzt die alte Datei.

**Handy-Bewegung**
- Beschleunigungs- und Drehsensor des Handys werden mit dem EKG-Zustand verglichen (Ruhe, Gehen, Bewegung). Das Handy ist kein Körpersensor, es zeigt nur die Bewegung des Handys.

**Testfeld**
- Versteckt, nur zum Testen: spielt erfundene Fehlerszenarien ab und zeigt, ob das System sie erkennt.

**Sprachen**
- Deutsch, Englisch, Französisch, Spanisch (Einstellungen > Sprache). Die Übersetzungen sind KI-Entwürfe, nicht von Fachleuten geprüft. Exportdateien und viele Protokollzeilen bleiben deutsch.

## Stand der Prüfung

- Die Rechenteile haben Unit-Tests, die laufen durch.
- Version 0.26 wurde am Gerät geprüft (Kurve, Alarm, Nachtruhe, Nachholen, Bewegung, Zurückwischen, Englisch und Französisch).
- **Version 0.27 ist neu und der Knopf „Gesamtverlauf als Datei speichern“ ist am Gerät noch nicht geprüft.**
- Nicht geprüft: Spanisch am Gerät, Schwellen der Bewegungserkennung bei echtem Gehen oder Autofahren, echte Herzdaten über längere Zeit.

## Grenzen

- Der Alarm ersetzt keine Überwachung. Er funktioniert nur, solange der Dienst läuft, das Handy Bluetooth-Verbindung hat und der Hersteller die App nicht beendet. Ein Summer am ESP32 wäre unabhängig vom Handy.
- Die APK ist mit dem Android-Debug-Schlüssel signiert (kein Play-Store-Release).
- Ein EKG mit einer Ableitung zeigt nur einen kleinen Ausschnitt.

## Selbst bauen

Den Ordner `android/` in Android Studio öffnen (Kotlin, Jetpack Compose, minSdk 29) und bauen. Es sind keine zusätzlichen Bibliotheken nötig. Der Versionsverlauf steht in [`VERSIONEN_Android-App.txt`](VERSIONEN_Android-App.txt) (deutsch).

---

**Mad World Lab 73** – *Think it. Build it. Test it.*
