#include <Arduino.h>
#include <SPI.h>
#include <math.h>
#include <BLE.h>
#include <Preferences.h>
#include "driver/gpio.h"
#include "esp_timer.h"
#include <protocentral_max30003.h>
#include <Wire.h>

// ==============================================
// MAD WORLD LAB 73
// MAX30003 EKG-MONITOR  V42
// Think it. Build it. Test it.
//
// ----------------------------------------------
// VERSIONSVERLAUF (neueste zuerst; bei jeder Version hier eintragen!)
//  V42  KORREKTUR: INFO-REGISTER DES MAX30003 WIRD NUR AN DEN FESTEN BITS GEPRUEFT.
//            Bei einem zweiten Geraet kam INFO = 0x51306C statt 0x513022; laut Datenblatt (Register 0x0F) sind nur Bit 23-20 (=0101) und
//            Bit 13-12 (=11) fest, die uebrigen Bits undefiniert und koennen je Chip abweichen. Die Pruefung gegen den kompletten Wert
//            hat den Start mit "Registerkonfiguration stimmt nicht" abgebrochen, obwohl alle Konfigurationsregister richtig zurueckkamen.
//            Jetzt: INFO_MASK 0xF03000, verglichen wird nur dieser Teil (beim Start und in der Registerkontrolle). Sonst unveraendert zu V41.
//  V41  NEU: TEMPERATURVERLAUF MIT NICHTLINEARER ZEITACHSE (7 TAGE) UND PLAUSIBILITAETSPRUEFUNG.
//            (1) Vier Speicherstufen statt einer: 10 s (gut 20 min), 1 min (gut 2 h), 10 min (25 h), 1 h (gut 7 Tage); zusammen nur
//                1140 Byte RAM. Nach einem Neustart beginnt der Verlauf neu.
//            (2) Eine Grafik mit nichtlinearer Zeitachse: rechts = jetzt und fein, nach links immer groeber. Abschnitte von rechts:
//                0-10 min, 10-30 min, 30-60 min, 1-6 h, 6-24 h, 1-3 Tage, 3-7 Tage (Breiten 31/20/10/18/18/8/8 von 113 Einheiten).
//                Bildschirm TEMPERATUR zeigt sie klein unter den Zahlen, Bildschirm VERLAUF gross mit Zeitmarken (10m, 1h, 6h, 1T, 7T)
//                und der Temperaturskala links. Mindestens 0,5 Grad Spanne.
//            (3) Ausreisser: Werte ueber 43,0 Grad (kann keine Koerpertemperatur sein) kommen nicht in Verlauf und Min/Max; der
//                Aktuellwert wird mit Warnung "unplausibel" gezeigt (BLE TEMP Flags Bit 2). Nach unten gibt es keine Grenze.
//            (4) Bluetooth: STEUER 8 sendet den Verlauf jetzt stufenweise: Kopf [0x13, Stufe, Anzahl uint16, Sekunden je Platz uint16,
//                Sekunden im laufenden Platz uint16], Daten [0x14, Stufe, Start uint16, Anzahl, Anzahl x int16] (aeltester zuerst,
//                laufender Platz zuletzt), Ende [0x12, Stufenzahl]. Aktuellwert-Paket unveraendert, Flags + Bit 2 = unplausibel.
//            Messung des EKG, Protokoll und die uebrige App-Schnittstelle sind unveraendert gegenueber V40.
//  V40  NEU: TEMPERATUR-LANGZEITVERLAUF UND BLUETOOTH-SCHNITTSTELLE FUER DIE TEMPERATUR.
//            (1) Verlauf: alle 5 Minuten wird der Mittelwert gespeichert, 864 Plaetze = 3 Tage (1728 Byte RAM). Fehlt der
//                Sensor, bleibt der Platz leer, damit die Zeitachse stimmt. Nach einem Neustart beginnt der Verlauf neu.
//            (2) Neuer Bildschirm VERLAUF (nach TEMPERATUR, jetzt 13 Bildschirme): drei Zeilen untereinander, oben die letzten
//                3 Tage, in der Mitte 1 Tag, unten 6 Stunden; rechts ist jeweils "jetzt". Jede Zeile ist einzeln auf ihren
//                Bereich skaliert (mindestens 0,5 Grad Spanne). Oben im Kopf steht die aktuelle Temperatur.
//            (3) Bluetooth: neue Eigenschaft TEMP (7d4b000b-...). Lesen/Melden: 9 Byte [Flags (1 = Sensor da, 2 = Wert gueltig),
//                Adresse, Temperatur, Min, Max (je int16 1/100 Grad, little endian), Platzanzahl (uint16)], 1x pro Sekunde.
//                STEUER 8 = Verlauf senden: Kopf [0x10, Anzahl uint16, Minuten je Platz, Alter des laufenden Platzes in s uint16],
//                dann Pakete [0x11, Start uint16, Anzahl, Anzahl x int16] (aeltester Wert zuerst, laufender Platz zuletzt,
//                -32768 = keine Messung), zum Schluss [0x12, Anzahl uint16].
//            (4) Speicherplatz: der Sketch selbst belegt nur etwa 54 KB, das meiste ist die Bluetooth-Bibliothek. Mit dem Werkzeug
//                "Partition Scheme" auf "Minimal SPIFFS (1.9MB APP with OTA/128KB SPIFFS)" stehen 1,9 MB statt 1,25 MB zur
//                Verfuegung (Einstellungen im NVS bleiben erhalten). Die Auswahl wirkt erst nach einem erneuten Hochladen.
//            Die Messung des EKG, Protokoll und die uebrige App-Schnittstelle sind unveraendert gegenueber V39.
//  V39  NEU: TEMPERATURSENSOR AS6221 (ProtoCentral, I2C) MIT BILDSCHIRM TEMPERATUR AUF DEM DISPLAY.
//            (1) Der Sensor haengt am selben I2C-Bus wie das Display: SDA = GPIO 25, SCL = GPIO 26, 3V3, GND (Adresse 0x48
//                laut Datenblatt, 0x48 bis 0x4B werden gesucht; Display 0x3C, kein Konflikt). Neue Datei Temperatur.h.
//            (2) Neuer Bildschirm TEMPERATUR (zwischen UHR und SPIEL): Temperatur gross (2 Nachkommastellen), Minimum und
//                Maximum seit dem Start und ein Verlauf der letzten gut 5 Minuten (ein Wert alle 5 s). Ohne Sensor steht dort
//                "kein Sensor" mit einem Hinweis. Jetzt 12 Bildschirme; der Rundlauf kennt den neuen Bildschirm
//                (Standard: im Rundlauf, nur wirksam bei neuen Einstellungen).
//            (3) Der Sensor wird 1x pro Sekunde gelesen und nur, wenn gerade kein MAX30003-Interrupt ansteht. Wird er
//                spaeter angesteckt, findet ihn der Sketch innerhalb von 10 s. Alle 30 s eine Zeile im Serial Monitor.
//            (4) NICHT enthalten: Temperatur in der Android-App, in der Web-App und im Rhythmus-Protokoll (kommt spaeter,
//                die BLE-Schnittstelle ist unveraendert gegenueber V38).
//            Das ist die HAUTtemperatur an der Messstelle: keine Fiebermessung, kein Medizinprodukt.
//            Die Messung des EKG, Bluetooth, Protokoll und App-Schnittstelle sind unveraendert gegenueber V38.
//            Stand: kompiliert, am Geraet noch nicht getestet (Sensor noch nicht angeloetet).
//  V38  NEU: START MIT ELEKTRODEN (LIVE), UEBERLAGERUNG DER SCHLAEGE, PULSIERENDES HERZ, VERLAUF DER ABSTAENDE,
//            STATISTIK UND REAKTIONSSPIEL AUF DEM DISPLAY. Wuensche von Paul nach dem ersten Test von V37.
//            (1) START-QUELLE: Das Geraet startet jetzt immer in der Betriebsart ELEKTRODEN (Live-Messung), nicht mehr in der
//                Kalibrierung. Einstellbar unter EINSTELLUNGEN "Start-Quelle" (Elektroden/Kalibrierung), im Flash
//                gespeichert. ACHTUNG: Bisher (seit V25) war der Start in der Kalibrierung der sichere Grundzustand und die
//                Betriebsart Elektroden wurde nur nach Rueckfrage in der App eingeschaltet. Jetzt ist der Eingang beim Start
//                offen fuer die Elektroden. Beim Start steht fuer 2,5 s auf dem Display: "Keine Elektroden am Koerper mit USB!".
//            (2) NEUER BILDSCHIRM UEBERLAGERT: die letzten 8 Herzschlaege uebereinander, an der R-Zacke ausgerichtet
//                (wie in der Web-App), der neueste dicker, R-Zacke immer nach oben, Hoehe passt sich an.
//            (3) HERZ-BILDSCHIRM: das Herz (gefuellt, Herzform bleibt) wird mit jedem Schlag groesser und dann sanft wieder
//                kleiner (Masstab 1,0 bis 1,5); ohne Signal nur der Umriss. Unten rechts die Uhrzeit, wenn bekannt.
//            (4) BILDSCHIRM ABSTAENDE: statt der Liste jetzt der Verlauf der Abstaende (Tachogramm) der letzten bis zu
//                100 Schlaege; oben steht das Maximum, unten das Minimum (in ms), die Hoehe passt sich selbst an.
//            (5) NEUER BILDSCHIRM STATISTIK: Mittel, Minimum/Maximum der Frequenz, Abstaende (RR), SDNN, RMSSD, Anzahl.
//                Das sind nur Rechenwerte der letzten Schlaege, keine Diagnose.
//            (6) NEUER BILDSCHIRM SPIEL (Untermenue): lang druecken startet das Reaktionsspiel. Ein Ball faellt von links
//                oben in einer Kurve zum Punkt unten in der Mitte (1,5 s). Druecke genau, wenn er den Punkt erreicht.
//                Es zeigt die Abweichung in ms (minus zu frueh, plus zu spaet), den besten Wert und den Schnitt.
//                Im Spiel zaehlt jeder Druck sofort (Zeitpunkt der Flanke); lang halten beendet das Spiel. Die Anzeige
//                braucht etwa 30 bis 60 ms, die Abweichung ist die Zeit zwischen Druck und rechnerischem Aufprall.
//            (7) Aufnahme laeuft: blinkender Punkt in der Kopfzeile. Rundlauf kennt jetzt 11 Bildschirme.
//            Die Messung, Bluetooth, Protokoll und App-Schnittstelle sind unveraendert gegenueber V37.
//            Stand: kompiliert, am Geraet noch nicht getestet.
//  V37  NEU: OLED-DISPLAY MIT MEHREREN BILDSCHIRMEN UND BEDIENUNG MIT DER EINEN TASTE (BOOT).
//            Wunsch von Paul: 1,3-Zoll-OLED (I2C, SH1106, 128 x 64) am ESP32, mehrere Anzeigearten, nur die
//            BOOT-Taste zum Bedienen. Neue Dateien im Sketch-Ordner: Oled.h (Treiber ohne Fremdbibliothek,
//            5x7-Schrift, seitenweise Uebertragung, damit die Messung nie lange blockiert) und Anzeige.h
//            (Bildschirme, Tastenerkennung, Einstellungen).
//            ANSCHLUSS: VCC an 3V3, GND an GND, SCK (= SCL) an D26 (GPIO 26), SDA an D25 (GPIO 25).
//            Nicht D21/D22: D21 ist auf Pauls Board mit D19 (MISO) verbunden, das wuerde die Messung stoeren.
//            TASTE: 1x kurz = naechster Bildschirm (in den Einstellungen: Wert aendern); 2x kurz = zurueck
//            (in den Einstellungen: fertig, speichern); lang (0,7 s) = Bildschirm auswaehlen, Einstellungen oeffnen
//            (dort: naechster Punkt); 3x kurz = Aufnahme starten (Situationsspeicher wie bisher die BOOT-Taste).
//            Ohne Display (nicht gefunden) bleibt es wie bisher: jeder Druck loest den Situationsspeicher aus.
//            BILDSCHIRME: HERZ (Frequenz gross, Herz blinkt, Meldung), KURVE (EKG live, Fenster 1/2/4 s, Schlagmarken),
//            ABSTAENDE (letzte 6 mit Balken), STATUS, ZAEHLER (Auffaelligkeiten seit Start), UHR (Zeit von der App,
//            Zeitzone einstellbar), HILFE, EINSTELLUNGEN.
//            EINSTELLUNGEN (im Flash gespeichert): Display aus nach (immer an, 15 s, 30 s, 1 min, 5 min), Rundlauf
//            (aus = nur ein Bildschirm, 5 s, 10 s, 30 s; je Bildschirm waehlbar, ob er im Rundlauf ist), Helligkeit,
//            Drehen um 180 Grad, Beim Start (zuletzt/Herz), Alarm weckt das Display, Sprache (Deutsch/English),
//            Displaychip (SH1106/SSD1306), Werkseinstellung. Bei PAUSE, ZU SCHNELL, ZU LANGSAM, ELEKTRODE AB,
//            UEBERSTEUERT schaltet sich ein ausgeschaltetes Display wieder ein (abschaltbar).
//            Die Messung, Bluetooth, Protokoll und App-Schnittstelle sind unveraendert gegenueber V36.
//            Hinweis: Das Display ist nur eine Anzeige, keine Diagnose. Keine Meldung heisst nicht, dass alles in Ordnung ist.
//            Stand: kompiliert, am Geraet noch nicht getestet.
//  V36  NEU: DATUM UND UHRZEIT, FEST IM FLASH (NVS) GESICHERT.
//            Wunsch von Paul: Das Geraet soll Datum und Uhrzeit rudimentaer kennen und behalten.
//            Das Geraet hat keine Batterie-Uhr. Deshalb: Die App schickt beim Verbinden die Handy-Zeit
//            (STEUER-Eigenschaft unveraendert; neue Eigenschaft TIME ...000A: Schreiben = 4 Byte
//            Unix-Sekunden, little endian). Das Geraet laeuft damit weiter (millis) und schreibt die Zeit
//            alle 10 Minuten in den Flash (NVS, Namensraum "mwekg", Schluessel "t"). Nach einem Neustart
//            laedt es die zuletzt gesicherte Zeit (Zustand 1 = ungefaehr, hinkt um die Ausfallzeit
//            nach) und merkt sich sie als "zuletzt aktiv vor dem Neustart". Zaehler der Neustarts im Flash.
//            TIME Lesen (11 Byte): Zeit u32, Zustand u8 (0 unbekannt, 1 aus Flash, 2 von der App gesetzt),
//            Zeit vor dem Neustart u32, Neustartzaehler u16.
//            Rest unveraendert gegenueber V35 (Rhythmus-Protokoll, Marker, Auto-Ereignisse).
//  V35  NEU: RHYTHMUS-PROTOKOLL, MARKER, EREIGNISSE VOM GERAET, NACHHOLEN BEIM VERBINDEN.
//            Wunsch von Paul: Das Geraet merkt sich auch ohne Handy, was passiert, und die App holt es
//            nach dem Wiederverbinden nach. Aufbau:
//            (1) Rhythmus-Protokoll: jeder Schlagabstand als 1 Byte (Samples, 7.8 ms genau; ab 255
//                Samples = 2 s Lueckensatz mit 3 Byte; Satz 255,0,0 = Unterbrechung, z. B. nach
//                Quellenwechsel). 20480 Byte Ring = etwa 3 Stunden bei 90/min. Zaehler seit dem
//                Start (rlogWritten), aeltester gueltiger Satz (rlogFirstOff).
//            (2) Marker (bis 64 gemerkt): PAUSE (2 s ohne Schlag), PREM (vorzeitiger Schlag, kurz
//                dann lang), TACHY (ueber 120/min seit 10 s), BRADY (unter 40/min seit 10 s),
//                LEADOFF (Elektrode ab), NOISE (uebersteuert), BUTTON (BOOT-Taste). Je Marker die
//                Sample-Nummer, damit die App die Uhrzeit ausrechnen kann.
//            (3) Auto-Ereignis: bei PAUSE, TACHY, BRADY oder 3 vorzeitigen Schlaegen in 60 s legt
//                das Geraet wie bei der BOOT-Taste ein Ereignis an (60 s Vorlauf + 30 s danach),
//                mit der Art im Zustand (EVT). Es ueberschreibt nie ein noch nicht abgeholtes
//                Ereignis und wartet je Art 2 min.
//            (4) Neue Bluetooth-Eigenschaft LOG (...0009): Lesen liefert 20 Byte (Start-Kennung,
//                Bytezaehler, aeltester Offset, Nummer des letzten Schlags, aktuelle Sample-
//                Nummer, Markerzahl). STEUER 6 (+ Offset, 4 Byte) sendet Protokoll ab Offset,
//                danach alle Marker, dann den Abschluss; STEUER 7 bricht ab. Pakete: Art 0 =
//                Protokollbytes, Art 1 = Marker, Art 2 = Ende mit Nummer des letzten Schlags und
//                aktueller Sample-Nummer zum Zeitpunkt des Abrufs.
//            (5) EVT hat jetzt 17 Byte: zusaetzlich Art des Ereignisses und Start-Sample-Nummer.
//            (6) Beim Start steht im Serial Monitor die Partitionstabelle (fuer die Entscheidung
//                ueber Speicher im Flash).
//            Speicher: Protokoll 20 KB und Marker 0.8 KB sind fest reserviert (der freie Heap beim
//            Verbinden sinkt dadurch auf etwa 75 KB); der Ereignisspeicher wird weiter erst beim
//            ersten Ereignis geholt. Beim Verbinden steht der Heap im Serial Monitor.
//            Stand: nicht am Geraet getestet.
//  V34  NEU: Fehlerbehebung Absturz beim Verbinden. Mit V33 war der ESP32 sichtbar, stuerzte
//            aber beim Verbinden ab (Serial Monitor: "assert failed: host_recv_pkt_cb
//            hci_hal_h4.c:656", danach Neustart). V30 bis V31 liefen. Wahrscheinliche Ursache
//            (nicht bestaetigt): V32 holte beim Start 77 KB Heap fuer den Ereignisspeicher,
//            es blieben vor dem Bluetooth-Start etwa 122 KB frei (Startmeldung); der
//            Bluetooth-Stack braucht beim Verbinden viel Heap, und ein Speichermangel dort
//            fuehrt zu genau diesem Absturz. Neu: Der Ereignisspeicher wird NICHT mehr beim
//            Start, sondern erst beim ersten Tastendruck geholt, nur wenn danach noch 45 KB
//            Heap fuer Bluetooth frei bleiben, und ist kleiner: bis 180 s je Ereignis
//            (60 s Vorlauf + bis 120 s danach, 46 KB), sonst 120 s (31 KB). Beim Verbinden
//            steht jetzt "BLE: Heap frei beim Verbinden: ..." im Serial Monitor.
//            Stand: nicht kompiliert, nicht am Geraet getestet.
//  V33  NEU: Fehlerbehebung Bluetooth. Mit V32 verband sich die App nicht mehr. Ursache (aus
//            dem Quelltext der Bluetooth-Bibliothek, noch nicht am Geraet bestaetigt):
//            server.createService(uuid) reserviert standardmaessig nur 15 Handles. V31 brauchte
//            14 (Dienst 1 + EKG 3 + BEAT 3 + STATUS 3 + STEUER 2 + INFO 2), V32 mit den zwei
//            neuen Eigenschaften EVT (3) und EVD (3) braucht 20, also zu viele. Jetzt werden 30
//            Handles reserviert (createService(SVC_UUID, 34)). Sonst unveraendert gegenueber V32.
//            Stand: nicht kompiliert, nicht am Geraet getestet.
//  V32  NEU: SITUATIONSSPEICHER. Wunsch von Paul: Die zweite Taste am ESP32 (BOOT, GPIO 0, nicht
//            die Reset-Taste) speichert eine Situation: die letzten 60 s VOR dem ersten
//            Druck (laufender Vorpuffer) und weiter bis 60 s NACH dem letzten Druck. Jeder
//            weitere Druck verlaengert die Aufnahme wieder um 60 s ab diesem Druck, hoechstens
//            300 s je Ereignis. Die blaue LED leuchtet beim Druck 250 ms voll auf.
//            Speicher: Vorpuffer 7680 Werte (15 KB, feste Reservierung), Ereignis bis 38400
//            Werte (77 KB, wird beim Start vom Heap geholt; schlaegt das fehl, steht das im
//            Serial Monitor und die Funktion bleibt aus). Je Wert 16 Bit: Messwert auf
//            +-16383 Counts begrenzt (EKG normal etwa +-3000; groessere Stoerausschlaege
//            werden abgeschnitten) plus Schlagmarke im obersten Bit. Es wird nur das
//            LETZTE Ereignis gehalten, es geht beim Ausschalten verloren (nur RAM).
//            Uebertragung per Bluetooth: neue Eigenschaften EVT (...0007, Lesen/Melden,
//            12 Byte: Zustand 0 leer 1 nimmt auf 2 fertig, Tastendruecke, Ereignis-Nr.,
//            Laenge, Vorlauf) und EVD (...0008, Melden, 19 Byte: Index, Anzahl, bis 7 Werte).
//            Steuerung ueber STEUER (...0005): 3 = Ereignis senden (optional ab Index, 4 Byte),
//            4 = Senden abbrechen, 5 = Ereignis uebernommen (Speicher frei). Fehlende Pakete
//            kann die App ab einem Index neu anfordern.
//            Stand: nicht kompiliert, nicht am Geraet getestet. Alles andere wie V31.
//  V31  NEU: Der Sketch meldet seine Version per Bluetooth. Wunsch von Paul: die App soll nicht
//            nur zeigen, fuer welchen Sketch sie gebaut ist, sondern welcher WIRKLICH auf dem
//            verbundenen Geraet laeuft. Dazu gibt es eine neue Eigenschaft INFO (UUID
//            7d4b0006-5e6f-4a3b-9c1d-2f4e6a8b0c01, nur Lesen) mit dem Text "V31 <Kompilierdatum>"
//            (zum Beispiel "V31 Dec  1 2026", 15 Zeichen). Das Datum stammt aus dem Compiler
//            (__DATE__), zeigt also, WANN dieser Stand kompiliert wurde. Im Serial Monitor
//            steht beim Start zusaetzlich "Kompiliert: <Datum> <Uhrzeit>". Aeltere Sketche
//            (bis V30) haben diese Eigenschaft nicht; die App zeigt dann "aelter als V31".
//            Sonst ist alles wie V30 (LED zeigt die EKG-Kurve, Erkennung V29).
//            Stand: nicht kompiliert, nicht am Geraet getestet.
//  V30  NEU: Die blaue LED (GPIO 2) zeigt die EKG-Kurve. Wunsch von Paul: nicht nur ein Blinken
//            je Herzschlag, sondern die Welle selbst, synchron und mit Intensitaet. Umsetzung:
//            bei JEDEM Sample (128 Hz) wird die Helligkeit der LED per PWM (8 Bit) aus dem
//            Signal berechnet: Abweichung von der Grundlinie (Mittel der letzten ca. 1 s),
//            geteilt durch eine selbstnachfuehrende Skala (Maximum der letzten ca. 4 s,
//            mindestens 800 Counts, hoechstens 6000), dann Wurzel (damit auch P- und T-Welle
//            sichtbar sind). Die R-Zacke ist am hellsten (voll), T-Welle etwa halb, P-Welle
//            schwach. Negative Ausschlaege (S-Zacke) kann eine LED nicht zeigen (dunkel).
//            Gilt in Kalibrierung (Rechteck: an/aus), Simulation und Elektroden. Fliessen
//            keine Samples (Start, Umschalten), atmet die LED wie bisher; im
//            Zuordnungstest bleibt es beim alten Verhalten. Nur Ausgabe: die Erkennung, der
//            Datenstrom und alles andere sind unveraendert gegenueber V29.
//            Mit LED_WAVE 0 am Anfang laesst sich das abschalten.
//            Die Helligkeit wurde in Python mit Pauls echten Aufnahmen (13:46, 14:34, 15:08)
//            nachgerechnet (Helligkeit 0..255): R-Zacke Median 255, T-Welle Median 160 bis 173,
//            P-Welle Median 75 bis 111, Mittelwert ueber alles 42 bis 47. Nach einem
//            Stoerausschlag kann die Skala einige Sekunden zu gross sein (R-Zacken dann
//            dunkler, bis sie in ca. 4 s wieder auf 800 Counts zurueckgeht).
//            Stand: nicht kompiliert, nicht am Geraet getestet. Die LED ist wie bisher an
//            GPIO 2 (analogWrite, 8 Bit); die Platine hat dafuer einen Vorwiderstand.
//  V29  NEU: Paar-Filter gegen falsche Marker. Grund (Test an der MIT-BIH Arrhythmia Database,
//            44 Aufnahmen, 100369 Schlaege, umgerechnet auf 128 Hz und Chip-Einheiten, Erkennung
//            als Python-Nachbau): V28 fand 99.72 % der Schlaege, setzte aber 3759 falsche Marker
//            (PPV 96.4 %), meist die P-Welle kurz VOR einem Schlag oder die T-Welle danach.
//            Neu: Liegen zwei Gipfel weniger als 350 ms (45 Samples) auseinander und ist der
//            kleinere kleiner als 70 % des groesseren, zaehlt nur der groessere. Dazu wird ein
//            Schlag erst gemeldet, wenn 61 Samples (ca. 0.48 s) vergangen sind (er wird also
//            ca. 0.5 s spaeter gemeldet; die Marke sitzt trotzdem an der richtigen Stelle).
//            Ergebnis im Nachbau: falsche Marker 3759 -> 1142 (PPV 98.9 %), verpasste 282 -> 398
//            (Treffer 99.60 %), vorzeitige Kammerschlaege (V) als Schlag erkannt 99.43 % -> 98.65 %.
//            An Pauls eigenen Aufnahmen vom 2026-12-01 (13:46, 13:59) nachgerechnet: unveraendert
//            (vorzeitige Schlaege mit Abstand ab 461 ms bleiben erhalten).
//            Bekannt: Die schwierigsten Aufnahmen (108, 207, 228) haben weiter viele falsche Marker.
//            Stand: nicht kompiliert, nicht am Geraet getestet. Alles andere wie V28.
//  V28  NEU: T-Wellen-Filter. Grund (Aufnahme vom 2026-12-01 11:06, 134 s Elektroden, CSV mit
//            den Schlagmarkierungen des Geraets): V27 erkannte alle echten Schlaege, setzte
//            aber 16 zusaetzliche falsche Marker (8 %), meist 200 bis 290 ms nach einem
//            Schlag, also auf dem steilen Abfall der T-Welle oder doppelt auf einem
//            breiten Schlag. Folge: Herzfrequenz-Spitzen bis 240/min, Bewertung
//            AUFFAELLIG bis SCHLECHT, obwohl der Rhythmus ruhig war (ca. 82/min).
//            Neu: Ein Gipfel, der weniger als 398 ms (51 Samples) nach dem letzten
//            Schlag liegt UND kleiner als 50 % des letzten Gipfels ist, zaehlt nicht
//            (DET_TWAVE_SAMPLES, DET_TWAVE_RATIO). Echte vorzeitige Schlaege aus der
//            Aufnahme von 10:46 (Abstand ab 469 ms) bleiben unberuehrt. Nachgerechnet
//            in Python an beiden Aufnahmen: 11:06: 198 -> 178 Schlaege, kuerzester
//            Abstand 461 ms, Herzfrequenz 81.8/min; 10:46: unveraendert 121 Schlaege.
//            Grenze: sehr schnelle Folgen unter 400 ms (Herzfrequenz ueber ca. 150) mit
//            kleineren Folgeschlaegen koennten ausgelassen werden.
//            Stand: nicht kompiliert, nicht am Geraet getestet. Alles andere wie V27.
//  V27  NEU: Schwelle der Schlagerkennung je Betriebsart. Grund (V26 am Geraet, Seriell und
//            App-CSV vom 2026-12-01): V26 erkannte das EKG richtig (alle Schlaege markiert,
//            auch der vorzeitige), zaehlte das Kalibriersignal aber doppelt (109.7/min statt
//            60/min). Ursache: nach der fallenden Flanke des Rechtecks steigt das Signal
//            (Hochpass) wieder an; dieses Integral ist 8.5 % des Integrals der steigenden
//            Flanke und lag ueber der 6-%-Schwelle. Neu: Elektroden 6 % (unveraendert),
//            Kalibrierung/Simulation 30 % (DET_FRAC_ART). Nachgerechnet an der echten
//            Kalibrierung: Flanke 100 %, Nachlauf 8.5 % -> nur noch 1 Schlag pro Sekunde.
//            Stand: nicht kompiliert, nicht am Geraet getestet. Alles andere wie V26.
//  V26  NEU: Neue Schlagerkennung. Grund (Messung vom 2026-12-01, 44 s echtes EKG
//            als CSV aus der App): das Signal war sauber (P, QRS, T, ca. 80/min), aber
//            das Geraet meldete NULL Schlaege. Ursache: Die Lernphase der alten
//            Erkennung (2 s nach dem Umschalten) fand bei noch nicht angelegten Elektroden
//            riesiges Rauschen (offene Eingaenge) und setzte die Schwelle ca. 1000x zu
//            hoch; sie sank nur, wenn schon ein Schlag erkannt war (Henne-Ei) -> nie.
//            Neu: Schwelle laufend aus dem MEDIAN der Maxima der letzten 4 Sekunden
//            (je 1 s ein Maximum), Schwelle = 6 % davon, mindestens 20000. Dadurch
//            erholt sich die Erkennung ca. 4 s nach dem Anlegen der Elektroden von selbst,
//            einzelne Stoerspitzen zaehlen nicht, und breite vorzeitige Schlaege
//            (Integral nur ca. 10 % eines normalen QRS) werden ebenfalls erkannt, die
//            T-Wellen (ca. 1 %) nicht. Geprueft in einer Python-Simulation mit deinen
//            echten QRS-/Extrasystolen-Werten: alte Erkennung 0 Schlaege nach offenen
//            Eingaengen, neue erkennt alle (auch die breiten vorzeitigen).
//            Bekannt: Bei offenen Eingaengen erkennt sie Rauschen als "Schlaege"
//            (ca. 3/s); das faellt in der App als Herzfrequenz weit ueber 120 auf.
//            Alles andere unveraendert gegenueber V25.
//            Stand: nicht kompiliert, nicht am Geraet getestet.
//  V25  NEU: Normalstart fuer den Batteriebetrieb. START_MODE 0 (Start immer in
//            Kalibrierung, Eingangsschalter offen = sicherer Zustand); die
//            Betriebsart Elektroden wird NUR per Tablet-App eingeschaltet (App
//            V3 fragt vorher nach). Lead-Off-Strom im Elektroden-Modus jetzt
//            100 nA (GEN=0x081517), weil der Zuordnungstest mit 100 nA die
//            Lead-Off-Bits sauber ausloeste, mit 10 nA nie. Zuordnungstest bleibt
//            im Code (START_MODE 3 fuer Wiederholung).
//            Elektroden: gruen = LA (ECGP, links unter Schluesselbein),
//            gelb = RA (ECGN, rechts unter Schluesselbein), rot = RL (Referenz,
//            rechter Unterbauch). Alarme "Elektrode ab", "kein Herzschlag",
//            "uebersteuert" erscheinen in der App.
//            Bekannte Luecke: Elektrodenabfall-Alarm war im Leerlauf nicht
//            zuverlaessig (13/96 Lesungen), "kein Herzschlag" (5 s) dient als
//            zweite Absicherung. Nicht fuer medizinische Zwecke.
//            Stand: nicht kompiliert, nicht getestet.
//  V24  NEU: Zuordnungstest v2 (aus V23-Messung: Lead-Off-Bits blieben immer 0,
//            Zugrichtungswechsel erzeugte selbst Stoerausschlaege). Aenderungen:
//            * kein Zugrichtungswechsel mehr (IPOL fest 0)
//            * Lead-Off-Strom 100 nA statt 10 nA (nur Modus 3: GEN=0x081517)
//            * misst je Fenster den groessten positiven/negativen SPRUNG im
//              Signal (erdete Leitung am ECGP gibt negativen, am ECGN positiven
//              Sprung, RL keinen) und die Lead-Off-Bits
//            * Zusammenfassung nach jedem Fenster und AUSWERTUNG am Zyklusende
//            Zeitplan (Zyklus 110 s, LED wie gehabt):
//              0..20 s    Grundzustand, alle Leitungen offen (LED blinkt)
//              20..40 s   FENSTER 1: Leitung 1 mit GND verbinden (LED an)
//              40..50 s   loslassen (LED aus)
//              50..70 s   FENSTER 2: Leitung 2 mit GND verbinden (LED an)
//              70..80 s   loslassen
//              80..100 s  FENSTER 3: Leitung 3 mit GND verbinden (LED an)
//              100..110 s loslassen, danach beginnt der naechste Zyklus
//            Erden = Druckknopf mit dem GND-Pin des ESP32 verbinden, NICHT mit
//            dem Koerper. Besser: Kabelbruecke EINMAL fest stecken, dann an den
//            Druckknopf halten und fest 20 s halten. Nichts am Koerper!
//            ERGEBNIS (Messung 2026-12-01, ein Zyklus, 100 nA, IPOL=0):
//              gelb  geerdet: PH=1 + NL=1 (74/80 Messungen) -> ECGN (negativer Eingang)
//              gruen geerdet: PL=1 + NL=1 (65/80)           -> ECGP (positiver Eingang)
//              rot   geerdet: alle Bits 0, Signal konstant   -> RL (Referenz)
//              Hersteller: ECGP = LA (Lead I positiv), ECGN = RA. Also: gruen = LA
//              (linker Arm), gelb = RA (rechter Arm), rot = RL (rechter Unterbauch).
//              Die automatische "AUSWERTUNG" des Sketches lag falsch (Sprung-
//              Schwelle wegen riesigem Grundrauschen der offenen Eingaenge); die
//              Lead-Off-Bits sind das taugliche Kriterium. Bei ALLEN Leitungen offen
//              meldete der Chip nur in 13 von 96 Lesungen PH -> Elektrodenabfall-
//              Alarm im Leerlauf noch nicht zuverlaessig.
//            Stand: Test am Board gelaufen, Auswertung manuell.
//  V23  NEU: Zuordnungstest der drei Elektrodenleitungen (START_MODE 3, startet
//            von selbst nach dem Einschalten, ohne App). Der Chip wird im
//            Elektroden-Modus betrieben, die Zugrichtung des Lead-Off-Stroms
//            (IPOL) wechselt alle 2 s. Alle 250 ms steht eine Zeile "D ..." mit
//            STATUS-Bits PH/PL/NH/NL im Serial Monitor. Zeitplan (Zyklus 90 s):
//              0..15 s    Grundzustand, alle Leitungen offen (LED blinkt)
//              15..30 s   FENSTER 1: Leitung 1 mit GND verbinden (LED an)
//              30..40 s   loslassen (LED aus)
//              40..55 s   FENSTER 2: Leitung 2 mit GND verbinden (LED an)
//              55..65 s   loslassen
//              65..80 s   FENSTER 3: Leitung 3 mit GND verbinden (LED an)
//              80..90 s   loslassen, danach beginnt der naechste Zyklus
//            Erden = Druckknopf der Leitung mit dem GND-Pin des ESP32 verbinden
//            (Kabelbruecke), NICHT mit dem Koerper. Nichts am Koerper anschliessen!
//            Auswertung: ECGP aendert PH/PL, ECGN aendert NH/NL, RL aendert
//            nichts. Fuer den Normalbetrieb START_MODE auf 0 setzen.
//            Stand: nicht kompiliert, nicht getestet.
//  V22  NEU: Betriebsart Elektroden (Steuerwert 2 per Bluetooth) nach Datenblatt:
//            CNFG_EMUX=0x000000 (Eingangsschalter zu, keine Kalibrierung),
//            CNFG_CAL=0x004800 (EN_VCAL=0), CNFG_GEN=0x081217 (ECG an,
//            DC-Elektrodenabfall-Erkennung 10 nA / +-300 mV, Bias 100 MOhm).
//            Beim Umschalten werden zuerst die Eingangsschalter geoeffnet.
//            Elektrodenabfall (STATUS-Bit DCLOFFINT, 4x pro Sekunde),
//            "kein Signal" (5 s ohne R-Zacke) und Uebersteuerung als Alarm im
//            Status. Detektor in Elektroden-Modus polaritaetsunabhaengig,
//            Schwelle faellt langsam ab, wenn lange kein Schlag kommt.
//            Steuerwerte: 0 = Kalibrierung, 1 = Simulation, 2 = Elektroden.
//            Stand: nicht kompiliert, nicht getestet. NUR mit Simulator oder
//            Widerstandsnetz pruefen, nicht am Menschen (USB, keine Isolation).
//  V21  NEU: BLE-Fehler behoben: die Eigenschaften EKG und BEAT waren in V19/V20
//            nur Notify, aber mit Lese-Berechtigung angelegt. Die Bibliothek
//            (Core 4.0.0) lehnt das ab, das Tablet fand den Dienst, aber keine
//            Eigenschaft ("No Characteristics matching UUID ...0002"). Jetzt
//            Read|Notify wie in den Beispielen. Zusaetzlich wird beim Start
//            geprueft und gemeldet, ob alle 4 Eigenschaften angelegt wurden.
//            Stand: nicht kompiliert, nicht getestet.
//  V20  NEU: Funkstoerungen abfangen. V19 (BLE ohne Client) war noch teilweise
//            gestoert (ein 10-s-Fenster mit 152 /s und Spanne 68000, zwei
//            saubere). Aenderungen: Stoerwerte (Sprung > 40000 Counts) werden
//            durch den letzten guten Wert ersetzt und gezaehlt (zaehlt in der
//            Ampel als Datenfehler), max. 10 FIFO-Lesungen je Auslesung,
//            BLE-Werbeintervall 1000 ms, Sendeleistung -12 dBm.
//            Das ist nur ein Pflaster: eigentliche Abhilfe ist kurze, entkoppelte
//            SPI-Verkabelung weg von der Antenne. Stand: nicht kompiliert,
//            nicht getestet.
//  V19  NEU: Bluetooth LE statt WLAN/Webserver (WLAN stoerte die Messung:
//            V16/V18 verfaelschte Daten, V17 ohne WLAN sauber). BLE-Dienst mit
//            EKG-Samples (Notify), R-Zacken, Status, Steuerung (Quelle
//            Chip/Simulation). Anzeige per Web-Bluetooth-Seite EKG_App.html
//            (Android-Chrome). Sendeleistung -3 dBm. WLAN-Code entfernt.
//            Stand: nicht kompiliert, nicht getestet.
//  V18  wie V17, WLAN an mit 5 dBm: Stoerung blieb -> WLAN-Funk ist Ursache.
//  V17  wie V16, WLAN aus: sauber (128,000 /s, +-2800, 60/min).
//  V16  Statusseite im Browser; Messung mit WLAN verfaelscht (Daten kaputt).
//  V15  R-Zacken-Erkennung + Herzfrequenz, Simulation, WLAN-Live-Kurve.
//  V14  schlanke Produktivbasis, Auslesen nach INT2-Flanke (128,000 /s).
//  V13  Diagnose: INT2 korrekt (Typ 1, EFIT=0), 2-ms-Polling verliert ~1,3 %.
//  V12  Diagnose INT2/Abtastrate (Phasen A/B).
// ----------------------------------------------
//
// Sicherheit: keine Elektroden an Menschen, solange die Elektronik ueber USB
// am PC haengt oder keine geeignete medizinische Isolation nachgewiesen ist!
// ==============================================

