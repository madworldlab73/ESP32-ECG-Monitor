// ==============================================
// MAD WORLD LAB 73 - Display-Oberflaeche und Tastenbedienung (V41)
// Wird im Sketch vor setup() eingebunden und nutzt dessen Variablen (hrBpm, modeCur, leadOff, ...).
//
// BEDIENUNG mit der einen Taste BOOT (GPIO 0):
//   1x kurz   naechster Bildschirm            (in den Einstellungen: Wert aendern)
//   2x kurz   zurueck: vorheriger Bildschirm  (in den Einstellungen: fertig, speichern)
//   lang      Bildschirm auswaehlen/Einstellungen oeffnen (in den Einstellungen: naechster Punkt;
//             auf dem Bildschirm SPIEL: Spiel starten; im Spiel: Spiel beenden)
//   3x kurz   Aufnahme starten (Situationsspeicher, wie bisher die BOOT-Taste)
// Im Spiel zaehlt jeder Druck sofort (Reaktionsspiel).
// Ohne angeschlossenes Display gilt wie bisher: jeder Tastendruck loest den Situationsspeicher aus.
// ==============================================
#pragma once
#include "Oled.h"

#define UI_LONG_MS   700UL     // ab dieser Haltezeit zaehlt ein Druck als "lang"
#define UI_MULTI_MS  350UL     // so lange wird auf weitere Kurzdruecke gewartet
#define UI_DEBOUNCE  30UL

enum { S_HERZ = 0, S_UEBER, S_KURVE, S_ABST, S_STAT, S_STATUS, S_ZAEHL, S_UHR, S_TEMP, S_TVERL, S_SPIEL, S_HILFE, S_EINST, S_COUNT };

struct DispCfg {
  uint8_t timeout;    // 0 immer an, 1 15 s, 2 30 s, 3 1 min, 4 5 min
  uint8_t cycle;      // 0 aus (nur ein Bildschirm), 1 5 s, 2 10 s, 3 30 s
  uint8_t bright;     // 0 niedrig, 1 mittel, 2 hoch, 3 max
  uint8_t rot;        // 0 normal, 1 um 180 Grad gedreht
  uint8_t start;      // 0 letzter Bildschirm, 1 immer Herz
  uint8_t wake;       // 1 = bei Auffaelligkeit Display einschalten
  uint8_t lang;       // 0 Deutsch, 1 English
  uint8_t drv;        // 0 SH1106, 1 SSD1306
  uint8_t tz;         // Zeitzone: Wert - 12 = Stunden zu UTC (13 = UTC+1)
  uint8_t win;        // Kurve: 0 = 1 s, 1 = 2 s, 2 = 4 s Fenster
  uint8_t src;        // V38: Quelle beim Start: 1 = Elektroden (live), 0 = Kalibrierung
  uint16_t inCycle;   // Bitmaske: Bildschirme im Rundlauf
  uint8_t last;       // zuletzt angezeigter Bildschirm
};
DispCfg cfg;
Oled oled;

static const uint32_t UI_TIMEOUT_MS[5] = {0, 15000UL, 30000UL, 60000UL, 300000UL};
static const uint32_t UI_CYCLE_MS[4]   = {0, 5000UL, 10000UL, 30000UL};
static const uint8_t  UI_CONTRAST[4]   = {0x10, 0x50, 0x9F, 0xFF};

#define LT(de, en) (cfg.lang ? (en) : (de))

// ---- Zustand der Oberflaeche ----
uint8_t  uiScreen = S_HERZ;
uint8_t  uiMode = 0;                 // 0 blaettern, 1 Einstellungen, 2 Spiel
uint8_t  uiItem = 0;
uint32_t uiLastAct = 0, uiCycleT = 0, uiRenderT = 0, uiToastUntil = 0, uiSplashUntil = 0;
char     uiToastTxt[26] = "";
uint32_t uiMkSeen = 0;
uint32_t uiCnt[8] = {0, 0, 0, 0, 0, 0, 0, 0};
float    uiMn = -1000, uiMx = 1000, uiAmp = 4000;
uint32_t uiAlertUntil = 0;
uint8_t  uiAlertType = MK_PAUSE;

// ---- Einstellungen im Flash (NVS) ----
void cfgDefaults() {
  cfg.timeout = 2; cfg.cycle = 0; cfg.bright = 1; cfg.rot = 0; cfg.start = 0; cfg.wake = 1;
  cfg.lang = 0; cfg.drv = 0; cfg.tz = 13; cfg.win = 1; cfg.src = 1; cfg.inCycle = 0x03FF; cfg.last = S_HERZ;
}
void cfgLoad() {
  cfgDefaults();
  if (!prefs.begin("mwekg", true)) return;
  cfg.timeout = prefs.getUChar("dto", cfg.timeout) % 5;
  cfg.cycle = prefs.getUChar("dcy", cfg.cycle) % 4;
  cfg.bright = prefs.getUChar("dbr", cfg.bright) % 4;
  cfg.rot = prefs.getUChar("drot", cfg.rot) & 1;
  cfg.start = prefs.getUChar("dst", cfg.start) & 1;
  cfg.wake = prefs.getUChar("dwk", cfg.wake) & 1;
  cfg.lang = prefs.getUChar("dlg", cfg.lang) & 1;
  cfg.drv = prefs.getUChar("ddr", cfg.drv) & 1;
  cfg.tz = prefs.getUChar("dtz", cfg.tz) % 27;
  cfg.win = prefs.getUChar("dwn", cfg.win) % 3;
  cfg.src = prefs.getUChar("dsrc", cfg.src) & 1;
  cfg.inCycle = prefs.getUShort("dic3", cfg.inCycle);
  cfg.last = prefs.getUChar("dlst2", cfg.last) % S_COUNT;
  prefs.end();
}
void cfgSave() {
  if (!prefs.begin("mwekg", false)) return;
  prefs.putUChar("dto", cfg.timeout); prefs.putUChar("dcy", cfg.cycle); prefs.putUChar("dbr", cfg.bright);
  prefs.putUChar("drot", cfg.rot); prefs.putUChar("dst", cfg.start); prefs.putUChar("dwk", cfg.wake);
  prefs.putUChar("dlg", cfg.lang); prefs.putUChar("ddr", cfg.drv); prefs.putUChar("dtz", cfg.tz);
  prefs.putUChar("dwn", cfg.win); prefs.putUChar("dsrc", cfg.src); prefs.putUShort("dic3", cfg.inCycle);
  prefs.putUChar("dlst2", uiScreen);
  prefs.end();
}

