// MadWorld EKG (Android) - Kontext-Erkennung (Ort + Aktivitaet), reine Rechenlogik ohne Android-Klassen (mit JUnit pruefbar).
// Der Kontext ist eine SCHAETZUNG aus Handy-Sensoren und den Bestaetigungen des Nutzers. Keine Diagnose, kein Medizinprodukt.
// Er wird getrennt von der EKG-Signalguete gespeichert und fliesst NIE in sie ein.
// Alle Schwellen und Gewichte hier sind Startwerte (Schaetzungen), nicht am echten Handy gemessen.
package de.madworld.ekg

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Orte. Eigene Orte des Nutzers sind frei benannte Texte und stehen neben diesen. */
object Ort {
    const val UNKNOWN = "Unbekannt"
    const val COMPUTER = "am Computer"
    const val COUCH = "auf der Couch"
    const val BED = "im Bett"
    /** Bewusst ohne Auto/Bus/Zug: aus Handy-Sensoren ist die Art des Fahrzeugs nicht sicher bestimmbar. */
    const val VEHICLE = "im Fahrzeug (Art unklar)"
    const val OUTSIDE = "unterwegs/draußen"
    val standard = listOf(COMPUTER, COUCH, BED, VEHICLE, OUTSIDE, UNKNOWN)
}

/** Aktivitaeten (was das HANDY zeigt; ein Koerper-Zustand ist daraus nur grob abzulesen). */
object Akt {
    const val UNKNOWN = "Unbekannt"
    const val CALM = "ruhig/sitzend"
    const val LYING = "liegend"
    const val WALKING = "gehend"
    const val PHONE_MOVED = "Handy bewegt/getragen"
    const val PHONE_DOWN = "Handy abgelegt - Körperaktivität unbekannt"
    val standard = listOf(CALM, LYING, WALKING, PHONE_MOVED, PHONE_DOWN, UNKNOWN)
}

object Ctx {
    /** Unter dieser Sicherheit wird "Unbekannt" gemeldet (Schaetzung). */
    const val CONF_MIN = 0.5

    /** Frische einer Messung: 1 bis maxAge, danach linear fallend, ab 3 x maxAge = 0 (Angabe zu alt, wird nicht mehr benutzt). */
    fun fresh(ageMs: Long, maxAgeMs: Long): Double {
        if (ageMs <= maxAgeMs) return 1.0
        if (ageMs >= 3 * maxAgeMs) return 0.0
        return 1.0 - (ageMs - maxAgeMs).toDouble() / (2.0 * maxAgeMs)
    }

    fun words(conf: Double): String = if (conf < 0.5) "unsicher" else if (conf < 0.7) "mittel" else if (conf < 0.85) "ziemlich sicher" else "sicher"

    fun pct(conf: Double): Int = Math.round(100.0 * conf.coerceIn(0.0, 1.0)).toInt()

    fun isFlat(tiltDeg: Float): Boolean = !tiltDeg.isNaN() && (tiltDeg <= 25f || tiltDeg >= 155f)
}

/** Merkmale zu einem Zeitpunkt. Leer/NaN/-1 = fehlt. Die Gewichte *W (0..1) sind die Frische der jeweiligen Quelle. */
class Feat(
    val wifi: Map<String, Int> = emptyMap(),      // Hash (SSID+BSSID) -> RSSI dBm
    val ble: Map<String, Int> = emptyMap(),       // Hash (Adresse) -> RSSI dBm
    val speedKmh: Float = Float.NaN,
    val lat: Double = Double.NaN,                 // grob (auf ca. 500 m gerundet)
    val lon: Double = Double.NaN,
    val motionLvl: Int = -1,                      // MotionLvl
    val accSd: Float = Float.NaN,                 // Streuung der Beschleunigung in g
    val stepsPm: Float = Float.NaN,               // Schritte pro Minute
    val tilt: Float = Float.NaN,                  // Winkel der Handy-Rueckseite zur Schwerkraft: 0 = flach (Display oben), 180 = flach (Display unten)
    val stillSec: Int = 0,                        // so lange war das Handy voellig still
    val wifiW: Double = 1.0,
    val bleW: Double = 1.0,
    val gpsW: Double = 1.0,
    val speedW: Double = 1.0
)

