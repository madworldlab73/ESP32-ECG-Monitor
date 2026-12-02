// MadWorld EKG (Android) - Rhythmus-Protokoll vom Geraet (ab Sketch V35): Dekodieren, Zeit zuordnen, Verlauf.
// Reine Rechenlogik ohne Android-Klassen (mit JUnit pruefbar).
package de.madworld.ekg

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.TreeMap

/** Marker-Arten wie im Sketch (MK_...). */
object Mk {
    const val PAUSE = 1
    const val PREM = 2
    const val TACHY = 3
    const val BRADY = 4
    const val LEADOFF = 5
    const val NOISE = 6
    const val BUTTON = 7

    fun name(t: Int): String = when (t) {
        PAUSE -> "Pause (2 s ohne Schlag)"
        PREM -> "Vorzeitiger Schlag"
        TACHY -> "Zu schnell (über 120/min seit 10 s)"
        BRADY -> "Zu langsam (unter 40/min seit 10 s)"
        LEADOFF -> "Elektrode ab"
        NOISE -> "Eingang übersteuert"
        BUTTON -> "BOOT-Taste"
        else -> "Unbekannt ($t)"
    }

    /** Kurzname ohne Umlaute fuer Dateinamen. */
    fun fileTag(t: Int): String = when (t) {
        PAUSE -> "PAUSE"
        PREM -> "VORZEITIG"
        TACHY -> "SCHNELL"
        BRADY -> "LANGSAM"
        LEADOFF -> "ELEKTRODE"
        NOISE -> "UEBERSTEUERT"
        BUTTON -> "TASTE"
        else -> ""
    }
}

/** Ein zugeordneter Schlag: Zeitpunkt (Uhr, ms) und Abstand zum Vorgaenger in ms. */
class HistBeat(val t: Long, val ms: Double)

/** Ein Marker mit Uhrzeit. */
class HistMark(val t: Long, val type: Int, val len: Int)

/** Ein Schlag mit Sample-Nummer des Geraets und Abstand in Samples. */
class SeqBeat(val seq: Long, val rr: Int)

object RlogDecode {
    /** Dekodiert den Bytestrom des Protokolls. Eintraege: > 0 = Abstand in Samples, 0 = Unterbrechung der Kette. */
    class Decoder {
        val items = ArrayList<Int>()
        private var np = 0
        private var lo = 0

        fun feed(b: ByteArray, from: Int, n: Int) {
            for (i in from until from + n) feedByte(b[i].toInt() and 0xFF)
        }

        private fun feedByte(v: Int) {
            when (np) {
                0 -> if (v == 255) np = 1 else items.add(v)
                1 -> { lo = v; np = 2 }
                else -> {
                    val x = lo or (v shl 8)
                    items.add(x)               // 0 = Unterbrechung
                    np = 0
                }
            }
        }
    }

    /**
     * Rechnet vom letzten Schlag rueckwaerts: Der letzte Eintrag gehoert zum Schlag bei lastBeatSeq.
     * Bei einer Unterbrechung (0) endet die Zuordnung. Rueckgabe aufsteigend nach Sample-Nummer.
     */
    fun anchor(items: List<Int>, lastBeatSeq: Long): List<SeqBeat> {
        val out = ArrayList<SeqBeat>()
        var pos = lastBeatSeq
        var i = items.size - 1
        while (i >= 0) {
            val rr = items[i]
            if (rr <= 0) break
            out.add(SeqBeat(pos, rr))
            pos -= rr
            i--
        }
        out.reverse()
        return out
    }
}

/** Langzeit-Verlauf der Schlagabstaende (live und nachgeholt) und der Marker. */
class RhythmHist {
    val beats = TreeMap<Long, Double>()
    val marks = ArrayList<HistMark>()
    private val maxBeats = 200_000
    var dirty = false

    /** Doppelte (innerhalb 300 ms) werden verworfen, weil ein Schlag nie weniger als 300 ms nach dem vorigen kommt. */
    fun addBeat(t: Long, ms: Double): Boolean {
        val lo = beats.floorKey(t)
        if (lo != null && t - lo < 300) return false
        val hi = beats.ceilingKey(t)
        if (hi != null && hi - t < 300) return false
        beats[t] = ms
        dirty = true
        while (beats.size > maxBeats) beats.pollFirstEntry()
        return true
    }

    /** Liegt im Verlauf schon ein Schlag naeher als tol ms an t? (Zeitzuordnung vom Geraet kann um einige hundert ms abweichen.) */
    fun isCovered(t: Long, tol: Long): Boolean {
        val lo = beats.floorKey(t)
        if (lo != null && t - lo < tol) return true
        val hi = beats.ceilingKey(t)
        return hi != null && hi - t < tol
    }

    fun addMark(t: Long, type: Int, len: Int): Boolean {
        for (m in marks) if (m.type == type && Math.abs(m.t - t) < 1000) return false
        marks.add(HistMark(t, type, len))
        dirty = true
        marks.sortBy { it.t }
        while (marks.size > 2000) marks.removeAt(0)
        return true
    }

    /** Verlauf als Bytes (zum Speichern auf dem Handy). Format: Kennung, Version, Schlaege (Zeit ms, Abstand ms), Marker. */
    fun encode(): ByteArray {
        val bo = ByteArrayOutputStream()
        val o = DataOutputStream(bo)
        o.writeInt(0x4D574831)       // "MWH1"
        o.writeInt(beats.size)
        for ((t, ms) in beats) { o.writeLong(t); o.writeFloat(ms.toFloat()) }
        o.writeInt(marks.size)
        for (m in marks) { o.writeLong(m.t); o.writeByte(m.type); o.writeInt(m.len) }
        o.flush()
        dirty = false
        return bo.toByteArray()
    }

    /** Liest gespeicherte Bytes dazu. Bei einem Fehler (kaputte Datei) bleibt gelesen, was gueltig war. Rueckgabe: Zahl der Schlaege. */
    fun decode(b: ByteArray): Int {
        try {
            val i = DataInputStream(ByteArrayInputStream(b))
            if (i.readInt() != 0x4D574831) return 0
            val n = i.readInt()
            for (k in 0 until n) {
                val t = i.readLong()
                val ms = i.readFloat().toDouble()
                addBeat(t, ms)
            }
            val nm = i.readInt()
            for (k in 0 until nm) {
                val t = i.readLong()
                val ty = i.readUnsignedByte()
                val len = i.readInt()
                addMark(t, ty, len)
            }
        } catch (e: Exception) {
        }
        dirty = false
        return beats.size
    }

    fun lastT(): Long? = if (beats.isEmpty()) null else beats.lastKey()
    fun size(): Int = beats.size
}
