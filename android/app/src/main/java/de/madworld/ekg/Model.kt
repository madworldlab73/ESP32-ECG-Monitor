// MadWorld EKG (Android) - Datenmodell, Auswertung, Alarm, Aufnahme, Situationsspeicher.
// Alles laeuft im Hauptthread (der Dienst setzt die Bluetooth-Daten dorthin ueber einen Handler).
// Nachbau der Web-App V14 bis V18. Test-App, kein Medizinprodukt.
// 0.04: Rhythmus-Protokoll vom Geraet (Sketch V35) nachholen, Marker, Ereignisse mit Art.
package de.madworld.ekg

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class Stat(
    val valid: Boolean, val ok: Boolean, val sim: Boolean, val leadOff: Boolean, val noSig: Boolean, val sat: Boolean,
    val mode: Int, val hr: Double, val bc: Long, val rate: Double,
    val ovf: Int, val tag: Int, val wd: Int, val reg: Int, val up: Long
)

class Rr(val t: Double, val ms: Double)

class RrRow(val ago: Double, val ms: Double, val hr: Double, val devPct: Double, val label: String, val level: Int)

class EvtMeta(val state: Int = 0, val presses: Int = 0, val id: Int = 0, val len: Long = 0, val pre: Long = 0, val type: Int = 0, val startSeq: Long = 0)

class EvxState {
    var active = false
    var id = -1
    var len = 0
    var pre = 0
    var presses = 0
    var type = 0
    var startSeq = 0L
    var got = IntArray(0)
    var have = BooleanArray(0)
    var cnt = 0
    var tries = 0
    var lastRx = 0L
    var endTs = 0L
    val doneIds = HashSet<Int>()
}

class Sqi(val cls: Int, val n: Int)

/** Gespeicherte Datei: Anzeigename (Ordner/Datei) und Adresse zum Teilen. */
class SavedFile(val label: String, val uri: String)

/** Alle Schlaege uebereinander (an der R-Zacke ausgerichtet). */
class Overlay(val waves: List<DoubleArray>, val out: BooleanArray, val tmpl: DoubleArray, val nOut: Int)

class IntList {
    var a = IntArray(4096)
    var n = 0
    fun add(v: Int) {
        if (n == a.size) a = a.copyOf(n * 2)
        a[n++] = v
    }
}

class RecState {
    var on = false
    var seq0 = -1L
    var t0 = 0L
    var s = IntList()
    var b = IntList()
    val modes = HashSet<Int>()
    var lost0 = 0L
    var alarm = false
    val tl = ArrayList<String>()
    val ev = ArrayList<String>()
    var lastTl = 0L
}

interface AlarmHook {
    fun start(text: String)
    fun repeat()
    fun end()
}

/** Alles, was die Oberflaeche anzeigt (wird 2x pro Sekunde und bei Ereignissen neu gebaut). */
class UiState(
    val connected: Boolean = false,
    val connText: String = "nicht verbunden",
    val devName: String = "",
    val fwText: String = "Gerät: nicht verbunden",
    val fwLevel: Int = 0,
    val hr: Double = 0.0,
    val mode: Int = 0,
    val sysText: String = "kein Gerät",
    val sysLevel: Int = 0,
    val sigCls: Int = -1,
    val sigText: String = "",
    val verdictLvl: Int = -1,
    val verdictText: String = "AUSWERTUNG: kein Signal",
    val kindText: String = "",
    val reasons: List<Reason> = emptyList(),
    val rrSummary: String = "",
    val rrRows: List<RrRow> = emptyList(),
    val alarmActive: Boolean = false,
    val alarmText: String = "",
    val alarmDetail: String = "",
    val alarmAcked: Boolean = false,
    val soundOn: Boolean = false,
    val nightOn: Boolean = false,
    val motionText: String = "",
    val motionLvl: Int = -1,
    val clockText: String = "",
    val alarmLog: List<String> = emptyList(),
    val recOn: Boolean = false,
    val recSecs: Int = 0,
    val evText: String = "",
    val syncText: String = "",
    val counters: String = "",
    val msg: String = ""
)

object Ekg {
    val main = Handler(Looper.getMainLooper())
    var ctx: Context? = null

    // ---------- fuer die Oberflaeche ----------
    val ui = mutableStateOf(UiState())
    val tick = mutableStateOf(0)
    val logLines = mutableStateListOf<String>()
    val savedFiles = mutableStateListOf<SavedFile>()

    // ---------- Verbindung (vom Dienst gesetzt) ----------
    var connected = false
    var connText = "nicht verbunden"
    var devName = ""
    var fw: String? = null
    var fwMissing = false
    var hasEvt = false
    var msg = ""
    var soundOn = false
    var devClock = ""
    val testsVisible = mutableStateOf(false)
    val motion = MotionAnalyzer()
    val mhist = MotionHist()
    val motionRev = mutableStateOf(0)
    private var gSum = 0.0
    private var gN = 0
    var motionLvl = -1
    private var motionEvalMs = 0L
    var nightOn = false      // Nachtruhe: Alarme nur aufzeichnen, kein Ton/Vibration/Meldung
    var sendCtrl: ((ByteArray) -> Unit)? = null
    var alarmHook: AlarmHook? = null

    // ---------- Rohdaten ----------
    val ring = IntArray(KEEP)
    var head = 0L            // Nummer des naechsten Samples
    var first = 0L           // aelteste gueltige Nummer
    var haveData = false
    var lost = 0L
    val beats = ArrayList<Long>()
    val rr = ArrayList<Rr>()
    var rrLast = -1L
    var rejected = 0
    val sq = HashMap<Long, Int>()          // Sekunde -> 0 gut, 1 fraglich, 2 gestoert
    var sigCls = -1
    var sigSqi = Sqi(-1, 0)

    // ---------- Geraetestatus ----------
    var stat: Stat? = null
    var base: IntArray? = null
    var lastCnt: IntArray? = null
    var evt = EvtMeta()
    val evx = EvxState()

    // Rhythmus-Protokoll (ab Sketch V35)
    class LogMeta(val boot: Int, val written: Long, val first: Long, val lastBeat: Long, val cur: Long, val mk: Int, val wall: Long)
    class Logx {
        var active = false
        var from = 0L
        var expect = 0L
        var gotFirst = false
        var tries = 0
        var lastRx = 0L
        var dec = RlogDecode.Decoder()
        val marks = ArrayList<LongArray>()   // seq, Art, Laenge
        var notes = ArrayList<String>()
        var startWall = 0L
    }
    var hasLog = false
    var logMeta: LogMeta? = null
    val logx = Logx()
    val hist = RhythmHist()
    var knownBoot = -1                // Start-Kennung des Geraets, bis zu der der Verlauf vollstaendig ist
    var knownWritten = 0L             // Bytezaehler des Protokolls, bis zu dem alles in der App ist
    var syncPending = false
    var liveCovered = false
    var lastMetaReq = 0L
    var lastEcgMs = 0L
    var syncText = ""
    var readLogMeta: (() -> Unit)? = null

    // ---------- Auswertung ----------
    var verdict: Verdict? = null
    var verdictText = "AUSWERTUNG: kein Signal"
    var medText = ""
    var techText = ""
    var rrRows: List<RrRow> = emptyList()
    var overlay: Overlay? = null
    var ovAccepted = 0                // Schlaege, die in die Ueberlagerung aufgenommen wurden
    var ovDetected = 0                // erkannte Schlaege insgesamt
    var ovWhy = ""                    // warum erkannte Schlaege nicht gewertet wurden
    var rrSummary = ""

    // ---------- Alarm ----------
    var alarmActive = false
    var alarmAckUntil = 0L
    var alarmTxt = ""
    var alarmDet = ""
    var alarmPk = ""
    var alarmPend = 0L
    var alarmForceUntil = 0L
    var alarmForceTxt = ""

    // ---------- Aufnahme ----------
    var rec = RecState()

    private val chr10 = 10.toChar()
    private fun now() = System.currentTimeMillis()

    fun sample(seq: Long): Int = ring[(seq % KEEP).toInt()]

    // Schlagmarken auf die R-Spitze setzen (wie Web-App V19): Maximum der Rohkurve (Abweichung von der Grundlinie) in +-12 Abtastwerten
    private const val SNAP_W = 12
    private val snapCache = HashMap<Long, Long>()

    /** Position der Spitze zum erkannten Schlag b (seq). Das Ergebnis wird gemerkt, sobald +-12 Abtastwerte vorliegen, damit die Marke nicht wandert. */
    fun snapBeat(b: Long): Long {
        snapCache[b]?.let { if (it >= first && it < head && abs(it - b) <= SNAP_W) return it }
        val a = max(first, b - 38)
        val z = min(head, b + 65)
        if (z - a < 3 || b < first || b >= head) return b
        val base = medianArr(DoubleArray((z - a).toInt()) { sample(a + it).toDouble() })
        var q = b
        var bv = -1.0
        var k = max(first, b - SNAP_W)
        val kEnd = min(head - 1, b + SNAP_W)
        while (k <= kEnd) {
            val v = abs(sample(k).toDouble() - base)
            if (v > bv) {
                bv = v
                q = k
            }
            k++
        }
        if (b + SNAP_W < head) {
            if (snapCache.size > 300) snapCache.keys.removeAll { it < first }
            snapCache[b] = q
        }
        return q
    }