class Vote(val label: String, val conf: Double, val why: String)

/** Ein Lernbeispiel: Merkmale + vom Nutzer bestaetigter Ort und bestaetigte Aktivitaet + Zeit. */
class Example(val t: Long, val f: Feat, val place: String, val act: String, val source: String)

object Sim {
    private fun w(r: Int?): Double = if (r == null) 0.0 else max(1, r + 100).toDouble()

    /** Gewichtetes Jaccard: gleiche Sender mit aehnlicher Staerke = hoch. */
    fun setSim(a: Map<String, Int>, b: Map<String, Int>): Double {
        var num = 0.0
        var den = 0.0
        for (k in a.keys + b.keys) {
            val x = w(a[k])
            val y = w(b[k])
            num += min(x, y)
            den += max(x, y)
        }
        return if (den == 0.0) 0.0 else num / den
    }

    fun distM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dy = (lat2 - lat1) * 111_320.0
        val dx = (lon2 - lon1) * 111_320.0 * cos(Math.toRadians((lat1 + lat2) / 2))
        return sqrt(dx * dx + dy * dy)
    }

    private class Acc {
        var s = 0.0
        var w = 0.0
        fun add(weight: Double, sim: Double) { if (weight > 0) { s += weight * sim; w += weight } }
        fun result(): Double? = if (w <= 0) null else s / w
    }

    /** Aehnlichkeit fuer den ORT (0..1) oder null, wenn kein gemeinsames Umgebungsmerkmal da ist. [a] ist die aktuelle Messung (mit Frische-Gewichten). */
    fun place(a: Feat, b: Feat): Double? {
        val acc = Acc()
        var env = false
        if (a.wifi.isNotEmpty() && b.wifi.isNotEmpty() && a.wifiW > 0) { acc.add(0.45 * a.wifiW, setSim(a.wifi, b.wifi)); env = true }
        if (a.ble.isNotEmpty() && b.ble.isNotEmpty() && a.bleW > 0) { acc.add(0.25 * a.bleW, setSim(a.ble, b.ble)); env = true }
        if (!a.lat.isNaN() && !b.lat.isNaN() && a.gpsW > 0) { acc.add(0.2 * a.gpsW, 1.0 - min(1.0, distM(a.lat, a.lon, b.lat, b.lon) / 1500.0)); env = true }
        if (!a.speedKmh.isNaN() && !b.speedKmh.isNaN() && a.speedW > 0) { acc.add(0.2 * a.speedW, 1.0 - min(1.0, abs(a.speedKmh - b.speedKmh) / 30.0)); env = true }
        if (!env) return null                       // nur Lage des Handys reicht nicht fuer einen Ort
        if (!a.tilt.isNaN() && !b.tilt.isNaN()) acc.add(0.1, 1.0 - min(1.0, abs(a.tilt - b.tilt) / 90.0))
        return acc.result()
    }

    /** Aehnlichkeit fuer die AKTIVITAET (0..1) oder null ohne Bewegungsdaten. */
    fun act(a: Feat, b: Feat): Double? {
        if (a.motionLvl < 0 || b.motionLvl < 0) return null
        val acc = Acc()
        val dl = abs(a.motionLvl - b.motionLvl)
        acc.add(0.35, if (dl == 0) 1.0 else if (dl == 1) 0.5 else if (dl == 2) 0.15 else 0.0)
        if (!a.accSd.isNaN() && !b.accSd.isNaN()) acc.add(0.15, 1.0 - min(1.0, abs(a.accSd - b.accSd) / 0.3))
        if (!a.stepsPm.isNaN() && !b.stepsPm.isNaN()) acc.add(0.25, 1.0 - min(1.0, abs(a.stepsPm - b.stepsPm) / 60.0))
        if (!a.tilt.isNaN() && !b.tilt.isNaN()) acc.add(0.25, 1.0 - min(1.0, abs(a.tilt - b.tilt) / 60.0))
        if (!a.speedKmh.isNaN() && !b.speedKmh.isNaN() && a.speedW > 0) acc.add(0.1, 1.0 - min(1.0, abs(a.speedKmh - b.speedKmh) / 20.0))
        return acc.result()
    }
}