// ---- Hilfen ----
void uiToast(const char *txt, uint32_t ms = 1800) {
  strncpy(uiToastTxt, txt, sizeof(uiToastTxt) - 1);
  uiToastTxt[sizeof(uiToastTxt) - 1] = 0;
  uiToastUntil = millis() + ms;
}
const char *uiScreenName(uint8_t s) {
  switch (s) {
    case S_HERZ: return LT("HERZ", "HEART");
    case S_UEBER: return LT("UEBERLAGERT", "OVERLAY");
    case S_KURVE: return LT("KURVE", "WAVE");
    case S_ABST: return LT("ABSTAENDE", "INTERVALS");
    case S_STAT: return LT("STATISTIK", "STATISTICS");
    case S_STATUS: return "STATUS";
    case S_ZAEHL: return LT("ZAEHLER", "COUNTERS");
    case S_UHR: return LT("UHR", "CLOCK");
    case S_TEMP: return LT("TEMPERATUR", "TEMPERATURE");
    case S_TVERL: return LT("VERLAUF", "TREND");
    case S_SPIEL: return LT("SPIEL", "GAME");
    case S_HILFE: return LT("HILFE", "HELP");
    default: return LT("EINSTELLUNGEN", "SETTINGS");
  }
}
const char *uiModeName() {
  switch (modeCur) {
    case 1: return LT("SIMULATION", "SIMULATION");
    case 2: return LT("ELEKTRODEN", "ELECTRODES");
    case 3: return LT("ZUORDNUNGSTEST", "ASSIGN TEST");
    default: return LT("KALIBRIERUNG", "CALIBRATION");
  }
}
const char *uiMkName(uint8_t t) {
  switch (t) {
    case MK_PAUSE: return LT("PAUSE", "PAUSE");
    case MK_PREM: return LT("VORZEITIG", "PREMATURE");
    case MK_TACHY: return LT("ZU SCHNELL", "TOO FAST");
    case MK_BRADY: return LT("ZU LANGSAM", "TOO SLOW");
    case MK_LEADOFF: return LT("ELEKTRODE AB", "LEAD OFF");
    case MK_NOISE: return LT("UEBERSTEUERT", "OVERLOAD");
    default: return "?";
  }
}

// Meldung fuer den Herz-Bildschirm (keine Meldung heisst nicht, dass alles in Ordnung ist)
const char *uiNote() {
  if (leadOff) return LT("ELEKTRODE AB", "LEAD OFF");
  if (saturated) return LT("UEBERSTEUERT", "OVERLOAD");
  if (noSignal) return LT("KEIN SIGNAL", "NO SIGNAL");
  if (millis() < uiAlertUntil) return uiMkName(uiAlertType);
  return LT("keine Meldung", "no alert");
}

// ---- Datum aus Unix-Sekunden (UTC + Zeitzone) ----
void uiCivil(uint32_t epoch, int &y, int &mo, int &d, int &hh, int &mm, int &ss) {
  int64_t t = (int64_t)epoch + (int64_t)(cfg.tz - 12) * 3600;
  int64_t days = t / 86400; int64_t rem = t % 86400; if (rem < 0) { rem += 86400; days--; }
  hh = rem / 3600; mm = (rem % 3600) / 60; ss = rem % 60;
  days += 719468;
  int64_t era = (days >= 0 ? days : days - 146096) / 146097;
  int64_t doe = days - era * 146097;
  int64_t yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
  int64_t yy = yoe + era * 400;
  int64_t doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
  int64_t mp = (5 * doy + 2) / 153;
  d = doy - (153 * mp + 2) / 5 + 1;
  mo = mp < 10 ? mp + 3 : mp - 9;
  y = (int)(yy + (mo <= 2));
}

// ---- Herz (Gleichung (x^2+y^2-1)^3 - x^2 y^3 <= 0), Groesse stufenlos ----
// Basisgroesse 15 x 13 Pixel bei Massstab 1.0; Mittelpunkt (cx, cy)
bool uiInHeartF(float fi, float fj) {
  float x = (fi - 7.0f) / 5.8f, y = (6.0f - fj) / 5.0f + 0.15f;
  float a = x * x + y * y - 1.0f;
  return a * a * a - x * x * y * y * y <= 0.0f;
}
void uiHeartScaled(int cx, int cy, float sc, bool filled) {
  int hw = (int)(8.5f * sc) + 1, hh = (int)(7.5f * sc) + 1;
  for (int oy = -hh; oy <= hh; oy++)
    for (int ox = -hw; ox <= hw; ox++) {
      float fi = 7.0f + ox / sc, fj = 6.0f + oy / sc;
      if (!uiInHeartF(fi, fj)) continue;
      bool edge = !uiInHeartF(fi - 1.0f / sc, fj) || !uiInHeartF(fi + 1.0f / sc, fj) || !uiInHeartF(fi, fj - 1.0f / sc) || !uiInHeartF(fi, fj + 1.0f / sc);
      if (filled || edge) oled.px(cx + ox, cy + oy);
    }
}
// Masstab des Herzens: schnell groesser mit dem Schlag, dann sanft wieder kleiner
float uiHeartScale() {
  if (!(hrBpm > 0.0f) || noSignal) return 1.0f;
  float t = (float)(millis() - lastBeatMs);
  if (t < 0) t = 0;
  float p = t < 70.0f ? t / 70.0f : expf(-(t - 70.0f) / 170.0f);
  return 1.0f + 0.5f * p;
}