// ---------- Pins (ESP32-WROOM-32) ----------
#define ECG_CS     5
#define ECG_SCK    18
#define ECG_MISO   19
#define ECG_MOSI   23
#define ECG_INT2   17
#define LED_PIN    2
#define LED_WAVE   1        // V30: 1 = LED zeigt die EKG-Kurve, 0 = wie bisher atmen

// ---------- Bluetooth ----------
#define START_MODE  0      // 0 = Kalibrierung (normal), 3 = Zuordnungstest der Elektrodenleitungen
#define BLE_TX_DBM  -12    // Sendeleistung (-12 ... +9 dBm); klein halten, Tablet steht nah

// ---------- MAX30003 Register ----------
#define REG_STATUS     0x01
#define REG_EN_INT     0x02
#define REG_EN_INT2    0x03
#define REG_MNGR_INT   0x04
#define REG_SYNCH      0x09
#define REG_FIFO_RST   0x0A
#define REG_INFO       0x0F
#define REG_CNFG_GEN   0x10
#define REG_CNFG_CAL   0x12
#define REG_CNFG_EMUX  0x14
#define REG_CNFG_ECG   0x15
#define REG_CNFG_RTOR1 0x1D
#define REG_ECG_FIFO   0x21

// ---------- Bewaehrte Werte ----------
#define CAL_CONFIG    0x604800UL
#define EMUX_CONFIG   0x3B0000UL
#define ECG_CONFIG    0x805000UL
#define EN_INT_VALUE  0x000003UL
#define INFO_EXPECTED 0x513022UL
#define INFO_MASK     0xF03000UL   // nur die festen Bits von INFO pruefen (Datenblatt): Bit 23-20 = 0101, Bit 13-12 = 11