/** Naechste Nachbarn ueber die Lernbeispiele (nachvollziehbar: man sieht, welche Beispiele aehnlich waren). */
object Knn {
    fun classify(f: Feat, ex: List<Example>, forPlace: Boolean, k: Int = 3, minSim: Double = 0.45): Vote? {
        val scored = ArrayList<Pair<Example, Double>>()
        for (e in ex) {
            val lab = if (forPlace) e.place else e.act
            if (lab == Ort.UNKNOWN) continue
            val s = (if (forPlace) Sim.place(f, e.f) else Sim.act(f, e.f)) ?: continue
            if (s >= minSim) scored.add(Pair(e, s))
        }
        if (scored.isEmpty()) return null
        scored.sortByDescending { it.second }
        val top = scored.take(k)
        val sums = HashMap<String, Double>()
        var total = 0.0
        for ((e, s) in top) {
            val lab = if (forPlace) e.place else e.act
            sums[lab] = (sums[lab] ?: 0.0) + s
            total += s
        }
        val best = sums.maxByOrNull { it.value } ?: return null
        var bestSim = 0.0
        for ((e, s) in top) if ((if (forPlace) e.place else e.act) == best.key && s > bestSim) bestSim = s
        val nLabel = ex.count { (if (forPlace) it.place else it.act) == best.key }
        // wenige Beispiele = weniger Sicherheit (1 Beispiel: Faktor 0,8; ab 3: 1,0)
        val conf = best.value / total * bestSim * (0.7 + 0.1 * min(3, nLabel))
        return Vote(best.key, conf, "Beispiele")
    }
}

/** Regeln ohne Lernen: Geschwindigkeit, Schritte, Handy-Lage. */
object Rules {
    /** Ort aus der Geschwindigkeit: schnell = Fahrzeug, aber NIE Auto/Bus/Zug. Langsam mit Schritten = unterwegs. */
    fun place(f: Feat): Vote? {
        val v = f.speedKmh
        if (v.isNaN() || f.speedW <= 0) return null
        val walkingLike = f.motionLvl == MotionLvl.WALKING || (!f.stepsPm.isNaN() && f.stepsPm >= 50f)
        if (v >= 25f) {
            if (walkingLike && f.stepsPm >= 50f) return null     // widerspricht sich (GPS-Ausreisser?): nichts behaupten
            val c = 0.6 + min(0.25, (v - 25.0) / 120.0)
            return Vote(Ort.VEHICLE, c * (0.6 + 0.4 * f.speedW), "Geschwindigkeit")
        }
        if (v >= 1.5f && walkingLike) return Vote(Ort.OUTSIDE, 0.65 * (0.6 + 0.4 * f.speedW), "Geschwindigkeit und Schritte")
        if (v >= 6f) return Vote(Ort.OUTSIDE, 0.5 * (0.6 + 0.4 * f.speedW), "Geschwindigkeit")   // Rad, Laufen, langsames Fahrzeug: Art unklar
        return null
    }

    /** Aktivitaet aus dem Handy. GPS-Geschwindigkeit bedeutet KEINE koerperliche Anstrengung. */
    fun act(f: Feat): Vote? {
        if (f.motionLvl < 0) return null
        val noSteps = f.stepsPm.isNaN() || f.stepsPm < 5f
        // lange voellig still und flach: wahrscheinlich abgelegt, ueber den Koerper ist dann nichts bekannt
        if (f.stillSec >= 600 && Ctx.isFlat(f.tilt) && noSteps)
            return Vote(Akt.PHONE_DOWN, min(0.9, 0.6 + f.stillSec / 6000.0), "Handy lange still und flach")
        if (!f.stepsPm.isNaN() && f.stepsPm >= 60f && f.motionLvl >= MotionLvl.LIGHT) return Vote(Akt.WALKING, 0.85, "Schritte")
        if (f.motionLvl == MotionLvl.WALKING) return if (f.stepsPm.isNaN()) Vote(Akt.WALKING, 0.55, "Schrittmuster") else if (f.stepsPm >= 30f) Vote(Akt.WALKING, 0.75, "Schrittmuster und Schritte") else null
        if (f.motionLvl == MotionLvl.MOVING) return Vote(Akt.PHONE_MOVED, 0.6, "Handy-Bewegung")
        if (f.motionLvl == MotionLvl.LIGHT) return Vote(Akt.PHONE_MOVED, 0.5, "Handy leicht bewegt")
        return Vote(Akt.CALM, 0.55, "Handy ruhig")      // schwaches Indiz: ein stilles Handy sagt wenig ueber den Koerper
    }
}