// ---- Einstellungen: Punkte je Bildschirm ----
uint8_t uiItemCount(uint8_t s) {
  switch (s) {
    case S_KURVE: case S_ZAEHL: case S_UHR: return 2;
    case S_EINST: return 10;
    default: return 1;
  }
}
void uiItemText(uint8_t s, uint8_t it, char *name, size_t nn, char *val, size_t nv) {
  name[0] = val[0] = 0;
  const char *ja = LT("Ja", "Yes"), *nein = LT("Nein", "No");
  if (s != S_EINST && it == 0) {
    snprintf(name, nn, "%s", LT("Im Rundlauf", "In rotation"));
    snprintf(val, nv, "%s", (cfg.inCycle >> s) & 1 ? ja : nein);
    return;
  }
  if (s == S_KURVE && it == 1) { snprintf(name, nn, "%s", LT("Zeitfenster", "Time window")); snprintf(val, nv, "%d s", 1 << cfg.win); return; }
  if (s == S_ZAEHL && it == 1) { snprintf(name, nn, "%s", LT("Zaehler loeschen", "Clear counters")); snprintf(val, nv, "%s", LT("kurz", "short")); return; }
  if (s == S_UHR && it == 1) { snprintf(name, nn, "%s", LT("Zeitzone", "Time zone")); snprintf(val, nv, "UTC%+d", (int)cfg.tz - 12); return; }
  if (s != S_EINST) return;
  static const char *td[5] = {"immer an", "15 s", "30 s", "1 min", "5 min"};
  static const char *tdE[5] = {"always on", "15 s", "30 s", "1 min", "5 min"};
  static const char *cyc[4] = {"aus", "5 s", "10 s", "30 s"};
  static const char *brD[4] = {"niedrig", "mittel", "hoch", "max"};
  static const char *brE[4] = {"low", "medium", "high", "max"};
  switch (it) {
    case 0: snprintf(name, nn, "%s", LT("Aus nach", "Off after")); snprintf(val, nv, "%s", cfg.lang ? tdE[cfg.timeout] : td[cfg.timeout]); break;
    case 1: snprintf(name, nn, "%s", LT("Rundlauf", "Auto rotate")); snprintf(val, nv, "%s", cfg.cycle == 0 ? LT("aus", "off") : cyc[cfg.cycle]); break;
    case 2: snprintf(name, nn, "%s", LT("Helligkeit", "Brightness")); snprintf(val, nv, "%s", cfg.lang ? brE[cfg.bright] : brD[cfg.bright]); break;
    case 3: snprintf(name, nn, "%s", LT("Drehen 180", "Rotate 180")); snprintf(val, nv, "%s", cfg.rot ? ja : nein); break;
    case 4: snprintf(name, nn, "%s", LT("Start-Bild", "Start screen")); snprintf(val, nv, "%s", cfg.start ? LT("Herz", "Heart") : LT("zuletzt", "last")); break;
    case 5: snprintf(name, nn, "%s", LT("Start-Quelle", "Start source")); snprintf(val, nv, "%s", cfg.src ? LT("Elektr.", "Electr.") : LT("Kalibr.", "Calib.")); break;
    case 6: snprintf(name, nn, "%s", LT("Alarm weckt", "Alert wakes")); snprintf(val, nv, "%s", cfg.wake ? ja : nein); break;
    case 7: snprintf(name, nn, "%s", LT("Sprache", "Language")); snprintf(val, nv, "%s", cfg.lang ? "English" : "Deutsch"); break;
    case 8: snprintf(name, nn, "%s", LT("Displaychip", "Display chip")); snprintf(val, nv, "%s", cfg.drv ? "SSD1306" : "SH1106"); break;
    case 9: snprintf(name, nn, "%s", LT("Werkseinst.", "Factory reset")); snprintf(val, nv, "%s", LT("kurz", "short")); break;
  }
}

void uiApplyHardware() {
  oled.setContrast(UI_CONTRAST[cfg.bright]);
  if (oled.rot != (bool)cfg.rot) { oled.setRotation(cfg.rot); }
  if (oled.type != cfg.drv) { oled.type = cfg.drv; oled.init(); }
  oled.dirty = true;
}

void uiChange() {
  uint8_t s = uiScreen, it = uiItem;
  if (s != S_EINST) {
    if (it == 0) cfg.inCycle ^= (uint16_t)(1u << s);
    else if (s == S_KURVE) cfg.win = (cfg.win + 1) % 3;
    else if (s == S_ZAEHL) { memset(uiCnt, 0, sizeof(uiCnt)); uiToast(LT("Zaehler geloescht", "Counters cleared")); }
    else if (s == S_UHR) cfg.tz = (cfg.tz + 1) % 27;
    return;
  }
  switch (it) {
    case 0: cfg.timeout = (cfg.timeout + 1) % 5; break;
    case 1: cfg.cycle = (cfg.cycle + 1) % 4; uiCycleT = millis(); break;
    case 2: cfg.bright = (cfg.bright + 1) % 4; break;
    case 3: cfg.rot ^= 1; break;
    case 4: cfg.start ^= 1; break;
    case 5: cfg.src ^= 1; uiToast(LT("gilt ab Neustart", "applies after restart"), 2200); break;
    case 6: cfg.wake ^= 1; break;
    case 7: cfg.lang ^= 1; break;
    case 8: cfg.drv ^= 1; break;
    case 9: { uint8_t keep = cfg.last; cfgDefaults(); cfg.last = keep; uiToast(LT("Zurueckgesetzt", "Reset done")); break; }
  }
  uiApplyHardware();
}

void uiLeaveSettings() {
  uiMode = 0;
  cfgSave();
  uiToast(LT("Gespeichert", "Saved"), 1200);
}

void uiRecord() {
  evButtonPressed();
  uiToast(evState == 1 ? LT("AUFNAHME GESTARTET", "RECORDING STARTED") : LT("Aufnahme geht nicht", "Cannot record"), 2500);
}

// ================= Reaktionsspiel =================
// Ein Ball faellt von links oben in einer Kurve zum Punkt unten in der Mitte. Druecke genau dann, wenn er den Punkt erreicht.
// Angezeigt wird die Abweichung in Millisekunden (minus = zu frueh, plus = zu spaet).
enum { G_WAIT = 0, G_FALL = 1, G_RESULT = 2 };
uint8_t  gPhase = G_WAIT;
uint32_t gT0 = 0, gWaitUntil = 0, gResultUntil = 0;
const uint32_t G_DUR = 1500UL;          // Fallzeit bis zum Punkt
int32_t  gDev = 0;                      // letzte Abweichung in ms
uint8_t  gKind = 0;                     // 0 keine, 1 Treffer, 2 zu frueh gedrueckt, 3 verpasst
int32_t  gBest = -1;                    // beste Abweichung (Betrag) in ms
uint32_t gTries = 0, gSum = 0;          // Treffer und Summe der Betraege

void gameNextRound(uint32_t now) {
  gPhase = G_WAIT;
  gWaitUntil = now + 900UL + (esp_random() % 1400UL);
}
void gameStart() {
  uiMode = 2;
  gKind = 0;
  gameNextRound(millis());
  uiRenderT = 0;
}
void gameHit(uint32_t tPress) {
  uint32_t now = millis();
  if (gPhase == G_WAIT) {                // zu frueh: der Ball faellt noch gar nicht
    gKind = 2; gPhase = G_RESULT; gResultUntil = now + 1500UL;
  } else if (gPhase == G_FALL) {
    int32_t dev = (int32_t)(tPress - (gT0 + G_DUR));
    gDev = dev;
    if (dev > -700 && dev < 700) {
      gKind = 1; gTries++;
      int32_t a = dev < 0 ? -dev : dev;
      gSum += a;
      if (gBest < 0 || a < gBest) gBest = a;
    } else gKind = 3;
    gPhase = G_RESULT; gResultUntil = now + 2200UL;
  }
  uiRenderT = 0;
}
void gameTick(uint32_t now) {
  if (gPhase == G_WAIT && now >= gWaitUntil) { gPhase = G_FALL; gT0 = now; }
  else if (gPhase == G_FALL && now > gT0 + G_DUR + 700UL) { gKind = 3; gDev = 700; gPhase = G_RESULT; gResultUntil = now + 2000UL; }
  else if (gPhase == G_RESULT && now >= gResultUntil) gameNextRound(now);
}