// INT2B: Push-Pull (Typ 1), nur EINT, Schwelle 1 Sample (EFIT=0)
#define INT2_TYPE     1
#define EN_EINT_BIT   0x800000UL
#define EN2_VALUE     (EN_EINT_BIT | INT2_TYPE)
#define EFIT_MASK     0xF80000UL

#define STATUS_EOVF   0x400000UL
#define STATUS_DCLOFF 0x100000UL    // DCLOFFINT: Elektrodenabfall (Datenblatt Tab. 8, Bit 20)

// Elektroden-Modus (Datenblatt MAX30003):
//  EMUX: POL=0, OPENP=OPENN=0 (Eingaenge verbunden), CALP/N_SEL=00 (keine Kalibrierung)
//  CAL : EN_VCAL=0 (Kalibrierquelle aus), Rest Standard (FCAL=100, FIFTY=1)
//  GEN : EN_ECG=1, EN_DCLOFF=01, IPOL=0, IMAG=101 (100 nA), VTH=00 (VMID +-300 mV),
//        EN_RBIAS=01, RBIASV=01 (100 MOhm), RBIASP=1, RBIASN=1
#define ELEC_EMUX     0x000000UL
#define ELEC_CAL      0x004800UL
#define ELEC_GEN      0x081517UL
#define ELEC_GEN_DIAG 0x081517UL    // Zuordnungstest (jetzt identisch mit ELEC_GEN)
#define EMUX_OPEN     0x300000UL    // OPENP=OPENN=1: Eingaenge getrennt (sicherer Zwischenzustand)

#define SPI_SPEED       1000000UL
#define WATCHDOG_US     50000UL     // kein INT2 in 50 ms -> FIFO trotzdem lesen
#define STATUS_MS       1000UL

// ---------- R-Zacken-Erkennung ----------
#define FS_HZ           128
#define DET_WIN         12          // gleitende Summe ueber 12 Samples (~94 ms)
#define DET_REFRACTORY  26          // 200 ms Totzeit
#define DET_TWAVE_SAMPLES 51        // V28: innerhalb 398 ms nach dem letzten Schlag ...
#define DET_TWAVE_RATIO   0.5f      // V28: ... zaehlt ein Gipfel unter 50 % des letzten nicht
#define DET_PAIR_SAMPLES  45        // V29: zwei Gipfel naeher als 350 ms: nur der groessere zaehlt ...
#define DET_PAIR_RATIO    0.7f      // V29: ... wenn der kleinere unter 70 % des groesseren liegt
#define DET_LEARN       (2 * FS_HZ) // 2 s Lernphase nach Start/Quellenwechsel
#define RR_HIST         5
#define DET_FLOOR       20000.0f    // Mindest-Schwelle (Rauschen unterdruecken)
#define DET_FRAC        0.06f       // Elektroden: Schwelle = 6 % des Medians der letzten Sekundenmaxima (V26)
#define DET_FRAC_ART    0.30f       // Kalibrierung/Simulation: 30 % (V27)

// ---------- Ringpuffer fuer die Weboberflaeche ----------
#define RING_SIZE       4096        // 32 s bei 128 Hz (Zweierpotenz!)
#define RING_MASK       (RING_SIZE - 1)
#define BEAT_RING       16

MAX30003 ecg(ECG_CS);

// ==============================================
// ISR (nur fallende Flanke von INT2B)
// ==============================================

portMUX_TYPE isrMux = portMUX_INITIALIZER_UNLOCKED;
volatile bool     isrPending = false;
volatile uint32_t isrFall = 0, isrEdgeN = 0;
volatile uint32_t isrEdgeMin = 0xFFFFFFFFUL, isrEdgeMax = 0;
volatile uint64_t isrEdgeSum = 0;
volatile int64_t  isrLastFall = 0;

void IRAM_ATTR isrInt2() {
  int64_t t = esp_timer_get_time();
  portENTER_CRITICAL_ISR(&isrMux);
  isrPending = true;
  isrFall++;
  if (isrLastFall != 0) {
    uint32_t dt = (uint32_t)(t - isrLastFall);
    if (dt < 200000UL) {
      isrEdgeN++;
      isrEdgeSum += dt;
      if (dt < isrEdgeMin) isrEdgeMin = dt;
      if (dt > isrEdgeMax) isrEdgeMax = dt;
    }
  }
  isrLastFall = t;
  portEXIT_CRITICAL_ISR(&isrMux);
}

// ==============================================
// MESSWERTE
// ==============================================

// 10-s-Fenster
uint32_t s10 = 0, reads10 = 0, eof10 = 0, empty10 = 0;
uint32_t ovf10 = 0, tagErr10 = 0, wd10 = 0, maxBurst10 = 0;
uint32_t statusEovf10 = 0;
int32_t  vmin10 = 0, vmax10 = 0;
bool     hasV10 = false;
uint32_t calN10 = 0;
uint64_t calIdx10 = 0, calUs10 = 0;

// 60-s-Fenster
uint32_t s60 = 0, ovf60 = 0, tagErr60 = 0, wd60 = 0;
uint32_t calN60 = 0;
uint64_t calIdx60 = 0, calUs60 = 0;

// Kalibriersignal-Analyse (immer auf dem echten Chipsignal)
bool     calArmed = false, haveCross = false;
uint32_t sampleIndex = 0, lastCrossIdx = 0, lastCrossUs = 0;

// Erwartete Registerwerte
uint32_t mngrExpected = 0, genAtStart = 0, rtorAtStart = 0;

// Zeitsteuerung
uint32_t start10Ms = 0, start60Ms = 0, start10Us = 0, start60Us = 0;
uint32_t lastReadUs = 0, lastStatusMs = 0, lastLedMs = 0, ledStartMs = 0;

// Ringpuffer (Schreiber: Kern 1, Leser: Webserver auf Kern 0)
int32_t           ring[RING_SIZE];
volatile uint32_t ringHead = 0;            // Gesamtzahl geschriebener Samples

// Quelle (Simulation an/aus), abgeleitet aus modeCur
bool          simOn  = false;

// Betriebsart: 0 = Kalibrierung (intern), 1 = Simulation, 2 = Elektroden
volatile uint8_t  modeReq = 0;            // von Bluetooth gesetzt
uint8_t           modeCur = 0;            // tatsaechlich aktiv (nur Loop aendert)
bool              elecOn = false;
bool              detAbs = false;         // Detektor polaritaetsunabhaengig (Elektroden)
volatile bool     leadOff = false, noSignal = false, saturated = false;
volatile uint32_t lastBeatMs = 0, lastSatMs = 0;
uint32_t          expGen = 0, expCal = CAL_CONFIG, expEmux = EMUX_CONFIG;
uint32_t          lastDcOffMs = 0;
volatile int32_t  lastChipS = 0;

// Zuordnungstest (Modus 3)
uint32_t diagStartMs = 0, diagIpolMs = 0;
uint8_t  diagIpol = 0;
int      diagLastPhase = -9;

// 0 = Grundzustand, 1..3 = Fenster zum Erden, -1..-3 = Loslassen nach Fenster 1..3
int diagPhase(uint32_t tMs) {
  uint32_t t = (tMs / 1000UL) % 110UL;          // Zyklus 110 s
  if (t < 20) return 0;
  uint32_t r = t - 20;                          // 0..89
  int w = (int)(r / 30) + 1;                    // 1..3
  return (r % 30) < 20 ? w : -w;
}

// Messwerte je Fenster (Index 0 = Grundzustand, 1..3 = Fenster)
int32_t  diagPrevS = 0;
bool     diagHavePrev = false;
int32_t  dSmin = 0, dSmax = 0, dJmin = 0, dJmax = 0;     // seit letzter Ausgabe
bool     dHave = false;
int32_t  wJmax[4], wJmin[4], wSmin[4], wSmax[4];
uint8_t  wFlags[4];
bool     wHave[4];

void diagInit() {
  for (int i = 0; i < 4; i++) { wJmax[i] = wJmin[i] = wSmin[i] = wSmax[i] = 0; wFlags[i] = 0; wHave[i] = false; }
  diagHavePrev = false; dHave = false;
}

// Detektor
float    detBuf[DET_WIN];
int      detK = 0;
float    detSum = 0, detPrev = 0;
float    detThr = 1e30f, detCurMax = 0;     // V26: Schwelle, Maximum der laufenden Sekunde
float    detBk[4];                          // Maxima der letzten bis zu 4 Sekunden
int      detBkN = 0;
uint32_t detBkStart = 0;
bool     detInPeak = false, detHavePrev = false;
float    detPeakVal = 0;
uint32_t detPeakSeq = 0, detLastBeat = 0, detStartSeq = 0;
float    detLastPk = 0;                     // V28: Gipfelwert des letzten Kandidaten
bool     detPendActive = false;             // V29: Kandidat wartet auf einen moeglichen groesseren Nachbarn
uint32_t detPendPos = 0;
float    detPendPk = 0;
bool     detHaveLastPos = false;            // V29: es gab schon einen Kandidaten
uint32_t detLastPos = 0;                    // V29: Position (R-Zacke) des letzten Kandidaten
bool     detHaveLast = false;
uint32_t rrHist[RR_HIST];
int      rrN = 0, rrPos = 0;