object Decide {
    private fun avgFresh(f: Feat, forPlace: Boolean): Double {
        val l = ArrayList<Double>()
        if (forPlace) {
            if (f.wifi.isNotEmpty()) l.add(f.wifiW)
            if (f.ble.isNotEmpty()) l.add(f.bleW)
            if (!f.lat.isNaN()) l.add(f.gpsW)
        }
        if (!f.speedKmh.isNaN()) l.add(f.speedW)
        return if (l.isEmpty()) 1.0 else l.average()
    }

    fun place(f: Feat, ex: List<Example>): Vote {
        val k = Knn.classify(f, ex, true)
        val kf = if (k != null) Vote(k.label, k.conf * (0.6 + 0.4 * avgFresh(f, true)), k.why) else null
        return pick(listOfNotNull(Rules.place(f), kf))
    }

    fun act(f: Feat, ex: List<Example>): Vote {
        val r = Rules.act(f)
        if (r != null && r.label == Akt.PHONE_DOWN) return r        // abgelegtes Handy hat Vorrang: nie "ruhig" behaupten
        val k = Knn.classify(f, ex, false)
        val kf = if (k != null) Vote(k.label, k.conf * (0.6 + 0.4 * avgFresh(f, false)), k.why) else null
        return pick(listOfNotNull(r, kf))
    }

    /** Der sicherste Kandidat; widersprechende Kandidaten senken die Sicherheit. Unter der Schwelle = "Unbekannt". */
    fun pick(c: List<Vote>): Vote {
        if (c.isEmpty()) return Vote(Ort.UNKNOWN, 0.0, "keine Daten")
        val best = c.maxByOrNull { it.conf }!!
        val other = c.filter { it.label != best.label }.maxOfOrNull { it.conf } ?: 0.0
        val conf = best.conf * (1.0 - 0.3 * other)
        return if (conf < Ctx.CONF_MIN) Vote(Ort.UNKNOWN, conf, best.why + " (zu unsicher)") else Vote(best.label, conf, best.why)
    }
}

/**
 * Entprellen: gleitende Mehrheit ueber die letzten [windowN] Stimmen, Wechsel erst nach Mindestverweildauer [dwellMs] als Kandidat,
 * mit mindestens 60 % Anteil und [margin] Vorsprung vor dem aktuellen Wert (Hysterese). "Unbekannt" zaehlt als schwache Stimme (0,5).
 * Ohne neue Stimme seit [staleMs] ist die Angabe veraltet (Unbekannt, Sicherheit 0); ab der Haelfte der Zeit sinkt die Sicherheit.
 */
class Debouncer(private val windowN: Int, private val dwellMs: Long, private val margin: Double, val staleMs: Long) {
    private class V(val label: String, val conf: Double)
    private val win = ArrayList<V>()
    var current: String = Ort.UNKNOWN
        private set
    var conf = 0.0
        private set
    var lastVoteT = 0L
        private set
    var switchedAt = 0L
        private set
    private var cand: String? = null
    private var candSince = 0L

    private fun weight(v: V) = if (v.label == Ort.UNKNOWN) 0.5 else v.conf