// ---- Gesten: 1, 2, 3 = Kurzdruecke, 4 = lang ----
void uiGesture(uint8_t g) {
  uint32_t now = millis();
  uiLastAct = now;
  if (!oled.on) {                              // schlafendes Display: die Geste weckt nur, ausser 3x = Aufnahme
    oled.power(true);
    if (g != 3) return;
  }
  if (g == 3) { uiRecord(); return; }
  if (uiMode == 0) {
    if (g == 1) { uiScreen = (uiScreen + 1) % S_COUNT; uiCycleT = now; }
    else if (g == 2) { uiScreen = (uiScreen + S_COUNT - 1) % S_COUNT; uiCycleT = now; }
    else if (g == 4) { if (uiScreen == S_SPIEL) gameStart(); else { uiMode = 1; uiItem = 0; } }
  } else if (uiMode == 1) {
    if (g == 1) uiChange();
    else if (g == 2) uiLeaveSettings();
    else if (g == 4) { uiItem++; if (uiItem >= uiItemCount(uiScreen)) uiLeaveSettings(); }
  }
  oled.dirty = true;
  uiRenderT = 0;                               // sofort neu zeichnen
}

void uiButtonTick(uint32_t now) {
  static bool stable = HIGH, last = HIGH, longDone = false;
  static uint32_t chg = 0, down = 0, lastRel = 0;
  static uint8_t clicks = 0;
  bool lv = digitalRead(BTN_PIN);
  if (lv != last) { last = lv; chg = now; }
  if ((now - chg) > UI_DEBOUNCE && lv != stable) {
    stable = lv;
    if (stable == LOW) {
      down = now; longDone = false; uiLastAct = now;
      if (oled.on && uiMode == 2) gameHit(chg);                  // Spiel: der Druck zaehlt sofort (Zeitpunkt der Flanke)
    } else if (!longDone && uiMode != 2) {
      clicks++; lastRel = now;
      if (clicks >= 3) { clicks = 0; uiGesture(3); }
    }
  }
  if (stable == LOW && !longDone && (now - down) >= UI_LONG_MS) {
    longDone = true; clicks = 0;
    if (uiMode == 2) { uiMode = 0; uiToast(LT("Spiel beendet", "Game over"), 1200); oled.dirty = true; uiRenderT = 0; }
    else uiGesture(4);
  }
  if (stable == HIGH && clicks > 0 && (now - lastRel) >= UI_MULTI_MS) { uint8_t c = clicks; clicks = 0; uiGesture(c); }
}

// ================= Zeichnen =================
void uiHeader(const char *name) {
  oled.text(0, 0, name);
  char b[12];
  snprintf(b, sizeof(b), "%d/%d", (int)uiScreen + 1, (int)S_COUNT);
  oled.textR(127, 0, b);
  if (bleConnected) oled.textR(104, 0, "BT");
  if (evState == 1 && ((millis() / 400) & 1)) oled.disc(84, 4, 2);    // Aufnahme laeuft: blinkender Punkt
  oled.hline(0, 9, 128);
}

void uiScreenHerz() {
  uiHeader(uiScreenName(S_HERZ));
  char b[16];
  float hr = hrBpm;
  bool ok = hr > 0.0f && !noSignal;
  if (ok) snprintf(b, sizeof(b), "%3d", (int)(hr + 0.5f)); else snprintf(b, sizeof(b), "---");
  oled.text(0, 14, b, 4);
  oled.text(76, 35, "/min");
  float sc = uiHeartScale();
  uiHeartScaled(108, 25, sc, ok);                       // gefuellt und pulsierend, ohne Signal nur der Umriss
  oled.hline(0, 46, 128);
  oled.textC(64, 49, uiNote());
  oled.text(0, 57, uiModeName());
  uint32_t e = devEpoch();
  if (e) { int y, mo, d, hh, mm, ss; uiCivil(e, y, mo, d, hh, mm, ss); snprintf(b, sizeof(b), "%02d:%02d", hh, mm); oled.textR(127, 57, b); }
}

// Alle Schlaege uebereinander, an der R-Zacke ausgerichtet
#define OV_PRE   32
#define OV_POST  57
#define OV_N     (OV_PRE + OV_POST + 1)
#define OV_BEATS 8
void uiScreenUeber() {
  uiHeader(uiScreenName(S_UEBER));
  uint32_t head = ringHead;
  uint32_t bc = beatCount;
  int top = 12, baseY = 48;
  uint32_t seqs[OV_BEATS];
  int nb = 0;
  for (uint32_t k = 0; k < bc && k < BEAT_RING && nb < OV_BEATS; k++) {
    uint32_t seq = beatSeqRing[(bc - 1 - k) % BEAT_RING];
    if (seq + OV_POST + 1 >= head) continue;                        // noch nicht fertig aufgezeichnet
    if (head - seq > RING_SIZE - OV_PRE - 8 || seq < OV_PRE) break; // schon aus dem Speicher gefallen
    seqs[nb++] = seq;
  }
  if (nb == 0) { oled.textC(64, 30, LT("sammle Schlaege ...", "collecting beats ...")); return; }
  float amp = 1.0f;
  float sgn[OV_BEATS], base[OV_BEATS];
  for (int b = 0; b < nb; b++) {
    uint32_t s0 = seqs[b] - OV_PRE;
    float bs = 0;
    for (int i = 0; i < 6; i++) bs += (float)ring[(s0 + i) & RING_MASK];
    bs /= 6.0f;
    float mx = 0, mn = 0;
    for (int i = 0; i < OV_N; i++) { float v = (float)ring[(s0 + i) & RING_MASK] - bs; if (v > mx) mx = v; if (v < mn) mn = v; }
    sgn[b] = (mx >= -mn) ? 1.0f : -1.0f;                           // R-Zacke immer nach oben zeichnen
    base[b] = bs;
    float a = mx >= -mn ? mx : -mn;
    if (a > amp) amp = a;
  }
  if (amp > uiAmp) uiAmp = amp; else uiAmp += (amp - uiAmp) * 0.05f;
  if (uiAmp < 3000.0f) uiAmp = 3000.0f;
  float k = (float)(baseY - top) / (uiAmp * 1.05f);
  oled.vline((int)(OV_PRE * 127.0f / (OV_N - 1)), top, 50, true);       // Marke an der R-Zacke
  for (int b = nb - 1; b >= 0; b--) {                                // aelteste zuerst, neuester zuletzt (dicker)
    uint32_t s0 = seqs[b] - OV_PRE;
    int px0 = 0, py0 = 0;
    for (int i = 0; i < OV_N; i++) {
      float v = ((float)ring[(s0 + i) & RING_MASK] - base[b]) * sgn[b];
      int x = (int)(i * 127.0f / (OV_N - 1));
      int y = baseY - (int)(v * k);
      if (y < top) y = top; if (y > 62) y = 62;
      if (i > 0) { oled.line(px0, py0, x, y); if (b == 0) oled.line(px0, py0 + 1, x, y + 1); }
      px0 = x; py0 = y;
    }
  }
  char t[20];
  snprintf(t, sizeof(t), "%d %s", nb, LT("Schlaege", "beats"));
  oled.textR(127, 55, t);
}

