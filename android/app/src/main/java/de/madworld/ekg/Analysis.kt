// MadWorld EKG (Android) - Auswertung der Herzschlag-Abstaende.
// 1:1-Nachbau der Web-App V14 bis V18 (analyze/judge). Faustregeln, KEINE Diagnose, kein Medizinprodukt.
package de.madworld.ekg

import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

const val FS = 128                    // Abtastrate
const val KEEP = 60 * FS              // Anzeige- und Analysespeicher: 60 s

val LVL = arrayOf("UNAUFFÄLLIG", "AUFFÄLLIG", "SCHLECHT / PRÜFEN")

fun f0(x: Double): String = String.format(Locale.US, "%.0f", x)
fun f1(x: Double): String = String.format(Locale.US, "%.1f", x)

fun median(a: List<Double>): Double {
    if (a.isEmpty()) return 0.0
    val b = a.sorted()
    val m = b.size / 2
    return if (b.size % 2 == 1) b[m] else (b[m - 1] + b[m]) / 2.0
}

fun medianArr(a: DoubleArray): Double = median(a.toList())

fun avg(a: List<Double>): Double = if (a.isEmpty()) 0.0 else a.sum() / a.size

/** Ergebnis der Auswertung ueber ein Fenster von Abstaenden (ms). */
class Ana(val n: Int, val rejected: Int) {
    var mean = 0.0
    var hr = 0.0
    var hrMin = 0.0
    var hrMax = 0.0
    var sdnn = 0.0
    var cv = 0.0
    var rmssd = 0.0
    var pnn50 = 0.0
    var med = 0.0
    var dev = 0
    var devFrac = 0.0
    var pauses = 0
    var maxMs = 0.0
    var prem = 0
    var nrmssd = 0.0
    var ch = 0.0
    var alt = 0
    var af = false
    var big = false
}

class Reason(val l: Int, val t: String)

class Verdict(val lvl: Int, val reasons: List<Reason>)

fun analyze(ms: List<Double>, rejected: Int): Ana? {
    val n = ms.size
    if (n == 0) return null
    val a = Ana(n, rejected)
    val mean = avg(ms)
    a.mean = mean
    a.hr = 60000.0 / mean
    a.hrMin = 60000.0 / (ms.maxOrNull() ?: mean)
    a.hrMax = 60000.0 / (ms.minOrNull() ?: mean)
    a.sdnn = sqrt(avg(ms.map { (it - mean) * (it - mean) }))
    a.cv = a.sdnn / mean
    val d = ArrayList<Double>()
    for (i in 1 until n) d.add(ms[i] - ms[i - 1])
    a.rmssd = if (d.isNotEmpty()) sqrt(avg(d.map { it * it })) else 0.0
    a.pnn50 = if (d.isNotEmpty()) 100.0 * d.count { abs(it) > 50 } / d.size else 0.0
    val med = median(ms)
    a.med = med
    a.dev = ms.count { abs(it - med) > 0.2 * med }
    a.devFrac = a.dev.toDouble() / n
    a.pauses = ms.count { it >= 2000 }
    a.maxMs = ms.maxOrNull() ?: 0.0
    var prem = 0
    var i = 0
    while (i + 1 < n) {
        if (ms[i] < 0.85 * med && ms[i + 1] > 1.15 * med) {
            prem++
            i++
        }
        i++
    }
    a.prem = prem
    a.nrmssd = a.rmssd / mean
    var chg = 0
    for (k in 1 until n) if (abs(ms[k] - ms[k - 1]) > 0.10 * ms[k - 1]) chg++
    a.ch = if (n > 1) chg.toDouble() / (n - 1) else 0.0
    var best = 0
    var cur = 0
    var last = 0
    for (k in 1 until n) {
        val dd = ms[k] - ms[k - 1]
        if (abs(dd) > 0.12 * ms[k - 1]) {
            val sg = if (dd > 0) 1 else -1
            cur = if (last != 0 && sg == -last) cur + 1 else 1
            last = sg
        } else {
            cur = 0
            last = 0
        }
        if (cur > best) best = cur
    }
    a.alt = best
    // Bigeminus: regelmaessige Wechselfolge kurz-lang (je 12 Abstaende, je unter 10 % Streuung, mindestens 15 % Unterschied)
    var big = false
    if (n >= 12 && a.alt >= 8) {
        var s0 = 0
        while (s0 + 12 <= n && !big) {
            val e = ArrayList<Double>()
            val o = ArrayList<Double>()
            for (k in 0 until 12) {
                if (k % 2 == 0) e.add(ms[s0 + k]) else o.add(ms[s0 + k])
            }
            val all = ms.subList(s0, s0 + 12)
            if (cvOf(e) < 0.10 && cvOf(o) < 0.10 && abs(avg(e) - avg(o)) / avg(all) > 0.15) big = true
            s0 += 2
        }
    }
    a.big = big
    a.af = n >= 15 && a.nrmssd > 0.10 && a.ch > 0.5 && a.prem < 0.2 * n && !big
    return a
}