    fun hhmmss(): String = SimpleDateFormat("HH:mm:ss", Locale.GERMANY).format(Date())

    fun log(t: String) {
        logLines.add(0, hhmmss() + "  " + t)
        while (logLines.size > 80) logLines.removeAt(logLines.size - 1)
        if (rec.on) edf?.annot(now(), t)
        if (rec.on && rec.ev.size < 300) rec.ev.add("+" + f1((now() - rec.t0) / 1000.0) + " s  " + t)
    }

    fun setConn(text: String) {
        connText = text
        publish()
    }

    /** Beim (Neu-)Verbinden: alles zuruecksetzen. */
    fun resetSession() {
        if (TestSource.active && !TestSource.starting) TestSource.stop(false)
        stat = null
        base = null
        lastCnt = null
        haveData = false
        head = 0
        first = 0
        lost = 0
        beats.clear()
        snapCache.clear()
        sq.clear()
        anReset()
        fw = null
        devClock = ""
        fwMissing = false
        hasEvt = false
        hasLog = false
        logMeta = null
        logx.active = false
        syncPending = false
        liveCovered = false
        evt = EvtMeta()
        evx.active = false
        evx.doneIds.clear()
        sigCls = -1
        verdict = null
        medText = ""
        techText = ""
        rrRows = emptyList()
        rrSummary = ""
    }

    fun onDisconnected() {
        if (TestSource.active) return                      // Test laeuft: Meldungen des Dienstes ignorieren
        if (rec.on) stopRec()
        histSave(true)
        connected = false
        evx.active = false
        logx.active = false
        syncPending = false
        liveCovered = false
        alarmTick("", "")
        publish()
    }

    // ================= Datenpakete =================

    fun onEcg(seq: Long, vals: IntArray) {
        lastEcgMs = now()
        if (!haveData || seq < head) {
            head = seq
            first = seq
            haveData = true
            beats.clear()
            sq.clear()
        }
        if (rec.on && rec.seq0 < 0) rec.seq0 = seq
        if (seq > head) {
            val gap = seq - head
            lost += gap
            val last = if (head > first) sample(head - 1) else 0
            if (gap >= KEEP) {
                head = seq
                first = seq
            } else {
                var s = head
                while (s < seq) {
                    ring[(s % KEEP).toInt()] = last
                    if (rec.on) { rec.s.add(last); edf?.add(last) }
                    s++
                }
                head = seq
            }
        }
        for (v in vals) {
            ring[(head % KEEP).toInt()] = v
            head++
            if (rec.on) { rec.s.add(v); edf?.add(v) }
        }
        if (head - KEEP > first) first = head - KEEP
        while (beats.isNotEmpty() && beats[0] < first) beats.removeAt(0)
    }

    fun onBeat(seq: Long) {
        if (!beats.contains(seq)) beats.add(seq)
        anBeat(seq)
        if (rec.on && rec.seq0 >= 0 && seq >= rec.seq0) {
            val k = (seq - rec.seq0).toInt()
            if (rec.b.n == 0 || rec.b.a[rec.b.n - 1] != k) rec.b.add(k)
        }
    }

    fun anReset() {
        rr.clear()
        rrLast = -1
        rejected = 0
    }

    private fun anBeat(seq: Long) {
        if (rrLast >= 0) {
            if (seq < rrLast) {
                anReset()
                rrLast = seq
                return
            }
            if (seq == rrLast) return
            val ms = (seq - rrLast) * 1000.0 / FS
            if (ms >= 250.0 && ms <= 6000.0) {
                rr.add(Rr(seq / FS.toDouble(), ms))
                if (lastEcgMs > 0 && !TestSource.active) hist.addBeat(lastEcgMs - (head - seq) * 1000L / FS, ms)
                if (rr.size > 3000) rr.removeAt(0)
            } else rejected++
        }
        rrLast = seq
    }

    fun onStatus(b: ByteArray) {
        if (b.size < 20) return
        val f = b.u8(0)
        val q = Stat(
            valid = (f and 1) != 0, ok = (f and 2) != 0, sim = (f and 4) != 0, leadOff = (f and 8) != 0,
            noSig = (f and 16) != 0, sat = (f and 32) != 0, mode = (f shr 6) and 3,
            hr = b.u16(1) / 10.0, bc = b.u32(3), rate = b.u16(7) / 10.0,
            ovf = b.u16(9), tag = b.u16(11), wd = b.u16(13), reg = b.u8(15), up = b.u32(16)
        )
        val old = stat
        if (old != null && q.mode != old.mode) anReset()
        stat = q
        val cnt = intArrayOf(q.ovf, q.tag, q.wd, q.reg)
        val bs = base
        val ls = lastCnt
        if (old == null || bs == null || ls == null) {
            base = cnt.copyOf()
            lastCnt = cnt.copyOf()
        } else {
            val names = arrayOf("Überläufe", "Tag-Fehler", "Watchdog", "Register-Abweichungen")
            val parts = ArrayList<String>()
            for (k in 0..3) {
                if (cnt[k] > ls[k]) parts.add(names[k] + " +" + (cnt[k] - ls[k]) + " (gesamt " + cnt[k] + ")")
                else if (cnt[k] < ls[k]) {
                    bs[k] = cnt[k]
                    parts.add(names[k] + " gefallen auf " + cnt[k] + " (Neustart des Geräts?)")
                }
            }
            if (parts.isNotEmpty()) log("Gerätezähler: " + parts.joinToString(", "))
            lastCnt = cnt.copyOf()
        }
    }

    fun onInfo(text: String) {
        fw = text.replace(Regex("\\s+"), " ").trim()
        fwMissing = false
        log("Gerät meldet Sketch: " + fw)
    }

    /** Alles, was das System gerade meldet (technisch, Rhythmus, Gruende der Ampel): fuer den Vergleich im Testfeld. */
    fun detectionText(): String {
        val v = verdict
        val reasons = if (v != null) v.reasons.filter { it.l >= 1 }.joinToString("; ") { it.t } else ""
        // Die Ampel-Ueberschrift "UNAUFFAELLIG" und "sammle Daten" sind keine Meldung des Systems.
        val head = if (v != null && v.lvl == 0) "" else if (verdictText.startsWith("AUSWERTUNG: sammle")) "" else verdictText
        return listOf(techText, medText, reasons, head).filter { it.isNotEmpty() }.joinToString(" | ")
    }

