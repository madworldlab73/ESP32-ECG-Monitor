// ==============================================
// MAD WORLD LAB 73 - Temperatursensor AS6221 (ProtoCentral, I2C)  (V39, V40: Langzeitverlauf, V41: gestufter Verlauf)
// Haengt am selben I2C-Bus wie das Display: SDA = GPIO 25, SCL = GPIO 26, 3V3, GND.
// Adresse laut Datenblatt 0x48 (Pin ADD0 an GND), alternativ 0x49 / 0x4A / 0x4B. Display = 0x3C, kein Konflikt.
// Register 0x00 = Temperatur, 16 Bit, Zweierkomplement, hoechstwertiges Byte zuerst, 0,0078125 Grad pro Schritt.
// Der Sensor misst von selbst (Standard 4 Messungen pro Sekunde); der Sketch liest nur 1x pro Sekunde.
// Gelesen wird nur, wenn gerade kein MAX30003-Interrupt ansteht (sonst Verzoegerung der EKG-Daten).
// Das ist die HAUTtemperatur an der Messstelle, keine Fiebermessung und kein Medizinprodukt.
// ==============================================
#pragma once
#include <Wire.h>

// ---------------------------------------------------------------------------------------------
// V41: GESTUFTER VERLAUF (vier Speicherstufen) und NICHTLINEARE ZEITACHSE.
// Rechts im Bild ist die Zeit fein (die letzten Minuten), nach links wird jeder Bildpunkt immer groeber (bis 7 Tage).
// Jede Stufe ist ein Ringpuffer aus Mittelwerten (1/100 Grad). Ein Platz ohne Messung steht als TH_NONE drin,
// damit die Zeitachse stimmt. Nach einem Neustart beginnt der Verlauf neu (nicht im Flash gespeichert).
//   Stufe 0: 10 s pro Platz, 125 Plaetze (gut 20 Minuten)
//   Stufe 1:  1 min pro Platz, 125 Plaetze (gut 2 Stunden)
//   Stufe 2: 10 min pro Platz, 150 Plaetze (25 Stunden)
//   Stufe 3:  1 h pro Platz,   170 Plaetze (gut 7 Tage)       zusammen 570 Plaetze = 1140 Byte RAM
// Plausibilitaet: Werte ueber 43,0 Grad kann ein Koerper nicht haben (Sensor in der Sonne, an der Heizung ...).
// Sie kommen NICHT in den Verlauf und nicht in Min/Max, werden aber als Aktuellwert mit Warnung angezeigt.
// Nach unten gibt es keine Grenze: Haut kann kalt sein, und ein nicht angelegter Sensor zeigt die Raumtemperatur.
// ---------------------------------------------------------------------------------------------
#define TH_NONE ((int16_t)-32768)
#define TH_TIERS 4
#define TH_PLAUS_MAX 43.0f
static const uint16_t TH_SEC[TH_TIERS] = {10, 60, 600, 3600};     // Sekunden pro Platz
static const uint16_t TH_CNT[TH_TIERS] = {125, 125, 150, 170};    // Plaetze pro Stufe
static int16_t thB0[125], thB1[125], thB2[150], thB3[170];
static int16_t *const thBuf[TH_TIERS] = {thB0, thB1, thB2, thB3};
static uint16_t thN[TH_TIERS] = {0, 0, 0, 0};                     // Anzahl abgeschlossener Plaetze
static uint16_t thHead[TH_TIERS] = {0, 0, 0, 0};                  // naechste Schreibstelle
static int32_t thSum[TH_TIERS] = {0, 0, 0, 0};                    // laufender Platz: Summe in 1/100 Grad
static uint16_t thCnt[TH_TIERS] = {0, 0, 0, 0};
static uint32_t thStart[TH_TIERS] = {0, 0, 0, 0};                 // Beginn des laufenden Platzes (millis)