void uiScreenKurve() {
  int dec = 1 << cfg.win;
  char b[24];
  snprintf(b, sizeof(b), "%s %ds", uiScreenName(S_KURVE), dec);
  oled.text(0, 0, b);
  float hr = hrBpm;
  if (hr > 0.0f && !noSignal) snprintf(b, sizeof(b), "%d/min", (int)(hr + 0.5f)); else snprintf(b, sizeof(b), "--/min");
  oled.textR(127, 0, b);
  oled.hline(0, 9, 128);
  uint32_t head = ringHead;
  uint32_t n = 128UL * dec;
  if (head < n) return;
  uint32_t start = head - n;
  int top = 11, bot = 62;
  int32_t mn = 2147483647L, mx = -2147483647L - 1;
  for (uint32_t i = 0; i < n; i++) {
    int32_t v = ring[(start + i) & RING_MASK];
    if (v < mn) mn = v;
    if (v > mx) mx = v;
  }
  if ((float)mn < uiMn) uiMn = (float)mn; else uiMn += ((float)mn - uiMn) * 0.08f;
  if ((float)mx > uiMx) uiMx = (float)mx; else uiMx += ((float)mx - uiMx) * 0.08f;
  float span = uiMx - uiMn;
  if (span < 4000.0f) { float c = (uiMx + uiMn) * 0.5f; uiMn = c - 2000.0f; uiMx = c + 2000.0f; span = 4000.0f; }
  for (int x = 0; x < 128; x++) {
    int32_t lo = 2147483647L, hi = -2147483647L - 1;
    for (int k = 0; k < dec; k++) {
      int32_t v = ring[(start + (uint32_t)x * dec + k) & RING_MASK];
      if (v < lo) lo = v;
      if (v > hi) hi = v;
    }
    int y1 = bot - (int)(((float)hi - uiMn) * (bot - top) / span);
    int y2 = bot - (int)(((float)lo - uiMn) * (bot - top) / span);
    if (y1 < top) y1 = top;
    if (y2 > bot) y2 = bot;
    if (y2 < y1) y2 = y1;
    oled.vline(x, y1, y2 - y1 + 1);
  }
  uint32_t bc = beatCount;
  for (uint32_t k = 0; k < BEAT_RING && k < bc; k++) {
    uint32_t seq = beatSeqRing[(bc - 1 - k) % BEAT_RING];
    if (seq >= start && seq < head) { int x = (seq - start) / dec; oled.vline(x, 11, 3); }
  }
}

// Verlauf der Abstaende (Tachogramm): oben das Maximum, unten das Minimum, passt sich selbst an
void uiScreenAbst() {
  uiHeader(uiScreenName(S_ABST));
  if (dispRrCount < 2) { oled.textC(64, 30, LT("noch keine Schlaege", "no beats yet")); return; }
  int n = dispRrCount < 100 ? (int)dispRrCount : 100;
  int mn = 65535, mx = 0;
  for (int i = 0; i < n; i++) {
    int v = dispRr[(dispRrCount - n + i) & 127];
    if (v < mn) mn = v;
    if (v > mx) mx = v;
  }
  int pad = (mx - mn) / 10 + 10;
  int lo = mn - pad, hi = mx + pad;
  int gx0 = 27, gx1 = 127, gy0 = 12, gy1 = 50;
  char b[12];
  snprintf(b, sizeof(b), "%d", mx); oled.text(0, gy0, b);
  snprintf(b, sizeof(b), "%d", mn); oled.text(0, gy1 - 7, b);
  oled.text(0, 28, "ms");
  oled.vline(gx0 - 2, gy0, gy1 - gy0 + 1);
  oled.hline(gx0 - 2, gy1, gx1 - gx0 + 3);
  int px0 = 0, py0 = 0;
  for (int i = 0; i < n; i++) {
    int v = dispRr[(dispRrCount - n + i) & 127];
    int x = gx0 + (n > 1 ? i * (gx1 - gx0) / (n - 1) : 0);
    int y = gy1 - (int)((long)(v - lo) * (gy1 - gy0) / (hi - lo));
    if (y < gy0) y = gy0;
    if (y > gy1) y = gy1;
    if (i > 0) oled.line(px0, py0, x, y);
    px0 = x; py0 = y;
  }
  int last = dispRr[(dispRrCount - 1) & 127];
  char t[28];
  snprintf(t, sizeof(t), "n=%d  %d ms  %d/min", n, last, last > 0 ? (int)(60000L / last) : 0);
  oled.textC(64, 55, t);
}

// Statistik der letzten Schlaege (Faustwerte, keine Diagnose)
void uiScreenStat() {
  uiHeader(uiScreenName(S_STAT));
  int n = 0;
  float sum = 0;
  int mn = 65535, mx = 0;
  float v[100];
  int cnt = dispRrCount < 100 ? (int)dispRrCount : 100;
  for (int i = 0; i < cnt; i++) {
    int r = dispRr[(dispRrCount - cnt + i) & 127];
    if (r < 250 || r > 3000) continue;
    v[n++] = (float)r; sum += r;
    if (r < mn) mn = r;
    if (r > mx) mx = r;
  }
  if (n < 3) { oled.textC(64, 30, LT("sammle Schlaege ...", "collecting beats ...")); return; }
  float mean = sum / n, ss = 0, sd = 0;
  for (int i = 0; i < n; i++) ss += (v[i] - mean) * (v[i] - mean);
  float sdnn = sqrtf(ss / n);
  for (int i = 1; i < n; i++) { float d = v[i] - v[i - 1]; sd += d * d; }
  float rmssd = sqrtf(sd / (n - 1));
  char b[28];
  snprintf(b, sizeof(b), "%s %d/min", LT("Mittel:", "Mean:"), (int)(60000.0f / mean + 0.5f)); oled.text(0, 12, b);
  snprintf(b, sizeof(b), "Min/Max: %d / %d", (int)(60000.0f / mx + 0.5f), (int)(60000.0f / mn + 0.5f)); oled.text(0, 20, b);
  snprintf(b, sizeof(b), "RR: %d-%d ms", mn, mx); oled.text(0, 28, b);
  snprintf(b, sizeof(b), "SDNN: %d ms", (int)(sdnn + 0.5f)); oled.text(0, 36, b);
  snprintf(b, sizeof(b), "RMSSD: %d ms", (int)(rmssd + 0.5f)); oled.text(0, 44, b);
  snprintf(b, sizeof(b), "%s %d", LT("Schlaege:", "Beats:"), n); oled.text(0, 54, b);
}

