// MadWorld EKG (Android) - Testquelle (geheimes Testfeld): spielt erfundene EKG-Daten mit bekannten Fehlern
// live in dieselbe Auswertung ein wie die Daten vom Geraet. So sieht man, ob das System den Fehler erkennt.
// Es sind ERFUNDENE Testdaten, keine Messung. Sie werden nicht in den echten Verlauf geschrieben.
package de.madworld.ekg

import androidx.compose.runtime.mutableStateOf
import java.util.Random
import kotlin.math.exp
import kotlin.math.roundToInt

/** key: Stichworte, von denen mindestens eines in der Meldung des Systems vorkommen muss (leer = es darf nichts gemeldet werden). */
class Scenario(val id: Int, val title: String, val what: String, val expect: String, val keys: List<String>)

object Scenarios {
    val list = listOf(
        Scenario(1, "Normal 72/min", "Gleichmäßiger Rhythmus, Referenz.", "Unauffällig, kein Alarm", emptyList()),
        Scenario(2, "Bradykardie 35/min", "Sehr langsamer, gleichmäßiger Puls.", "Herzfrequenz sehr niedrig (Bradykardie)", listOf("niedrig")),
        Scenario(3, "Tachykardie 150/min", "Sehr schneller, gleichmäßiger Puls.", "Herzfrequenz sehr hoch (Tachykardie)", listOf("hoch")),
        Scenario(4, "Extrasystolen", "Jeder 6. Schlag kommt zu früh, danach eine Pause.", "Vorzeitige Schläge (Extrasystolen)", listOf("vorzeitig")),
        Scenario(5, "Bigeminus", "Jeder 2. Schlag ist ein früher Schlag.", "Bigeminus / vorzeitige Schläge", listOf("Bigeminus", "vorzeitig")),
        Scenario(6, "Pausen 3,5 s", "Normaler Rhythmus, alle 15 Schläge eine Pause von 3,5 s.", "Pause(n), Sinuspause-Verdacht", listOf("Pause")),
        Scenario(7, "Unregelmäßig (Flimmern-ähnlich)", "Völlig unregelmäßige Abstände 380 bis 1200 ms.", "Stark unregelmäßiger Rhythmus / Vorhofflimmern-Verdacht", listOf("unregelmäßig", "Vorhofflimmern")),
        Scenario(8, "Elektrode ab", "Nach 8 s meldet das Gerät: Elektrode ab, Signal fällt aus.", "ELEKTRODE AB", listOf("ELEKTRODE AB")),
        Scenario(9, "Eingang übersteuert", "Nach 8 s meldet das Gerät: Eingang übersteuert.", "EINGANG ÜBERSTEUERT", listOf("ÜBERSTEUERT")),
        Scenario(10, "Kein Herzschlag", "Nach 8 s kommt kein Schlag mehr, Signal flach.", "KEIN HERZSCHLAG ERKANNT", listOf("KEIN HERZSCHLAG")),
        Scenario(11, "Starkes Rauschen", "Normale Schläge, aber sehr starkes Rauschen (Bewegung, Netzbrummen).", "Signal gestört, Auswertung pausiert", listOf("gestört"))
    )
}

object TestSource {
    val rev = mutableStateOf(0)                 // aendert sich bei Start, Stop und jede Sekunde: die Testkarte zeichnet neu
    val results = ArrayList<Pair<String, Int>>()  // Ergebniszeilen von "Alle nacheinander" (Text, 1 erkannt / 2 nicht erkannt)
    var runAll = false
    var active = false
    var starting = false
    var scenario: Scenario? = null
    var startedMs = 0L
    private var seq = 0L
    private var rnd = Random(1)
    private val beatsAt = ArrayList<Long>()       // Sample-Nummern der R-Zacken (letzte und kommende)
    private var beatK = 0
    private var nextFire = 0L                 // Sample-Nummer des naechsten R-Zacken-Ereignisses
    private var nBeats = 0L
    private val recentRr = ArrayList<Double>()
    private var tickNo = 0
    private var tickRunnable: Runnable? = null

    private const val CHUNK = 16                  // Samples je Takt (125 ms)