    /** Neue Stimme. Rueckgabe true, wenn der aktuelle Wert gewechselt hat. */
    fun add(t: Long, label: String, c: Double): Boolean {
        win.add(V(label, c))
        while (win.size > windowN) win.removeAt(0)
        lastVoteT = t
        val sc = HashMap<String, Double>()
        for (v in win) sc[v.label] = (sc[v.label] ?: 0.0) + weight(v)
        val total = sc.values.sum()
        var top = current
        var topScore = sc[current] ?: 0.0
        for ((l, s) in sc) if (s > topScore + 1e-9) { top = l; topScore = s }
        var changed = false
        if (total > 0) {
            if (top == current) cand = null
            else {
                if (cand != top) { cand = top; candSince = t }
                val shareTop = topScore / total
                val shareCur = (sc[current] ?: 0.0) / total
                if (t - candSince >= dwellMs && shareTop >= 0.6 && shareTop - shareCur >= margin) {
                    current = top
                    switchedAt = t
                    cand = null
                    changed = true
                }
            }
        }
        conf = confOf()
        return changed
    }

    private fun confOf(): Double {
        if (current == Ort.UNKNOWN || win.isEmpty()) return 0.0
        val mine = win.filter { it.label == current }
        if (mine.isEmpty()) return 0.0
        return mine.map { it.conf }.average() * mine.size / win.size
    }

    /** Wert hart setzen (Nutzer hat bestaetigt oder korrigiert). */
    fun force(t: Long, label: String) {
        win.clear()
        repeat(2) { win.add(V(label, 0.9)) }
        current = label
        conf = 0.9
        lastVoteT = t
        switchedAt = t
        cand = null
    }

    fun isStale(now: Long): Boolean = lastVoteT == 0L || now - lastVoteT >= staleMs
    fun shown(now: Long): String = if (isStale(now)) Ort.UNKNOWN else current
    fun confAt(now: Long): Double {
        if (isStale(now)) return 0.0
        val age = now - lastVoteT
        val half = staleMs / 2
        return if (age <= half) conf else conf * (1.0 - (age - half).toDouble() / (staleMs - half))
    }
}

/** Abtastabstand der Umgebungs-Scans (WLAN, BLE, GPS): seltener, wenn nichts passiert. */
object Adaptive {
    const val MIN_MS = 30_000L
    const val MAX_MS = 300_000L
    fun next(prev: Long, calm: Boolean, changed: Boolean): Long =
        if (changed) MIN_MS
        else if (calm) min(MAX_MS, prev * 3 / 2)
        else prev.coerceIn(MIN_MS, 60_000L)
}

/** Wie lange war das Handy voellig still (STILL)? Kurze Stoerungen (unter 3 s) unterbrechen nicht. */
class StillTracker {
    private var since = 0L
    private var nonStillSince = 0L
    fun update(t: Long, lvl: Int) {
        if (lvl == MotionLvl.STILL) {
            nonStillSince = 0L
            if (since == 0L) since = t
        } else if (lvl >= 0) {
            if (nonStillSince == 0L) nonStillSince = t
            if (t - nonStillSince >= 3000) since = 0L
        } else { since = 0L; nonStillSince = 0L }
    }
    fun seconds(t: Long): Int = if (since == 0L) 0 else ((t - since) / 1000).toInt()
}

/** Lage des Handys aus der Schwerkraft (Tiefpass). Reihenfolge der Winkel: 0 = flach mit Display oben, 180 = flach mit Display unten. */
class Posture {
    private var gx = 0.0
    private var gy = 0.0
    private var gz = 0.0
    private var n = 0
    fun feed(x: Float, y: Float, z: Float) {
        if (n == 0) { gx = x.toDouble(); gy = y.toDouble(); gz = z.toDouble() }
        else { val a = 0.02; gx += a * (x - gx); gy += a * (y - gy); gz += a * (z - gz) }
        n++
    }
    fun tilt(): Float {
        if (n < 50) return Float.NaN
        val m = sqrt(gx * gx + gy * gy + gz * gz)
        if (m < 1.0) return Float.NaN
        return Math.toDegrees(acos((gz / m).coerceIn(-1.0, 1.0))).toFloat()
    }
}

