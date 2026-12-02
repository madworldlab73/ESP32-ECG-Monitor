// MadWorld EKG (Android) - Bewegung des Handys (Beschleunigungssensor): ruhig / leicht bewegt / bewegt / Gehen.
// Reine Rechenlogik ohne Android-Klassen (mit JUnit pruefbar). Das Handy ist KEIN Koerpersensor:
// es zeigt nur, ob sich das Handy bewegt. Schwellen sind Startwerte und muessen mit echten Fahrten/Ruhephasen geprueft werden.
package de.madworld.ekg

import kotlin.math.sqrt

object MotionLvl {
    const val NONE = -1      // kein Sensor oder keine Daten
    const val STILL = 0
    const val LIGHT = 1
    const val MOVING = 2
    const val WALKING = 3

    fun name(l: Int): String = when (l) {
        STILL -> "Handy ruhig"
        LIGHT -> "Handy leicht bewegt"
        MOVING -> "Handy bewegt"
        WALKING -> "Handy: Schrittmuster (Gehen)"
        else -> "Handy-Bewegung: keine Daten"
    }
}

class MotionAnalyzer(private val windowMs: Long = 5000) {
    private val ts = ArrayList<Long>()
    private val mag = ArrayList<Double>()   // Betrag der Beschleunigung in g

    fun feed(tMs: Long, x: Float, y: Float, z: Float) {
        ts.add(tMs)
        mag.add(sqrt((x * x + y * y + z * z).toDouble()) / 9.81)
        while (ts.isNotEmpty() && tMs - ts[0] > windowMs) { ts.removeAt(0); mag.removeAt(0) }
    }

    /** Streuung des Betrags (g) ueber die letzten ms Millisekunden. */
    fun sdLast(ms: Long): Double {
        val n = mag.size
        if (n < 3) return 0.0
        val t0 = ts[n - 1] - ms
        var k = n - 1
        while (k > 0 && ts[k - 1] >= t0) k--
        val m = n - k
        if (m < 3) return 0.0
        var mean = 0.0
        for (i in k until n) mean += mag[i]
        mean /= m
        var s2 = 0.0
        for (i in k until n) s2 += (mag[i] - mean) * (mag[i] - mean)
        return sqrt(s2 / m)
    }

    fun lastT(): Long = if (ts.isEmpty()) 0L else ts[ts.size - 1]

    /** Bewertung der letzten Sekunden. Zu wenig Daten = NONE. */
    fun evaluate(): Int {
        val n = mag.size
        if (n < 20 || ts[n - 1] - ts[0] < windowMs / 2) return MotionLvl.NONE
        var mean = 0.0
        for (v in mag) mean += v
        mean /= n
        var s2 = 0.0
        for (v in mag) s2 += (v - mean) * (v - mean)
        val sd = sqrt(s2 / n)
        if (sd < 0.02) return MotionLvl.STILL
        if (sd < 0.12) return MotionLvl.LIGHT
        // Schrittfrequenz aus Nulldurchgaengen (mit Totband gegen Rauschen)
        var cross = 0
        var state = 0
        val band = sd * 0.3
        for (v in mag) {
            val d = v - mean
            val ns = if (d > band) 1 else if (d < -band) -1 else state
            if (state != 0 && ns != state) cross++
            state = ns
        }
        val secs = (ts[n - 1] - ts[0]) / 1000.0
        val freq = cross / 2.0 / secs
        return if (freq in 1.2..3.0) MotionLvl.WALKING else MotionLvl.MOVING
    }
}

/** Ein Messpunkt je Sekunde: Handy-Bewegung und Zustand des EKG, damit man beides zusammen ansehen kann. */
class MotionBin(val t: Long, val acc: Float, val gyro: Float, val hr: Float, val lvl: Int, val flags: Int) {
    companion object {
        const val F_PROBLEM = 1      // Stoerung/Technik: Elektrode ab, uebersteuert, kein Schlag, Signal gestoert
        const val F_RHYTHM = 2       // Rhythmus-Befund der Auswertung
        const val F_DOUBT = 8        // Signal fraglich (Signalguete mittel)
        const val F_ELEC = 4         // Elektroden-Messung lief (nur dann sind Stoerungen aussagekraeftig)
    }
}

