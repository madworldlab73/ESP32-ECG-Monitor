// MadWorld EKG (Android) - Bluetooth-Protokoll des ESP32-Sketchs (passend zu Sketch V41)
// Alle Pakete sind hoechstens 20 Byte (Standard-MTU 23).
package de.madworld.ekg

import java.util.UUID

object Proto {
    // Dienst und Eigenschaften (gleich wie in der Web-App)
    val SVC: UUID = UUID.fromString("7d4b0001-5e6f-4a3b-9c1d-2f4e6a8b0c01")
    fun chr(n: Int): UUID = UUID.fromString("7d4b000" + Integer.toHexString(n) + "-5e6f-4a3b-9c1d-2f4e6a8b0c01")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val ECG = 2      // Melden: seq (4 Byte) + Anzahl (1) + 5 x 24 Bit
    const val BEAT = 3     // Melden: seq (4 Byte) + Herzfrequenz x10 (2)
    const val STATUS = 4   // Melden/Lesen: 20 Byte
    const val CTRL = 5     // Schreiben: 0/1/2 = Quelle, 3 = Ereignis senden, 5 = Ereignis uebernommen
    const val INFO = 6     // Lesen: "V34 Dec  1 2026"
    const val EVT = 7      // Melden/Lesen: Situationsspeicher Zustand (17 Byte ab V35: + Art, Start-Sample)
    const val EVD = 8      // Melden: Situationsspeicher Daten (19 Byte)
    const val TIME = 10    // ab V36: Lesen 11 Byte (Zeit, Zustand, Zeit vor Neustart, Neustarts), Schreiben 4 Byte Unix-Sekunden
    const val LOG = 9      // Lesen: 20 Byte Stand; Melden: Rhythmus-Protokoll (Art 0 Daten, 1 Marker, 2 Ende); STEUER 6 = senden ab Offset, 7 = abbrechen

    const val TEMP = 11    // ab V40: Temperatur (AS6221). Lesen/Melden 8 Byte aktuell; Flags Bit 2 = unplausibel; Verlauf per STEUER 8, ab V41 gestuft (Pakete 0x13 Kopf, 0x14 Daten, 0x12 Ende)

    const val EXPECT_FW = "V41"
    // Versionszaehlung: 0.01 = erster lauffaehiger Stand, dann hochzaehlen. 1.0 erst, wenn die App ausgereift ist.
    // Verlauf siehe VERSIONEN_Android-App.txt. Gleiche Nummer steht in app/build.gradle.kts (versionName).
    const val APP_VERSION = "Android-App 0.32"
}

fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF
fun ByteArray.u16(i: Int): Int = u8(i) or (u8(i + 1) shl 8)
fun ByteArray.u32(i: Int): Long =
    u8(i).toLong() or (u8(i + 1).toLong() shl 8) or (u8(i + 2).toLong() shl 16) or (u8(i + 3).toLong() shl 24)

/** 24-Bit-Wert (Little Endian, mit Vorzeichen) an Stelle i. */
fun ByteArray.s24(i: Int): Int {
    var v = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16)
    if (v and 0x800000 != 0) v -= 0x1000000
    return v
}
