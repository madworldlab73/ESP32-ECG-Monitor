
#include <Arduino.h>
#include <SPI.h>
#include <math.h>

// ========================================
// ESP32 + MAX30003
// ========================================

const int ECG_CS   = 5;
const int ECG_SCK  = 18;
const int ECG_MOSI = 23;
const int ECG_MISO = 19;
const int ECG_INT2 = 17;

const int LED_GPIO = 2;

// MAX30003 Register
const uint8_t REG_INFO = 0x0F;
const uint8_t REG_STATUS = 0x01;

// SPI: 1 MHz, Mode 0
SPISettings ecgSPI(1000000, MSBFIRST, SPI_MODE0);

// ========================================
// LED-ZUSTAND
// ========================================

int fehlerAnzahl = 2;

unsigned long letztePruefung = 0;
unsigned long letzterLEDUpdate = 0;

// Sinus-Animation
const unsigned long SINUS_DAUER = 3000;

// Fehler-Blinken
const unsigned long BLINK_AN = 160;
const unsigned long BLINK_AUS = 220;
const unsigned long BLINK_PAUSE = 1500;

// ========================================
// SENSORREGISTER LESEN
// ========================================

uint32_t leseRegister(uint8_t adresse) {
  uint32_t wert = 0;

  SPI.beginTransaction(ecgSPI);

  digitalWrite(ECG_CS, LOW);

  SPI.transfer((adresse << 1) | 0x01);

  wert |= (uint32_t)SPI.transfer(0) << 16;
  wert |= (uint32_t)SPI.transfer(0) << 8;
  wert |= (uint32_t)SPI.transfer(0);

  digitalWrite(ECG_CS, HIGH);

  SPI.endTransaction();

  return wert;
}

// ========================================
// SENSOR PRUEFEN
// ========================================

void pruefeSensor() {
  int fehler = 0;

  uint32_t info1 = leseRegister(REG_INFO);

  delay(5);

  uint32_t info2 = leseRegister(REG_INFO);

  Serial.println();
  Serial.println("===== MAX30003 TEST =====");

  Serial.print("INFO 1: 0x");
  Serial.println(info1, HEX);

  Serial.print("INFO 2: 0x");
  Serial.println(info2, HEX);

  // Fehler 1:
  // Keine plausible SPI-Antwort
  bool antwortFehlt =
    info1 == 0x000000 ||
    info1 == 0xFFFFFF ||
    info2 == 0x000000 ||
    info2 == 0xFFFFFF;

  if (antwortFehlt) {
    fehler++;
    Serial.println("FEHLER 1: SPI-Antwort unplausibel");
  }

  // Fehler 2:
  // INFO-Register liefert verschiedene Werte
  // obwohl es sich nicht aendern sollte
  bool instabil = (info1 != info2);

  if (instabil) {
    fehler++;
    Serial.println("FEHLER 2: INFO-Antwort instabil");
  }

  uint32_t status = leseRegister(REG_STATUS);

  Serial.print("STATUS: 0x");
  Serial.println(status, HEX);

  fehlerAnzahl = fehler;

  if (fehlerAnzahl == 0) {
    Serial.println("SPI-Basistest: OK");
    Serial.println("LED: Sinuswelle");
  } else {
    Serial.print("Anzahl Probleme: ");
    Serial.println(fehlerAnzahl);
  }
}

// ========================================
// SINUSWELLE FUER LED
// ========================================

void sinusLED(unsigned long jetzt) {
  float position =
    (jetzt % SINUS_DAUER) /
    (float)SINUS_DAUER;

  float winkel = position * 2.0f * PI;

  // 0 bis 1
  float helligkeit =
    (1.0f - cosf(winkel)) * 0.5f;

  // PWM 0 bis 255
  int pwm = (int)(helligkeit * 255.0f);

  ledcWrite(LED_GPIO, pwm);
}

// ========================================
// FEHLER-BLINKMUSTER
// ========================================

void fehlerLED(unsigned long jetzt) {
  int anzahl = constrain(fehlerAnzahl, 1, 2);

  unsigned long einzelZyklus =
    BLINK_AN + BLINK_AUS;

  unsigned long gesamtDauer =
    anzahl * einzelZyklus + BLINK_PAUSE;

  unsigned long position =
    jetzt % gesamtDauer;

  if (position < anzahl * einzelZyklus) {
    unsigned long innerhalb =
      position % einzelZyklus;

    if (innerhalb < BLINK_AN) {
      ledcWrite(LED_GPIO, 255);
    } else {
      ledcWrite(LED_GPIO, 0);
    }
  } else {
    ledcWrite(LED_GPIO, 0);
  }
}

// ========================================
// LED AKTUALISIEREN
// ========================================

void aktualisiereLED() {
  unsigned long jetzt = millis();

  // Etwa 100 LED-Updates pro Sekunde
  if (jetzt - letzterLEDUpdate < 10) {
    return;
  }

  letzterLEDUpdate = jetzt;

  if (fehlerAnzahl == 0) {
    sinusLED(jetzt);
  } else {
    fehlerLED(jetzt);
  }
}

// ========================================
// SETUP
// ========================================

void setup() {
  Serial.begin(115200);
  delay(1000);

  Serial.println();
  Serial.println("===========================");
  Serial.println("MAX30003 SENSOR MONITOR");
  Serial.println("===========================");

  // Eingebaute ESP32-LED
  ledcAttach(LED_GPIO, 5000, 8);
  ledcWrite(LED_GPIO, 0);

  // Sensor
  pinMode(ECG_CS, OUTPUT);
  digitalWrite(ECG_CS, HIGH);

  pinMode(ECG_INT2, INPUT);

  SPI.begin(
    ECG_SCK,
    ECG_MISO,
    ECG_MOSI,
    ECG_CS
  );

  Serial.println("SPI gestartet");

  pruefeSensor();
  letztePruefung = millis();
}

// ========================================
// HAUPTPROGRAMM
// ========================================

void loop() {
  unsigned long jetzt = millis();

  // Sensor alle 2 Sekunden pruefen
  if (jetzt - letztePruefung >= 2000) {
    letztePruefung = jetzt;
    pruefeSensor();
  }

  // LED staendig aktualisieren
  aktualisiereLED();
}