volatile float    hrBpm = 0;               // 0 = noch keine Angabe
// V37/V38: Abstaende der letzten Schlaege fuer die Anzeige (ms), neuester zuletzt (Ring mit 128)
uint16_t dispRr[128];
uint32_t dispRrCount = 0;
void dispRrPush(uint32_t rrSamples) {
  uint32_t ms = rrSamples * 1000UL / FS_HZ;
  dispRr[dispRrCount & 127] = ms > 65535UL ? 65535 : (uint16_t)ms;
  dispRrCount++;
}
volatile uint32_t beatCount = 0;
volatile uint32_t beatSeqRing[BEAT_RING];

// Berichtsfenster Herz
uint32_t beats10 = 0, rrMin10 = 0xFFFFFFFFUL, rrMax10 = 0;

// Veroeffentlichter Status (vom 10-s-Bericht gesetzt, vom Webserver gelesen)
volatile bool     pubValid = false;        // erst nach dem ersten 10-s-Fenster
volatile float    pubRate = 0, pubIntHz = 0, pubCalHz = 0, pubCalIdx = 0;
volatile uint32_t pubIntMin = 0, pubIntMax = 0, pubSamples = 0;
volatile uint32_t pubOvf = 0, pubTag = 0, pubWd = 0, pubEmpty = 0, pubBurst = 0;
volatile int32_t  pubVmin = 0, pubVmax = 0;
volatile uint32_t pubBeats = 0, pubRrMin = 0, pubRrMax = 0;
volatile int      pubRegBad = 0;
volatile bool     pubOk = false;
volatile uint32_t totOvf = 0, totWd = 0, totTag = 0;   // seit Start

// Simulation
float    simTemplate[90];
const int SIM_LEN = 90;
uint32_t simPhase = 0, simRR = 107, simRand = 12345;

// ==============================================
// SPI
// ==============================================

uint32_t readReg(uint8_t address) {
  SPI.beginTransaction(SPISettings(SPI_SPEED, MSBFIRST, SPI_MODE0));
  digitalWrite(ECG_CS, LOW);
  SPI.transfer((address << 1) | 1);
  uint32_t v = 0;
  v |= (uint32_t)SPI.transfer(0) << 16;
  v |= (uint32_t)SPI.transfer(0) << 8;
  v |= (uint32_t)SPI.transfer(0);
  digitalWrite(ECG_CS, HIGH);
  SPI.endTransaction();
  return v;
}

void writeReg(uint8_t address, uint32_t value) {
  SPI.beginTransaction(SPISettings(SPI_SPEED, MSBFIRST, SPI_MODE0));
  digitalWrite(ECG_CS, LOW);
  SPI.transfer(address << 1);
  SPI.transfer((value >> 16) & 0xFF);
  SPI.transfer((value >> 8) & 0xFF);
  SPI.transfer(value & 0xFF);
  digitalWrite(ECG_CS, HIGH);
  SPI.endTransaction();
}

bool writeVerify(const char *name, uint8_t address, uint32_t value) {
  writeReg(address, value);
  uint32_t rb = readReg(address);
  bool ok = (rb == value);
  Serial.printf("  %-10s schreibe 0x%06lX -> lese 0x%06lX  %s\n",
                name, (unsigned long)value, (unsigned long)rb,
                ok ? "OK" : "ABWEICHUNG");
  return ok;
}

void fifoReset() { writeReg(REG_FIFO_RST, 0); }

// ==============================================
// LED (3-s-Atmen, unveraendert)
// ==============================================

// V30: LED folgt der EKG-Kurve
float    ledBase = 0, ledScale = 1500.0f;
bool     ledHave = false;
uint32_t lastLedWaveMs = 0;
volatile uint32_t ledFlashUntil = 0;       // V32: LED voll an (Tastendruck-Bestaetigung)

void ledWave(int32_t x) {
  if (millis() < ledFlashUntil) { analogWrite(LED_PIN, 255); lastLedWaveMs = millis(); return; }
  float xf = (float)x;
  if (!ledHave) { ledBase = xf; ledHave = true; }
  ledBase += (xf - ledBase) * (1.0f / 128.0f);               // Grundlinie: Mittel der letzten ca. 1 s
  float dev = xf - ledBase;
  if (dev > ledScale) ledScale = (dev > 6000.0f) ? 6000.0f : dev;                // schnell hoch
  else ledScale -= (ledScale - 800.0f) * (1.0f / 512.0f);                       // langsam runter (ca. 4 s)
  float b = dev / ledScale;
  if (b < 0) b = 0;
  if (b > 1) b = 1;
  b = sqrtf(b);                                              // P- und T-Welle sichtbar machen
  analogWrite(LED_PIN, 2 + (int)(b * 253.0f));
  lastLedWaveMs = millis();
}

void updateLED() {
  uint32_t now = millis();
#if LED_WAVE
  if (modeCur != 3 && (now - lastLedWaveMs) < 200) return;   // V30: Kurve laeuft, nichts ueberschreiben
#endif
  if (modeCur == 3) {                           // Zuordnungstest: LED gibt den Takt vor
    int ph = diagPhase(now - diagStartMs);
    if (ph > 0) analogWrite(LED_PIN, 255);                      // jetzt erden
    else if (ph < 0) analogWrite(LED_PIN, 0);                   // loslassen
    else analogWrite(LED_PIN, ((now / 500UL) & 1) ? 255 : 0);   // Grundzustand: blinkt
    return;
  }
  if (now - lastLedMs < 15) return;
  lastLedMs = now;
  float phase = ((now - ledStartMs) % 3000) / 3000.0f;
  float brightness = (1.0f - cosf(2.0f * PI * phase)) * 0.5f;
  analogWrite(LED_PIN, 5 + (int)(brightness * 180.0f));
}

// ==============================================
// ROBUSTE VERBINDUNG
// ==============================================

bool connectChip() {
  for (int attempt = 1; attempt <= 10; attempt++) {
    if (attempt > 1) {
      SPI.end();
      digitalWrite(ECG_CS, HIGH);
      delay(50 * attempt);
      SPI.begin(ECG_SCK, ECG_MISO, ECG_MOSI, ECG_CS);
      delay(10);
    }
    uint32_t info = readReg(REG_INFO);
    Serial.printf("SPI Versuch %d: INFO = 0x%06lX", attempt, (unsigned long)info);

    if ((info & INFO_MASK) == (INFO_EXPECTED & INFO_MASK)) {
      Serial.println("  -> OK");
      return true;
    }
    if ((info & 0xF00000UL) == 0x500000UL) {
      // Erster Zugriff nach Power-up liefert oft 0x510000 (unvollstaendig)
      if (attempt >= 3) {
        Serial.println("  -> plausibel (Konstante 0x5 stimmt, Rest abweichend)");
        return true;
      }
      Serial.println("  -> unvollstaendig, lese erneut");
    } else if (info == 0xFFFFFFUL) {
      Serial.println("  -> alles 1: MISO hochgezogen/Chip ohne Spannung/CS?");
    } else if (info == 0x000000UL) {
      Serial.println("  -> alles 0: MISO auf GND/Chip antwortet nicht");
    } else {
      Serial.println("  -> unplausibel");
    }
    delay(200);
  }
  return false;
}

// ==============================================
// SIMULIERTES EKG
// ==============================================

void simInit() {
  // Gauss-Wellen: Mitte (s), Amplitude (Zaehler), Breite (s)
  const float comp[5][3] = {
    {0.060f,  300.0f, 0.040f},   // P
    {0.185f, -400.0f, 0.012f},   // Q
    {0.215f, 3000.0f, 0.012f},   // R
    {0.245f, -600.0f, 0.012f},   // S
    {0.470f,  700.0f, 0.070f}    // T
  };
  for (int i = 0; i < SIM_LEN; i++) {
    float t = i / (float)FS_HZ;
    float v = 0;
    for (int c = 0; c < 5; c++) {
      float d = t - comp[c][0];
      v += comp[c][1] * expf(-(d * d) / (2.0f * comp[c][2] * comp[c][2]));
    }
    simTemplate[i] = v;
  }
}

uint32_t simNextRand() {
  simRand = simRand * 1664525UL + 1013904223UL;
  return simRand >> 8;
}

int32_t simSample(uint32_t seq) {
  if (simPhase >= simRR) {
    simPhase = 0;
    // 72/min = 106,7 Samples, +-6 Samples Schwankung
    simRR = 101 + (simNextRand() % 13);
  }
  float v = (simPhase < (uint32_t)SIM_LEN) ? simTemplate[simPhase] : 0.0f;
  simPhase++;
  v += 400.0f * sinf(2.0f * PI * 0.25f * seq / FS_HZ);          // Grundlinienwanderung
  v += ((int)(simNextRand() % 41) - 20);                         // Rauschen +-20
  return (int32_t)v;
}

// ==============================================
// R-ZACKEN-ERKENNUNG
// ==============================================

// ==============================================
// SITUATIONSSPEICHER (V32): Taste an GPIO 0 (BOOT)
// ==============================================
#define BTN_PIN       0
#define PRE_N         7680          // 60 s Vorpuffer bei 128 Hz
#define EV_POST       7680          // 60 s nach dem letzten Tastendruck
#define EV_POST_AUTO  3840          // V35: 30 s nach einem automatischen Ereignis
#define EV_MAX        23040         // hoechstens 180 s je Ereignis (V34, vorher 300 s)
#define EV_MIN        15360         // Rueckfall bei wenig Heap: 120 s
#define EV_MIN2       11520         // V35: Notfall bei wenig Heap: 90 s (60 s Vorlauf + 30 s)
#define EV_HEAP_RESERVE 40000UL     // so viel Heap muss nach dem Reservieren fuer Bluetooth frei bleiben
uint16_t  preRing[PRE_N];           // Wert + 16384 (1..32767), Bit 15 = Schlagmarke
uint32_t  preCount = 0;             // gueltige Werte im Vorpuffer (hoechstens PRE_N)
uint16_t *evBuf = NULL;
uint32_t  evCap = 0;                // V34: tatsaechliche Groesse des Ereignisspeichers (Werte)
volatile uint8_t  evState = 0;      // 0 leer, 1 nimmt auf, 2 fertig (wartet auf Abruf)
volatile uint8_t  evPresses = 0;
volatile uint8_t  evType = 0;       // V35: Art (Marker-Nummer), 7 = BOOT-Taste
volatile uint16_t evId = 0;
volatile uint32_t evLen = 0, evPre = 0, evStartSeq = 0, evEndSeq = 0, evSendIdx = 0;
volatile bool     evSending = false, evMetaDirty = false;
uint32_t  lastEvMetaMs = 0;

void evInit() {
  // V34: der Ereignisspeicher wird erst beim ersten Tastendruck reserviert (Bluetooth braucht den Heap beim Verbinden)
  Serial.printf("Situationsspeicher: bereit (Vorpuffer 60 s = %u Byte; Ereignisspeicher bis 180 s = %u Byte wird beim ersten Tastendruck reserviert; freier Heap %u Byte, Flash-Chip %u Byte)\n",
                (unsigned)(PRE_N * 2), (unsigned)(EV_MAX * 2), (unsigned)ESP.getFreeHeap(), (unsigned)ESP.getFlashChipSize());
}

void evPush(int32_t s, uint32_t seq) {
  int32_t c = s > 16383 ? 16383 : (s < -16383 ? -16383 : s);
  uint16_t raw = (uint16_t)(c + 16384);
  preRing[seq % PRE_N] = raw;
  if (preCount < PRE_N) preCount++;
  if (evState == 1 && evBuf) {
    if (evLen < evCap) evBuf[evLen++] = raw;
    if (seq + 1 >= evEndSeq || evLen >= evCap) {
      evState = 2;
      evMetaDirty = true;
      Serial.printf("Situationsspeicher: Ereignis %u fertig: %lu Werte (%.0f s), %u Tastendruecke\n",
                    (unsigned)evId, (unsigned long)evLen, evLen / (float)FS_HZ, (unsigned)evPresses);
    }
  }
}

void evMarkBeat(uint32_t rSeq) {              // Schlagmarke nachtragen (Erkennung meldet verzoegert)
  uint32_t head = ringHead;
  if (head - rSeq < PRE_N) preRing[rSeq % PRE_N] |= 0x8000;
  if (evBuf && evState != 0) {
    int32_t k = (int32_t)(rSeq - evStartSeq);
    if (k >= 0 && (uint32_t)k < evLen) evBuf[k] |= 0x8000;
  }
}

bool evEnsureBuf() {                          // V35: Ereignisspeicher erst bei Bedarf holen (nach dem Bluetooth-Start)
  if (!evBuf) {                               // V34: Speicher erst jetzt holen (nach dem Bluetooth-Start)
    uint32_t want[3] = { EV_MAX, EV_MIN, EV_MIN2 };
    for (int i = 0; i < 3 && !evBuf; i++) {
      uint32_t bytes = want[i] * sizeof(uint16_t);
      if (ESP.getFreeHeap() > bytes + EV_HEAP_RESERVE && ESP.getMaxAllocHeap() > bytes) {
        evBuf = (uint16_t *)malloc(bytes);
        if (evBuf) evCap = want[i];
      }
    }
    Serial.printf("Situationsspeicher: Speicher %s (%lu Werte = %.0f s, freier Heap jetzt %u Byte)\n",
                  evBuf ? "reserviert" : "NICHT verfuegbar", (unsigned long)evCap, evCap / (float)FS_HZ,
                  (unsigned)ESP.getFreeHeap());
    if (!evBuf) return false;
  }
  return true;
}

// ---- V35: Marker und Rhythmus-Protokoll ----
#define MK_PAUSE   1
#define MK_PREM    2
#define MK_TACHY   3
#define MK_BRADY   4
#define MK_LEADOFF 5
#define MK_NOISE   6
#define MK_BUTTON  7
#define MK_CAP     64
#define RLOG_CAP   20480
struct Mk { uint32_t seq; uint16_t len; uint8_t type; };
Mk mkArr[MK_CAP];
volatile uint32_t mkCount = 0;
uint8_t  rlog[RLOG_CAP];
volatile uint32_t rlogWritten = 0, rlogFirstOff = 0, rlogLastBeatSeq = 0;
volatile uint32_t rlogVer = 0;                  // gerade = Protokoll und letzter Schlag passen zusammen (Seqlock)
uint16_t bootId = 0;
uint32_t evAutoLastMs[8];
volatile bool logSending = false;
volatile uint32_t logSendOff = 0, logEndSnap = 0, logSnapBeatSeq = 0, logSnapCur = 0, mkSnap = 0, mkSendIdx = 0;
volatile uint8_t logPhase = 0;

const char *mkName(uint8_t t) {
  switch (t) {
    case MK_PAUSE: return "PAUSE";
    case MK_PREM: return "VORZEITIGER SCHLAG";
    case MK_TACHY: return "ZU SCHNELL";
    case MK_BRADY: return "ZU LANGSAM";
    case MK_LEADOFF: return "ELEKTRODE AB";
    case MK_NOISE: return "UEBERSTEUERT";
    case MK_BUTTON: return "TASTE";
    default: return "?";
  }
}

void mkAdd(uint8_t type, uint32_t seq, uint16_t len) {
  Mk &m = mkArr[mkCount % MK_CAP];
  m.seq = seq; m.len = len; m.type = type;
  __sync_synchronize();
  mkCount = mkCount + 1;
  Serial.printf("Marker %lu: %s bei Sample %lu\n", (unsigned long)mkCount, mkName(type), (unsigned long)seq);
}

void rlogDrop(uint8_t need) {                   // aelteste Saetze verwerfen, bis need Byte frei sind
  while ((rlogWritten - rlogFirstOff) + need > RLOG_CAP) {
    uint8_t b = rlog[rlogFirstOff % RLOG_CAP];
    rlogFirstOff = rlogFirstOff + ((b == 255) ? 3 : 1);
  }
}

void rlogCommit(uint32_t rr, bool brk, uint32_t beatSeq) {  // ein Satz + letzter Schlag, fuer Leser unteilbar
  uint8_t need = (brk || rr >= 255) ? 3 : 1;
  rlogVer = rlogVer + 1;
  __sync_synchronize();
  rlogDrop(need);
  uint32_t w = rlogWritten;
  if (brk) { rlog[w % RLOG_CAP] = 255; rlog[(w + 1) % RLOG_CAP] = 0; rlog[(w + 2) % RLOG_CAP] = 0; }
  else if (rr < 255) rlog[w % RLOG_CAP] = (uint8_t)rr;
  else {
    if (rr > 65535) rr = 65535;
    rlog[w % RLOG_CAP] = 255; rlog[(w + 1) % RLOG_CAP] = (uint8_t)(rr & 0xFF); rlog[(w + 2) % RLOG_CAP] = (uint8_t)(rr >> 8);
  }
  rlogWritten = w + need;                       // erst jetzt ist der Satz vollstaendig
  rlogLastBeatSeq = beatSeq;
  __sync_synchronize();
  rlogVer = rlogVer + 1;
}