void uiScreenStatus() {
  uiHeader("STATUS");
  char b[28];
  snprintf(b, sizeof(b), "%s %s", LT("Modus:", "Mode:"), uiModeName()); oled.text(0, 12, b);
  snprintf(b, sizeof(b), "Bluetooth: %s", bleConnected ? LT("verbunden", "connected") : LT("nein", "no")); oled.text(0, 20, b);
  snprintf(b, sizeof(b), "%s %s", LT("Elektrode:", "Lead:"), modeCur != 2 ? "-" : (leadOff ? LT("AB", "OFF") : LT("dran", "on"))); oled.text(0, 28, b);
  snprintf(b, sizeof(b), "Signal: %s", saturated ? LT("uebersteuert", "overload") : (noSignal ? LT("keins", "none") : LT("da", "present"))); oled.text(0, 36, b);
  snprintf(b, sizeof(b), "%s %s", LT("Aufnahme:", "Record:"), evState == 1 ? LT("laeuft", "running") : (evState == 2 ? LT("fertig", "ready") : LT("bereit", "idle"))); oled.text(0, 44, b);
  uint32_t s = millis() / 1000UL;
  snprintf(b, sizeof(b), "V41  %02lu:%02lu:%02lu #%u", (unsigned long)(s / 3600), (unsigned long)((s / 60) % 60), (unsigned long)(s % 60), (unsigned)bootCount);
  oled.text(0, 54, b);
}

void uiScreenZaehl() {
  uiHeader(uiScreenName(S_ZAEHL));
  static const uint8_t ord[6] = {MK_PREM, MK_PAUSE, MK_TACHY, MK_BRADY, MK_LEADOFF, MK_NOISE};
  for (int i = 0; i < 6; i++) {
    char b[8];
    snprintf(b, sizeof(b), "%lu", (unsigned long)uiCnt[ord[i]]);
    oled.text(0, 12 + i * 8, uiMkName(ord[i]));
    oled.textR(127, 12 + i * 8, b);
  }
}

void uiScreenUhr() {
  uiHeader(uiScreenName(S_UHR));
  uint32_t e = devEpoch();
  if (e == 0) {
    oled.textC(64, 22, LT("Zeit unbekannt", "time unknown"));
    oled.textC(64, 34, LT("App verbinden:", "connect the app:"));
    oled.textC(64, 44, LT("sie setzt die Zeit", "it sets the time"));
    return;
  }
  int y, mo, d, hh, mm, ss;
  uiCivil(e, y, mo, d, hh, mm, ss);
  char b[24];
  snprintf(b, sizeof(b), "%02d:%02d", hh, mm);
  oled.text(8, 16, b, 4);
  snprintf(b, sizeof(b), "%02d", ss);
  oled.text(104, 30, b, 2);
  snprintf(b, sizeof(b), "%02d.%02d.%04d", d, mo, y);
  oled.text(0, 48, b);
  snprintf(b, sizeof(b), "UTC%+d", (int)cfg.tz - 12);
  oled.textR(127, 48, b);
  oled.textC(64, 57, timeState == 2 ? LT("von der App gesetzt", "set by the app") : LT("aus Flash, ungefaehr", "from flash, approx."));
}

static bool uiTrendGraph(int x0, int y0, int w, int h, bool big, int *loOut = nullptr, int *hiOut = nullptr);

// V39: Temperatur des Sensors AS6221 (Hauttemperatur, keine Fiebermessung)
void uiScreenTemp() {
  uiHeader(uiScreenName(S_TEMP));
  if (!asT.present || !asT.valid) {
    oled.textC(64, 20, LT("kein Sensor", "no sensor"));
    oled.textC(64, 32, LT("AS6221: SDA 25,", "AS6221: SDA 25,"));
    oled.textC(64, 41, LT("SCL 26, 3V3, GND", "SCL 26, 3V3, GND"));
    oled.textC(64, 53, LT("pruefen", "check wiring"));
    return;
  }
  char b[28];
  snprintf(b, sizeof(b), "%.2f", asT.c);
  oled.text(2, 13, b, 3);
  oled.text(100, 13, "C", 3);
  if (!asT.plaus) oled.text(0, 38, LT("ueber 43C unplausibel", "over 43C implausible"));
  else if (asT.mn <= asT.mx) { snprintf(b, sizeof(b), "Min %.2f Max %.2f", asT.mn, asT.mx); oled.text(0, 38, b); }
  if (!uiTrendGraph(0, 47, 128, 16, false)) oled.textC(64, 52, LT("sammle Verlauf ...", "collecting trend ..."));
}

// V41: Verlaufsgrafik mit nichtlinearer Zeitachse. Rechts = jetzt und fein (letzte Minuten), nach links immer groeber
// (10 min, 30 min, 1 h, 6 h, 1 Tag, 3 Tage, 7 Tage). Rueckgabe false, wenn noch keine Daten da sind.
// big = true: senkrechte gepunktete Linien an den Zeitgrenzen, sonst nur kleine Marken unten.
// loOut/hiOut (optional) bekommen die Skala in 1/100 Grad.
static bool uiTrendGraph(int x0, int y0, int w, int h, bool big, int *loOut, int *hiOut) {
  if (w > 128) w = 128;
  int16_t col[128];
  thColumns(col, w, millis());
  int lo = 32767, hi = -32768;
  for (int x = 0; x < w; x++) if (col[x] != TH_NONE) { if (col[x] < lo) lo = col[x]; if (col[x] > hi) hi = col[x]; }
  if (lo > hi) { oled.hline(x0, y0 + h - 1, w); return false; }          // keine Daten: nur Grundlinie
  if (hi - lo < 50) { int mid = (hi + lo) / 2; lo = mid - 25; hi = mid + 25; }   // mindestens 0,5 Grad Spanne
  if (loOut) *loOut = lo;
  if (hiOut) *hiOut = hi;
  int u = 0;
  for (int s = 0; s < TD_SEGS - 1; s++) {                               // Zeitgrenzen
    u += TD_PX[s];
    const int x = x0 + w - (int)((long)u * w / TD_UNITS);
    if (big) { for (int y = y0; y < y0 + h; y += 3) oled.px(x, y, true); }
    else oled.vline(x, y0 + h - 3, 3);
  }
  int px = -1, py = 0;
  for (int x = 0; x < w; x++) {
    if (col[x] == TH_NONE) { px = -1; continue; }
    const int y = y0 + h - 1 - (int)((long)(col[x] - lo) * (h - 1) / (hi - lo));
    if (px >= 0) oled.line(x0 + px, py, x0 + x, y); else oled.px(x0 + x, y, true);
    px = x; py = y;
  }
  return true;
}