    /** Geraete-Uhr (ab V36): Zeit vor dem Stellen durch die App, Zustand, Neustartzaehler. */
    fun onDevTime(v: ByteArray) {
        if (v.size < 11) return
        val df = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY)
        val e = v.u32(0)
        val state = v.u8(4)
        val atBoot = v.u32(5)
        val boots = v.u16(9)
        val what = when (state) {
            2 -> "Uhr war von der App gestellt: " + df.format(Date(e * 1000))
            1 -> "Uhr nach Neustart aus dem Flash (ungefähr): " + df.format(Date(e * 1000))
            else -> "Uhr war noch nie gestellt"
        }
        val boot = if (atBoot > 0) " | zuletzt aktiv vor dem Neustart ca. " + df.format(Date(atBoot * 1000)) else ""
        devClock = what + boot + " | Neustarts insgesamt: " + boots + " | jetzt auf Handy-Zeit gestellt"
        log("Geräte-Uhr: " + devClock)
        publish()
    }

    // ================= Signalguete =================

    private fun sqiWindow(): Sqi? {
        val pre = Math.round(0.30 * FS).toInt()
        val post = Math.round(0.50 * FS).toInt()
        val len = pre + post + 1
        val n6 = 6 * FS
        if (!haveData || head - first < n6) return null
        val b = head
        val a = head - n6
        val bs = beats.filter { it >= a + pre + 8 && it + post + 8 < b }.sorted()
        if (bs.size < 3) return Sqi(2, bs.size)
        val ws = ArrayList<DoubleArray>()
        val bases = ArrayList<Double>()
        for (p in bs) {
            val seg = DoubleArray(len) { sample(p - pre + it).toDouble() }
            val b0 = medianArr(seg)
            var q = p
            var bv = -1.0
            var i = p - 8
            while (i <= p + 8) {
                val v = abs(sample(i).toDouble() - b0)
                if (v > bv) {
                    bv = v
                    q = i
                }
                i++
            }
            if (q - pre < a || q + post >= b) q = p
            val w = DoubleArray(len) { sample(q - pre + it).toDouble() }
            val base = medianArr(w.copyOfRange(0, Math.round(0.08 * FS).toInt()))
            ws.add(DoubleArray(len) { w[it] - base })
            bases.add(base)
        }
        if (ws.size < 3) return Sqi(2, ws.size)
        val t = DoubleArray(len) { j -> medianArr(DoubleArray(ws.size) { k -> ws[k][j] }) }
        val cs = ws.map { pearson(it, t) }
        val amp = median(ws.map { w -> (w.maxOrNull() ?: 0.0) - (w.minOrNull() ?: 0.0) })
        val mb = avg(bases)
        val bsd = if (amp > 0) sqrt(avg(bases.map { (it - mb) * (it - mb) })) / amp else 9.0
        var mn = Double.MAX_VALUE
        var mx = -Double.MAX_VALUE
        var s = a
        while (s < b) {
            val v = sample(s).toDouble()
            if (v < mn) mn = v
            if (v > mx) mx = v
            s++
        }
        val rng = if (amp > 0) (mx - mn) / amp else 9.0
        val corr = median(cs)
        val good = cs.count { it >= 0.8 }.toDouble() / cs.size
        val cls = if (rng > 2 || bsd > 0.15 || corr < 0.5) 2
        else if (corr < 0.85 || good < 0.6 || bsd > 0.07 || rng > 1.6) 1 else 0
        return Sqi(cls, ws.size)
    }

    private fun sqiTick() {
        if (!connected || !haveData || head - first < 6 * FS) {
            sigCls = -1
            return
        }
        val r = sqiWindow() ?: return
        sigCls = r.cls
        sigSqi = r
        val sec = head / FS - 3
        sq[sec] = r.cls
        if (sq.size > 3700) {
            val limit = sec - 3600
            val iter = sq.keys.iterator()
            while (iter.hasNext()) if (iter.next() < limit) iter.remove()
        }
    }

    private fun sqCounts(): IntArray {
        var g = 0
        var f = 0
        var bd = 0
        val end = head / FS - 3
        var s = end - 59
        while (s <= end) {
            when (sq[s]) {
                0 -> g++
                1 -> f++
                2 -> bd++
            }
            s++
        }
        return intArrayOf(g, f, bd)
    }

    // ================= Auswertung (alle 0,5 s) =================

    private fun runAnalysis() {
        val lastT = if (rr.isEmpty()) 0.0 else rr[rr.size - 1].t
        val all = rr.filter { it.t >= lastT - 60 }
        val ok = all.filter { sq[floor(it.t).toLong()] != 2 }
        val exclN = all.size - ok.size
        val ms = ok.map { it.ms }
        val a = analyze(ms, rejected)
        val s = stat
        // letzte 14 Abstaende (Tabelle)
        val arr = rr.takeLast(20).reversed()
        val rows = ArrayList<RrRow>()
        if (arr.size >= 2) {
            val m = if (a != null) a.med else median(arr.map { it.ms })
            val lt = rr[rr.size - 1].t
            for (x in arr) {
                val dv = (x.ms - m) / m * 100.0
                var lab = "normal"
                var lv = 0
                if (x.ms >= 2000) {
                    lab = "Pause"
                    lv = 2
                } else if (x.ms < 0.85 * m) {
                    lab = "vorzeitig"
                    lv = 1
                } else if (x.ms > 1.15 * m) {
                    lab = "lang"
                    lv = 1
                }
                if (sq[floor(x.t).toLong()] == 2) {
                    lab += " (Signal gestört, nicht gewertet)"
                    lv = 3
                }
                rows.add(RrRow(lt - x.t, x.ms, 60000.0 / x.ms, dv, lab, lv))
            }
            val all14 = arr.map { it.ms }
            rrSummary = "Median " + f0(m) + " ms · kürzester " + f0(all14.minOrNull() ?: 0.0) +
                " ms · längster " + f0(all14.maxOrNull() ?: 0.0) + " ms (diese 14 Abstände)"
        } else rrSummary = "Noch zu wenige Schläge."
        rrRows = rows

        if (!connected || ms.size < 8 || a == null) {
            medText = ""
            verdict = null
            verdictText = if (!connected) "AUSWERTUNG: kein Signal"
            else if (exclN >= 8) "AUSWERTUNG PAUSIERT: Signal gestört ($exclN Abstände nicht gewertet)"
            else "AUSWERTUNG: sammle Daten (" + ms.size + " von 8 Abständen)"
            return
        }
        val devAlarm = s != null && (s.leadOff || s.sat || s.noSig)
        val v = judge(a, devAlarm)
        verdict = v
        verdictText = LVL[v.lvl]
        medText = if (v.lvl == 2 && sigCls != 2)
            v.reasons.filter { it.l == 2 && !it.t.startsWith("Signal gestört") }.joinToString("; ") { it.t }.take(400)
        else ""
    }

    // ================= Alle Schlaege uebereinander =================

    /** Bis zu 40 Schlaege der letzten 60 s, an der R-Zacke ausgerichtet (0,3 s davor, 0,5 s danach). */
    private fun computeOverlay() {
        ovAccepted = 0
        ovDetected = 0
        ovWhy = ""
        if (!connected || !haveData) {
            overlay = null
            return
        }
        val pre = Math.round(0.30 * FS).toInt()
        val post = Math.round(0.50 * FS).toInt()
        val len = pre + post + 1
        val all = beats.sorted()
        val waves = ArrayList<DoubleArray>()
        val rrPrev = ArrayList<Double>()
        var nEdge = 0
        var nBad = 0
        for (k in all.indices) {
            val p = all[k]
            if (p - first < pre + 10 || p + post + 10 >= head) { nEdge++; continue }
            if (sq[p / FS] == 2) { nBad++; continue }
            val seg = DoubleArray(len) { sample(p - pre + it).toDouble() }
            val b0 = medianArr(seg)
            var q = p
            var bv = -1.0
            var i = p - 8
            while (i <= p + 8) {
                val v = abs(sample(i).toDouble() - b0)
                if (v > bv) {
                    bv = v
                    q = i
                }
                i++
            }
            val w = DoubleArray(len) { sample(q - pre + it).toDouble() }
            val base = medianArr(w.copyOfRange(0, Math.round(0.08 * FS).toInt()))
            waves.add(DoubleArray(len) { w[it] - base })
            rrPrev.add(if (k > 0) (p - all[k - 1]).toDouble() else 0.0)
        }
        val use = if (waves.size > 40) waves.subList(waves.size - 40, waves.size) else waves
        val rrUse = if (rrPrev.size > 40) rrPrev.subList(rrPrev.size - 40, rrPrev.size) else rrPrev
        ovAccepted = waves.size
        ovDetected = all.size
        ovWhy = "$nEdge am Rand des Zeitfensters, $nBad in gestörten Sekunden"
        if (use.size < 5) {
            overlay = null
            return
        }
        val t = DoubleArray(len) { j -> medianArr(DoubleArray(use.size) { k -> use[k][j] }) }
        val scale = max((t.maxOrNull() ?: 1.0) - (t.minOrNull() ?: 0.0), 1.0)
        val medrr = median(rrUse.filter { it > 0 })
        val out = BooleanArray(use.size)
        var nOut = 0
        for (k in use.indices) {
            var s2 = 0.0
            for (j in 0 until len) {
                val e = use[k][j] - t[j]
                s2 += e * e
            }
            val dist = sqrt(s2 / len) / scale
            val prem = rrUse[k] > 0 && medrr > 0 && rrUse[k] < 0.85 * medrr
            out[k] = prem || dist > 0.35
            if (out[k]) nOut++
        }
        overlay = Overlay(ArrayList(use), out, t, nOut)
    }

    // ================= Alarm =================

    // ---- Alarmliste (bleibt gespeichert, auch nach App-Neustart) ----
    private val alarmLogList = ArrayList<String>()   // Zeilen "ms|Text"
    private var alarmLogLoaded = false
    private val dfAlarm = SimpleDateFormat("dd.MM. HH:mm:ss", Locale.GERMANY)

    private fun alarmLogLoad() {
        if (alarmLogLoaded) return
        val sp = ctx?.getSharedPreferences("mwekg", Context.MODE_PRIVATE) ?: return
        alarmLogLoaded = true
        val raw = sp.getString("alarmLog", "") ?: ""
        for (l in raw.split(chr10)) if (l.contains("|")) alarmLogList.add(l)
    }

    private fun alarmLogAdd(txt: String) {
        alarmLogLoad()
        alarmLogList.add(now().toString() + "|" + txt.replace(chr10, ' '))
        while (alarmLogList.size > 300) alarmLogList.removeAt(0)
        ctx?.getSharedPreferences("mwekg", Context.MODE_PRIVATE)?.edit()?.putString("alarmLog", alarmLogList.joinToString(chr10.toString()))?.apply()
    }

    fun alarmLogClear() {
        alarmLogLoad()
        alarmLogList.clear()
        ctx?.getSharedPreferences("mwekg", Context.MODE_PRIVATE)?.edit()?.remove("alarmLog")?.apply()
        publish()
    }

    /** Neueste zuerst, lesbar: "01.12. 23:41:05  Elektrode ab ...". */
    private fun alarmLogLines(): List<String> {
        alarmLogLoad()
        return alarmLogList.reversed().take(40).map {
            val i = it.indexOf('|')
            val t = it.substring(0, i).toLongOrNull() ?: 0L
            dfAlarm.format(Date(t)) + "  " + it.substring(i + 1).take(400)
        }
    }

    fun setNight(on: Boolean) {
        nightOn = on
        log(if (on) "Nachtruhe AN: Alarme werden nur aufgezeichnet" else "Nachtruhe AUS: Alarme melden sich wieder")
        if (on && alarmActive) alarmHook?.end()
        if (!on && alarmActive && alarmAckUntil == Long.MAX_VALUE) {
            alarmAckUntil = 0
            alarmHook?.start(alarmTxt + chr10 + alarmDet)
        }
        publish()
    }

    fun alarmTick(kind: String, txt: String) {
        val t = now()
        if (kind.isEmpty()) {
            alarmPend = 0
            alarmPk = ""
            if (alarmActive) {
                alarmActive = false
                log("Alarm beendet")
                alarmHook?.end()
            }
            return
        }
        if (alarmPk != kind) {
            alarmPk = kind
            alarmPend = t
        }
        // Elektrode ab: schnell (3 s). Uebersteuert 5 s, kein Herzschlag 8 s, Rhythmus-Auffaelligkeit 10 s.
        val need = if (kind == "tech") (if (txt.startsWith("ELEKTRODE")) 3000 else if (txt.startsWith("EINGANG")) 5000 else 8000) else 10000
        if (!alarmActive && t - alarmPend >= need) {
            alarmActive = true
            alarmAckUntil = if (nightOn) Long.MAX_VALUE else 0
            alarmLogAdd((if (TestSource.active) "TEST: " else "") + txt + (if (motionLvl >= 0) " [" + MotionLvl.name(motionLvl) + "]" else "") +
                (Situation.shortText()?.let { " [$it]" } ?: ""))
            log((if (nightOn) "ALARM (Nachtruhe, still): " else "ALARM: ") + txt)
            if (!nightOn) alarmHook?.start(txt + "\n" + detFor(txt))
        }
        if (alarmActive) { alarmTxt = txt; alarmDet = detFor(txt) }
    }

    private fun alarmEval() {
        val t = now()
        if (t < alarmForceUntil) {
            if (!alarmActive) {
                alarmActive = true
                alarmAckUntil = 0
                log("ALARM: $alarmForceTxt")
                alarmHook?.start(alarmForceTxt + "\n" + alarmDetail(alarmForceTxt))
            }
            alarmTxt = alarmForceTxt
            alarmDet = alarmDetail(alarmForceTxt)
            return
        }
        // Alarme nur bei Elektroden-Messung. Bei Kalibrierung/Simulation sind Elektrode ab / kein Schlag normal.
        if (!connected || stat?.mode != 2) alarmTick("", "")
        else if (techText.isNotEmpty()) alarmTick("tech", techText)
        else if (medText.isNotEmpty()) alarmTick("med", medText)
        else alarmTick("", "")
    }

    fun ackAlarm() {
        alarmAckUntil = now() + 120000
        log("Alarm quittiert (2 min Ruhe)")
        alarmHook?.end()
        publish()
    }

    fun testAlarm() {
        alarmForceUntil = now() + 10000
        alarmForceTxt = "Testalarm von Hand ausgelöst"
        log("TEST-ALARM von Hand ausgelöst")
        alarmEval()
        publish()
    }

    /** Alle 2,5 s vom Dienst aufgerufen: Ton und Vibration wiederholen. */
    fun alarmRepeat() {
        if (alarmActive && !nightOn && now() >= alarmAckUntil) alarmHook?.repeat()
    }

    // ================= Situationsspeicher =================

    fun onEvtMeta(b: ByteArray) {
        if (b.size < 12) return
        val m = EvtMeta(b.u8(0), b.u8(1), b.u16(2), b.u32(4), b.u32(8),
            if (b.size >= 17) b.u8(12) else 0, if (b.size >= 17) b.u32(13) else 0L)
        val prev = evt
        evt = m
        if (m.state == 0) evx.doneIds.clear()
        if (m.state == 1 && (prev.state != 1 || m.presses != prev.presses))
            log(if (m.type != 0 && m.type != Mk.BUTTON) "Situationsspeicher: automatisches Ereignis: " + Mk.name(m.type) + ", Aufzeichnung läuft"
                else "Situationsspeicher: Taste am Gerät gedrückt (" + m.presses + "x), Aufzeichnung läuft")
        if (m.state == 2 && !evx.doneIds.contains(m.id) && !(evx.active && evx.id == m.id) && m.len > 0) evStartDownload(m)
        publish()
    }

    private fun evReq(from: Int) {
        sendCtrl?.invoke(byteArrayOf(3, from.toByte(), (from shr 8).toByte(), (from shr 16).toByte(), (from ushr 24).toByte()))
    }

    private fun evStartDownload(m: EvtMeta) {
        val n = m.len.toInt()
        evx.active = true
        evx.id = m.id
        evx.len = n
        evx.pre = m.pre.toInt()
        evx.got = IntArray(n)
        evx.have = BooleanArray(n)
        evx.cnt = 0
        evx.tries = 0
        evx.lastRx = now()
        evx.endTs = now()
        evx.presses = m.presses
        evx.type = m.type
        evx.startSeq = m.startSeq
        log("Situationsspeicher: Ereignis " + m.id + " (" + f0(n / FS.toDouble()) + " s, Taste " + m.presses + "x) wird übertragen")
        evReq(0)
    }

    fun onEvtData(b: ByteArray) {
        if (!evx.active || b.size < 5) return
        val idx = b.u32(0).toInt()
        val n = b.u8(4)
        var i = 0
        while (i < n && idx + i < evx.len && 5 + 2 * i + 1 < b.size) {
            if (!evx.have[idx + i]) {
                evx.have[idx + i] = true
                evx.cnt++
            }
            evx.got[idx + i] = b.u16(5 + 2 * i)
            i++
        }
        evx.lastRx = now()
        if (evx.cnt >= evx.len) evFinish()
    }

    private fun evFinish() {
        evx.active = false
        evx.doneIds.add(evx.id)
        val n = evx.len
        val raw = IntArray(n)
        val bl = ArrayList<Int>()
        for (i in 0 until n) {
            val w = evx.got[i]
            raw[i] = (w and 0x7fff) - 16384
            if ((w and 0x8000) != 0) bl.add(i)
        }
        sendCtrl?.invoke(byteArrayOf(5))
        saveEvent(raw, bl.toIntArray(), evx.id, evx.endTs, evx.pre, evx.presses, evx.type, evx.startSeq)
    }

    private fun evResume() {
        if (!evx.active || now() - evx.lastRx <= 4000) return
        var miss = -1
        for (i in 0 until evx.len) if (!evx.have[i]) {
            miss = i
            break
        }
        if (miss >= 0 && evx.tries < 5) {
            evx.tries++
            evx.lastRx = now()
            log("Situationsspeicher: fehlende Werte ab $miss, fordere erneut an (Versuch " + evx.tries + ")")
            evReq(miss)
        } else if (evx.tries >= 5) {
            evx.active = false
            log("Situationsspeicher: Übertragung abgebrochen, bitte neu verbinden")
        }
    }

    private fun saveEvent(raw: IntArray, beatIdx: IntArray, evid: Int, endTs: Long, pre: Int, presses: Int, type: Int, startSeq: Long) {
        val n = raw.size
        val dur = n / FS.toDouble()
        val lm = logMeta
        // ab V35: Beginn ueber die Sample-Nummer des Geraets (stimmt auch, wenn das Ereignis entstand, waehrend die App getrennt war)
        val startMs = if (lm != null && type != 0 && startSeq <= lm.cur) lm.wall - (lm.cur - startSeq) * 1000L / FS
        else (endTs - dur * 1000).toLong()
        val ms = ArrayList<Double>()
        for (i in 1 until beatIdx.size) {
            val m = (beatIdx[i] - beatIdx[i - 1]) * 1000.0 / FS
            if (m >= 250 && m <= 6000) ms.add(m)
        }
        val a = if (ms.size >= 8) analyze(ms, 0) else null
        val v = if (a != null) judge(a, false) else null
        val info = ArrayList<String>()
        info.add("--- Situationsspeicher (" + Proto.APP_VERSION + ", passend zu Sketch " + Proto.EXPECT_FW + ") ---")
        if (type != 0) info.add("Art des Ereignisses: " + Mk.name(type) + (if (type != Mk.BUTTON) " (automatisch vom Geraet ausgeloest)" else ""))
        info.add("Ereignis Nr. $evid vom Geraet, Taste $presses mal gedrueckt. Aufgezeichnet " + f1(dur) +
            " s, davon Vorlauf vor dem ersten Druck " + f1(pre / FS.toDouble()) + " s (der erste Druck liegt bei t_s = " + f1(pre / FS.toDouble()) + ").")
        info.add("Geraet: " + devName + (if (fw != null) " | Sketch auf dem Geraet: $fw" else "") +
            " | Messwerte auf +-16383 Counts begrenzt, Schlagmarken vom Geraet")
        info.add("Abstaende zwischen den Schlaegen in ms: " + ms.joinToString(" ") { f0(it) })
        info.add("")
        info.addAll(reportLines(startMs, "Situationsspeicher: vom Gerät nach Tastendruck aufgezeichnet", dur, beatIdx.size, 0, null, a, v))
        info.add("--- Ende der Angaben ---")
        val csv = buildCsv(startMs, "EREIGNIS", info, raw, n, beatIdx, beatIdx.size, null)
        val tag = Mk.fileTag(type)
        val name = "EKG_Ereignis_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(startMs)) + (if (tag.isNotEmpty() && type != Mk.BUTTON) "_" + tag else "") + ".csv"
        val path = ctx?.let { Storage.saveCsv(it, name, csv) }
        if (path != null) {
            savedFiles.add(0, path)
            log("Situationsspeicher: Ereignis $evid gespeichert: " + path.label)
        } else log("Situationsspeicher: Speichern der Datei fehlgeschlagen (Ereignis $evid)")
        publish()
    }

    // ================= Rhythmus-Protokoll nachholen (ab V35) =================

    private fun hhmmssAt(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale.GERMANY).format(Date(ms))

    fun histLine(): String {
        val n = hist.size()
        if (n == 0) return "Verlauf im Speicher der App: noch leer."
        val a = hist.beats.firstKey()
        val z = hist.beats.lastKey()
        return "Verlauf im Speicher der App: " + n + " Schläge von " + hhmmssAt(a) + " bis " + hhmmssAt(z) + ", " + hist.marks.size + " Marker."
    }

    fun onLogMeta(b: ByteArray) {
        if (b.size < 19) return
        val m = LogMeta(b.u16(0), b.u32(2), b.u32(6), b.u32(10), b.u32(14), b.u8(18), now())
        logMeta = m
        if (syncPending) {
            syncPending = false
            startSync(m)
        } else if (liveCovered && !logx.active && knownBoot == m.boot && m.written >= knownWritten) {
            knownWritten = m.written
        }
    }

    private fun logReq(off: Long) {
        sendCtrl?.invoke(byteArrayOf(6, off.toByte(), (off shr 8).toByte(), (off shr 16).toByte(), (off shr 24).toByte()))
    }

    private fun startSync(m: LogMeta) {
        val same = knownBoot == m.boot
        val from = if (same && knownWritten <= m.written) knownWritten else 0L
        val notes = ArrayList<String>()
        if (knownBoot >= 0 && !same)
            notes.add("Das Gerät wurde seit dem letzten Verbinden neu gestartet (andere Start-Kennung): was davor passierte, ist nicht mehr im Gerät.")
        if (same && from < m.first)
            notes.add("LÜCKE: " + (m.first - from) + " Byte (etwa " + (m.first - from) + " Schläge) waren im Gerät schon überschrieben, weil die App zu lange weg war.")
        if (from >= m.written) {
            knownBoot = m.boot
            knownWritten = m.written
            liveCovered = true
            syncText = "Rhythmus-Protokoll: keine neuen Daten seit dem letzten Verbinden."
            log(syncText)
            publish()
            return
        }
        logx.active = true
        logx.from = from
        logx.expect = from
        logx.gotFirst = false
        logx.tries = 0
        logx.lastRx = now()
        logx.dec = RlogDecode.Decoder()
        logx.marks.clear()
        logx.notes = notes
        logx.startWall = now()
        log("Rhythmus-Protokoll: hole Daten ab Byte " + from + " (Gerät hat bis " + m.written + ")")
        logReq(from)
        publish()
    }

    fun onLogData(b: ByteArray) {
        if (!logx.active || b.isEmpty()) return
        logx.lastRx = now()
        when (b.u8(0)) {
            0 -> {
                if (b.size < 6) return
                val off = b.u32(1)
                val n = min(b.u8(5), b.size - 6)
                if (!logx.gotFirst) {
                    logx.gotFirst = true
                    if (off > logx.from) logx.notes.add("LÜCKE: die ältesten " + (off - logx.from) + " Byte des Protokolls waren im Gerät schon überschrieben.")
                    logx.expect = off
                }
                if (off > logx.expect) return                      // Paket verloren: Wiederholung am Ende
                val skip = (logx.expect - off).toInt()
                if (skip >= n) return
                logx.dec.feed(b, 6 + skip, n - skip)
                logx.expect = off + n
            }
            1 -> {
                if (b.size < 8) return
                val seq = b.u32(1)
                val t = b.u8(5).toLong()
                for (x in logx.marks) if (x[0] == seq && x[1] == t) return
                logx.marks.add(longArrayOf(seq, t, b.u16(6).toLong()))
            }
            2 -> {
                if (b.size < 13) return
                val end = b.u32(1)
                val have = if (logx.gotFirst) logx.expect else logx.from
                if (have < end) logRetry(have) else finishSync(end, b.u32(5), b.u32(9))
            }
        }
    }

    private fun logRetry(have: Long) {
        if (logx.tries >= 4) {
            logx.active = false
            liveCovered = true
            syncText = "Rhythmus-Protokoll: Nachholen unvollständig abgebrochen (Verbindung zu schlecht). Beim nächsten Verbinden neuer Versuch."
            log(syncText)
            publish()
            return
        }
        logx.tries++
        logx.lastRx = now()
        logx.marks.clear()
        log("Rhythmus-Protokoll: Lücke in der Übertragung ab Byte " + have + ", fordere erneut an (Versuch " + logx.tries + ")")
        logReq(have)
    }

    private fun logTick() {
        val t = now()
        if (logx.active) {
            if (t - logx.lastRx > 4000) logRetry(if (logx.gotFirst) logx.expect else logx.from)
        } else if (connected && hasLog && !syncPending && t - lastMetaReq > 10000) {
            lastMetaReq = t
            readLogMeta?.invoke()
        }
    }

    private fun finishSync(end: Long, lastBeat: Long, cur: Long) {
        val tSnap = now()
        logx.active = false
        val meta = logMeta
        val boot = meta?.boot ?: knownBoot
        fun wall(seq: Long): Long = tSnap - (cur - seq) * 1000L / FS
        val placed = RlogDecode.anchor(logx.dec.items, lastBeat)
        val total = logx.dec.items.count { it > 0 }
        val added = ArrayList<HistBeat>()
        val msList = ArrayList<Double>()
        // Nur Luecken fuellen: wo die App schon live Schlaege hat (+-1,2 s), werden Nachgeholte verworfen. Sonst entstehen
        // Doppelte, weil die Zeitzuordnung vom Geraet um einige hundert ms abweichen kann. Pruefung VOR dem Einfuegen.
        val covered = placed.map { hist.isCovered(wall(it.seq), 1200) }
        for ((i, sb) in placed.withIndex()) {
            val ms = sb.rr * 1000.0 / FS
            val t = wall(sb.seq)
            if (covered[i] || ms < 250.0) continue
            if (hist.addBeat(t, ms)) {
                added.add(HistBeat(t, ms))
                if (ms >= 250.0 && ms <= 6000.0) msList.add(ms)
            }
        }
        val newMarks = ArrayList<HistMark>()
        for (x in logx.marks) {
            val t = wall(x[0])
            if (hist.addMark(t, x[1].toInt(), x[2].toInt())) newMarks.add(HistMark(t, x[1].toInt(), x[2].toInt()))
        }
        knownBoot = boot
        knownWritten = end
        liveCovered = true
        val lines = ArrayList<String>()
        lines.addAll(logx.notes)
        if (added.isEmpty() && newMarks.isEmpty()) {
            lines.add("Rhythmus-Protokoll: nichts Neues nachgeholt (" + placed.size + " Schläge vom Gerät, alle schon bekannt).")
        } else {
            val a0 = if (added.isNotEmpty()) added.first().t else tSnap
            val a1 = if (added.isNotEmpty()) added.last().t else tSnap
            lines.add("Nachgeholt um " + hhmmssAt(tSnap) + ": " + added.size + " Schläge von " + hhmmssAt(a0) + " bis " + hhmmssAt(a1) +
                " (" + f1((a1 - a0) / 60000.0) + " min), " + newMarks.size + " neue Marker.")
            if (total > placed.size) lines.add(
                (total - placed.size).toString() + " ältere Schläge konnten zeitlich nicht eingeordnet werden (Kette unterbrochen, z. B. Quellenwechsel).")
            val byType = newMarks.groupBy { it.type }
            for ((ty, l) in byType) lines.add("  " + l.size + "x " + Mk.name(ty) + ", zuletzt " + hhmmssAt(l.maxOf { it.t }))
            val ana = if (msList.size >= 9) analyze(msList, 0) else null
            val ver = if (ana != null) judge(ana, false) else null
            if (ana != null && ver != null) {
                lines.add("Auswertung des Nachgeholten: " + LVL[ver.lvl] + ", Herzfrequenz Ø " + f0(ana.hr) + "/min (Min " + f0(ana.hrMin) +
                    ", Max " + f0(ana.hrMax) + ")")
                for (r in ver.reasons) lines.add((if (r.l == 0) "  + " else if (r.l == 1) "  ! " else "  !! ") + r.t)
            }
            lines.add("Das Nachgeholte steht jetzt im Gesamtverlauf (Knopf \"Gesamtverlauf als Datei speichern\"), es wird keine eigene Datei mehr angelegt.")
        }
        syncText = lines.joinToString("\n")
        for (l in lines) log(l)
        publish()
    }

    fun rhythmCsv(info: List<String>, beats: List<HistBeat>, marks: List<HistMark>): String {
        val sb = StringBuilder(beats.size * 40 + 4096)
        sb.append("# Mad World LAB 73 EKG, Rhythmus-Protokoll (nur Schlagabstaende, keine Kurve)\n")
        for (line in info.joinToString("\n").split("\n")) sb.append("# ").append(line).append('\n')
        for (m in marks) sb.append("# MARKER ").append(isoUtc(m.t)).append(' ').append(Mk.name(m.type)).append('\n')
        sb.append("zeit_utc,rr_ms,hf_pro_min\n")
        for (b in beats) sb.append(isoUtc(b.t)).append(',').append(f1(b.ms)).append(',').append(f1(60000.0 / b.ms)).append('\n')
        return sb.toString()
    }

    /** Knopf: den ganzen Verlauf im Speicher der App als Datei sichern. */
    fun saveHistory() {
        val c = ctx
        if (c == null || hist.size() == 0) {
            msg = "Noch kein Rhythmus-Verlauf im Speicher."
            publish()
            return
        }
        val beats = hist.beats.entries.map { HistBeat(it.key, it.value) }
        val ms = beats.map { it.ms }.filter { it >= 250.0 && it <= 6000.0 }
        val ana = if (ms.size >= 9) analyze(ms, 0) else null
        val ver = if (ana != null) judge(ana, false) else null
        val info = ArrayList<String>()
        info.add("--- Rhythmus-Verlauf der App (" + Proto.APP_VERSION + ", passend zu Sketch " + Proto.EXPECT_FW + ") ---")
        info.add(histLine())
        info.addAll(reportLines(beats.first().t, "Rhythmus-Verlauf (live und vom Geraet nachgeholt)", (beats.last().t - beats.first().t) / 1000.0, beats.size, 0, null, ana, ver))
        val sb = StringBuilder(rhythmCsv(info, beats, hist.marks))
        // Alarme als Kommentarzeilen, Bewegung als zweite Tabelle am Ende: alles in einer Datei
        alarmLogLoad()
        val al = StringBuilder()
        for (e in alarmLogList) {
            val i = e.indexOf('|')
            val t = e.substring(0, i).toLongOrNull() ?: 0L
            al.append("# ALARM ").append(isoUtc(t)).append(' ').append(e.substring(i + 1)).append('\n')
        }
        val head = sb.indexOf("zeit_utc,rr_ms,hf_pro_min")
        if (head >= 0 && al.isNotEmpty()) sb.insert(head, al.toString())
        if (mhist.bins.isNotEmpty()) {
            sb.append("# ---- BEWEGUNG (Handy-Sensoren, je Sekunde; Handy ist kein Koerpersensor) ----\n")
            sb.append("# bew_zeit_utc,beschleunigung,drehung,puls,bewegungsstufe,flags(1=Problem,2=Rhythmus,4=Elektrode,8=Zweifel)\n")
            for (b in mhist.bins) sb.append("BEW,").append(isoUtc(b.t)).append(',').append(f1(b.acc.toDouble())).append(',')
                .append(f1(b.gyro.toDouble())).append(',').append(f0(b.hr.toDouble())).append(',').append(b.lvl).append(',').append(b.flags).append('\n')
        }
        if (Situation.log.items.isNotEmpty()) {
            sb.append("# ---- KONTEXT (Schaetzung aus Handy-Sensoren, keine Diagnose; Signalguete getrennt aus dem EKG-Signal; Zeit = Handy-Uhr UTC) ----\n")
            sb.append("# ").append(Situation.csvHeader()).append('\n')
            for (l in Situation.csvLines()) sb.append(l).append('\n')
        }
        val name = "EKG_Gesamtverlauf.csv"
        val f = Storage.saveCsv(c, name, sb.toString(), true)
        if (f != null) {
            savedFiles.removeAll { it.label == f.label }
            savedFiles.add(0, f)
            log("Gesamtverlauf gespeichert: " + f.label)
        } else log("Speichern des Gesamtverlaufs fehlgeschlagen")
        publish()
    }

    // ================= Aufnahme =================

    /** Der Benutzer will aufnehmen: laeuft dauerhaft in Dateien zu je 30 min und setzt nach einem Verbindungsabbruch fort. */
    var recWanted = false

    // ---- EDF+ Tagesdateien (App-Speicher, laufen ueber die 30-min-CSV-Dateien hinweg nahtlos weiter) ----
    private var edf: EdfDay? = null
    fun edfDir(): java.io.File? = ctx?.let { java.io.File(it.filesDir, "edf") }
    private fun edfBegin() {
        val d = edfDir() ?: return
        val e = edf ?: EdfDay(d).also { edf = it }
        e.begin(now())
        e.annot(now(), "Aufnahme gestartet")
    }

    /** Alle EDF+-Tagesdateien in eine ZIP (ohne Verschluesselung) nach Download/MadWorldEKG. */
    fun exportEdfZip() {
        val c = ctx ?: return
        val files = (edfDir()?.listFiles { f -> f.name.endsWith(".edf") } ?: emptyArray()).toList()
        if (files.isEmpty()) {
            msg = "Noch keine EDF+-Tagesdateien: erst eine Aufnahme machen."
            publish()
            return
        }
        edf?.end()
        val name = "EKG_EDF_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".zip"
        val readme = "Mad World LAB 73 EKG: EDF+-Tagesdateien (eine Datei pro Tag, neu ab 0 Uhr Ortszeit).\n" +
            "Format EDF+D, Kanal ECG 128 Werte/s, Kanal EDF Annotations (Ereignisse/Alarme/Luecken).\n" +
            "Millivolt NOMINAL aus den Chip-Einstellungen (0,38147 uV pro Count): geschaetzt, NICHT kalibriert.\n" +
            "Bastelgeraet, kein Medizinprodukt, keine Diagnose. Keine Warnung heisst nicht, dass alles in Ordnung ist.\n" +
            "Lesbar z. B. mit EDFbrowser, Python (mne, pyedflib), MATLAB.\n" +
            "Die ZIP ist nicht verschluesselt.\n"
        val f = Storage.saveZip(c, name, files, readme)
        if (f != null) {
            savedFiles.add(0, f)
            log("EDF+-ZIP gespeichert: " + f.label + " (" + files.size + " Tagesdateien)")
        } else log("EDF+-ZIP speichern fehlgeschlagen")
        publish()
    }

    fun startRec() {
        if (!connected) {
            msg = "Aufnahme geht nur mit Verbindung zum Gerät."
            publish()
            return
        }
        recWanted = true
        beginRec(true)
        log("Aufnahme gestartet (läuft dauerhaft in Dateien zu je 30 min, bis du sie beendest)")
        publish()
    }

    fun userStopRec() {
        recWanted = false
        stopRec()
    }

    private fun beginRec(fresh: Boolean) {
        rec = RecState()
        if (fresh) edfBegin()
        rec.on = true
        rec.t0 = now()
        rec.modes.add(stat?.mode ?: 0)
        rec.lost0 = lost
        if (fresh) anReset()
    }

    fun stopRec(closeEdf: Boolean = true) {
        if (!rec.on) return
        rec.on = false
        if (closeEdf) edf?.end()
        val r = rec
        val n = r.s.n
        val dur = n / FS.toDouble()
        val ms = ArrayList<Double>()
        for (i in 1 until r.b.n) {
            val m = (r.b.a[i] - r.b.a[i - 1]) * 1000.0 / FS
            if (m >= 250 && m <= 6000 && (r.seq0 < 0 || sq[(r.seq0 + r.b.a[i]) / FS] != 2)) ms.add(m)
        }
        val a = if (ms.size >= 8) analyze(ms, 0) else null
        val v = if (a != null) judge(a, r.alarm) else null
        val kind = if (r.modes.size > 1) "GEMISCHT" else if (r.modes.contains(2)) "ECHT" else "TEST"
        var cg = 0
        var cf = 0
        var cb = 0
        var cu = 0
        var qLine = "keine Angaben"
        var quality: ((Int) -> Int)? = null
        if (r.seq0 >= 0) {
            val sec0 = r.seq0 / FS
            val off0 = (r.seq0 % FS).toInt()
            val nsec = (off0 + n + FS - 1) / FS
            for (k in 0 until nsec) {
                when (sq[sec0 + k]) {
                    0 -> cg++
                    1 -> cf++
                    2 -> cb++
                    else -> cu++
                }
            }
            qLine = "gut $cg s, fraglich $cf s, gestört $cb s, unbekannt $cu s (" +
                (if (cg + cf + cb > 0) f0(100.0 * (cg + cf) / (cg + cf + cb)) else "-") +
                " % nicht gestört); gestörte Sekunden sind nicht in die Bewertung eingegangen"
            quality = { i -> sq[sec0 + (off0 + i) / FS] ?: -1 }
        }
        val info = ArrayList<String>()
        info.add("--- Angaben fuer die Auswertung (" + Proto.APP_VERSION + ", passend zu Sketch " + Proto.EXPECT_FW + ") ---")
        info.add("Geraet: " + devName + (if (fw != null) " | Sketch auf dem Geraet: $fw" else "") +
            " | Betriebsarten waehrend der Aufnahme: " + r.modes.joinToString(", ") { MODES[it] })
        info.add("Aufnahme: " + isoUtc(r.t0) + " bis " + isoUtc(now()) + " | Dauer " + f1(dur) + " s | Samples " + n +
            " | Schlaege " + r.b.n + " | verlorene Samples " + (lost - r.lost0) + " | Signal-Alarm gesehen: " + (if (r.alarm) "ja" else "nein"))
        info.add("Signalguete: $qLine")
        info.add("")
        info.addAll(reportLines(r.t0, kindText(kind), dur, r.b.n, lost - r.lost0, qLine, a, v))
        info.add("")
        info.add("Verlauf alle 2 s (flags: V=gueltig O=ok S=Simulation L=Elektrode ab N=kein Schlag X=uebersteuert):")
        info.addAll(r.tl)
        info.add("")
        info.add("Ereignisse waehrend der Aufnahme:")
        if (r.ev.isEmpty()) info.add("(keine)") else info.addAll(r.ev)
        info.add("--- Ende der Angaben ---")
        val csv = buildCsv(r.t0, kind, info, r.s.a, n, r.b.a, r.b.n, quality)
        val name = "EKG_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(r.t0)) + ".csv"
        val path = ctx?.let { Storage.saveCsv(it, name, csv) }
        if (path != null) {
            savedFiles.add(0, path)
            log("Aufnahme beendet: " + f0(dur) + " s, " + r.b.n + " Schläge, gespeichert: " + path.label)
        } else log("Aufnahme beendet, aber Speichern der Datei fehlgeschlagen")
        publish()
    }

    private fun recTimeline() {
        val r = rec
        val t = now()
        val s = stat
        if (s != null && (s.leadOff || s.sat || s.noSig)) r.alarm = true
        r.modes.add(s?.mode ?: 0)
        if (r.s.n >= FS * 1800) {                    // alle 30 min: Datei speichern und nahtlos weiter aufnehmen
            stopRec(false)
            if (recWanted && connected) {
                beginRec(false)
                log("Aufnahme: nächste Datei begonnen")
            }
            return
        }
        if (t - r.lastTl >= 2000 && r.tl.size < 1000) {
            r.lastTl = t
            val hrNow = if (s != null && s.hr > 0) f1(s.hr) else "--"
            r.tl.add(
                "+" + f0((t - r.t0) / 1000.0) + " s | " + MODES[s?.mode ?: 0] + " | HR " + hrNow +
                    (if (s != null) " | Schlaege " + s.bc + " | Rate Geraet " + f1(s.rate) + " | ovf " + s.ovf + " | tag " + s.tag +
                        " | wd " + s.wd + " | reg " + s.reg + " | flags " + (if (s.valid) "V" else "-") + (if (s.ok) "O" else "-") +
                        (if (s.sim) "S" else "-") + (if (s.leadOff) "L" else "-") + (if (s.noSig) "N" else "-") + (if (s.sat) "X" else "-")
                    else " | kein Geraetestatus") +
                    " | verloren " + (lost - r.lost0) + " | Alarm: " + (if (techText.isNotEmpty()) techText else "keiner") +
                    " | AppAlarm: " + (if (alarmActive) alarmTxt.take(70) else "keiner") +
                    " | Signal: " + arrayOf("unbekannt", "GUT", "FRAGLICH", "GESTOERT")[sigCls + 1] + " | Ampel: " + verdictText + " | Bewegung: " + MotionLvl.name(motionLvl)
            )
        }
    }

    // ================= Befehle von der Oberflaeche =================

    fun setMode(m: Int) {
        sendCtrl?.invoke(byteArrayOf(m.toByte()))
        log("Quelle angefordert: " + MODES[m])
    }

    // ================= Takt (0,5 s) und Anzeige =================

    // ---- Verlauf dauerhaft auf dem Handy (App-Speicher), damit er den Neustart der App uebersteht ----
    private var histLoaded = false
    private var histSavedMs = 0L

    private fun histLoad() {
        if (histLoaded) return
        val c = ctx ?: return
        histLoaded = true
        try {
            val f = java.io.File(c.filesDir, "verlauf.bin")
            if (f.exists()) {
                val n = hist.decode(f.readBytes())
                if (n > 0) log("Gespeicherter Verlauf geladen: $n Schläge")
            }
            val fm = java.io.File(c.filesDir, "bewegung.bin")
            if (fm.exists()) {
                val n = mhist.decode(fm.readBytes())
                if (n > 0) { log("Gespeicherte Bewegungsdaten geladen: $n Sekunden"); motionRev.value = motionRev.value + 1 }
            }
        } catch (e: Exception) {
            log("Verlauf konnte nicht geladen werden: " + e.message)
        }
    }

    /** Alle 60 s (wenn sich etwas geaendert hat) oder sofort (force) speichern. */
    fun histSave(force: Boolean = false) {
        val c = ctx ?: return
        if (!histLoaded || !(hist.dirty || mhist.dirty)) return
        if (!force && now() - histSavedMs < 60000) return
        histSavedMs = now()
        val data = if (hist.dirty) hist.encode() else null
        val mdata = if (mhist.dirty) mhist.encode() else null
        val dir = c.filesDir
        Thread {
            try {
                for ((name, d) in listOf("verlauf" to data, "bewegung" to mdata)) {
                    if (d == null) continue
                    val tmp = java.io.File(dir, name + ".tmp")
                    tmp.writeBytes(d)
                    val dst = java.io.File(dir, name + ".bin")
                    if (!tmp.renameTo(dst)) { dst.delete(); tmp.renameTo(dst) }
                }
            } catch (e: Exception) {
            }
        }.start()
    }

    /** Vom Dienst: Beschleunigungssensor des Handys. */
    fun onAccel(t: Long, x: Float, y: Float, z: Float) { motion.feed(t, x, y, z); Situation.onAccel(x, y, z) }

    /** Vom Dienst: Drehsensor (rad/s). */
    fun onGyro(x: Float, y: Float, z: Float) {
        gSum += Math.sqrt((x * x + y * y + z * z).toDouble())
        gN++
    }

    private fun motionTick() {
        val t = now()
        if (t - motionEvalMs < 1000) return
        motionEvalMs = t
        motionLvl = if (t - motion.lastT() > 3000) MotionLvl.NONE else motion.evaluate()
        if (motionLvl != MotionLvl.NONE && !TestSource.active) {
            val s = stat
            val gyro = if (gN > 0) (gSum / gN * 57.29578).toFloat() else Float.NaN
            var fl = 0
            if (connected && (techText.isNotEmpty() || sigCls == 2)) fl = fl or MotionBin.F_PROBLEM
            if (connected && medText.isNotEmpty()) fl = fl or MotionBin.F_RHYTHM
            if (connected && sigCls == 1) fl = fl or MotionBin.F_DOUBT
            if (connected && s != null && s.mode == 2) fl = fl or MotionBin.F_ELEC
            mhist.add(MotionBin(t, motion.sdLast(1000).toFloat(), gyro, if (connected && s != null) s.hr.toFloat() else 0f, motionLvl, fl))
            motionRev.value = motionRev.value + 1
        }
        gSum = 0.0
        gN = 0
    }

    /** Satz fuer technische Alarme: was sagt das Handy zur Bewegung? (Das Handy ist kein Koerpersensor.) */
    private fun motionContext(): String = when (motionLvl) {
        MotionLvl.MOVING, MotionLvl.WALKING ->
            "Das Handy bewegt sich gerade (" + MotionLvl.name(motionLvl) + "). Bewegung kann den Kontakt gestört haben, das ist aber nicht belegt; das Handy zeigt nur seine eigene Bewegung."
        MotionLvl.LIGHT -> "Das Handy ist leicht bewegt. Ein Einfluss auf den Kontakt ist möglich, aber nicht belegt."
        MotionLvl.STILL -> "Das Handy liegt ruhig. Das sagt nichts über die Körperbewegung (das Handy ist vielleicht nicht am Körper)."
        else -> ""
    }

    private fun detFor(txt: String): String {
        val base = alarmDetail(txt)
        val tech = txt.startsWith("ELEKTRODE") || txt.startsWith("EINGANG") || txt.startsWith("KEIN HERZ")
        val c = if (tech) motionContext() else ""
        return if (c.isEmpty()) base else base + "\n" + c
    }

    fun tick500() {
        motionTick()
        Situation.tick()
        histLoad()
        histSave()
        sqiTick()
        runAnalysis()
        computeOverlay()
        val s = stat
        techText = if (connected && s != null) {
            if (s.leadOff) "ELEKTRODE AB: Elektroden und Kabel prüfen / anlegen"
            else if (s.sat) "EINGANG ÜBERSTEUERT: Kontakt/Störung prüfen"
            else if (s.noSig) "KEIN HERZSCHLAG ERKANNT (länger als 5 s)"
            else ""
        } else ""
        alarmEval()
        evResume()
        logTick()
        if (rec.on) recTimeline()
        else if (recWanted && connected && haveData && head - first >= FS) {
            beginRec(false)
            log("Aufnahme setzt nach der Verbindung fort (neue Datei)")
        }
        publish()
    }

    /** Alle 0,1 s: nur die Kurve neu zeichnen lassen. */
    fun tickUi() {
        if (haveData) tick.value = tick.value + 1
    }

    fun publish() {
        val s = stat
        val fwLevel: Int
        val fwText: String
        if (!connected) {
            fwText = "Gerät: nicht verbunden"; fwLevel = 0
        } else if (fwMissing) {
            fwText = "Gerät: älter als V31 (meldet keine Version)"; fwLevel = 3
        } else if (fw != null) {
            val ok = fw!!.split(" ")[0] == Proto.EXPECT_FW
            fwText = "Gerät: Sketch " + fw + (if (ok) "" else " (App erwartet " + Proto.EXPECT_FW + ")")
            fwLevel = if (ok) 1 else 2
        } else {
            fwText = "Gerät: Version wird gelesen ..."; fwLevel = 0
        }
        val sysText: String
        val sysLevel: Int
        if (!connected) {
            sysText = "kein Gerät"; sysLevel = 0
        } else if (techText.isNotEmpty()) {
            sysText = "ALARM"; sysLevel = 2
        } else if (s == null || !s.valid) {
            sysText = "Messung läuft ..."; sysLevel = 0
        } else if (s.ok) {
            sysText = "SYSTEM OK"; sysLevel = 1
        } else {
            sysText = "PRÜFEN"; sysLevel = 2
        }
        val c = sqCounts()
        val sigText = if (c[0] + c[1] + c[2] > 0) "gut " + c[0] + " s · fraglich " + c[1] + " s · gestört " + c[2] + " s" else "-"
        val b = base
        val counters = if (s != null && b != null)
            "Seit dem Verbinden: Überläufe +" + (s.ovf - b[0]) + " (gesamt " + s.ovf + "), Tag-Fehler +" + (s.tag - b[1]) +
                " (gesamt " + s.tag + "), Watchdog " + s.wd + ", Register " + (if (s.reg == 0) "alle OK" else s.reg.toString() + " Abweichung(en)")
        else ""
        val evText = when {
            !connected -> "Taste BOOT am ESP32 drücken (nicht Reset): speichert die 60 s davor und läuft bis 60 s nach dem letzten Druck weiter (höchstens 3 min). Ist die App verbunden, holt sie das Ereignis automatisch ab und speichert es in Downloads/MadWorldEKG."
            !hasEvt -> "Dieses Gerät hat noch keinen Situationsspeicher (Sketch älter als V32)."
            evx.active -> "Übertragung läuft: " + f0(100.0 * evx.cnt / max(evx.len, 1)) + " % (" + evx.cnt + " von " + evx.len + " Werten)"
            evt.state == 1 -> "AUFZEICHNUNG LÄUFT: Taste " + evt.presses + "x gedrückt, bisher " + f0(evt.len / FS.toDouble()) +
                " s (davon Vorlauf " + f0(evt.pre / FS.toDouble()) + " s). Jeder weitere Druck verlängert um 60 s."
            evt.state == 2 -> "Ereignis fertig, wird abgeholt ..."
            else -> "Bereit. Taste BOOT am Gerät drücken: speichert die letzten 60 s und die nächsten 60 s."
        }
        val syncShow = when {
            !connected -> if (hist.size() > 0) histLine() else ""
            !hasLog -> "Dieses Gerät hat noch kein Rhythmus-Protokoll (Sketch älter als V35)."
            logx.active -> "Nachholen läuft: Protokoll wird vom Gerät geholt (" + max(0L, logx.expect - logx.from) + " Byte bisher) ..."
            syncPending -> "Rhythmus-Protokoll: lese Stand des Geräts ..."
            else -> (if (syncText.isNotEmpty()) syncText + "\n" else "") + histLine()
        }
        val t = now()
        val acked = alarmActive && t < alarmAckUntil
        val mode = s?.mode ?: 0
        val kt = if (mode == 2) "Elektroden-Messung" else "Testsignal (Kalibrierung/Simulation): nur Funktionsprüfung, keine Aussage über Gesundheit"
        ui.value = UiState(
            connected = connected, connText = connText, devName = devName, fwText = fwText, fwLevel = fwLevel,
            hr = if (connected && s != null) s.hr else 0.0, mode = mode, sysText = sysText, sysLevel = sysLevel,
            sigCls = sigCls, sigText = sigText,
            verdictLvl = verdict?.lvl ?: -1, verdictText = verdictText, kindText = kt,
            reasons = verdict?.reasons ?: emptyList(), rrSummary = rrSummary, rrRows = rrRows,
            alarmActive = alarmActive, alarmText = alarmTxt, alarmDetail = alarmDet, alarmAcked = acked, soundOn = soundOn, nightOn = nightOn, motionText = MotionLvl.name(motionLvl), motionLvl = motionLvl, clockText = devClock, alarmLog = alarmLogLines(),
            recOn = rec.on, recSecs = if (rec.on) ((t - rec.t0) / 1000).toInt() else 0,
            evText = evText, syncText = syncShow, counters = counters, msg = msg
        )
    }

    // ================= Hilfen fuer Bericht und Datei =================

    val MODES = arrayOf("KALIBRIERUNG", "SIMULATION", "ELEKTRODEN", "ZUORDNUNGSTEST")

    fun kindText(k: String): String = when (k) {
        "ECHT" -> "Elektroden-Messung"
        "GEMISCHT" -> "Quelle wurde gewechselt: nur eingeschränkt aussagekräftig"
        else -> "Testsignal (Kalibrierung/Simulation): nur Funktionsprüfung, keine Aussage über Gesundheit"
    }

    fun isoUtc(ms: Long): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(ms))
    }

    fun reportLines(startMs: Long, kind: String, dur: Double, nBeats: Int, lostN: Long, qLine: String?, a: Ana?, v: Verdict?): List<String> {
        val l = ArrayList<String>()
        l.add("EKG-Bericht  " + SimpleDateFormat("d.M.yyyy, HH:mm:ss", Locale.GERMANY).format(Date(startMs)))
        l.add("Art: $kind")
        l.add("Dauer: " + (dur / 60).toInt() + ":" + String.format(Locale.US, "%02d", (dur % 60).toInt()) + " min, Schläge: $nBeats, verlorene Samples: $lostN")
        if (qLine != null) l.add("Signalgüte: $qLine")
        if (a == null || v == null) l.add("Zu wenig Schläge (unter 9) für eine Bewertung.")
        else {
            l.add("Ergebnis: " + LVL[v.lvl])
            l.add("Herzfrequenz Ø " + f1(a.hr) + "/min (Min " + f0(a.hrMin) + ", Max " + f0(a.hrMax) + "), SDNN " + f0(a.sdnn) +
                " ms, RMSSD " + f0(a.rmssd) + " ms, pNN50 " + f0(a.pnn50) + " %")
            for (r in v.reasons) l.add((if (r.l == 0) " + " else if (r.l == 1) " ! " else " !! ") + r.t)
        }
        Situation.reportLine(startMs)?.let { l.add(it) }      // Kontext (Ort/Aktivitaet) getrennt von der Signalguete
        l.add("")
        l.add("Faustregel-Auswertung, keine Diagnose, kein Medizinprodukt.")
        return l
    }

    fun buildCsv(startMs: Long, kind: String, info: List<String>, raw: IntArray, n: Int, beatIdx: IntArray, nb: Int, quality: ((Int) -> Int)?): String {
        val sb = StringBuilder(n * 16 + 8192)
        sb.append("# Mad World LAB 73 EKG, Start ").append(isoUtc(startMs)).append(", Art ").append(kind)
            .append(", 128 Samples/s, Einheit Chip-Counts\n")
        for (line in info.joinToString("\n").split("\n")) sb.append("# ").append(line).append('\n')
        sb.append(if (quality != null) "t_s,wert,schlag,guete\n" else "t_s,wert,schlag\n")
        val bset = HashSet<Int>()
        for (i in 0 until nb) bset.add(beatIdx[i])
        for (i in 0 until n) {
            val t4 = (i * 10000L + 64) / 128          // t in 1/10000 s (gerundet)
            val frac = (t4 % 10000).toString().padStart(4, '0')
            sb.append(t4 / 10000).append('.').append(frac).append(',').append(raw[i]).append(',').append(if (bset.contains(i)) '1' else '0')
            if (quality != null) sb.append(',').append(quality(i))
            sb.append('\n')
        }
        return sb.toString()
    }
}

/** Speichert Dateien im Ordner Downloads/MadWorldEKG (ab Android 10 ohne Zusatzberechtigung). */
object Storage {
    fun saveZip(ctx: Context, name: String, files: List<java.io.File>, readme: String): SavedFile? {
        return try {
            val values = ContentValues()
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MadWorldEKG")
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            ctx.contentResolver.openOutputStream(uri)?.use { EdfZip.pack(files, it, readme) }
            SavedFile("Download/MadWorldEKG/$name", uri.toString())
        } catch (e: Exception) {
            null
        }
    }

    fun saveCsv(ctx: Context, name: String, text: String, replace: Boolean = false): SavedFile? {
        return try {
            if (replace) {
                // alte Datei gleichen Namens aus dem App-Ordner entfernen, damit es immer genau eine gibt
                ctx.contentResolver.delete(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?",
                    arrayOf(name, Environment.DIRECTORY_DOWNLOADS + "/MadWorldEKG%")
                )
            }
            val values = ContentValues()
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MadWorldEKG")
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            SavedFile("Download/MadWorldEKG/$name", uri.toString())
        } catch (e: Exception) {
            null
        }
    }
}