    fun start(s: Scenario): String {
        if (EkgService.running) {
            // Der Bluetooth-Dienst sucht sonst das echte Geraet und beendet den Test beim Verbinden.
            val c = Ekg.ctx
            if (c != null) {
                c.startService(android.content.Intent(c, EkgService::class.java).setAction(EkgService.ACTION_STOP))
                waitAndStart(s, 20)
                return "Bluetooth wird beendet, der Test startet gleich ..."
            }
        }
        if (Ekg.connected && !active) return "Erst die Bluetooth-Verbindung trennen, sonst mischen sich echte und erfundene Daten."
        stop(false)
        starting = true
        Ekg.resetSession()
        starting = false
        active = true
        scenario = s
        startedMs = System.currentTimeMillis()
        rnd = Random(s.id.toLong())
        seq = 1000
        beatsAt.clear()
        recentRr.clear()
        beatK = 0
        nBeats = 0
        tickNo = 0
        nextFire = seq + 40
        beatsAt.add(nextFire)
        Ekg.devName = "TEST-QUELLE"
        Ekg.fw = Proto.EXPECT_FW + " TEST"
        Ekg.connected = true
        Ekg.setConn("TEST läuft: " + s.title + " (erfundene Daten)")
        Ekg.log("TEST gestartet: " + s.title)
        rev.value = rev.value + 1
        val r = object : Runnable {
            override fun run() {
                if (!active || tickRunnable !== this) return
                step()
                if (active && tickRunnable === this) Ekg.main.postDelayed(this, 125)
            }
        }
        tickRunnable = r
        Ekg.main.post(r)
        return ""
    }

    /** Wartet bis der Bluetooth-Dienst wirklich weg ist (bis zu 20 s, alle 1 s pruefen) und startet dann den Test. */
    private fun waitAndStart(s: Scenario, left: Int) {
        Ekg.main.postDelayed({
            if (!EkgService.running) {
                val err = start(s)
                if (err.isNotEmpty()) { Ekg.msg = err; Ekg.publish() }
            } else if (left > 0) waitAndStart(s, left - 1)
            else { Ekg.msg = "Der Bluetooth-Dienst lässt sich nicht beenden. Bitte BLUETOOTH auf AUS tippen und den Test noch einmal starten."; Ekg.publish() }
        }, 1000)
    }

    fun stop(report: Boolean = true) {
        val was = active
        if (report) runAll = false
        active = false
        rev.value = rev.value + 1
        tickRunnable?.let { Ekg.main.removeCallbacks(it) }
        tickRunnable = null
        if (was && report) {
            Ekg.log("TEST beendet: " + (scenario?.title ?: ""))
            Ekg.connected = false
            Ekg.resetSession()
            Ekg.alarmTick("", "")
            Ekg.setConn("nicht verbunden")
        }
        if (was && !report) {
            Ekg.connected = false
        }
    }

    private fun rrMs(s: Scenario, k: Int): Double {
        val j = rnd.nextGaussian()
        return when (s.id) {
            1, 8, 9, 10, 11 -> 833.0 + 20 * j
            2 -> 1714.0 + 25 * j
            3 -> 400.0 + 8 * j
            4 -> if (k % 6 == 5) 470.0 else if (k % 6 == 0 && k > 0) 1200.0 else 830.0 + 15 * j
            5 -> if (k % 2 == 1) 520.0 else 1180.0
            6 -> if (k % 15 == 14) 3500.0 else 850.0 + 15 * j
            7 -> 380.0 + rnd.nextDouble() * 820.0
            else -> 833.0
        }
    }

    private fun rrSamples(s: Scenario, k: Int): Long = (rrMs(s, k) * 128.0 / 1000.0).roundToInt().toLong()

    /** Zeit seit Start in Sekunden. */
    fun elapsed(): Double = (System.currentTimeMillis() - startedMs) / 1000.0

    private fun beatsEnabled(s: Scenario): Boolean = !(s.id == 10 && elapsed() > 8.0) && !(s.id == 8 && elapsed() > 8.0)

    private fun wave(d: Double): Double =
        2200.0 * exp(-(d * d) / (2 * 1.6 * 1.6)) -
            400.0 * exp(-((d - 4) * (d - 4)) / (2 * 2.0 * 2.0)) +
            450.0 * exp(-((d - 36) * (d - 36)) / (2 * 9.0 * 9.0)) +
            160.0 * exp(-((d + 24) * (d + 24)) / (2 * 5.0 * 5.0))