// k = 0: laufender Platz (Mittel bisher), k = 1: letzter abgeschlossener ... Rueckgabe in 1/100 Grad oder TH_NONE
static int16_t thRel(uint8_t t, uint16_t k) {
  if (k == 0) return thCnt[t] ? (int16_t)(thSum[t] / thCnt[t]) : TH_NONE;
  if (k > thN[t]) return TH_NONE;
  return thBuf[t][(thHead[t] + TH_CNT[t] - k) % TH_CNT[t]];
}
static uint16_t thCount(uint8_t t) { return thN[t] + 1; }          // inklusive laufendem Platz
static uint16_t thAgeSec(uint8_t t, uint32_t now) { return (uint16_t)((now - thStart[t]) / 1000UL); }   // Sekunden im laufenden Platz
static void thClose(uint8_t t) {
  thBuf[t][thHead[t]] = thCnt[t] ? (int16_t)(thSum[t] / thCnt[t]) : TH_NONE;
  thHead[t] = (thHead[t] + 1) % TH_CNT[t];
  if (thN[t] < TH_CNT[t] - 1) thN[t]++;
  thSum[t] = 0; thCnt[t] = 0;
}
static void thRoll(uint32_t now) {                                  // Plaetze abschliessen (auch ohne Sensor)
  for (uint8_t t = 0; t < TH_TIERS; t++) {
    if (!thStart[t]) thStart[t] = now ? now : 1;
    const uint32_t ms = (uint32_t)TH_SEC[t] * 1000UL;
    while ((now - thStart[t]) >= ms) { thClose(t); thStart[t] += ms; }
  }
}
static void thAdd(int32_t v100) {
  for (uint8_t t = 0; t < TH_TIERS; t++) { thSum[t] += v100; thCnt[t]++; }
}

// Mittelwert der Stufe t fuer den Zeitraum "vor a bis vor b Sekunden" (a < b), Rueckgabe in 1/100 Grad oder TH_NONE.
// Der Mittelpunkt von Platz k liegt bei: k = 0: e/2, k >= 1: e + (k-1)*sec + sec/2 (e = Sekunden im laufenden Platz).
// Liegt kein Platzmittelpunkt im Zeitraum, gilt der naechste Platz, wenn er hoechstens einen Platz entfernt ist.
static int16_t thAvg(uint8_t t, float a, float b, uint32_t now) {
  const float e = (float)((now - thStart[t]) / 1000UL);
  const float sec = (float)TH_SEC[t];
  const float mid = 0.5f * (a + b);
  long sum = 0; int n = 0;
  float bestD = 1e9f; int16_t bestV = TH_NONE;
  for (uint16_t k = 0; k <= thN[t]; k++) {
    const float c = (k == 0) ? e * 0.5f : e + (float)(k - 1) * sec + sec * 0.5f;
    if (c > b + sec) break;
    const int16_t v = thRel(t, k);
    if (v == TH_NONE) continue;
    if (c >= a && c < b) { sum += v; n++; }
    const float d = fabsf(c - mid);
    if (d < bestD) { bestD = d; bestV = v; }
  }
  if (n) return (int16_t)(sum / n);
  if (bestV != TH_NONE && bestD <= sec) return bestV;
  return TH_NONE;
}

// Nichtlineare Zeitachse: sieben Abschnitte, von rechts (jetzt) nach links. Breiten in "Einheiten" (zusammen 113).
//   0-10 min: 31   10-30 min: 20   30-60 min: 10   1-6 h: 18   6-24 h: 18   1-3 d: 8   3-7 d: 8
#define TD_SEGS 7
#define TD_UNITS 113
static const uint8_t TD_PX[TD_SEGS] = {31, 20, 10, 18, 18, 8, 8};
static const uint32_t TD_EDGE[TD_SEGS + 1] = {0, 600UL, 1800UL, 3600UL, 21600UL, 86400UL, 259200UL, 604800UL};
static const uint8_t TD_TIER[TD_SEGS] = {0, 1, 1, 2, 2, 3, 3};

// Fuellt col[0..W-1] (links = aeltestes, rechts = jetzt) mit Werten in 1/100 Grad (oder TH_NONE).
static void thColumns(int16_t *col, int W, uint32_t now) {
  const float un = (float)TD_UNITS / (float)W;                      // Einheiten pro Bildpunkt
  for (int x = 0; x < W; x++) {
    const float uc = ((float)(W - 1 - x) + 0.5f) * un;              // Mitte des Bildpunkts, in Einheiten von rechts
    float us = 0; int s = 0;
    while (s < TD_SEGS - 1 && uc >= us + TD_PX[s]) { us += TD_PX[s]; s++; }
    const float span = (float)(TD_EDGE[s + 1] - TD_EDGE[s]);
    const float perUnit = span / (float)TD_PX[s];                   // Sekunden pro Einheit in diesem Abschnitt
    const float ca = (float)TD_EDGE[s] + (uc - us) * perUnit;       // Mittelpunkt als "vor ... Sekunden"
    float a = ca - 0.5f * un * perUnit, b = ca + 0.5f * un * perUnit;
    if (a < (float)TD_EDGE[s]) a = (float)TD_EDGE[s];
    if (b > (float)TD_EDGE[s + 1]) b = (float)TD_EDGE[s + 1];
    col[x] = thAvg(TD_TIER[s], a, b, now);
  }
}

