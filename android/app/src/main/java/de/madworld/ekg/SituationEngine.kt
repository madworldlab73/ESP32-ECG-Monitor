// MadWorld EKG (Android) - Kontext-Erkennung: Sensoren einsammeln, Vorschlag bilden, entprellen, Lernbeispiele und Zeitleiste speichern.
// Nur eigene Sensoren des Handys (kein Google Play Services): Beschleunigung (vorhanden, Motion.kt), Schrittzaehler, WLAN-Scan, BLE-Umgebung, GPS.
// Ablauf: alle 5 s Aktivitaet (billig, nur Bewegung), im adaptiven Abstand (30 s bis 5 min) Ort mit WLAN/BLE/GPS.
// WLAN-Scan und GPS laufen nur bei sichtbarer App (kein Hintergrund-Standort in Phase 1, Foreground-Service-Typ bleibt connectedDevice).
// Alles am echten Handy ungetestet. Kein Medizinprodukt, keine Diagnose.
package de.madworld.ekg

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.security.SecureRandom

/** Aktuelle Anzeige (Vorschlag) der Kontext-Erkennung. */
class CtxView(val place: String, val placePct: Int, val act: String, val actPct: Int, val src: String, val user: Boolean, val stale: Boolean)

@SuppressLint("MissingPermission")
object Situation {
    /** Zaehler, der sich bei jeder Aenderung erhoeht: die Karte liest ihn und zeichnet neu. */
    val rev = mutableStateOf(0)
    /** Schalter "Kontext-Erkennung". Standard AUS, bis Paul die Berechtigungen bestaetigt hat. */
    val on = mutableStateOf(false)
    /** Von MainActivity (onStart/onStop) gesetzt: nur bei sichtbarer App laufen WLAN-Scan und GPS. */
    @Volatile var visible = false
    val examples = ArrayList<Example>()
    val log = CtxLog()
    val stats = CtxStats()
    val customPlaces = ArrayList<String>()
    var msg = ""

    private const val MAX_EXAMPLES = 400
    private const val USER_HOLD_MS = 10 * 60_000L          // Schaetzung: so lange gilt "vom Nutzer bestaetigt" als Quelle
    private val actDeb = Debouncer(8, 40_000, 0.15, 60_000)               // Schaetzwerte
    private val placeDeb = Debouncer(4, 120_000, 0.15, 15 * 60_000)       // Schaetzwerte
    private val still = StillTracker()
    private val posture = Posture()
    private val steps = StepTracker()
    private var stepsMissing = false

    private var loaded = false
    private var salt = ""
    private var exDirty = false
    private var lastSaveAt = 0L

    // letzte Messwerte der Umgebung mit Zeit
    private var wifi: Map<String, Int> = emptyMap()
    private var wifiT = 0L
    private var ble: Map<String, Int> = emptyMap()
    private var bleT = 0L
    private var speedKmh = Float.NaN
    private var lat = Double.NaN
    private var lon = Double.NaN
    private var gpsT = 0L
    private var bleBusy = false
    private var gpsListener: LocationListener? = null
    private var wifiScanFailed = false
    private var gpsOff = false

