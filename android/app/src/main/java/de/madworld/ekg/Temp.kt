// MadWorld EKG (Android) - Temperatur vom Geraet (Sensor AS6221, Eigenschaft TEMP, ab Sketch V40; gestufter Verlauf ab V41).
// Aktuell (Lesen/Melden, 8 Byte, 1x pro Sekunde): [0] Flags (Bit0 Sensor da, Bit1 Wert gueltig, Bit2 unplausibel = ueber 43 Grad), [1] I2C-Adresse,
//   [2..3] Temperatur int16 in 1/100 Grad C, [4..5] Minimum seit Geraetestart, [6..7] Maximum.
// Verlauf: App schreibt STEUER (0x08). Das Geraet meldet auf TEMP je Stufe (4 Stufen: 10 s, 60 s, 600 s, 3600 s je Platz):
//   Kopf [0x13, Stufe, Anzahl u16, Sekunden je Platz u16, Alter des laufenden Platzes in s u16], Daten [0x14, Stufe, Start u16, Anzahl u8 (max 7), Anzahl x int16],
//   zum Schluss Ende [0x12, Stufenzahl]. Index 0 = aeltester Wert, letzter = laufender Platz (jetzt). Wert -32768 = keine Messung.
//   Zusammensetzen und Spaltenberechnung: TempLogic.kt (rein, mit Tests). Darstellung: TempUi.kt.
// Fehlt die Eigenschaft (aelterer Sketch), bleibt alles leer; es passiert nichts.
package de.madworld.ekg

import androidx.compose.runtime.mutableStateOf

object TempData {
    const val NONE = -32768

    /** Hat das Geraet die Eigenschaft TEMP (Sketch ab V40)? */
    val has = mutableStateOf(false)
    /** Zaehler, der sich bei jeder neuen Meldung aendert: die Oberflaeche liest ihn und zeichnet neu. */
    val ver = mutableStateOf(0)

    var cur: TempCur? = null
    /** Die vier Stufen des Verlaufs (null = noch nichts empfangen) und der Empfangszeitpunkt (Handy-Uhr, ms). */
    var hist: List<TempTier>? = null
    var histAt = 0L
    private val asm = TempAssembler()

    /** Bei neuer Verbindung: alles vergessen (das Geraet kann neu gestartet sein). */
    fun reset() {
        cur = null
        hist = null
        histAt = 0L
        asm.reset()
        has.value = false
        ver.value = ver.value + 1
    }

    fun onPacket(v: ByteArray) {
        if (v.isEmpty()) return
        if (v.u8(0) < 0x10) {                            // aktuelle Temperatur
            cur = TempCur.parse(v) ?: return
            ver.value = ver.value + 1
        } else {
            val t = asm.onPacket(v) ?: return            // Verlaufspakete 0x13/0x14/0x12, unbekannte werden ignoriert
            hist = t
            histAt = System.currentTimeMillis()
            ver.value = ver.value + 1
        }
    }

    /** Verlauf beim Geraet anfordern (STEUER 8). Nur wenn das Geraet TEMP kennt. */
    fun requestHistory() {
        if (has.value && Ekg.connected) Ekg.sendCtrl?.invoke(byteArrayOf(8))
    }
}