/** Schritte pro Minute aus dem Schrittzaehler (Zaehlerstand seit Neustart des Handys). Er meldet nur bei Schritten; lange Stille = 0. */
class StepTracker {
    private val ts = ArrayList<Long>()
    private val cnt = ArrayList<Float>()
    var startedAt = 0L
    var registered = false
    fun start(t: Long) { startedAt = t; registered = true; ts.clear(); cnt.clear() }
    fun stop() { registered = false }
    fun feed(t: Long, count: Float) {
        ts.add(t); cnt.add(count)
        while (ts.size > 30) { ts.removeAt(0); cnt.removeAt(0) }
    }
    fun perMin(now: Long): Float {
        if (!registered) return Float.NaN
        if (ts.isEmpty() || now - ts[ts.size - 1] > 120_000) return if (now - startedAt > 120_000) 0f else Float.NaN
        val last = ts.size - 1
        var i0 = 0
        for (i in 0..last) if (ts[i] >= now - 90_000) { i0 = max(0, i - 1); break }
        if (i0 >= last) return Float.NaN
        val dt = ts[last] - ts[i0]
        if (dt < 3000) return Float.NaN
        return ((cnt[last] - cnt[i0]) / dt * 60000.0).toFloat().coerceAtLeast(0f)
    }
}

/** Zaehlung "Vorschlag == bestaetigt?" (einfache Trefferquote). */
class CtxStats {
    var pN = 0; var pHit = 0; var pUnk = 0
    var aN = 0; var aHit = 0; var aUnk = 0
    fun record(sugPlace: String, sugAct: String, okPlace: String, okAct: String) {
        // "Unbekannt" bestaetigen zaehlt nicht (es gibt nichts zu pruefen)
        if (okPlace != Ort.UNKNOWN) { pN++; if (sugPlace == okPlace) pHit++; if (sugPlace == Ort.UNKNOWN) pUnk++ }
        if (okAct != Akt.UNKNOWN) { aN++; if (sugAct == okAct) aHit++; if (sugAct == Akt.UNKNOWN) aUnk++ }
    }
    fun encode(): String = listOf(pN, pHit, pUnk, aN, aHit, aUnk).joinToString(",")
    fun decode(s: String) {
        val p = s.split(",").mapNotNull { it.toIntOrNull() }
        if (p.size == 6) { pN = p[0]; pHit = p[1]; pUnk = p[2]; aN = p[3]; aHit = p[4]; aUnk = p[5] }
    }
    fun text(): String {
        if (pN == 0) return "Trefferquote: noch keine Bestätigungen."
        return "Trefferquote (Vorschlag = bestätigt): Ort $pHit von $pN ($pUnk mal Unbekannt), Aktivität $aHit von $aN ($aUnk mal Unbekannt)"
    }
}

/** Ein protokollierter Kontextwert. Zeit = Handy-Uhr (epoch ms), derselbe Bezug wie Rhythmus-Protokoll, Aufnahmen, Ereignisse und Alarme. */
class CtxSample(
    val t: Long,
    val place: String, val placePct: Int,
    val act: String, val actPct: Int,
    val src: String,                 // beteiligte Sensoren oder "vom Nutzer bestätigt"
    val user: Boolean,
    val ekgQ: Int                    // EKG-Signalguete (aus dem Signal, unabhaengig vom Kontext): -1 unbekannt, 0 gut, 1 fraglich, 2 gestoert
)

class CtxLog(private val max: Int = 50_000) {
    val items = ArrayList<CtxSample>()
    var dirty = false

    fun add(s: CtxSample) {
        items.add(s)
        if (items.size > max) items.subList(0, items.size - max).clear()
        dirty = true
    }

    /** Letzter Wert bis zur Zeit t (hoechstens maxGapMs davor), sonst null. */
    fun at(t: Long, maxGapMs: Long): CtxSample? {
        var lo = 0
        var hi = items.size
        while (lo < hi) {
            val m = (lo + hi) ushr 1
            if (items[m].t <= t) lo = m + 1 else hi = m
        }
        if (lo == 0) return null
        val s = items[lo - 1]
        return if (t - s.t <= maxGapMs) s else null
    }

