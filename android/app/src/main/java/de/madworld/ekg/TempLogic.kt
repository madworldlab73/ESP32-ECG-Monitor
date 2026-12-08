// MadWorld EKG (Android) - Temperatur, reine Logik ohne Android-Abhaengigkeit (testbar): Pakete 0x13/0x14/0x12 (Firmware V41)
// zusammensetzen und die nichtlineare Zeitachse in Spalten umrechnen. Spiegelt avg()/columns() aus tasks/temp_v41/reference.py
// (und thAvg/thColumns aus Temperatur.h). Spezifikation: tasks/temp_v41/SPEC.md. Abweichung gegen golden.json hoechstens 1 (0,01 Grad).
package de.madworld.ekg

/** Eine Speicherstufe: sec = Sekunden je Platz, age = Sekunden, die der laufende (letzte) Platz beim Empfang schon alt war,
 *  values = aeltester Platz zuerst, laufender Platz zuletzt, NONE = keine Messung. */
class TempTier(val sec: Int, val age: Int, val values: IntArray)

object TempAxis {
    const val NONE = -32768
    const val TIERS = 4
    val DEFAULT_SEC = intArrayOf(10, 60, 600, 3600)
    /** Breite der sieben Abschnitte in Einheiten (zusammen 113), Zeitgrenzen in Sekunden vor jetzt, Stufe je Abschnitt. */
    val PX = intArrayOf(31, 20, 10, 18, 18, 8, 8)
    val EDGE = intArrayOf(0, 600, 1800, 3600, 21600, 86400, 259200, 604800)
    val TIER = intArrayOf(0, 1, 1, 2, 2, 3, 3)
    const val UNITS = 113

    /** Mittelwert der Stufe fuer den Zeitraum [a, b) Sekunden vor jetzt; age = Alter des laufenden Platzes jetzt. */
    fun avg(tier: TempTier, age: Int, a: Double, b: Double): Int {
        val sec = tier.sec
        val vals = tier.values
        val n = vals.size
        val mid = 0.5 * (a + b)
        var s = 0
        var c = 0
        var bestD = 1e9
        var bestV = NONE
        for (k in 0 until n) {                           // k = 0 ist der letzte Eintrag (laufender Platz)
            val v = vals[n - 1 - k]
            val cen = if (k == 0) age * 0.5 else age + (k - 1) * sec + sec * 0.5
            if (cen > b + sec) break
            if (v == NONE) continue
            if (cen >= a && cen < b) { s += v; c++ }
            val d = Math.abs(cen - mid)
            if (d < bestD) { bestD = d; bestV = v }
        }
        if (c > 0) return s / c                          // Ganzzahl-Division, Abschneiden Richtung 0 wie in C
        if (bestV != NONE && bestD <= sec) return bestV
        return NONE
    }

    /** Spalten fuer w Bildpunkte (x = 0 links, w-1 rechts = jetzt). extraAge = seit dem Empfang vergangene Sekunden. */
    fun columns(tiers: List<TempTier>, w: Int, extraAge: Int = 0): IntArray {
        val un = UNITS.toDouble() / w
        val col = IntArray(w)
        for (x in 0 until w) {
            val uc = ((w - 1 - x) + 0.5) * un
            var us = 0.0
            var s = 0
            while (s < 6 && uc >= us + PX[s]) { us += PX[s]; s++ }
            val span = EDGE[s + 1] - EDGE[s]
            val per = span.toDouble() / PX[s]
            val ca = EDGE[s] + (uc - us) * per
            var a = ca - 0.5 * un * per
            var b = ca + 0.5 * un * per
            a = Math.max(a, EDGE[s].toDouble())
            b = Math.min(b, EDGE[s + 1].toDouble())
            val t = tiers[TIER[s]]
            col[x] = avg(t, t.age + extraAge, a, b)
        }
        return col
    }
}

/** Setzt die Verlaufspakete des Geraets zusammen: Kopf [0x13, Stufe, n u16, Sek/Platz u16, Alter u16], Daten [0x14, Stufe, Start u16, Anzahl u8, Anzahl x int16],
 *  Ende [0x12, Stufenzahl]. Unbekannte Pakete werden ignoriert. */
class TempAssembler {
    private val sec = IntArray(TempAxis.TIERS) { TempAxis.DEFAULT_SEC[it] }
    private val age = IntArray(TempAxis.TIERS)
    private var vals: Array<IntArray?> = arrayOfNulls(TempAxis.TIERS)

    private fun u8(v: ByteArray, i: Int) = v[i].toInt() and 0xFF
    private fun u16(v: ByteArray, i: Int) = u8(v, i) or (u8(v, i + 1) shl 8)
    private fun s16(v: ByteArray, i: Int) = u16(v, i).toShort().toInt()

    fun reset() { vals = arrayOfNulls(TempAxis.TIERS) }

    /** Gibt die fertigen vier Stufen zurueck, wenn das Ende-Paket kam und mindestens eine Stufe empfangen wurde, sonst null. */
    fun onPacket(v: ByteArray): List<TempTier>? {
        if (v.isEmpty()) return null
        when (u8(v, 0)) {
            0x13 -> {                                    // Kopf einer Stufe
                if (v.size < 8) return null
                val t = u8(v, 1)
                if (t >= TempAxis.TIERS) return null
                val n = u16(v, 2).coerceIn(0, 2000)
                sec[t] = u16(v, 4).coerceAtLeast(1)
                age[t] = u16(v, 6)
                vals[t] = IntArray(n) { TempAxis.NONE }
            }
            0x14 -> {                                    // Daten
                if (v.size < 5) return null
                val t = u8(v, 1)
                if (t >= TempAxis.TIERS) return null
                val r = vals[t] ?: return null
                val s = u16(v, 2)
                val n = u8(v, 4)
                var i = 0
                while (i < n && s + i < r.size && 5 + 2 * i + 1 < v.size) {
                    r[s + i] = s16(v, 5 + 2 * i)
                    i++
                }
            }
            0x12 -> {                                    // Ende
                if (vals.all { it == null }) return null
                val out = List(TempAxis.TIERS) { TempTier(sec[it], age[it], vals[it] ?: IntArray(0)) }
                reset()
                return out
            }
        }
        return null
    }
}

/** Aktuellwert-Paket (8 Byte): Flags Bit 0 Sensor da, Bit 1 Wert gueltig, Bit 2 unplausibel (ueber 43 Grad). */
class TempCur(val present: Boolean, val valid: Boolean, val implausible: Boolean, val addr: Int, val c: Int, val mn: Int, val mx: Int) {
    companion object {
        fun parse(v: ByteArray): TempCur? {
            if (v.size < 8) return null
            fun u8(i: Int) = v[i].toInt() and 0xFF
            fun s16(i: Int) = (u8(i) or (u8(i + 1) shl 8)).toShort().toInt()
            val k = u8(0)
            return TempCur((k and 1) != 0, (k and 2) != 0, (k and 4) != 0, u8(1), s16(2), s16(4), s16(6))
        }
    }
}