// V41: Verlauf der Temperatur ueber bis zu 7 Tage auf einer Grafik (nichtlineare Zeitachse), Beschriftung unten.
void uiScreenTVerl() {
  uiHeader(uiScreenName(S_TVERL));
  if (!asT.present || !asT.valid) {
    oled.textC(64, 24, LT("kein Sensor", "no sensor"));
    oled.textC(64, 36, LT("AS6221: SDA 25,", "AS6221: SDA 25,"));
    oled.textC(64, 45, LT("SCL 26, 3V3, GND", "SCL 26, 3V3, GND"));
    return;
  }
  char b[12];
  snprintf(b, sizeof(b), "%.1fC", asT.c);
  oled.text(46, 0, b);
  const int X0 = 26, W = 102, Y0 = 11, H = 40;
  int lo = 0, hi = 0;
  if (!uiTrendGraph(X0, Y0, W, H, true, &lo, &hi)) {
    oled.textC(64, 28, LT("sammle Verlauf ...", "collecting trend ..."));
    return;
  }
  snprintf(b, sizeof(b), "%.1f", hi / 100.0f); oled.text(0, Y0, b);
  snprintf(b, sizeof(b), "%.1f", lo / 100.0f); oled.text(0, Y0 + H - 7, b);
  const int ux10m = TD_PX[0], u1h = TD_PX[0] + TD_PX[1] + TD_PX[2], u6h = u1h + TD_PX[3], u1d = u6h + TD_PX[4];
  oled.text(X0 + W - ux10m * W / TD_UNITS + 1, 54, "10m");
  oled.text(X0 + W - u1h * W / TD_UNITS + 1, 54, "1h");
  oled.text(X0 + W - u6h * W / TD_UNITS + 1, 54, "6h");
  oled.text(X0 + W - u1d * W / TD_UNITS + 1, 54, LT("1T", "1d"));
  oled.text(X0, 54, LT("7T", "7d"));
}

void uiScreenSpiel() {
  uiHeader(uiScreenName(S_SPIEL));
  oled.textC(64, 16, LT("REAKTIONSSPIEL", "REACTION GAME"));
  oled.textC(64, 28, LT("Ball faellt zum Punkt:", "Ball falls to the dot:"));
  oled.textC(64, 37, LT("druecke im Moment des", "press at the moment"));
  oled.textC(64, 46, LT("Aufpralls", "it lands"));
  if (gBest >= 0) {
    char b[28];
    snprintf(b, sizeof(b), "%s %d ms", LT("Bestwert:", "Best:"), (int)gBest);
    oled.textC(64, 55, b);
  } else oled.textC(64, 55, LT("lang: starten", "hold: start"));
}

void uiRenderGame(uint32_t now) {
  oled.text(0, 0, LT("SPIEL", "GAME"));
  char b[28];
  if (gBest >= 0) { snprintf(b, sizeof(b), "%s %dms", LT("best", "best"), (int)gBest); oled.textR(127, 0, b); }
  oled.hline(0, 9, 128);
  // Zielpunkt unten in der Mitte
  const int tx = 64, ty = 52;
  oled.circ(tx, ty, 5);
  oled.disc(tx, ty, 1);
  oled.hline(0, 60, 128);
  if (gPhase == G_FALL || (gPhase == G_RESULT && gKind == 1)) {
    float u = gPhase == G_FALL ? (float)(now - gT0) / (float)G_DUR : (float)(gT0 + G_DUR + gDev - gT0) / (float)G_DUR;
    float bx = 4.0f + (tx - 4.0f) * u;
    float by = 14.0f + (ty - 14.0f) * u * u;
    oled.disc((int)bx, (int)by, 3);
  }
  if (gPhase == G_WAIT) oled.textC(64, 28, LT("achtung ...", "get ready ..."));
  if (gPhase == G_RESULT) {
    if (gKind == 1) {
      snprintf(b, sizeof(b), "%+d ms", (int)gDev);
      oled.textC(64, 14, b, 2);
      oled.textC(64, 32, gDev < 0 ? LT("zu frueh", "too early") : LT("zu spaet", "too late"));
      uint32_t avg = gTries ? gSum / gTries : 0;
      snprintf(b, sizeof(b), "%s %d ms", LT("Schnitt", "avg"), (int)avg);
      oled.textC(64, 42, b);
    } else if (gKind == 2) oled.textC(64, 22, LT("ZU FRUEH gedrueckt", "pressed TOO EARLY"));
    else oled.textC(64, 22, LT("verpasst", "missed"));
  }
  if (gPhase != G_RESULT) oled.textR(127, 53, LT("lang=Ende", "hold=end"));
}

void uiScreenHilfe() {
  uiHeader(uiScreenName(S_HILFE));
  oled.text(0, 13, LT("1x kurz: weiter", "1x short: next"));
  oled.text(0, 24, LT("2x kurz: zurueck", "2x short: back"));
  oled.text(0, 35, LT("lang: einstellen", "long: settings"));
  oled.text(0, 46, LT("3x kurz: Aufnahme", "3x short: record"));
}

void uiScreenEinst() {
  uiHeader(uiScreenName(S_EINST));
  for (int i = 0; i < 5; i++) {
    char n[24], v[16];
    uiItemText(S_EINST, i, n, sizeof(n), v, sizeof(v));
    oled.text(0, 12 + i * 8, n);
    oled.textR(127, 12 + i * 8, v);
  }
  oled.textC(64, 54, LT("lang: aendern", "long: change"));
}