template <typename A, typename B, typename C> void rlogSnapshot(A &w, B &lb, C &first) {   // konsistenter Stand von Protokoll und letztem Schlag
  for (int i = 0; i < 20; i++) {
    uint32_t v1 = rlogVer;
    w = rlogWritten; lb = rlogLastBeatSeq; first = rlogFirstOff;
    __sync_synchronize();
    if ((v1 & 1) == 0 && v1 == rlogVer) return;
    delay(1);
  }
}

void evAutoTrigger(uint8_t type) {              // automatisches Ereignis bei Auffaelligkeit
  if (type >= 8 || evState != 0) return;        // laufendes oder noch nicht abgeholtes Ereignis nie ueberschreiben
  uint32_t nowMs = millis();
  if (evAutoLastMs[type] != 0 && nowMs - evAutoLastMs[type] < 120000UL) return;
  if (!evEnsureBuf()) return;
  evAutoLastMs[type] = nowMs;
  uint32_t cur = ringHead;
  uint32_t n = preCount > PRE_N ? PRE_N : preCount;
  for (uint32_t i = 0; i < n; i++) evBuf[i] = preRing[(cur - n + i) % PRE_N];
  evSending = false;
  evLen = n; evPre = n; evStartSeq = cur - n;
  evPresses = 0; evId++; evType = type; evState = 1;
  evEndSeq = cur + EV_POST_AUTO;
  evMetaDirty = true;
  Serial.printf("Situationsspeicher: automatisches Ereignis %u (%s), Vorlauf %lu Werte\n", (unsigned)evId, mkName(type), (unsigned long)n);
}

void logCommand(const uint8_t *d, size_t len) { // STEUER 6 = Protokoll senden ab Offset, 7 = abbrechen
  if (d[0] == 6) {
    uint32_t from = 0;
    if (len >= 5) from = (uint32_t)d[1] | ((uint32_t)d[2] << 8) | ((uint32_t)d[3] << 16) | ((uint32_t)d[4] << 24);
    uint32_t fo;
    rlogSnapshot(logEndSnap, logSnapBeatSeq, fo);
    logSnapCur = ringHead;
    mkSnap = mkCount;
    mkSendIdx = mkSnap > MK_CAP ? mkSnap - MK_CAP : 0;
    if (from < rlogFirstOff) from = rlogFirstOff;
    if (from > logEndSnap) from = logEndSnap;
    logSendOff = from;
    logPhase = 0;
    logSending = true;
    Serial.printf("Protokoll: Abruf ab Offset %lu bis %lu, %lu Marker\n", (unsigned long)from, (unsigned long)logEndSnap, (unsigned long)(mkSnap - mkSendIdx));
  } else if (d[0] == 7) {
    logSending = false;
  }
}

void evButtonPressed() {
  ledFlashUntil = millis() + 250;
  if (!evEnsureBuf()) return;
  mkAdd(MK_BUTTON, ringHead, 0);
  uint32_t cur = ringHead;                    // das naechste Sample bekommt diese Nummer
  if (evState != 1) {                         // neues Ereignis: Vorpuffer uebernehmen
    uint32_t n = preCount > PRE_N ? PRE_N : preCount;
    for (uint32_t i = 0; i < n; i++) evBuf[i] = preRing[(cur - n + i) % PRE_N];
    evSending = false;
    evLen = n; evPre = n; evStartSeq = cur - n;
    evPresses = 1; evId++; evType = MK_BUTTON; evState = 1;
    evEndSeq = cur + EV_POST;
    Serial.printf("Situationsspeicher: Taste gedrueckt, Ereignis %u beginnt, Vorlauf %lu Werte (%.0f s)\n",
                  (unsigned)evId, (unsigned long)n, n / (float)FS_HZ);
  } else {                                    // weiterer Druck: 60 s ab jetzt
    if (evPresses < 255) evPresses++;
    evEndSeq = cur + EV_POST;
    Serial.printf("Situationsspeicher: Taste erneut gedrueckt (%u), Ende verlaengert\n", (unsigned)evPresses);
  }
  evMetaDirty = true;
}

void handleButton() {
  static bool lastLevel = HIGH, stable = HIGH;
  static uint32_t lastChange = 0;
  uint32_t now = millis();
  bool lv = digitalRead(BTN_PIN);
  if (lv != lastLevel) { lastLevel = lv; lastChange = now; }
  if ((now - lastChange) > 40 && lv != stable) {
    stable = lv;
    if (stable == LOW) evButtonPressed();
  }
}

void evCommand(const uint8_t *d, size_t len) {   // Befehle der App (STEUER 3, 4, 5)
  if (d[0] == 3 && evState == 2 && evBuf) {
    uint32_t from = 0;
    if (len >= 5) from = (uint32_t)d[1] | ((uint32_t)d[2] << 8) | ((uint32_t)d[3] << 16) | ((uint32_t)d[4] << 24);
    if (from > evLen) from = evLen;
    evSendIdx = from;
    evSending = true;
  } else if (d[0] == 4) {
    evSending = false;
  } else if (d[0] == 5) {
    evSending = false;
    if (evState == 2) evState = 0;
    evMetaDirty = true;
    Serial.println("Situationsspeicher: App hat das Ereignis uebernommen, Speicher frei");
  }
}

void detReset(uint32_t seq) {
  for (int i = 0; i < DET_WIN; i++) detBuf[i] = 0;
  detK = 0; detSum = 0; detHavePrev = false;
  detThr = 1e30f; detCurMax = 0; detBkN = 0;     // bis 3 Sekunden gesammelt sind, wird nichts erkannt
  for (int i = 0; i < 4; i++) detBk[i] = 0;
  detBkStart = seq;
  detInPeak = false; detPeakVal = 0;
  detHaveLast = false;
  detLastPk = 0;
  detPendActive = false; detHaveLastPos = false;
  rrN = 0; rrPos = 0;
  hrBpm = 0;
  detStartSeq = seq;
  lastBeatMs = millis();
}

uint32_t medianRR() {
  uint32_t a[RR_HIST];
  for (int i = 0; i < rrN; i++) a[i] = rrHist[i];
  for (int i = 1; i < rrN; i++) {              // Einfuegesortierung
    uint32_t k = a[i];
    int j = i - 1;
    while (j >= 0 && a[j] > k) { a[j + 1] = a[j]; j--; }
    a[j + 1] = k;
  }
  return a[rrN / 2];
}

// ---- V36: Datum und Uhrzeit (kein RTC: von der App gesetzt, im Flash gesichert) ----
Preferences prefs;
volatile uint32_t timeBase = 0;      // Unix-Sekunden zum Zeitpunkt timeBaseMs
volatile uint32_t timeBaseMs = 0;
volatile uint8_t  timeState = 0;     // 0 unbekannt, 1 aus Flash geladen (ungefaehr), 2 von der App gesetzt
uint32_t timeAtBoot = 0;             // gesicherte Zeit vor dem Neustart (0 = keine)
uint16_t bootCount = 0;
uint32_t timeLastSaveMs = 0;

uint32_t devEpoch() {
  if (timeState == 0) return 0;
  return timeBase + (millis() - timeBaseMs) / 1000UL;
}
void timeSave() {
  uint32_t e = devEpoch();
  if (e == 0) return;
  if (prefs.begin("mwekg", false)) { prefs.putUInt("t", e); prefs.end(); }
}
void timeLoad() {
  if (!prefs.begin("mwekg", false)) { Serial.println("Flash (NVS) nicht lesbar: Zeit wird nicht gesichert"); return; }
  uint32_t e = prefs.getUInt("t", 0);
  bootCount = (uint16_t)(prefs.getUShort("boots", 0) + 1);
  prefs.putUShort("boots", bootCount);
  prefs.end();
  if (e > 1700000000UL) {                       // vor Ende 2023 ist sicher keine echte Zeit
    timeAtBoot = e;
    timeBase = e;
    timeBaseMs = millis();
    timeState = 1;
    Serial.printf("Zeit aus Flash: %lu (Unix-Sekunden, ungefaehr, zuletzt gesichert), Neustart Nr. %u\n", (unsigned long)e, (unsigned)bootCount);
  } else {
    Serial.printf("Keine gesicherte Zeit im Flash, Neustart Nr. %u\n", (unsigned)bootCount);
  }
}
void timeSet(uint32_t e) {
  if (e < 1700000000UL) return;
  timeBase = e;
  timeBaseMs = millis();
  timeState = 2;
  timeSave();
  Serial.printf("Zeit von der App gesetzt: %lu\n", (unsigned long)e);
}
void timeTick(uint32_t now) {                   // alle 10 min sichern; Bezugspunkt neu setzen (millis-Ueberlauf)
  if (timeState == 0 || now - timeLastSaveMs < 600000UL) return;
  timeLastSaveMs = now;
  uint32_t e = devEpoch();
  timeBase = e;
  timeBaseMs = now;
  timeSave();
}

// ---- V35: einfache Regeln auf dem Geraet (gleiche Logik wie in der App) ----
uint32_t premT[3] = {0, 0, 0};

void ruleBeat(uint32_t rr) {                    // rr = Abstand zum vorigen Schlag in Samples
  static uint32_t prev = 0;
  if (rrN >= RR_HIST && prev > 0) {
    float med = (float)medianRR();
    if ((float)prev < 0.85f * med && (float)rr > 1.15f * med) {
      uint32_t premSeq = detLastBeat;           // der vorzeitige Schlag ist der, bei dem der lange Abstand beginnt
      mkAdd(MK_PREM, premSeq, 0);
      premT[0] = premT[1]; premT[1] = premT[2]; premT[2] = millis();
      if (premT[0] != 0 && premT[2] - premT[0] < 60000UL) evAutoTrigger(MK_PREM);   // 3 in 60 s
    }
  }
  prev = rr;
}

void ruleTick(uint32_t nowMs) {                 // etwa alle 0,5 s
  static uint32_t lastRun = 0, tachyT = 0, bradyT = 0;
  static bool pauseFlag = false, tachyOn = false, bradyOn = false, offFlag = false, satFlag = false;
  if (nowMs - lastRun < 500UL) return;
  lastRun = nowMs;
  if (modeCur == 3) return;
  bool bad = leadOff || saturated;
  if (detHaveLast && !bad) {                    // Pause: 2 s ohne Schlag
    uint32_t gap = ringHead - detLastBeat;
    if (gap >= (uint32_t)(2 * FS_HZ)) {
      if (!pauseFlag) {
        pauseFlag = true;
        mkAdd(MK_PAUSE, detLastBeat, 0);
        evAutoTrigger(MK_PAUSE);
      }
    } else pauseFlag = false;
  }
  float hr = hrBpm;                             // zu schnell / zu langsam, jeweils 10 s lang
  if (hr > 120.0f) {
    if (!tachyOn) {
      if (tachyT == 0) tachyT = nowMs;
      else if (nowMs - tachyT >= 10000UL) { tachyOn = true; mkAdd(MK_TACHY, ringHead, 0); evAutoTrigger(MK_TACHY); }
    }
  } else if (hr < 110.0f) { tachyT = 0; tachyOn = false; }
  if (hr > 0.0f && hr < 40.0f) {
    if (!bradyOn) {
      if (bradyT == 0) bradyT = nowMs;
      else if (nowMs - bradyT >= 10000UL) { bradyOn = true; mkAdd(MK_BRADY, ringHead, 0); evAutoTrigger(MK_BRADY); }
    }
  } else if (hr > 45.0f || hr == 0.0f) { bradyT = 0; bradyOn = false; }
  if (leadOff && !offFlag) { offFlag = true; mkAdd(MK_LEADOFF, ringHead, 0); }
  if (!leadOff) offFlag = false;
  if (saturated && !satFlag) { satFlag = true; mkAdd(MK_NOISE, ringHead, 0); }
  if (!saturated) satFlag = false;
}

void detBeat(uint32_t seq) {
  // R-Zacke liegt etwa eine halbe Fensterbreite vor dem Maximum der Summe
  uint32_t rSeq = seq - DET_WIN / 2;
  if (detHaveLast) {
    uint32_t rr = rSeq - detLastBeat;
    rrHist[rrPos] = rr;
    rrPos = (rrPos + 1) % RR_HIST;
    if (rrN < RR_HIST) rrN++;
    if (rr < rrMin10) rrMin10 = rr;
    if (rr > rrMax10) rrMax10 = rr;
    hrBpm = 60.0f * FS_HZ / (float)medianRR();
    rlogCommit(rr, false, rSeq);                // V35: Rhythmus-Protokoll
    dispRrPush(rr);                             // V37: Anzeige
    ruleBeat(rr);
  } else {
    rlogCommit(0, true, rSeq);                  // V35: Kette beginnt neu (Start oder Quellenwechsel)
  }
  detLastBeat = rSeq;
  detHaveLast = true;
  evMarkBeat(rSeq);
  lastBeatMs = millis();
  beats10++;
  beatSeqRing[beatCount % BEAT_RING] = rSeq;
  __sync_synchronize();
  beatCount = beatCount + 1;
}

void detSample(int32_t s, uint32_t seq) {
  float x = (float)s;
  float d = 0;
  if (detHavePrev) d = x - detPrev;
  detPrev = x;
  detHavePrev = true;
  if (!detAbs && d < 0) d = 0;                // Kalibrierung/Simulation: nur ansteigende Flanke
  if (d < 0) d = -d;                          // Elektroden: beide Richtungen
  float sq = d * d;
  detSum += sq - detBuf[detK];
  detBuf[detK] = sq;
  detK = (detK + 1) % DET_WIN;
  float integ = detSum;
  if (integ < 0) integ = 0;                   // Rundungsfehler abfangen

  // V26: Schwelle laufend aus dem Median der Sekundenmaxima der letzten 4 s
  if (integ > detCurMax) detCurMax = integ;
  if (seq - detBkStart >= (uint32_t)(FS_HZ - 1)) {
    if (detBkN < 4) { detBk[detBkN++] = detCurMax; }
    else { for (int i = 0; i < 3; i++) detBk[i] = detBk[i + 1]; detBk[3] = detCurMax; }
    detCurMax = 0;
    detBkStart = seq + 1;
    if (detBkN >= 3) {
      float t[4];
      for (int i = 0; i < detBkN; i++) t[i] = detBk[i];
      for (int i = 1; i < detBkN; i++) {          // Einfuegesortierung
        float k = t[i];
        int j = i - 1;
        while (j >= 0 && t[j] > k) { t[j + 1] = t[j]; j--; }
        t[j + 1] = k;
      }
      float med = (detBkN % 2) ? t[detBkN / 2] : 0.5f * (t[detBkN / 2 - 1] + t[detBkN / 2]);
      detThr = (detAbs ? DET_FRAC : DET_FRAC_ART) * med;
      if (detThr < DET_FLOOR) detThr = DET_FLOOR;
    } else {
      detThr = 1e30f;
    }
  }

  // V29: wartenden Kandidaten melden, wenn kein Nachbar mehr kommen kann
  if (detPendActive && (seq - detPendPos) >= (uint32_t)(DET_PAIR_SAMPLES + 16)) {
    detBeat(detPendPos + DET_WIN / 2);
    detPendActive = false;
  }

  if (!detInPeak) {
    if (integ > detThr && (!detHaveLastPos || (seq - detLastPos) >= DET_REFRACTORY)) {
      detInPeak = true;
      detPeakVal = integ;
      detPeakSeq = seq;
    }
  } else {
    if (integ > detPeakVal) { detPeakVal = integ; detPeakSeq = seq; }
    if (integ < 0.5f * detPeakVal) {          // Gipfel vorbei -> Schlag melden
      detInPeak = false;
      uint32_t rPos = detPeakSeq - DET_WIN / 2;
      if (detHaveLastPos && (rPos - detLastPos) < DET_TWAVE_SAMPLES && detPeakVal < DET_TWAVE_RATIO * detLastPk) {
        // V28: vermutlich T-Welle oder Doppelmarkierung -> nicht zaehlen
      } else if (detPendActive && (rPos - detPendPos) < DET_PAIR_SAMPLES &&
                 fminf(detPeakVal, detPendPk) < DET_PAIR_RATIO * fmaxf(detPeakVal, detPendPk)) {
        // V29: Paar: nur der groessere Gipfel zaehlt (P-Welle vor, T-Welle nach dem Schlag)
        if (detPeakVal > detPendPk) {
          detPendPos = rPos; detPendPk = detPeakVal;
          detLastPos = rPos; detLastPk = detPeakVal;
        }
      } else {
        if (detPendActive) detBeat(detPendPos + DET_WIN / 2);
        detPendActive = true; detPendPos = rPos; detPendPk = detPeakVal;
        detHaveLastPos = true; detLastPos = rPos; detLastPk = detPeakVal;
      }
    }
  }
}

// ==============================================
// SAMPLE-VERARBEITUNG
// ==============================================