private fun cvOf(x: List<Double>): Double {
    val m = avg(x)
    return sqrt(avg(x.map { (it - m) * (it - m) })) / m
}

fun judge(a: Ana, alarm: Boolean): Verdict {
    val r = ArrayList<Reason>()
    var lvl = 0
    fun add(l: Int, t: String) {
        r.add(Reason(l, t))
        if (l > lvl) lvl = l
    }
    // Jeder Grund nennt Messwert UND Grenzwert (wie Web-App V19).
    val hr = f0(a.hr)
    fun pc(x: Double) = f0(x * 100)
    if (a.hr < 40) add(2, "Herzfrequenz sehr niedrig: $hr/min, Grenze unter 40/min")
    else if (a.hr < 50) add(1, "Herzfrequenz niedrig: $hr/min, Grenze unter 50/min")
    else if (a.hr <= 100) r.add(Reason(0, "Herzfrequenz im Ruhebereich 50 bis 100: $hr/min"))
    else if (a.hr <= 120) add(1, "Herzfrequenz erhöht: $hr/min, Grenze über 100/min")
    else add(2, "Herzfrequenz sehr hoch: $hr/min, Grenze über 120/min")
    if (a.pauses > 0) add(2, "${a.pauses} Pause(n) von 2 s oder länger (längster Abstand ${f0(a.maxMs)} ms, Grenze 2000 ms)")
    val sev = ArrayList<String>()
    if (a.devFrac > 0.30) sev.add("${a.dev} von ${a.n} Abständen (${pc(a.devFrac)} %) weichen über 20 % vom Median ab, Grenze über 30 %")
    if (a.cv > 0.25) sev.add("Streuung der Abstände (SDNN/Mittelwert) ${pc(a.cv)} %, Grenze über 25 %")
    if (sev.isNotEmpty()) add(2, "stark unregelmäßiger Rhythmus: " + sev.joinToString("; "))
    else if (a.devFrac > 0.12 && a.dev >= 3)
        add(1, "unregelmäßiger Rhythmus: ${a.dev} von ${a.n} Abständen (${pc(a.devFrac)} %) weichen über 20 % vom Median ab, Grenze über 12 % und mindestens 3 Abstände")
    else if (a.prem == 0) r.add(Reason(0, "Rhythmus gleichmäßig: ${a.dev} von ${a.n} Abständen weichen über 20 % vom Median ab (Grenze über 12 %)"))
    if (a.prem >= 6)
        add(2, "${a.prem} vorzeitige Schläge mit Pause in dieser Minute (Grenze für häufig: ab 6, Extrasystolen-Muster): bitte ärztlich abklären lassen")
    else if (a.prem > 0)
        add(1, "${a.prem} vorzeitige(r) Schlag/Schläge mit anschließender Pause (Abstand unter 85 % des Medians, danach über 115 %, Grenze für häufig: ab 6). Einzelne sind häufig und oft harmlos, bei Beschwerden oder Häufung ärztlich abklären")
    if (a.af) add(1, "unregelmäßig-unregelmäßiger Rhythmus (Muster wie bei Vorhofflimmern, nur ein Verdacht): normierte RMSSD ${pc(a.nrmssd)} % (Grenze über 10 %), Abstandssprünge über 10 % bei ${pc(a.ch)} % der Schläge (Grenze über 50 %): bitte ärztlich abklären lassen")
    if (a.big) add(1, "Wechselfolge kurz-lang-kurz-lang (Bigeminus-Muster, zum Beispiel jeder zweite Schlag vorzeitig, längste Wechselfolge ${a.alt}, Grenze ab 8): bitte ärztlich abklären lassen")
    if (a.rejected > 0.2 * (a.n + a.rejected))
        add(1, "viele verworfene Intervalle: ${a.rejected} von ${a.n + a.rejected} (${pc(a.rejected.toDouble() / (a.n + a.rejected))} %, Grenze über 20 %): Erkennung unsicher")
    if (alarm) add(2, "Signal gestört (Elektrode ab, übersteuert oder kein Herzschlag): Auswertung unzuverlässig")
    return Verdict(lvl, r)
}

fun pearson(a: DoubleArray, b: DoubleArray): Double {
    var ma = 0.0
    var mb = 0.0
    for (i in a.indices) {
        ma += a[i]
        mb += b[i]
    }
    ma /= a.size
    mb /= b.size
    var sa = 0.0
    var sb = 0.0
    var sab = 0.0
    for (i in a.indices) {
        val x = a[i] - ma
        val y = b[i] - mb
        sa += x * x
        sb += y * y
        sab += x * y
    }
    return if (sa > 0 && sb > 0) sab / sqrt(sa * sb) else 0.0
}