    private var lastActAt = 0L
    private var lastSampleAt = 0L
    private var nextEnvAt = 0L
    private var scanStart = 0L
    private var envInterval = 60_000L
    private var lastPlaceRaw = ""
    private var lastSrc = ""
    private var userPlace = ""
    private var userAct = ""
    private var userUntil = 0L

    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.values.isNotEmpty()) steps.feed(System.currentTimeMillis(), e.values[0])
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    // ---------------- Berechtigungen ----------------
    fun hasLoc(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasBle(c: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 31) ContextCompat.checkSelfPermission(c, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        else hasLoc(c)
    fun hasAct(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Berechtigungen, die noch fehlen (fuer die Abfrage beim Einschalten). */
    fun missingPermissions(c: Context): Array<String> {
        val l = ArrayList<String>()
        if (!hasLoc(c)) { l.add(Manifest.permission.ACCESS_FINE_LOCATION); l.add(Manifest.permission.ACCESS_COARSE_LOCATION) }
        if (Build.VERSION.SDK_INT >= 31 && !hasBle(c)) l.add(Manifest.permission.BLUETOOTH_SCAN)
        if (!hasAct(c)) l.add(Manifest.permission.ACTIVITY_RECOGNITION)
        return l.toTypedArray()
    }

    /** Was fehlt gerade? (Die Erkennung arbeitet mit dem Rest.) Deutsche Texte, werden beim Anzeigen uebersetzt. */
    fun missing(c: Context): List<String> {
        val l = ArrayList<String>()
        if (!EkgService.running) l.add("EKG-Dienst läuft nicht: keine Bewegungsdaten")
        else if (Ekg.motionLvl < 0) l.add("Beschleunigungssensor liefert keine Daten")
        if (!hasLoc(c)) l.add("Standort-Berechtigung fehlt: kein WLAN-Scan, kein GPS")
        else {
            try {
                val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                if (Build.VERSION.SDK_INT >= 28 && !lm.isLocationEnabled) l.add("Standortdienst im Handy ist aus")
            } catch (e: Exception) { }
            if (!visible) l.add("WLAN-Scan und GPS nur bei sichtbarer App")
            if (wifiScanFailed) l.add("WLAN-Scan nicht möglich oder gedrosselt")
            if (gpsOff) l.add("GPS ist aus")
        }
        if (!hasBle(c)) l.add("Bluetooth-Scan-Berechtigung fehlt")
        else if (!Ekg.connected) l.add("BLE-Umgebung nur bei verbundenem EKG-Gerät")
        if (!hasAct(c)) l.add("Schrittzähler nicht erlaubt (Aktivitätserkennung)")
        else if (stepsMissing) l.add("Kein Schrittzähler im Handy")
        return l
    }

    // ---------------- Laden, Speichern, Schalter ----------------
    private fun load(c: Context) {
        loaded = true
        val sp = c.getSharedPreferences("mwekg", Context.MODE_PRIVATE)
        salt = sp.getString("ctxSalt", "") ?: ""
        if (salt.isEmpty()) {
            val b = ByteArray(8)
            SecureRandom().nextBytes(b)
            salt = b.joinToString("") { String.format("%02x", it) }
            sp.edit().putString("ctxSalt", salt).apply()
        }
        for (p in (sp.getString("ctxPlaces", "") ?: "").split('\n')) if (p.isNotBlank()) customPlaces.add(p)
        stats.decode(sp.getString("ctxStats", "") ?: "")
        try {
            val f = java.io.File(c.filesDir, "kontext_beispiele.bin")
            if (f.exists()) examples.addAll(ExampleCodec.decode(f.readBytes()))
            val g = java.io.File(c.filesDir, "kontext.bin")
            if (g.exists()) log.decode(g.readBytes())
        } catch (e: Exception) {
            Ekg.log("Kontext: Laden fehlgeschlagen: " + e.message)
        }
        if (sp.getBoolean("ctxOn", false)) { on.value = true; startSteps(c) }
        rev.value = rev.value + 1
    }

    fun ensureLoaded(c: Context) { if (!loaded) load(c) }

    /** Schalter. Einschalten erst nach Bestaetigung der Berechtigungen (Dialog in der Karte). */
    fun setOn(c: Context, v: Boolean) {
        ensureLoaded(c)
        on.value = v
        c.getSharedPreferences("mwekg", Context.MODE_PRIVATE).edit().putBoolean("ctxOn", v).apply()
        if (v) {
            startSteps(c)
            nextEnvAt = 0L
            Ekg.log("Kontext-Erkennung AN")
        } else {
            stopSteps(c)
            stopGps(c)
            Ekg.log("Kontext-Erkennung AUS")
            saveIfDirty(c, System.currentTimeMillis(), true)
        }
        rev.value = rev.value + 1
    }

    private fun saveIfDirty(c: Context, now: Long, force: Boolean = false) {
        if (!log.dirty && !exDirty) return
        if (!force && now - lastSaveAt < 60_000) return
        lastSaveAt = now
        val ld = if (log.dirty) log.encode() else null
        val ed = if (exDirty) ExampleCodec.encode(examples) else null
        exDirty = false
        val dir = c.filesDir
        Thread {
            try {
                for ((name, d) in listOf("kontext" to ld, "kontext_beispiele" to ed)) {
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

    // ---------------- Sensoren ----------------
    /** Vom EKG-Dienst: Beschleunigung (gleiche Quelle wie Motion.kt). Nur die Lage des Handys wird hier zusaetzlich gebraucht. */
    fun onAccel(x: Float, y: Float, z: Float) {
        if (on.value) posture.feed(x, y, z)
    }

    private fun startSteps(c: Context) {
        if (steps.registered || !hasAct(c)) return
        try {
            val sm = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val s = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            if (s == null) { stepsMissing = true; return }
            if (sm.registerListener(stepListener, s, SensorManager.SENSOR_DELAY_NORMAL)) steps.start(System.currentTimeMillis())
        } catch (e: Exception) {
            stepsMissing = true
        }
    }

    private fun stopSteps(c: Context) {
        try { (c.getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(stepListener) } catch (e: Exception) { }
        steps.stop()
    }

    private fun hash(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest((salt + "|" + s).toByteArray())
        return d.take(6).joinToString("") { String.format("%02x", it) }
    }

    @Suppress("DEPRECATION")
    private fun wifiStart(c: Context) {
        if (!hasLoc(c) || !visible) return
        try {
            val wm = c.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            if (!wm.isWifiEnabled) { wifiScanFailed = true; return }
            // Android drosselt (vorne ca. 4 Scans je 2 min, hinten 1 je 30 min): false = gedrosselt, dann gelten die letzten Ergebnisse.
            wifiScanFailed = !wm.startScan()
        } catch (e: Exception) {
            wifiScanFailed = true
        }
    }

    @Suppress("DEPRECATION")
    private fun wifiRead(c: Context) {
        if (!hasLoc(c)) return
        try {
            val wm = c.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val res = wm.scanResults ?: return
            if (res.isEmpty()) return
            val m = LinkedHashMap<String, Int>()
            for (r in res.filter { it.level > -90 }.sortedByDescending { it.level }.take(8)) m[hash((r.BSSID ?: "") + "|" + (r.SSID ?: ""))] = r.level
            var newest = 0L
            val nowMs = System.currentTimeMillis()
            for (r in res) newest = Math.max(newest, nowMs - (SystemClock.elapsedRealtime() - r.timestamp / 1000))
            if (m.isNotEmpty()) { wifi = m; wifiT = newest }
        } catch (e: Exception) {
        }
    }

    /** Kurzes BLE-Fenster (4 s, wenig Strom). Adressen nur als Hash. Laeuft nur, wenn das EKG-Geraet verbunden ist (kein Konflikt mit der Geraetesuche). */
    private fun bleStart(c: Context) {
        if (bleBusy || !hasBle(c) || !Ekg.connected) return
        try {
            val ad = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
            if (!ad.isEnabled) return
            val sc = ad.bluetoothLeScanner ?: return
            val found = HashMap<String, Int>()
            val cb = object : ScanCallback() {
                override fun onScanResult(type: Int, r: ScanResult) {
                    try {
                        val h = hash(r.device.address)
                        val old = found[h]
                        if (r.rssi > -95 && (old == null || r.rssi > old)) found[h] = r.rssi
                    } catch (e: Exception) { }
                }
            }
            bleBusy = true
            sc.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(), cb)
            Ekg.main.postDelayed({
                try { sc.stopScan(cb) } catch (e: Exception) { }
                bleBusy = false
                if (found.isNotEmpty()) {
                    ble = found.entries.sortedByDescending { it.value }.take(8).associate { it.key to it.value }
                    bleT = System.currentTimeMillis()
                }
            }, 4000)
        } catch (e: Exception) {
            bleBusy = false
        }
    }

    /** Eine einzelne GPS-Messung (hoechstens 20 s), kein Dauerbetrieb. Nur bei sichtbarer App. */
    private fun gpsStart(c: Context) {
        if (!hasLoc(c) || !visible || gpsListener != null) return
        try {
            val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) { gpsOff = true; return }
            gpsOff = false
            val l = object : LocationListener {
                override fun onLocationChanged(loc: Location) {
                    // grob: auf ca. 500 m gerundet gespeichert
                    lat = Math.round(loc.latitude / 0.005) * 0.005
                    lon = Math.round(loc.longitude / 0.005) * 0.005
                    speedKmh = if (loc.hasSpeed()) loc.speed * 3.6f else Float.NaN
                    gpsT = System.currentTimeMillis()
                    stopGps(c)
                }
                @Deprecated("alte API-Stufen") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                override fun onProviderEnabled(p: String) {}
                override fun onProviderDisabled(p: String) {}
            }
            gpsListener = l
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, l, Looper.getMainLooper())
            Ekg.main.postDelayed({ if (gpsListener === l) stopGps(c) }, 20_000)
        } catch (e: Exception) {
            gpsListener = null
        }
    }

    private fun stopGps(c: Context) {
        val l = gpsListener ?: return
        gpsListener = null
        try { (c.getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(l) } catch (e: Exception) { }
    }

    // ---------------- Merkmale und Abstimmung ----------------
    private fun buildFeat(now: Long): Feat {
        val mot = Ekg.motionLvl
        val wW = if (wifiT > 0) Ctx.fresh(now - wifiT, 6 * 60_000L) else 0.0
        val bW = if (bleT > 0) Ctx.fresh(now - bleT, 4 * 60_000L) else 0.0
        val gW = if (gpsT > 0) Ctx.fresh(now - gpsT, 3 * 60_000L) else 0.0
        val sW = if (gpsT > 0) Ctx.fresh(now - gpsT, 90_000L) else 0.0       // Geschwindigkeit veraltet schneller als der Ort
        val sp = steps.perMin(now)
        val f = Feat(
            wifi = if (wW > 0) wifi else emptyMap(), ble = if (bW > 0) ble else emptyMap(),
            speedKmh = if (sW > 0) speedKmh else Float.NaN,
            lat = if (gW > 0) lat else Double.NaN, lon = if (gW > 0) lon else Double.NaN,
            motionLvl = mot, accSd = if (mot >= 0) Ekg.motion.sdLast(5000).toFloat() else Float.NaN,
            stepsPm = sp, tilt = posture.tilt(), stillSec = still.seconds(now),
            wifiW = wW, bleW = bW, gpsW = gW, speedW = sW
        )
        val s = ArrayList<String>()
        if (f.wifi.isNotEmpty()) s.add("WLAN")
        if (f.ble.isNotEmpty()) s.add("BLE")
        if (!f.lat.isNaN() || !f.speedKmh.isNaN()) s.add("GPS")
        if (mot >= 0) s.add("Beschleunigung")
        if (!sp.isNaN()) s.add("Schritte")
        lastSrc = s.joinToString("+")
        return f
    }

    private fun actVote(now: Long) {
        val f = buildFeat(now)
        val v = Decide.act(f, examples)
        if (actDeb.add(now, v.label, v.conf)) onSwitch("Aktivität", actDeb.current, now)
    }

    private fun placeVote(now: Long) {
        val f = buildFeat(now)
        val v = Decide.place(f, examples)
        val changedRaw = v.label != lastPlaceRaw
        lastPlaceRaw = v.label
        if (placeDeb.add(now, v.label, v.conf)) onSwitch("Ort", placeDeb.current, now)
        val calm = actDeb.current == Akt.PHONE_DOWN || actDeb.current == Akt.CALM
        envInterval = Adaptive.next(envInterval, calm, changedRaw)
    }

    private fun onSwitch(kind: String, label: String, now: Long) {
        Ekg.log("Kontext: $kind jetzt \"$label\"")
        logSample(now)
    }

    private fun logSample(now: Long) {
        val v = view(now)
        log.add(CtxSample(now, v.place, v.placePct, v.act, v.actPct, if (v.user) "vom Nutzer bestätigt" else if (lastSrc.isEmpty()) "keine" else lastSrc, v.user, Ekg.sigCls))
        lastSampleAt = now
        rev.value = rev.value + 1
    }

    /** Aufruf alle 0,5 s aus Ekg.tick500(). Alles Weitere ist zeitgesteuert und billig, solange der Schalter aus ist. */
    fun tick() {
        val c = Ekg.ctx ?: return
        ensureLoaded(c)
        if (!on.value) return
        val now = System.currentTimeMillis()
        still.update(now, Ekg.motionLvl)
        if (now - lastActAt >= 5000) { lastActAt = now; actVote(now); rev.value = rev.value + 1 }
        if (scanStart == 0L) {
            if (now >= nextEnvAt) {
                startSteps(c)                         // falls die Berechtigung erst jetzt da ist
                wifiStart(c); bleStart(c); gpsStart(c)
                scanStart = now
            }
        } else if (now - scanStart >= 25_000) {
            wifiRead(c)
            placeVote(now)
            scanStart = 0L
            nextEnvAt = now + envInterval
            rev.value = rev.value + 1
        }
        if (now - lastSampleAt >= 60_000) logSample(now)
        saveIfDirty(c, now)
    }

    // ---------------- Anzeige ----------------
    fun view(now: Long): CtxView {
        val p = placeDeb.shown(now)
        val a = actDeb.shown(now)
        val user = now < userUntil && p == userPlace
        return CtxView(p, Ctx.pct(placeDeb.confAt(now)), a, Ctx.pct(actDeb.confAt(now)), lastSrc, user, placeDeb.isStale(now) && actDeb.isStale(now))
    }

    fun allPlaces(): List<String> = Ort.standard.dropLast(1) + customPlaces + Ort.UNKNOWN

    // ---------------- Nutzer: bestaetigen, korrigieren ----------------
    private fun learn(okP: String, okA: String) {
        val c = Ekg.ctx ?: return
        val now = System.currentTimeMillis()
        val sugP = placeDeb.shown(now)
        val sugA = actDeb.shown(now)
        val f = buildFeat(now)
        examples.add(Example(now, f, okP, okA, "vom Nutzer bestätigt"))
        while (examples.size > MAX_EXAMPLES) examples.removeAt(0)
        exDirty = true
        stats.record(sugP, sugA, okP, okA)
        c.getSharedPreferences("mwekg", Context.MODE_PRIVATE).edit().putString("ctxStats", stats.encode()).apply()
        if (okP != Ort.UNKNOWN) placeDeb.force(now, okP)
        if (okA != Akt.UNKNOWN) actDeb.force(now, okA)
        userPlace = okP; userAct = okA; userUntil = now + USER_HOLD_MS
        Ekg.log("Kontext vom Nutzer bestätigt: $okP, $okA (Vorschlag war: $sugP, $sugA)")
        logSample(now)
        saveIfDirty(c, now, true)
    }

    /** Bestaetigen: Vorschlag ist richtig. Bei "Unbekannt" gibt es nichts zu bestaetigen. */
    fun confirm() {
        val now = System.currentTimeMillis()
        val v = view(now)
        if (v.place == Ort.UNKNOWN && v.act == Akt.UNKNOWN) {
            msg = "Nichts zu bestätigen (Ort und Aktivität unbekannt): bitte „Korrigieren“ benutzen."
            rev.value = rev.value + 1
            return
        }
        msg = ""
        learn(v.place, v.act)
    }

    fun correct(place: String, act: String) { msg = ""; learn(place, act) }

    /** Eigener Ort (frei benannt). Leere Eingabe = nichts. */
    fun addCustomPlace(name: String): String {
        val n = name.replace('\n', ' ').replace('[', '(').replace(']', ')').trim().take(40)
        if (n.isEmpty()) return ""
        if (!allPlaces().contains(n)) {
            customPlaces.add(n)
            Ekg.ctx?.getSharedPreferences("mwekg", Context.MODE_PRIVATE)?.edit()?.putString("ctxPlaces", customPlaces.joinToString("\n"))?.apply()
        }
        return n
    }

    // ---------------- Verknuepfung mit dem EKG ----------------
    /** Kurztext fuer Alarm- und Ereigniszeilen (aktueller Kontext), oder null wenn aus/unbekannt. */
    fun shortText(): String? {
        if (!on.value || !loaded) return null
        val v = view(System.currentTimeMillis())
        if (v.stale || (v.place == Ort.UNKNOWN && v.act == Akt.UNKNOWN)) return "Kontext: Unbekannt"
        return "Ort: " + v.place + " | Aktivität: " + v.act + " | Sicherheit Ort/Aktivität: " + v.placePct + "/" + v.actPct + " %"
    }

    /** Zeile fuer Berichte: Kontext zum Zeitpunkt t (aus der Zeitleiste). null, wenn es noch nie Kontextwerte gab. Signalguete steht getrennt im Bericht. */
    fun reportLine(t: Long): String? {
        if (log.items.isEmpty()) return null
        val s = log.at(t, 15 * 60_000L) ?: return "Kontext (Schätzung): zu diesem Zeitpunkt nicht erfasst."
        return "Kontext (Schätzung, keine Diagnose): Ort " + s.place + " (" + s.placePct + " %), Aktivität " + s.act + " (" + s.actPct +
            " %), Quelle " + s.src + ". Die Signalgüte des EKG wird getrennt aus dem Signal bestimmt."
    }

    private fun q(s: String): String = if (s.contains(',') || s.contains('"')) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** Zeilen "KTX,..." fuer den Gesamtverlauf (gleicher Zeitbezug UTC wie dort). */
    fun csvLines(): List<String> {
        val out = ArrayList<String>()
        for (s in log.items)
            out.add("KTX," + Ekg.isoUtc(s.t) + "," + q(s.place) + "," + s.placePct + "," + q(s.act) + "," + s.actPct + "," + q(s.src) + "," + (if (s.user) 1 else 0) + "," + s.ekgQ)
        return out
    }

    fun csvHeader(): String = "ktx_zeit_utc,ort,ort_sicherheit_pct,aktivitaet,aktivitaet_sicherheit_pct,quelle,vom_nutzer,ekg_signalguete"

    /** Eigene Datei mit der Kontext-Zeitleiste. */
    fun exportCsv() {
        val c = Ekg.ctx ?: return
        ensureLoaded(c)
        if (log.items.isEmpty()) { msg = "Noch keine Kontextwerte aufgezeichnet."; rev.value = rev.value + 1; return }
        val sb = StringBuilder()
        sb.append("# Mad World LAB 73 EKG, Kontext-Verlauf (Schätzung aus Handy-Sensoren, keine Diagnose, kein Medizinprodukt) - ").append(Proto.APP_VERSION).append('\n')
        sb.append("# Zeit = Handy-Uhr (UTC), gleicher Zeitbezug wie Rhythmus-Verlauf, Aufnahmen, Ereignisse und Alarme.\n")
        sb.append("# ekg_signalguete wird aus dem EKG-Signal bestimmt und ist vom Kontext unabhaengig (-1 unbekannt, 0 gut, 1 fraglich, 2 gestoert).\n")
        sb.append("# quelle: beteiligte Sensoren oder 'vom Nutzer bestätigt'. Sicherheit in Prozent ist eine Schätzung.\n")
        sb.append(csvHeader()).append('\n')
        for (l in csvLines()) sb.append(l.removePrefix("KTX,")).append('\n')
        val f = Storage.saveCsv(c, "EKG_Kontext.csv", sb.toString(), true)
        if (f != null) {
            Ekg.savedFiles.removeAll { it.label == f.label }
            Ekg.savedFiles.add(0, f)
            Ekg.log("Kontext-Verlauf gespeichert: " + f.label)
            msg = ""
        } else msg = "Speichern des Kontext-Verlaufs fehlgeschlagen."
        rev.value = rev.value + 1
    }
}