void analyzeCal(int32_t s, uint32_t nowUs) {
  if (s < -1000) calArmed = true;
  if (calArmed && s > 1000) {
    calArmed = false;
    if (haveCross) {
      uint32_t dUs = nowUs - lastCrossUs;
      uint32_t dIdx = sampleIndex - lastCrossIdx;
      if (dUs >= 400000UL && dUs <= 2000000UL) {
        calN10++;  calIdx10 += dIdx;  calUs10 += dUs;
        calN60++;  calIdx60 += dIdx;  calUs60 += dUs;
      }
    }
    haveCross = true;
    lastCrossIdx = sampleIndex;
    lastCrossUs = nowUs;
  }
}

void onSample(int32_t chipS, uint32_t nowUs) {
  // Statistik und Abtastratentest immer am echten Chipsignal
  s10++;
  s60++;
  sampleIndex++;
  if (!hasV10) { vmin10 = vmax10 = chipS; hasV10 = true; }
  else {
    if (chipS < vmin10) vmin10 = chipS;
    if (chipS > vmax10) vmax10 = chipS;
  }
  analyzeCal(chipS, nowUs);
  lastChipS = chipS;
  if (modeCur == 3) {                             // Zuordnungstest: Sprung gegenueber Vorgaenger
    int32_t j = diagHavePrev ? (chipS - diagPrevS) : 0;
    diagPrevS = chipS; diagHavePrev = true;
    if (!dHave) { dSmin = dSmax = chipS; dJmin = dJmax = j; dHave = true; }
    else {
      if (chipS < dSmin) dSmin = chipS;
      if (chipS > dSmax) dSmax = chipS;
      if (j < dJmin) dJmin = j;
      if (j > dJmax) dJmax = j;
    }
  }

  // Signal fuer Anzeige und Erkennung (Chip oder Simulation)
  uint32_t seq = ringHead;
  if (elecOn && (chipS > 120000L || chipS < -120000L)) lastSatMs = millis();
  int32_t s = simOn ? simSample(seq) : chipS;
  ring[seq & RING_MASK] = s;
  __sync_synchronize();
  ringHead = seq + 1;
  evPush(s, seq);

  detSample(s, seq);
#if LED_WAVE
  if (modeCur != 3) ledWave(s);                   // V30: LED zeigt die Kurve
#endif
}

// ==============================================
// FIFO AUSLESEN
// ==============================================

// Schutz gegen Funkstoerungen auf der SPI-Leitung (V20):
//  * hoechstens 10 Lesungen je Auslesung (normal 1, nach 50 ms Watchdog ca. 7)
//  * Sprung > 40000 Counts zwischen zwei Samples gilt als Stoerung (echtes
//    EKG hat bei Gain 20 und 128 Hz nur wenige tausend Counts je Schritt,
//    das Kalibrier-Rechteck 5500). Wert wird durch den letzten guten ersetzt.
#define FIFO_MAX_READS  10
#define ARTIFACT_JUMP   40000L
int32_t  lastGoodS = 0;
bool     haveGoodS = false;
uint32_t art10 = 0, totArt = 0;

void serviceFIFO() {
  uint32_t got = 0;
  uint32_t nowUs = micros();

  for (int i = 0; i < FIFO_MAX_READS; i++) {
    uint32_t raw = readReg(REG_ECG_FIFO);
    reads10++;
    uint8_t tag = (raw >> 3) & 7;

    if (tag == 6) { empty10++; break; }            // FIFO leer
    if (tag == 7) {                                // Ueberlauf
      ovf10++; ovf60++;
      fifoReset();
      break;
    }
    if (tag <= 3) {                                // gueltig
      int32_t s = (int32_t)(raw >> 6);
      if (s & 0x20000) s |= ~0x3FFFF;
      if (haveGoodS && labs(s - lastGoodS) > ARTIFACT_JUMP) {
        art10++; totArt++;                          // Stoerung: letzten guten Wert halten
        s = lastGoodS;
      } else {
        lastGoodS = s;
        haveGoodS = true;
      }
      onSample(s, nowUs);
      got++;
      if (tag == 2 || tag == 3) { eof10++; break; }  // letztes Wort im FIFO
    } else {                                       // Tag 4/5 reserviert
      tagErr10++; tagErr60++;
      break;
    }
  }
  if (got > maxBurst10) maxBurst10 = got;
}

// ==============================================
// REGISTERKONTROLLE
// ==============================================

int checkRegs(bool verbose) {
  struct Item { const char *n; uint8_t a; uint32_t e; };
  Item items[] = {
    {"INFO",       REG_INFO,       INFO_EXPECTED},
    {"EN_INT",     REG_EN_INT,     EN_INT_VALUE},
    {"EN_INT2",    REG_EN_INT2,    EN2_VALUE},
    {"MNGR_INT",   REG_MNGR_INT,   mngrExpected},
    {"CNFG_GEN",   REG_CNFG_GEN,   expGen},
    {"CNFG_CAL",   REG_CNFG_CAL,   expCal},
    {"CNFG_EMUX",  REG_CNFG_EMUX,  expEmux},
    {"CNFG_ECG",   REG_CNFG_ECG,   ECG_CONFIG},
    {"CNFG_RTOR1", REG_CNFG_RTOR1, rtorAtStart},
  };
  int bad = 0;
  for (auto &it : items) {
    uint32_t v = readReg(it.a);
    bool ok = (it.a == REG_INFO) ? ((v & INFO_MASK) == (it.e & INFO_MASK)) : (v == it.e);
    if (!ok) bad++;
    if (verbose || !ok)
      Serial.printf("  %-10s 0x%06lX  %s\n", it.n, (unsigned long)v,
                    ok ? "OK" : "<-- ABWEICHUNG");
  }
  return bad;
}

// ==============================================
// BLUETOOTH LE (laeuft als eigener Task auf Kern 0)
//
// Service  7d4b0001-5e6f-4a3b-9c1d-2f4e6a8b0c01
//  EKG     ...0002  Notify, 20 Byte: seq (uint32 LE), Anzahl (uint8 = 5),
//                   5 Samples je 3 Byte (signed 24 Bit LE)
//  BEAT    ...0003  Notify,  6 Byte: seq der R-Zacke (uint32 LE),
//                   Herzfrequenz x10 (uint16 LE)
//  STATUS  ...0004  Read+Notify (1 Hz), 20 Byte:
//                   [0] Flags: Bit0 gueltig, Bit1 System OK, Bit2 Simulation
//                   [1..2] Herzfrequenz x10 (uint16), [3..6] Schlaege gesamt
//                   [7..8] Abtastrate x10 (uint16), [9..10] Ueberlaeufe gesamt
//                   [11..12] Tag-Fehler gesamt, [13..14] Watchdog gesamt
//                   [15] Registerabweichungen, [16..19] Laufzeit s (uint32)
//  STEUER  ...0005  Read+Write, 1 Byte: 0 = Chip, 1 = Simulation
// Pakete sind bewusst auf 20 Byte begrenzt (Standard-MTU 23), damit jeder
// Client ohne MTU-Verhandlung funktioniert.
// ==============================================

static const BLEUUID SVC_UUID("7d4b0001-5e6f-4a3b-9c1d-2f4e6a8b0c01");
static const BLEUUID ECG_UUID("7d4b0002-5e6f-4a3b-9c1d-2f4e6a8b0c01");
static const BLEUUID BEAT_UUID("7d4b0003-5e6f-4a3b-9c1d-2f4e6a8b0c01");
static const BLEUUID STAT_UUID("7d4b0004-5e6f-4a3b-9c1d-2f4e6a8b0c01");
static const BLEUUID CTRL_UUID("7d4b0005-5e6f-4a3b-9c1d-2f4e6a8b0c01");
static const BLEUUID INFO_UUID("7d4b0006-5e6f-4a3b-9c1d-2f4e6a8b0c01");   // V31: Versionskennung (nur Lesen)
static const BLEUUID EVT_UUID("7d4b0007-5e6f-4a3b-9c1d-2f4e6a8b0c01");    // V32: Situationsspeicher Zustand
static const BLEUUID EVD_UUID("7d4b0008-5e6f-4a3b-9c1d-2f4e6a8b0c01");    // V32: Situationsspeicher Daten
static const BLEUUID LOG_UUID("7d4b0009-5e6f-4a3b-9c1d-2f4e6a8b0c01");    // V35: Rhythmus-Protokoll
static const BLEUUID TIME_UUID("7d4b000a-5e6f-4a3b-9c1d-2f4e6a8b0c01");   // V36: Datum und Uhrzeit
static const BLEUUID TEMP_UUID("7d4b000b-5e6f-4a3b-9c1d-2f4e6a8b0c01");   // V40: Temperatur und Verlauf
#include "Temperatur.h"                       // V39/V40, vor dem Bluetooth-Teil
#define FW_INFO "V42 " __DATE__

BLECharacteristic ecgChr, beatChr, statChr, ctrlChr, infoChr, evtChr, evdChr, logChr, timeChr, tempChr;
volatile bool tmpSending = false;        // V40: Temperaturverlauf wird gesendet
uint8_t tmpTier = 0;                      // V41: Stufe, die gerade gesendet wird
uint16_t tmpSendIdx = 0;                  // naechster zu sendender Platz (0xFFFF = Kopf der Stufe noch offen)
uint16_t tmpSnapN[TH_TIERS], tmpSnapAge[TH_TIERS];
volatile bool     bleConnected = false;
volatile uint32_t bleFail = 0, bleSentPkts = 0;

static inline void put16(uint8_t *p, uint16_t v) { p[0] = v & 0xFF; p[1] = v >> 8; }
static inline void put32(uint8_t *p, uint32_t v) {
  p[0] = v & 0xFF; p[1] = (v >> 8) & 0xFF; p[2] = (v >> 16) & 0xFF; p[3] = v >> 24;
}
static inline uint16_t clamp16(uint32_t v) { return v > 65535UL ? 65535 : (uint16_t)v; }

void bleSetTempVal() {                       // V40: aktuelle Temperatur (1x pro Sekunde, auch zum Lesen)
  if (!tempChr) return;
  uint8_t p[9];
  p[0] = (asT.present ? 1 : 0) | (asT.valid ? 2 : 0) | (asT.plaus ? 0 : 4);   // Bit 2 = ueber 43 Grad, unplausibel
  p[1] = asT.addr;
  put16(p + 2, (uint16_t)(int16_t)lroundf(asT.c * 100.0f));
  put16(p + 4, (uint16_t)(int16_t)lroundf((asT.mn > asT.mx ? 0.0f : asT.mn) * 100.0f));
  put16(p + 6, (uint16_t)(int16_t)lroundf((asT.mn > asT.mx ? 0.0f : asT.mx) * 100.0f));
  p[8] = 0;
  tempChr.setValue(p, 8);
  if (tempChr.getSubscribedCount() > 0 && !tmpSending) tempChr.notify(p, 8);
}

void bleSendStatus() {
  uint8_t p[20];
  memset(p, 0, sizeof(p));
  bool alarm = leadOff || noSignal || saturated;
  p[0] = (pubValid ? 1 : 0) | ((pubOk && !alarm) ? 2 : 0) | (modeCur == 1 ? 4 : 0) |
         (leadOff ? 8 : 0) | (noSignal ? 16 : 0) | (saturated ? 32 : 0) | ((modeCur == 3 ? 2 : modeCur) << 6);
  float hr = hrBpm;
  put16(p + 1, hr > 0 ? (uint16_t)(hr * 10.0f + 0.5f) : 0);
  put32(p + 3, beatCount);
  put16(p + 7, (uint16_t)((float)pubRate * 10.0f + 0.5f));
  put16(p + 9, clamp16(totOvf));
  put16(p + 11, clamp16(totTag));
  put16(p + 13, clamp16(totWd));
  p[15] = (uint8_t)pubRegBad;
  put32(p + 16, millis() / 1000UL);
  statChr.setValue(p, sizeof(p));            // fuer Lesezugriffe
  if (statChr.getSubscribedCount() > 0) {
    if (!statChr.notify(p, sizeof(p))) bleFail++;
  }
}

void bleSendEvtMeta() {
  uint8_t p[17];
  memset(p, 0, sizeof(p));
  p[0] = evState;
  p[1] = evPresses;
  put16(p + 2, evId);
  put32(p + 4, evLen);
  put32(p + 8, evPre);
  p[12] = evType;                               // V35: Art des Ereignisses
  put32(p + 13, evStartSeq);                    // V35: Sample-Nummer des Beginns
  if (!evtChr) return;
  evtChr.setValue(p, sizeof(p));
  if (evtChr.getSubscribedCount() > 0) {
    if (!evtChr.notify(p, sizeof(p))) bleFail++;
  }
}

void bleSetTimeVal() {                          // V36: Lesewert der Eigenschaft TIME (11 Byte)
  if (!timeChr) return;
  uint8_t p[11];
  put32(p, devEpoch());
  p[4] = timeState;
  put32(p + 5, timeAtBoot);
  put16(p + 9, bootCount);
  timeChr.setValue(p, sizeof(p));
}

void bleSetLogMeta() {                          // Lesewert der Eigenschaft LOG
  if (!logChr) return;
  uint8_t p[20];
  memset(p, 0, sizeof(p));
  put16(p, bootId);
  uint32_t sw, sl, sf;
  rlogSnapshot(sw, sl, sf);
  put32(p + 2, sw);
  put32(p + 6, sf);
  put32(p + 10, sl);
  put32(p + 14, ringHead);
  p[18] = (uint8_t)(mkCount > 255 ? 255 : mkCount);
  logChr.setValue(p, sizeof(p));
}

void bleTask(void *arg) {
  uint32_t sent = ringHead;
  uint32_t beatSent = beatCount;
  uint32_t lastStatusMs = 0;
  for (;;) {
    // ---- EKG-Samples ----
    if (ecgChr.getSubscribedCount() > 0) {
      uint32_t head = ringHead;
      if (head - sent > 2048) sent = head - 40;          // zu weit zurueck: aufholen
      int burst = 0;
      while (head - sent >= 5 && burst < 4) {
        uint8_t p[20];
        put32(p, sent);
        p[4] = 5;
        for (int i = 0; i < 5; i++) {
          int32_t v = ring[(sent + i) & RING_MASK];
          p[5 + i * 3 + 0] = v & 0xFF;
          p[5 + i * 3 + 1] = (v >> 8) & 0xFF;
          p[5 + i * 3 + 2] = (v >> 16) & 0xFF;
        }
        if (!ecgChr.notify(p, sizeof(p))) bleFail++; else bleSentPkts++;
        sent += 5;
        burst++;
      }
    } else {
      sent = ringHead;
    }

    // ---- R-Zacken ----
    if (beatChr.getSubscribedCount() > 0) {
      uint32_t bc = beatCount;
      if (bc - beatSent > BEAT_RING) beatSent = bc - BEAT_RING;
      while (beatSent != bc) {
        uint8_t p[6];
        put32(p, beatSeqRing[beatSent % BEAT_RING]);
        float hr = hrBpm;
        put16(p + 4, hr > 0 ? (uint16_t)(hr * 10.0f + 0.5f) : 0);
        if (!beatChr.notify(p, sizeof(p))) bleFail++;
        beatSent++;
      }
    } else {
      beatSent = beatCount;
    }

    // ---- Situationsspeicher (V32) ----
    if (evMetaDirty || (evState == 1 && (millis() - lastEvMetaMs) >= 2000UL)) {
      evMetaDirty = false;
      lastEvMetaMs = millis();
      bleSendEvtMeta();
    }
    if (evSending && evBuf && evdChr && evdChr.getSubscribedCount() > 0) {
      int eb = 0;
      while (evSending && eb < 2) {
        uint32_t idx = evSendIdx, total = evLen;
        if (idx >= total) { evSending = false; break; }
        uint8_t p[19];
        uint8_t n = (total - idx >= 7) ? 7 : (uint8_t)(total - idx);
        put32(p, idx);
        p[4] = n;
        for (uint8_t i = 0; i < n; i++) put16(p + 5 + 2 * i, evBuf[idx + i]);
        if (!evdChr.notify(p, 5 + 2 * n)) break;   // Warteschlange voll: naechste Runde nochmal
        evSendIdx = idx + n;
        eb++;
      }
    }

    // ---- Rhythmus-Protokoll senden (V35) ----
    if (logSending && logChr && logChr.getSubscribedCount() > 0) {
      int lb = 0;
      while (logSending && lb < 3) {
        uint8_t p[20];
        if (logPhase == 0) {
          if (logSendOff < rlogFirstOff) logSendOff = rlogFirstOff;     // Daten wurden inzwischen ueberschrieben
          if (logSendOff >= logEndSnap) { logPhase = 1; continue; }
          uint32_t n = logEndSnap - logSendOff;
          if (n > 14) n = 14;
          p[0] = 0;
          put32(p + 1, logSendOff);
          p[5] = (uint8_t)n;
          for (uint32_t i = 0; i < n; i++) p[6 + i] = rlog[(logSendOff + i) % RLOG_CAP];
          if (!logChr.notify(p, 6 + n)) break;
          logSendOff = logSendOff + n;
          lb++;
        } else if (logPhase == 1) {
          if (mkSendIdx >= mkSnap) { logPhase = 2; continue; }
          Mk m = mkArr[mkSendIdx % MK_CAP];
          p[0] = 1;
          put32(p + 1, m.seq);
          p[5] = m.type;
          put16(p + 6, m.len);
          if (!logChr.notify(p, 8)) break;
          mkSendIdx = mkSendIdx + 1;
          lb++;
        } else {
          p[0] = 2;
          put32(p + 1, logEndSnap);
          put32(p + 5, logSnapBeatSeq);
          put32(p + 9, logSnapCur);
          uint32_t first = mkSnap > MK_CAP ? mkSnap - MK_CAP : 0;
          p[13] = (uint8_t)(mkSnap - first);
          if (!logChr.notify(p, 14)) break;
          logSending = false;
        }
      }
    }

    // ---- Temperaturverlauf senden (V41: stufenweise) ----
    if (tmpSending && tempChr && tempChr.getSubscribedCount() > 0) {
      int tb = 0;
      while (tmpSending && tb < 3) {
        uint8_t p[20];
        if (tmpTier >= TH_TIERS) {                     // Ende
          p[0] = 0x12; p[1] = TH_TIERS;
          if (!tempChr.notify(p, 2)) break;
          tmpSending = false;
        } else if (tmpSendIdx == 0xFFFF) {             // Kopf der Stufe
          p[0] = 0x13; p[1] = tmpTier; put16(p + 2, tmpSnapN[tmpTier]); put16(p + 4, TH_SEC[tmpTier]); put16(p + 6, tmpSnapAge[tmpTier]);
          if (!tempChr.notify(p, 8)) break;
          tmpSendIdx = 0;
        } else if (tmpSendIdx >= tmpSnapN[tmpTier]) {  // naechste Stufe
          tmpTier++;
          tmpSendIdx = 0xFFFF;
        } else {
          uint16_t n = tmpSnapN[tmpTier] - tmpSendIdx;
          if (n > 7) n = 7;
          p[0] = 0x14; p[1] = tmpTier; put16(p + 2, tmpSendIdx); p[4] = (uint8_t)n;
          for (uint16_t i = 0; i < n; i++) {           // Index 0 = aeltester, N-1 = laufender Platz
            int16_t v = thRel(tmpTier, (uint16_t)(tmpSnapN[tmpTier] - 1 - (tmpSendIdx + i)));
            put16(p + 5 + 2 * i, (uint16_t)v);
          }
          if (!tempChr.notify(p, 5 + 2 * n)) break;
          tmpSendIdx += n;
        }
        tb++;
      }
    }

    // ---- Status 1 Hz ----
    uint32_t now = millis();
    if (now - lastStatusMs >= 1000UL) {
      lastStatusMs = now;
      bleSendStatus();
      bleSetLogMeta();
      bleSetTimeVal();
      if (!tmpSending) bleSetTempVal();
    }
    vTaskDelay(pdMS_TO_TICKS(10));
  }
}