struct TempSensor {
  bool present = false;                  // Sensor gefunden und antwortet
  bool valid = false;                    // letzter Messwert im Messbereich des Sensors
  bool plaus = true;                     // V41: letzter Messwert plausibel (nicht ueber 43 Grad)
  uint8_t addr = 0;
  float c = 0;                           // letzte Temperatur in Grad Celsius
  float mn = 1000.0f, mx = -1000.0f;     // kleinster / groesster plausibler Wert seit dem Start
  uint8_t fails = 0;
  uint32_t lastRead = 0, lastProbe = 0, lastPrint = 0;
};
TempSensor asT;

static bool asRead(uint8_t a, float &out) {
  Wire.beginTransmission(a);
  Wire.write((uint8_t)0x00);                              // Zeiger auf das Temperaturregister
  if (Wire.endTransmission(false) != 0) return false;     // Neustart statt Stopp
  if (Wire.requestFrom((uint16_t)a, (uint8_t)2, true) != 2) return false;
  uint8_t hi = Wire.read();
  uint8_t lo = Wire.read();
  int16_t raw = (int16_t)(((uint16_t)hi << 8) | lo);
  out = raw * 0.0078125f;
  return out > -40.0f && out < 125.0f;                    // Messbereich laut Datenblatt
}

static void tempProbe(uint32_t now) {
  asT.lastProbe = now ? now : 1;
  for (uint8_t a = 0x48; a <= 0x4B; a++) {
    Wire.beginTransmission(a);
    if (Wire.endTransmission() != 0) continue;
    float v;
    if (!asRead(a, v)) continue;
    asT.present = true; asT.addr = a; asT.fails = 0;
    asT.valid = true; asT.c = v; asT.lastRead = now;
    asT.plaus = (v <= TH_PLAUS_MAX);
    if (asT.plaus) asT.mn = asT.mx = v; else { asT.mn = 1000.0f; asT.mx = -1000.0f; }
    Serial.printf("Temperatursensor AS6221 gefunden (I2C 0x%02X): %.2f C\n", a, v);
    return;
  }
}

void tempInit() { tempProbe(millis()); }

void tempTick(uint32_t now) {
  thRoll(now);
  if (!asT.present) {                                     // alle 10 s erneut suchen (z. B. Sensor spaeter angesteckt)
    if (asT.lastProbe && (now - asT.lastProbe) < 10000UL) return;
    tempProbe(now);
    return;
  }
  if ((now - asT.lastRead) < 1000UL) return;
  asT.lastRead = now;
  float v;
  if (asRead(asT.addr, v)) {
    asT.fails = 0; asT.valid = true; asT.c = v;
    asT.plaus = (v <= TH_PLAUS_MAX);
    if (asT.plaus) {                                      // Ausreisser ueber 43 Grad: nicht in Verlauf und Min/Max
      thAdd((int32_t)(v * 100.0f + (v >= 0 ? 0.5f : -0.5f)));
      if (v < asT.mn) asT.mn = v;
      if (v > asT.mx) asT.mx = v;
    }
    if ((now - asT.lastPrint) >= 30000UL) {
      asT.lastPrint = now;
      if (asT.plaus) Serial.printf("Temperatur: %.2f C (AS6221, Min %.2f, Max %.2f)\n", v, asT.mn, asT.mx);
      else Serial.printf("Temperatur: %.2f C ist ueber %.0f C und damit nicht plausibel (nicht im Verlauf)\n", v, TH_PLAUS_MAX);
    }
  } else if (++asT.fails >= 5) {                          // 5 Fehler in Folge: Sensor weg
    asT.present = false; asT.valid = false; asT.lastProbe = now ? now : 1;
    Serial.println("Temperatursensor antwortet nicht mehr (Kabel pruefen). Suche alle 10 s erneut.");
  }
}