void uiSettingsView() {
  char h[28];
  if (uiScreen == S_EINST) snprintf(h, sizeof(h), "%s", uiScreenName(S_EINST));
  else snprintf(h, sizeof(h), "%s: %s", LT("EINSTELLEN", "SET"), uiScreenName(uiScreen));
  oled.text(0, 0, h);
  oled.hline(0, 9, 128);
  uint8_t cnt = uiItemCount(uiScreen);
  uint8_t first = 0;
  if (cnt > 3 && uiItem > 1) first = uiItem - 1;
  if (first + 3 > cnt) first = cnt > 3 ? cnt - 3 : 0;
  for (int r = 0; r < 3 && first + r < cnt; r++) {
    uint8_t it = first + r;
    char n[24], v[16];
    uiItemText(uiScreen, it, n, sizeof(n), v, sizeof(v));
    int y = 13 + r * 12;
    bool sel = (it == uiItem);
    if (sel) oled.fill(0, y - 2, 128, 11);
    oled.text(2, y, n, 1, !sel);
    oled.textR(125, y, v, 1, !sel);
  }
  oled.hline(0, 50, 128);
  oled.textC(64, 54, LT("kurz:Wert lang:weiter", "tap:value hold:next"));
}

void uiRender() {
  oled.clear();
  uint32_t now = millis();
  if (now < uiSplashUntil) {
    oled.textC(64, 4, "MAD WORLD LAB 73", 1);
    oled.textC(64, 16, "EKG V41", 2);
    oled.textC(64, 36, "MAX30003", 1);
    oled.textC(64, 46, LT("Keine Elektroden am", "No electrodes on the"), 1);
    oled.textC(64, 55, LT("Koerper mit USB!", "body while on USB!"), 1);
    return;
  }
  if (uiMode == 2) uiRenderGame(now);
  else if (uiMode == 1) uiSettingsView();
  else switch (uiScreen) {
    case S_HERZ: uiScreenHerz(); break;
    case S_UEBER: uiScreenUeber(); break;
    case S_KURVE: uiScreenKurve(); break;
    case S_ABST: uiScreenAbst(); break;
    case S_STAT: uiScreenStat(); break;
    case S_STATUS: uiScreenStatus(); break;
    case S_ZAEHL: uiScreenZaehl(); break;
    case S_UHR: uiScreenUhr(); break;
    case S_TEMP: uiScreenTemp(); break;
    case S_TVERL: uiScreenTVerl(); break;
    case S_SPIEL: uiScreenSpiel(); break;
    case S_HILFE: uiScreenHilfe(); break;
    default: uiScreenEinst(); break;
  }
  if (now < uiToastUntil) {
    oled.fill(0, 52, 128, 12);
    oled.textC(64, 55, uiToastTxt, 1, false);
  }
}

// ---- Marker auswerten: Zaehler und Aufwecken ----
void uiScanMarkers() {
  uint32_t mc = mkCount;
  if (mc == uiMkSeen) return;
  if (mc - uiMkSeen > MK_CAP) uiMkSeen = mc - MK_CAP;
  for (uint32_t k = uiMkSeen; k < mc; k++) {
    uint8_t t = mkArr[k % MK_CAP].type;
    if (t < 8) uiCnt[t]++;
    bool alarm = (t == MK_PAUSE || t == MK_TACHY || t == MK_BRADY || t == MK_LEADOFF || t == MK_NOISE);
    if (alarm && cfg.wake && oled.present && uiMode != 2) {
      char b[26];
      snprintf(b, sizeof(b), "%s: %s", LT("ACHTUNG", "ALERT"), uiMkName(t));
      uiToast(b, 6000);
      uiAlertUntil = millis() + 6000;
      uiAlertType = t;
      uiLastAct = millis();
      if (!oled.on) oled.power(true);
    }
  }
  uiMkSeen = mc;
}

// ---- Start und Takt ----
bool uiInit() {
  cfgLoad();
  bool ok = oled.begin(cfg.drv, cfg.rot, UI_CONTRAST[cfg.bright]);
  if (!ok) { Serial.println("Display: nicht gefunden (I2C 0x3C/0x3D an SDA 25, SCL 26). Taste wie bisher: jeder Druck = Situationsspeicher."); return false; }
  Serial.printf("Display gefunden (I2C 0x%02X, Chip %s). Taste: 1x weiter, 2x zurueck, lang einstellen, 3x Aufnahme.\n", oled.addr, cfg.drv ? "SSD1306" : "SH1106");
  uiScreen = cfg.start ? S_HERZ : cfg.last;
  if (uiScreen >= S_COUNT || uiScreen == S_SPIEL) uiScreen = S_HERZ;
  uiLastAct = uiCycleT = millis();
  uiSplashUntil = millis() + 2500UL;
  uiRender();
  oled.show();
  while (oled.dirty || oled.busy()) oled.service();         // erstes Bild sofort ganz senden
  return true;
}

void uiTick(uint32_t now) {
  if (!oled.present) return;
  uiButtonTick(now);
  if (uiMode == 2) gameTick(now);
  if (oled.busy()) { if (!isrPending) oled.service(); return; }
  uiScanMarkers();
  {                                                    // zuletzt gezeigten Bildschirm sichern (nur ohne Rundlauf, schont den Flash)
    static uint8_t savedScr = 255;
    if (savedScr == 255) savedScr = uiScreen;
    if (uiScreen != savedScr && uiMode == 0 && cfg.cycle == 0 && (now - uiLastAct) > 10000UL) {
      savedScr = uiScreen;
      if (prefs.begin("mwekg", false)) { prefs.putUChar("dlst2", uiScreen); prefs.end(); }
    }
  }
  if (uiMode == 0 && oled.on && cfg.cycle && (now - uiCycleT) >= UI_CYCLE_MS[cfg.cycle]) {
    uiCycleT = now;
    for (int k = 1; k <= S_COUNT; k++) {
      uint8_t s = (uiScreen + k) % S_COUNT;
      if ((cfg.inCycle >> s) & 1) { uiScreen = s; break; }
    }
    uiRenderT = 0;
  }
  if (uiMode != 2 && oled.on && cfg.timeout && (now - uiLastAct) >= UI_TIMEOUT_MS[cfg.timeout]) {
    if (uiMode == 1) uiLeaveSettings();
    oled.power(false);
  }
  if (oled.on) {
    uint32_t period = 200UL;
    if (uiMode == 2) period = 25UL;
    else if (uiMode == 0 && uiScreen == S_HERZ) period = 50UL;
    else if (uiMode == 0 && (uiScreen == S_KURVE || uiScreen == S_UEBER)) period = 100UL;
    if (uiRenderT == 0 || (now - uiRenderT) >= period) {
      uiRenderT = now ? now : 1;
      uiRender();
      oled.show();
    }
  }
  if (oled.dirty && !isrPending) oled.service();
}