void startBle() {
  BTStatus st = BLE.begin("MadWorld-EKG");
  if (!st) { Serial.printf("BLE FEHLER: %s\n", st.toString()); return; }
  BLE.setPower(BLE_TX_DBM);

  BLEServer server = BLE.createServer();
  server.onConnect([](BLEServer s, const BLEConnInfo &conn) {
    bleConnected = true;
    evMetaDirty = true;
    Serial.printf("BLE: Heap frei beim Verbinden: %u Byte\n", (unsigned)ESP.getFreeHeap());
    Serial.printf("BLE: Client verbunden %s (MTU %d)\n",
                  conn.getAddress().toString().c_str(), conn.getMTU());
  });
  server.onDisconnect([](BLEServer s, const BLEConnInfo &conn, uint8_t reason) {
    bleConnected = false;
    Serial.printf("BLE: Client getrennt (Grund 0x%02X), Werbung neu gestartet\n", reason);
    BLE.startAdvertising();
  });

  BLEService svc = server.createService(SVC_UUID, 30);   // V33: 30 statt 15 Handles (V32 brauchte 20)
  // Die Bibliothek verlangt: Lese-Berechtigung nur zusammen mit Lese-Eigenschaft.
  // (V19/V20 hatten Notify + ReadOpen -> wurde abgelehnt, Eigenschaft fehlte.)
  ecgChr  = svc.createCharacteristic(ECG_UUID,  BLEProperty::Read | BLEProperty::Notify,
                                     BLEPermission::ReadOpen);
  beatChr = svc.createCharacteristic(BEAT_UUID, BLEProperty::Read | BLEProperty::Notify,
                                     BLEPermission::ReadOpen);
  statChr = svc.createCharacteristic(STAT_UUID, BLEProperty::Read | BLEProperty::Notify,
                                     BLEPermission::ReadOpen);
  ctrlChr = svc.createCharacteristic(CTRL_UUID, BLEProperty::Read | BLEProperty::Write,
                                     BLEPermission::ReadWriteOpen);
  // Pruefen, ob die Bibliothek alle vier Eigenschaften angenommen hat
  if (!ecgChr || !beatChr || !statChr || !ctrlChr) {
    Serial.printf("BLE FEHLER: Eigenschaft abgelehnt (EKG %s, BEAT %s, STATUS %s, STEUER %s)\n",
                  ecgChr ? "ok" : "FEHLT", beatChr ? "ok" : "FEHLT",
                  statChr ? "ok" : "FEHLT", ctrlChr ? "ok" : "FEHLT");
    return;
  }
  Serial.println("BLE: 4 Eigenschaften angelegt (EKG, BEAT, STATUS, STEUER)");
  // V31: Versionskennung (ein Fehler hier darf den Rest nicht verhindern)
  infoChr = svc.createCharacteristic(INFO_UUID, BLEProperty::Read, BLEPermission::ReadOpen);
  if (infoChr) {
    const char *fwText = FW_INFO;
    infoChr.setValue((const uint8_t *)fwText, strlen(fwText));
    Serial.printf("BLE: Versionskennung angelegt: %s\n", fwText);
  } else {
    Serial.println("BLE: Versionskennung (INFO) wurde abgelehnt, App zeigt dann keine Version");
  }
  // V32: Situationsspeicher (Fehler hier darf den Rest nicht verhindern)
  evtChr = svc.createCharacteristic(EVT_UUID, BLEProperty::Read | BLEProperty::Notify, BLEPermission::ReadOpen);
  evdChr = svc.createCharacteristic(EVD_UUID, BLEProperty::Read | BLEProperty::Notify, BLEPermission::ReadOpen);
  if (evtChr && evdChr) {
    uint8_t z[12];
    memset(z, 0, sizeof(z));
    evtChr.setValue(z, sizeof(z));
    Serial.println("BLE: Situationsspeicher-Eigenschaften angelegt (EVT, EVD)");
  } else {
    Serial.println("BLE: Situationsspeicher (EVT/EVD) wurde abgelehnt, App zeigt dann keinen Situationsspeicher");
  }
  // V35: Rhythmus-Protokoll
  logChr = svc.createCharacteristic(LOG_UUID, BLEProperty::Read | BLEProperty::Notify, BLEPermission::ReadOpen);
  if (logChr) {
    bleSetLogMeta();
    Serial.println("BLE: Rhythmus-Protokoll-Eigenschaft angelegt (LOG)");
  } else {
    Serial.println("BLE: Rhythmus-Protokoll (LOG) wurde abgelehnt, App kann nichts nachholen");
  }
  // V36: Datum und Uhrzeit
  timeChr = svc.createCharacteristic(TIME_UUID, BLEProperty::Read | BLEProperty::Write, BLEPermission::ReadWriteOpen);
  if (timeChr) {
    bleSetTimeVal();
    timeChr.onWrite([](BLECharacteristic &c, const BLEConnInfo &conn) {
      size_t len = 0;
      const uint8_t *d = c.getValue(&len);
      if (len >= 4) {
        uint32_t e = (uint32_t)d[0] | ((uint32_t)d[1] << 8) | ((uint32_t)d[2] << 16) | ((uint32_t)d[3] << 24);
        timeSet(e);
        bleSetTimeVal();
      }
    });
    Serial.println("BLE: Zeit-Eigenschaft angelegt (TIME)");
  } else {
    Serial.println("BLE: Zeit (TIME) wurde abgelehnt, Geraet kennt dann keine Uhrzeit");
  }
  // V40: Temperatur
  tempChr = svc.createCharacteristic(TEMP_UUID, BLEProperty::Read | BLEProperty::Notify, BLEPermission::ReadOpen);
  if (tempChr) {
    bleSetTempVal();
    Serial.println("BLE: Temperatur-Eigenschaft angelegt (TEMP)");
  } else {
    Serial.println("BLE: Temperatur (TEMP) wurde abgelehnt, App zeigt dann keine Temperatur");
  }
  uint8_t zero = 0;
  ctrlChr.setValue(&zero, 1);
  ctrlChr.onWrite([](BLECharacteristic &c, const BLEConnInfo &conn) {
    size_t len = 0;
    const uint8_t *d = c.getValue(&len);
    if (len >= 1 && d[0] <= 2) {
      modeReq = d[0];
      Serial.printf("BLE: Betriebsart angefordert: %u\n", (unsigned)d[0]);
    } else if (len >= 1 && d[0] >= 3 && d[0] <= 5) {
      evCommand(d, len);                          // V32: Situationsspeicher abrufen
    } else if (len >= 1 && (d[0] == 6 || d[0] == 7)) {
      logCommand(d, len);                         // V35: Rhythmus-Protokoll abrufen
    } else if (len >= 1 && d[0] == 8) {           // V40: Temperaturverlauf abrufen
      const uint32_t nowMs = millis();
      uint16_t total = 0;
      for (uint8_t t2 = 0; t2 < TH_TIERS; t2++) { tmpSnapN[t2] = thCount(t2); tmpSnapAge[t2] = thAgeSec(t2, nowMs); total += tmpSnapN[t2]; }
      tmpTier = 0;
      tmpSendIdx = 0xFFFF;
      tmpSending = true;
      Serial.printf("Temperatur: Verlauf wird gesendet (%u Plaetze in %d Stufen)\n", (unsigned)total, (int)TH_TIERS);
    }
  });

  BTStatus ss = server.start();
  if (!ss) { Serial.printf("BLE Server FEHLER: %s\n", ss.toString()); return; }
  BLEAdvertising adv = BLE.getAdvertising();
  adv.addServiceUUID(SVC_UUID);
  adv.setInterval(1000, 1000);      // seltene Werbepakete = weniger Funkstoerung (V20)
  BTStatus as = adv.start();
  if (!as) { Serial.printf("BLE Werbung FEHLER: %s\n", as.toString()); return; }

  Serial.printf("BLE aktiv: Name %s, Sendeleistung %d dBm, warte auf Client\n",
                BLE.getDeviceName().c_str(), (int)BLE.getPower());
  xTaskCreatePinnedToCore(bleTask, "ble", 8192, NULL, 1, NULL, 0);
}

const char *modeName(uint8_t m) {
  return m == 1 ? "SIMULATION" : (m == 2 ? "ELEKTRODEN" : (m == 3 ? "ZUORDNUNGSTEST" : "KALIBRIERUNG"));
}

// ==============================================
// BERICHTE
// ==============================================

void report10(uint32_t nowMs) {
  if (nowMs - start10Ms < 10000UL) return;
  uint32_t nowUs = micros();
  double sec = (uint32_t)(nowUs - start10Us) / 1e6;
  start10Ms = nowMs;
  start10Us = nowUs;

  uint32_t fall, n, mn, mx;
  uint64_t sum;
  portENTER_CRITICAL(&isrMux);
  fall = isrFall; n = isrEdgeN; sum = isrEdgeSum;
  mn = isrEdgeMin; mx = isrEdgeMax;
  isrFall = 0; isrEdgeN = 0; isrEdgeSum = 0;
  isrEdgeMin = 0xFFFFFFFFUL; isrEdgeMax = 0;
  portEXIT_CRITICAL(&isrMux);

  Serial.println();
  Serial.println("---------- V42  10 s ----------");
  Serial.printf("Samples %lu in %.3f s -> %.3f /s | Chipsignal %ld..%ld (Spanne %ld)\n",
                (unsigned long)s10, sec, s10 / sec,
                (long)(hasV10 ? vmin10 : 0), (long)(hasV10 ? vmax10 : 0),
                (long)(hasV10 ? vmax10 - vmin10 : 0));
  Serial.printf("FIFO: Reads %lu, EOF %lu, leer %lu, max/Auslesung %lu, Ueberlaeufe %lu, Tag-Fehler %lu\n",
                (unsigned long)reads10, (unsigned long)eof10, (unsigned long)empty10,
                (unsigned long)maxBurst10, (unsigned long)ovf10, (unsigned long)tagErr10);
  if (n > 0) {
    double mean = (double)sum / n;
    Serial.printf("INT2: %lu Flanken, Intervall mittel %.1f us (%.3f Hz), min %lu, max %lu\n",
                  (unsigned long)fall, mean, 1e6 / mean,
                  (unsigned long)mn, (unsigned long)mx);
  } else {
    Serial.printf("INT2: %lu Flanken (keine Intervalle)\n", (unsigned long)fall);
  }
  Serial.printf("Watchdog-Lesungen (kein INT2 in 50 ms): %lu | STATUS-EOVF: %lu\n",
                (unsigned long)wd10, (unsigned long)statusEovf10);
  if (calN10 > 0) {
    double idx = (double)calIdx10 / calN10;
    double per = (double)calUs10 / calN10 / 1e6;
    Serial.printf("Kalibrierung: %.4f Hz, %.3f Samples/Periode (%lu Perioden)\n",
                  1.0 / per, idx, (unsigned long)calN10);
  }

  // Herz
  float hr = hrBpm;
  Serial.printf("EKG [%s]: Schlaege %lu in 10 s | ", modeName(modeCur),
                (unsigned long)beats10);
  if (hr > 0) {
    Serial.printf("Herzfrequenz %.1f /min", hr);
    if (beats10 >= 2)
      Serial.printf(" | RR %lu..%lu ms",
                    (unsigned long)(rrMin10 * 1000UL / FS_HZ),
                    (unsigned long)(rrMax10 * 1000UL / FS_HZ));
    Serial.println();
  } else {
    Serial.println("Herzfrequenz --- (Lernphase oder kein Signal)");
  }
  Serial.printf("BLE: %s | Pakete gesendet %lu, Sendefehler %lu\n",
                bleConnected ? "verbunden" : "nicht verbunden",
                (unsigned long)bleSentPkts, (unsigned long)bleFail);

  int bad = checkRegs(false);
  Serial.println(bad == 0 ? "Register: alle OK" : "WARNUNG: Registerabweichung!");
  if (ovf10)        Serial.println("WARNUNG: FIFO-Ueberlauf aufgetreten!");
  if (wd10 > 5)     Serial.println("WARNUNG: INT2 liefert zu selten Flanken (Watchdog greift)!");
  if (tagErr10)     Serial.println("WARNUNG: ungueltige FIFO-Tags!");
  if (leadOff)      Serial.println("ALARM: Elektrode ab (DCLOFFINT)!");
  if (noSignal)     Serial.println("ALARM: kein Herzschlag erkannt (> 5 s)!");
  if (saturated)    Serial.println("ALARM: Eingang uebersteuert!");
  if (art10)        Serial.printf("WARNUNG: %lu Stoerwerte (Sprung > 40000) ersetzt - Funk/Kabel?\n",
                                  (unsigned long)art10);
  Serial.println("-------------------------------");
  tagErr10 += art10;                // fuer Ampel/Status als Datenfehler zaehlen
  tagErr60 += art10;
  art10 = 0;

  // Status fuer die Weboberflaeche veroeffentlichen
  pubRate    = (float)(s10 / sec);
  pubSamples = s10;
  pubIntHz   = (n > 0) ? (float)(1e6 / ((double)sum / n)) : 0;
  pubIntMin  = (n > 0) ? mn : 0;
  pubIntMax  = (n > 0) ? mx : 0;
  pubCalHz   = (calN10 > 0) ? (float)(1.0 / ((double)calUs10 / calN10 / 1e6)) : 0;
  pubCalIdx  = (calN10 > 0) ? (float)((double)calIdx10 / calN10) : 0;
  pubOvf = ovf10; pubTag = tagErr10; pubWd = wd10;
  pubEmpty = empty10; pubBurst = maxBurst10;
  pubVmin = hasV10 ? vmin10 : 0;
  pubVmax = hasV10 ? vmax10 : 0;
  pubBeats = beats10;
  pubRrMin = (beats10 >= 2) ? rrMin10 * 1000UL / FS_HZ : 0;
  pubRrMax = (beats10 >= 2) ? rrMax10 * 1000UL / FS_HZ : 0;
  pubRegBad = bad;
  totOvf += ovf10; totWd += wd10; totTag += tagErr10;
  pubOk = (fabs(pubRate - 128.0f) < 0.5f) && ovf10 == 0 && tagErr10 == 0 &&
          wd10 <= 5 && bad == 0;
  pubValid = true;

  s10 = reads10 = eof10 = empty10 = 0;
  ovf10 = tagErr10 = wd10 = maxBurst10 = statusEovf10 = 0;
  hasV10 = false;
  calN10 = 0; calIdx10 = 0; calUs10 = 0;
  beats10 = 0; rrMin10 = 0xFFFFFFFFUL; rrMax10 = 0;
}