/** Erklaerung zu einem Alarm: Fachbegriff (lateinisch/griechisch, so sagt es der Arzt) und Erklaerung in einfachem Deutsch. */
class AlarmInfo(val term: String, val text: String)

fun alarmExplain(txt: String): List<AlarmInfo> {
    val r = ArrayList<AlarmInfo>()
    fun has(s: String) = txt.contains(s, ignoreCase = true)
    if (has("Testalarm")) r.add(AlarmInfo("Testalarm", "Nur ein Test von Hand, kein echter Alarm."))
    if (has("Herzfrequenz sehr niedrig")) r.add(AlarmInfo("Bradykardie",
        "Der Puls ist zu langsam (unter 40 Schläge pro Minute). Bei Sportlern im Schlaf kann das normal sein, sonst kann es Schwindel oder Ohnmacht machen. Möglich ist auch, dass die App Schläge verpasst hat (Messfehler)."))
    if (has("Herzfrequenz sehr hoch")) r.add(AlarmInfo("Tachykardie",
        "Der Puls ist zu schnell (über 120 pro Minute in Ruhe). Möglich bei Aufregung, Sport, Fieber. Ohne Anlass ärztlich abklären. Auch möglich: Störsignale werden als Schläge mitgezählt."))
    if (has("Pause(n)")) r.add(AlarmInfo("Sinuspause bzw. Asystolie-Verdacht",
        "Mindestens 2 Sekunden lang wurde kein Herzschlag erkannt. Am häufigsten ist die Ursache hier schlechter Elektrodenkontakt oder ein übersehener Schlag. Echte Pausen des Herzens sind selten, aber ernst, wenn sie sich wiederholen."))
    if (has("stark unregelmäßiger Rhythmus")) r.add(AlarmInfo("Arrhythmie (Herzrhythmusstörung)",
        "Die Abstände zwischen den Schlägen sind sehr ungleichmäßig. Ursachen können Extrasystolen, Vorhofflimmern oder einfach Bewegung und Störungen am Kabel sein. Die App kann das nicht unterscheiden."))
    if (has("vorzeitige Schläge")) r.add(AlarmInfo("Extrasystolen (ES)",
        "Zusätzliche, zu früh kommende Herzschläge mit anschließender Pause. Einzelne sind häufig und meist harmlos. Bei Häufung oder Beschwerden ärztlich abklären. Ob sie aus der Kammer oder dem Vorhof kommen, kann die App nicht sagen."))
    if (has("Vorhofflimmern")) r.add(AlarmInfo("Verdacht auf Vorhofflimmern (Fibrillatio atrialis)",
        "Völlig unregelmäßiger Herzschlag ohne Muster. Nur ein Verdacht aus den Abständen, keine Diagnose. Ärztlich abklären lassen."))
    if (has("Bigeminus")) r.add(AlarmInfo("Bigeminus",
        "Abwechselnd kurzer und langer Abstand, zum Beispiel jeder zweite Schlag vorzeitig. Ärztlich abklären lassen."))
    if (has("ELEKTRODE AB")) r.add(AlarmInfo("Lead-off (Elektrode ab)",
        "Eine Elektrode hat keinen Hautkontakt oder ein Kabel ist locker. Das ist ein Technik-Problem, kein Herzproblem. Elektroden und Kabel prüfen oder anlegen."))
    if (has("ÜBERSTEUERT")) r.add(AlarmInfo("Eingangsübersteuerung (Sättigung)",
        "Das Signal ist zu groß für den Messchip, meist durch Wackeln, schlechten Kontakt oder Störungen. Technik-Problem. Kontakt und Umgebung prüfen."))
    if (has("KEIN HERZSCHLAG")) r.add(AlarmInfo("Kein Herzschlag erkannt (Asystolie-Verdacht oder Signalverlust)",
        "Länger als 5 Sekunden wurde kein Schlag erkannt. Meist ist es Technik: Elektroden nicht angelegt oder abgefallen. Bei angelegten Elektroden und fehlendem Puls sofort Notruf."))
    if (r.isEmpty()) r.add(AlarmInfo("Auffälligkeit", "Die automatische Auswertung hat etwas Auffälliges gefunden. Der Text oben nennt den Grund."))
    return r
}

/** Alle Erklaerungen als Text, eine Zeile je Fachbegriff. */
fun alarmDetail(txt: String): String = alarmExplain(txt).joinToString("\n") { it.term + ": " + it.text }