    fun encode(): ByteArray {
        val tab = ArrayList<String>()
        val idx = HashMap<String, Int>()
        fun id(s: String): Int = idx.getOrPut(s) { tab.add(s); tab.size - 1 }
        for (s in items) { id(s.place); id(s.act); id(s.src) }
        val bo = ByteArrayOutputStream()
        val o = DataOutputStream(bo)
        o.writeInt(0x4D574331)       // "MWC1"
        o.writeInt(tab.size)
        for (s in tab) o.writeUTF(s)
        o.writeInt(items.size)
        for (s in items) {
            o.writeLong(s.t); o.writeShort(idx[s.place]!!); o.writeByte(s.placePct)
            o.writeShort(idx[s.act]!!); o.writeByte(s.actPct); o.writeShort(idx[s.src]!!)
            o.writeByte(if (s.user) 1 else 0); o.writeByte(s.ekgQ + 1)
        }
        o.flush()
        dirty = false
        return bo.toByteArray()
    }

    fun decode(b: ByteArray): Int {
        try {
            val i = DataInputStream(ByteArrayInputStream(b))
            if (i.readInt() != 0x4D574331) return 0
            val tab = ArrayList<String>()
            repeat(i.readInt()) { tab.add(i.readUTF()) }
            val n = i.readInt()
            val tmp = ArrayList<CtxSample>()
            for (k in 0 until n) {
                val t = i.readLong()
                val p = tab[i.readUnsignedShort()]; val pp = i.readUnsignedByte()
                val a = tab[i.readUnsignedShort()]; val ap = i.readUnsignedByte()
                val sr = tab[i.readUnsignedShort()]
                val u = i.readUnsignedByte() != 0
                val q = i.readUnsignedByte() - 1
                tmp.add(CtxSample(t, p, pp, a, ap, sr, u, q))
            }
            items.addAll(0, tmp)
        } catch (e: Exception) {
        }
        dirty = false
        return items.size
    }
}

object ExampleCodec {
    private fun wr(o: DataOutputStream, m: Map<String, Int>) {
        o.writeByte(m.size)
        for ((k, v) in m) { o.writeUTF(k); o.writeByte(v) }
    }
    private fun rd(i: DataInputStream): Map<String, Int> {
        val n = i.readUnsignedByte()
        val m = LinkedHashMap<String, Int>()
        repeat(n) { val k = i.readUTF(); m[k] = i.readByte().toInt() }
        return m
    }

    fun encode(ex: List<Example>): ByteArray {
        val bo = ByteArrayOutputStream()
        val o = DataOutputStream(bo)
        o.writeInt(0x4D575831)       // "MWX1"
        o.writeInt(ex.size)
        for (e in ex) {
            o.writeLong(e.t); o.writeUTF(e.place); o.writeUTF(e.act); o.writeUTF(e.source)
            wr(o, e.f.wifi); wr(o, e.f.ble)
            o.writeFloat(e.f.speedKmh); o.writeDouble(e.f.lat); o.writeDouble(e.f.lon)
            o.writeByte(e.f.motionLvl + 1); o.writeFloat(e.f.accSd); o.writeFloat(e.f.stepsPm); o.writeFloat(e.f.tilt); o.writeInt(e.f.stillSec)
        }
        o.flush()
        return bo.toByteArray()
    }

    fun decode(b: ByteArray): List<Example> {
        val out = ArrayList<Example>()
        try {
            val i = DataInputStream(ByteArrayInputStream(b))
            if (i.readInt() != 0x4D575831) return out
            val n = i.readInt()
            for (k in 0 until n) {
                val t = i.readLong(); val p = i.readUTF(); val a = i.readUTF(); val s = i.readUTF()
                val w = rd(i); val bl = rd(i)
                val sp = i.readFloat(); val la = i.readDouble(); val lo = i.readDouble()
                val ml = i.readUnsignedByte() - 1
                val sd = i.readFloat(); val st = i.readFloat(); val ti = i.readFloat(); val ss = i.readInt()
                out.add(Example(t, Feat(w, bl, sp, la, lo, ml, sd, st, ti, ss), p, a, s))
            }
        } catch (e: Exception) {
        }
        return out
    }
}