void report60(uint32_t nowMs) {
  if (nowMs - start60Ms < 60000UL) return;
  uint32_t nowUs = micros();
  double sec = (uint32_t)(nowUs - start60Us) / 1e6;
  start60Ms = nowMs;
  start60Us = nowUs;

  double expected = sec * 128.0;
  double diff = s60 - expected;

  Serial.println();
  Serial.println("================================");
  Serial.println(" V42 LANGZEITTEST 60 s");
  Serial.println("================================");
  Serial.printf("Samples: %lu in %.3f s -> %.3f /s (Soll 128)\n",
                (unsigned long)s60, sec, s60 / sec);
  Serial.printf("Soll bei 128 Hz: %.0f | Differenz: %.1f (%.3f %%)\n",
                expected, diff, diff * 100.0 / expected);
  Serial.printf("FIFO-Ueberlaeufe %lu | Tag-Fehler %lu | Watchdog-Lesungen %lu\n",
                (unsigned long)ovf60, (unsigned long)tagErr60, (unsigned long)wd60);
  if (calN60 > 0) {
    double idx = (double)calIdx60 / calN60;
    double per = (double)calUs60 / calN60 / 1e6;
    Serial.printf("Kalibrierung: %.4f Hz, %.3f Samples/Periode (%lu Perioden)\n",
                  1.0 / per, idx, (unsigned long)calN60);
  }
  bool good = (fabs(diff) <= 3.0) && ovf60 == 0 && tagErr60 == 0;
  Serial.println(good ? "BEWERTUNG: IN ORDNUNG" : "BEWERTUNG: PRUEFEN");
  Serial.println("================================");

  s60 = ovf60 = tagErr60 = wd60 = 0;
  calN60 = 0; calIdx60 = 0; calUs60 = 0;
}

// ==============================================
// SETUP
// ==============================================

#include "Anzeige.h"

void failRestart(const char *msg) {
  Serial.println(msg);
  if (oled.present) {                           // V37: Fehler auch auf dem Display
    oled.power(true);
    oled.clear();
    oled.text(0, 0, "FEHLER", 2);
    oled.text(0, 24, "MAX30003 nicht");
    oled.text(0, 34, "erreichbar");
    oled.text(0, 50, "Neustart in 5 s");
    oled.show();
    while (oled.dirty || oled.busy()) oled.service();
  }
  Serial.println("Neustart in 5 s ...");
  uint32_t t0 = millis();
  while (millis() - t0 < 5000) { updateLED(); delay(5); }
  ESP.restart();
}

void setup() {
  Serial.setTxBufferSize(8192);   // lange Reports blockieren die Loop nicht
  Serial.begin(115200);
  delay(1500);

  pinMode(ECG_CS, OUTPUT);
  digitalWrite(ECG_CS, HIGH);
  pinMode(ECG_INT2, INPUT_PULLUP);
  pinMode(LED_PIN, OUTPUT);
  pinMode(BTN_PIN, INPUT_PULLUP);                // V32: Taste BOOT (GPIO 0)
  evInit();
  bootId = (uint16_t)(esp_random() & 0xFFFF);    // V35: aendert sich bei jedem Start (die App erkennt einen Neustart)
  timeLoad();                                    // V36: gesicherte Zeit und Neustartzaehler aus dem Flash
  uiInit();
  tempInit();                                    // V39: Temperatursensor (falls angeschlossen)                                      // V37: Display (falls angeschlossen)
  Serial.printf("Start-Kennung %u, Rhythmus-Protokoll %u Byte, Marker %u\n", (unsigned)bootId, (unsigned)RLOG_CAP, (unsigned)MK_CAP);
  {
    esp_partition_iterator_t it = esp_partition_find(ESP_PARTITION_TYPE_ANY, ESP_PARTITION_SUBTYPE_ANY, NULL);
    while (it != NULL) {
      const esp_partition_t *pt = esp_partition_get(it);
      Serial.printf("Partition %-10s Typ %d Untertyp 0x%02X Adresse 0x%06lX Groesse %lu Byte\n", pt->label, (int)pt->type,
                    (int)pt->subtype, (unsigned long)pt->address, (unsigned long)pt->size);
      it = esp_partition_next(it);
    }
    esp_partition_iterator_release(it);
  }
  ledStartMs = millis();

  SPI.begin(ECG_SCK, ECG_MISO, ECG_MOSI, ECG_CS);

  Serial.println();
  Serial.println("================================");
  Serial.println(" MAD WORLD LAB 73");
  Serial.println(" MAX30003 EKG-MONITOR V42");
  Serial.println(" Kompiliert: " __DATE__ " " __TIME__);
  Serial.println("================================");

  startBle();                       // Funk zuerst hochfahren, dann messen
  if (!connectChip()) failRestart("FEHLER: MAX30003 nicht erreichbar.");
  Serial.println("MAX30003 erkannt.");

  // Bewaehrte Bibliotheksinitialisierung (unveraendert)
  ecg.begin();
  ecg.setSamplingRate(SR_128);
  delay(100);

  genAtStart  = readReg(REG_CNFG_GEN);
  rtorAtStart = readReg(REG_CNFG_RTOR1);
  uint32_t mngrBase = readReg(REG_MNGR_INT) & ~EFIT_MASK;   // EFIT=0
  mngrExpected = mngrBase;
  expGen = genAtStart;

  Serial.println();
  Serial.println("--- Konfiguration (mit Ruecklesen) ---");
  bool ok = true;
  ok &= writeVerify("EN_INT",    REG_EN_INT,    EN_INT_VALUE);
  ok &= writeVerify("EN_INT2",   REG_EN_INT2,   0x000000UL | INT2_TYPE);
  ok &= writeVerify("CNFG_CAL",  REG_CNFG_CAL,  CAL_CONFIG);
  ok &= writeVerify("CNFG_EMUX", REG_CNFG_EMUX, EMUX_CONFIG);
  ok &= writeVerify("MNGR_INT",  REG_MNGR_INT,  mngrBase);
  writeReg(REG_SYNCH, 0);
  fifoReset();
  ok &= writeVerify("EN_INT2",   REG_EN_INT2,   EN2_VALUE);

  if (readReg(REG_CNFG_ECG) != ECG_CONFIG) ok = false;
  Serial.println("--- Registerstand ---");
  int bad = checkRegs(true);
  if (!ok || bad) failRestart("FEHLER: Registerkonfiguration stimmt nicht.");

  // Simulation und Detektor vorbereiten, dann WLAN starten
  simInit();
  detReset(0);
  Serial.println();

  // Interrupt erst nach fertiger Konfiguration anhaengen,
  // dann einmal leeren (INT2 liegt evtl. schon LOW -> keine Flanke).
  attachInterrupt(digitalPinToInterrupt(ECG_INT2), isrInt2, FALLING);
  serviceFIFO();
  s10 = s60 = 0;
  sampleIndex = 0;
  beats10 = 0; rrMin10 = 0xFFFFFFFFUL; rrMax10 = 0;

  Serial.println();
  if (START_MODE != 0) modeReq = START_MODE;    // Zuordnungstest startet von selbst
  else modeReq = cfg.src ? 2 : 0;               // V38: Start-Quelle aus den Einstellungen (Standard: Elektroden, live)
  Serial.printf("V42 laeuft: Start in Betriebsart %s (Einstellung Start-Quelle). Blaue LED zeigt die EKG-Kurve. Taste BOOT (GPIO 0): mit Display 1x/2x/lang/3x, ohne Display jeder Druck = Situationsspeicher.\n", cfg.src ? "ELEKTRODEN" : "KALIBRIERUNG");
  Serial.println("Sicherheit: keine Elektroden an Menschen (USB, keine Isolation)!");

  uint32_t nowMs = millis();
  uint32_t nowUs = micros();
  start10Ms = start60Ms = lastStatusMs = nowMs;
  start10Us = start60Us = nowUs;
  lastReadUs = nowUs;
}

// ==============================================
// ZUORDNUNGSTEST (Modus 3): wird bei jeder STATUS-Lesung aufgerufen
// ==============================================

static const char *diagName(int ph) {
  static const char *n[] = {"GRUNDZUSTAND", "FENSTER 1 (gelb)", "FENSTER 2 (gruen)", "FENSTER 3 (rot)"};
  return n[ph < 0 ? 0 : ph];
}

void diagSummary(int ph) {
  if (ph < 0 || ph > 3 || !wHave[ph]) return;
  Serial.printf("### ZUSAMMENFASSUNG %s: groesster Sprung %+ld, kleinster Sprung %+ld, Signal %ld..%ld, "
                "Lead-Off gesehen PH=%d PL=%d NH=%d NL=%d\n",
                diagName(ph), (long)wJmax[ph], (long)wJmin[ph], (long)wSmin[ph], (long)wSmax[ph],
                (wFlags[ph] >> 3) & 1, (wFlags[ph] >> 2) & 1, (wFlags[ph] >> 1) & 1, wFlags[ph] & 1);
}

void diagVerdict() {
  if (!wHave[0] || !wHave[1] || !wHave[2] || !wHave[3]) return;
  int32_t base = max(abs(wJmax[0]), abs(wJmin[0]));
  int32_t thr = max(3 * base, (int32_t)3000);
  Serial.println("### AUSWERTUNG (Schwelle fuer Sprung: " + String((long)thr) + " Counts, Grundrauschen " + String((long)base) + ")");
  static const char *farbe[] = {"", "gelb", "gruen", "rot"};
  for (int w = 1; w <= 3; w++) {
    bool neg = wJmin[w] < -thr, pos = wJmax[w] > thr;
    const char *s;
    if (neg && !pos)      s = "negativer Sprung -> Signaleingang ECGP (LA, linker Arm)";
    else if (pos && !neg) s = "positiver Sprung -> Signaleingang ECGN (RA, rechter Arm)";
    else if (pos && neg)  s = "Spruenge in beide Richtungen -> Signaleingang, Richtung unklar";
    else                  s = "kein Sprung -> vermutlich RL (Referenz) oder nicht erkennbar";
    Serial.printf("###   Fenster %d (%s): %s\n", w, farbe[w], s);
  }
}

void diagStep(uint32_t nowMs, uint32_t st) {
  uint32_t t = nowMs - diagStartMs;
  int ph = diagPhase(t);
  if (ph != diagLastPhase) {
    if (diagLastPhase >= 0 && diagLastPhase <= 3) diagSummary(diagLastPhase);   // Fenster beendet
    if (diagLastPhase == -3 && ph == 0) { diagVerdict(); diagInit(); }           // Zyklus beendet
    diagLastPhase = ph;
    if (ph == 0)      Serial.println("### GRUNDZUSTAND: alle Leitungen offen");
    else if (ph > 0)  Serial.printf("### %s: jetzt Leitung mit GND verbinden und 20 s fest halten (LED an)\n", diagName(ph));
    else              Serial.printf("### loslassen nach Fenster %d (LED aus)\n", -ph);
  }
  int wi = (ph >= 0) ? ph : 0;                   // Loslassen-Phasen zaehlen nicht in die Fenster
  if (ph >= 0 && dHave) {
    if (!wHave[wi]) { wJmax[wi] = dJmax; wJmin[wi] = dJmin; wSmin[wi] = dSmin; wSmax[wi] = dSmax; wHave[wi] = true; }
    else {
      if (dJmax > wJmax[wi]) wJmax[wi] = dJmax;
      if (dJmin < wJmin[wi]) wJmin[wi] = dJmin;
      if (dSmin < wSmin[wi]) wSmin[wi] = dSmin;
      if (dSmax > wSmax[wi]) wSmax[wi] = dSmax;
    }
    wFlags[wi] |= (uint8_t)(st & 0x0F);
  }
  Serial.printf("D %6.2f ph=%d ST=0x%06lX PH=%d PL=%d NH=%d NL=%d OFF=%d sprung %+ld..%+ld sig %ld..%ld\n",
                t / 1000.0, ph, (unsigned long)st,
                (int)((st >> 3) & 1), (int)((st >> 2) & 1), (int)((st >> 1) & 1), (int)(st & 1),
                (int)((st >> 20) & 1), (long)dJmin, (long)dJmax, (long)dSmin, (long)dSmax);
  dHave = false;
}

// ==============================================
// BETRIEBSART WECHSELN (nur aus der Loop aufrufen)
// ==============================================

void applyMode(uint8_t m) {
  // Sicherer Zwischenzustand: Eingangsschalter zuerst oeffnen, keine Kalibrierung.
  // (Datenblatt: bei angeschlossenem Probanden duerfen keine Kalibriersignale anliegen.)
  writeReg(REG_CNFG_EMUX, EMUX_OPEN);
  if (m >= 2) {
    writeReg(REG_CNFG_CAL, ELEC_CAL);
    writeReg(REG_CNFG_GEN, m == 3 ? ELEC_GEN_DIAG : ELEC_GEN);
    delay(50);
    writeReg(REG_CNFG_EMUX, ELEC_EMUX);
    expGen = (m == 3) ? ELEC_GEN_DIAG : ELEC_GEN; expCal = ELEC_CAL; expEmux = ELEC_EMUX;
  } else {
    writeReg(REG_CNFG_CAL, CAL_CONFIG);
    writeReg(REG_CNFG_GEN, genAtStart);
    delay(50);
    writeReg(REG_CNFG_EMUX, EMUX_CONFIG);
    expGen = genAtStart; expCal = CAL_CONFIG; expEmux = EMUX_CONFIG;
  }
  writeReg(REG_SYNCH, 0);
  fifoReset();

  modeCur = m;
  simOn   = (m == 1);
  elecOn  = (m >= 2);
  diagStartMs = millis(); diagIpolMs = diagStartMs; diagIpol = 0; diagLastPhase = -9;
  diagInit();
  detAbs  = elecOn;
  simPhase = 0;
  leadOff = noSignal = saturated = false;
  lastSatMs = 0;
  haveGoodS = false;
  detReset(ringHead);
  preCount = 0;                                 // V32: Vorpuffer gilt nur fuer eine Quelle

  Serial.printf("Betriebsart gewechselt: %s\n", modeName(m));
  int bad = checkRegs(true);
  Serial.println(bad == 0 ? "Register nach Wechsel: alle OK" : "WARNUNG: Registerabweichung nach Wechsel!");
}

// ==============================================
// LOOP
// ==============================================

void loop() {
  updateLED();
  if (oled.present) uiTick(millis());           // V37: Display und Taste (1x/2x/3x/lang)
  else handleButton();                          // V32: ohne Display: jeder Druck = Situationsspeicher
  ruleTick(millis());                           // V35: Regeln auf dem Geraet
  timeTick(millis());                           // V36: Zeit alle 10 min im Flash sichern
  if (!isrPending) tempTick(millis());          // V39: Temperatursensor 1x pro Sekunde

  // Quellenwechsel (vom Webserver angefordert) nur hier uebernehmen
  if (modeReq != modeCur) applyMode(modeReq);

  uint32_t nowUs = micros();
  if (isrPending) {
    isrPending = false;
    lastReadUs = nowUs;
    serviceFIFO();
  } else if ((uint32_t)(nowUs - lastReadUs) >= WATCHDOG_US) {
    wd10++; wd60++;
    lastReadUs = nowUs;
    serviceFIFO();
  }

  uint32_t nowMs = millis();
  // STATUS: 1x pro Sekunde, im Elektroden-Modus 4x pro Sekunde (Elektrodenabfall)
  uint32_t statusEvery = elecOn ? 250UL : STATUS_MS;
  if (nowMs - lastStatusMs >= statusEvery) {
    lastStatusMs = nowMs;
    uint32_t st = readReg(REG_STATUS);
    if (st & STATUS_EOVF) statusEovf10++;
    if (elecOn) {
      bool off = (st & STATUS_DCLOFF) != 0;
      if (off && !leadOff)
        Serial.printf("Elektrode ab! STATUS 0x%06lX (PH %d PL %d NH %d NL %d)\n", (unsigned long)st,
                      (int)((st >> 3) & 1), (int)((st >> 2) & 1), (int)((st >> 1) & 1), (int)(st & 1));
      if (!off && leadOff) Serial.println("Elektroden wieder angelegt.");
      leadOff = off;
      if (modeCur == 3) diagStep(nowMs, st);
    }
  }
  if (elecOn) {
    noSignal  = (nowMs - lastBeatMs) > 5000UL;
    saturated = (nowMs - lastSatMs) < 2000UL && lastSatMs != 0;
  }

  report10(nowMs);
  report60(nowMs);
}