    private fun step() {
        val s = scenario ?: return
        val vals = IntArray(CHUNK)
        val fired = ArrayList<Long>()
        val flat = (s.id == 8 || s.id == 10) && elapsed() > 8.0
        val noiseAmp = if (s.id == 11) 1800.0 else if (flat) 40.0 else 12.0
        for (i in 0 until CHUNK) {
            val sq = seq + i
            var v = 0.0
            if (!flat) for (b in beatsAt) v += wave((sq - b).toDouble())
            v += rnd.nextGaussian() * noiseAmp
            vals[i] = v.roundToInt()
            if (sq == nextFire) {
                if (beatsEnabled(s)) fired.add(sq)
                beatK++
                nextFire += rrSamples(s, beatK)
                beatsAt.add(nextFire)
            }
            while (beatsAt.isNotEmpty() && beatsAt[0] < sq - 90) beatsAt.removeAt(0)
        }
        Ekg.onEcg(seq, vals)
        for (b in fired) {
            Ekg.onBeat(b)
            nBeats++
            if (beatsAt.size >= 2) {
                recentRr.add(rrMsOfLast())
                if (recentRr.size > 5) recentRr.removeAt(0)
            }
        }
        seq += CHUNK
        tickNo++
        if (tickNo % 8 == 0) { sendStatus(s); rev.value = rev.value + 1 }
        if (tickNo % 4 == 0 && !EkgService.running) Ekg.tick500()
        if (runAll && elapsed() >= durationOf(s)) advance(s)
    }

    private fun durationOf(s: Scenario): Double = when (s.id) { 8, 9, 10 -> 30.0; 6 -> 80.0; else -> 65.0 }

    /** Alle Szenarien nacheinander (rund 12 min): jedes laeuft seine Zeit, das Ergebnis kommt in die Liste. */
    fun startAll(): String {
        results.clear()
        runAll = true
        val err = start(Scenarios.list[0])
        if (err.isNotEmpty()) runAll = false
        return err
    }

    private fun advance(s: Scenario) {
        val (vt, vl) = verdict()
        val said = Ekg.detectionText()
        results.add(Pair(s.id.toString() + "  " + s.title + ": " + vt + (if (said.isNotBlank()) "  [System: " + said.take(110) + "]" else ""), vl))
        val idx = Scenarios.list.indexOf(s)
        if (idx + 1 < Scenarios.list.size) {
            start(Scenarios.list[idx + 1])
        } else {
            runAll = false
            stop(true)
            Ekg.log("TEST: alle Szenarien durchgespielt")
        }
        rev.value = rev.value + 1
    }

    private fun rrMsOfLast(): Double {
        val a = Ekg.beats
        return if (a.size >= 2) (a[a.size - 1] - a[a.size - 2]) * 1000.0 / 128.0 else 833.0
    }

    private fun sendStatus(s: Scenario) {
        val b = ByteArray(20)
        val t = elapsed()
        var f = 1 or 2                              // gueltig, in Ordnung
        if (s.id == 8 && t > 8.0) f = f or 8
        if (s.id == 9 && t > 8.0) f = f or 32
        if (s.id == 10 && t > 8.0) f = f or 16
        f = f or (2 shl 6)                          // Betriebsart Elektroden
        b[0] = f.toByte()
        val hr = if (recentRr.isNotEmpty()) 60000.0 / (recentRr.sum() / recentRr.size) else 0.0
        val h = (hr * 10).roundToInt()
        b[1] = (h and 0xFF).toByte(); b[2] = (h shr 8).toByte()
        val bc = nBeats
        for (k in 0..3) b[3 + k] = ((bc shr (8 * k)) and 0xFF).toByte()
        b[7] = (1280 and 0xFF).toByte(); b[8] = (1280 shr 8).toByte()
        val up = (t).toLong()
        for (k in 0..3) b[16 + k] = ((up shr (8 * k)) and 0xFF).toByte()
        Ekg.onStatus(b)
    }

    /** Ergebnis fuer die Anzeige: Pair(Text, Stufe) mit Stufe 0 = laeuft noch, 1 = erkannt, 2 = nicht erkannt. */
    fun verdict(): Pair<String, Int> {
        val s = scenario ?: return Pair("", 0)
        val t = elapsed()
        val minT = if (s.id in 8..10) 20.0 else 45.0
        if (t < minT) return Pair("Auswertung braucht noch " + (minT - t).toInt() + " s Daten ...", 0)
        val said = Ekg.detectionText()
        val hit = s.keys.any { said.contains(it, ignoreCase = true) }
        return if (s.keys.isEmpty()) {
            if (said.isBlank()) Pair("ERKANNT: System meldet nichts (richtig)", 1) else Pair("NICHT ERKANNT: System meldet etwas, obwohl alles normal ist", 2)
        } else if (hit) Pair("ERKANNT", 1) else Pair("NICHT ERKANNT: erwartet war \"" + s.expect + "\"", 2)
    }
}