class MotionStats(val nCalm: Int, val probCalm: Int, val nMove: Int, val probMove: Int) {
    private fun pct(a: Int, b: Int) = if (b == 0) 0.0 else 100.0 * a / b
    fun text(label: String): String {
        if (nCalm + nMove < 120)
            return "$label: noch zu wenig Daten (mindestens 2 Minuten Elektroden-Messung mit Handy-Bewegung nötig)."
        val pc = pct(probCalm, nCalm)
        val pm = pct(probMove, nMove)
        val f = { x: Double -> String.format(java.util.Locale.GERMANY, "%.1f", x) }
        val vs = if (nMove < 30 || nCalm < 30) " (zu wenige Sekunden für einen Vergleich)"
        else if (pc <= 0.0 && pm > 0.0) " (Störungen nur bei Bewegung)"
        else if (pc > 0.0) " (" + f(pm / pc) + "-fach)" else ""
        return label + ": Handy ruhig oder leicht bewegt " + nCalm + " s, davon mit Störung " + f(pc) + " %. Handy bewegt oder Gehen " +
            nMove + " s, davon mit Störung " + f(pm) + " %" + vs + ". Zusammenhang heißt nicht Ursache; das Handy zeigt nur seine eigene Bewegung."
    }
}

class MotionHist(private val max: Int = 172_800) {
    val bins = ArrayList<MotionBin>()
    var dirty = false

    fun add(b: MotionBin) {
        bins.add(b)
        if (bins.size > max) bins.subList(0, bins.size - max).clear()
        dirty = true
    }

    /** Index des ersten Punkts mit Zeit >= t (binaere Suche). */
    fun firstIndexFrom(t: Long): Int {
        var lo = 0
        var hi = bins.size
        while (lo < hi) {
            val m = (lo + hi) ushr 1
            if (bins[m].t < t) lo = m + 1 else hi = m
        }
        return lo
    }

    fun stats(fromT: Long): MotionStats {
        var nc = 0; var pc = 0; var nm = 0; var pm = 0
        for (i in firstIndexFrom(fromT) until bins.size) {
            val b = bins[i]
            if (b.flags and MotionBin.F_ELEC == 0 || b.lvl < 0) continue
            val prob = b.flags and MotionBin.F_PROBLEM != 0
            if (b.lvl >= MotionLvl.MOVING) { nm++; if (prob) pm++ } else { nc++; if (prob) pc++ }
        }
        return MotionStats(nc, pc, nm, pm)
    }

    /** Die letzten 24 Stunden als Bytes: 22 Byte je Punkt. */
    fun encode(): ByteArray {
        val from = if (bins.size > 86_400) bins.size - 86_400 else 0
        val bo = java.io.ByteArrayOutputStream()
        val o = java.io.DataOutputStream(bo)
        o.writeInt(0x4D574D31)       // "MWM1"
        o.writeInt(bins.size - from)
        for (i in from until bins.size) {
            val b = bins[i]
            o.writeLong(b.t); o.writeFloat(b.acc); o.writeFloat(b.gyro); o.writeFloat(b.hr)
            o.writeByte(b.lvl + 1); o.writeByte(b.flags)
        }
        o.flush()
        dirty = false
        return bo.toByteArray()
    }

    fun decode(data: ByteArray): Int {
        try {
            val i = java.io.DataInputStream(java.io.ByteArrayInputStream(data))
            if (i.readInt() != 0x4D574D31) return 0
            val n = i.readInt()
            val tmp = ArrayList<MotionBin>()
            for (k in 0 until n) {
                tmp.add(MotionBin(i.readLong(), i.readFloat(), i.readFloat(), i.readFloat(), i.readUnsignedByte() - 1, i.readUnsignedByte()))
            }
            bins.addAll(0, tmp)
        } catch (e: Exception) {
        }
        dirty = false
        return bins.size
    }
}
