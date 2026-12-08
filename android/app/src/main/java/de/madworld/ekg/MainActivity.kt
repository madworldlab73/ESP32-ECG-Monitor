// MadWorld EKG (Android) - Oberflaeche (Jetpack Compose). TEST-APP, kein Medizinprodukt.
package de.madworld.ekg

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.ui.geometry.Size
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

val BG = Color(0xFF0B0F14)
val CARD = Color(0xFF111B27)
val GREEN = Color(0xFF4ADE80)
val RED = Color(0xFFF87171)
val AMBER = Color(0xFFFBBF24)
val TXT = Color(0xFFDFE8F0)
val MUT = Color(0xFF8FA2B4)

class Actions(
    val connectToggle: () -> Unit,
    val record: () -> Unit,
    val sound: () -> Unit,
    val night: () -> Unit,
    val keepOn: () -> Unit,
    val ack: () -> Unit,
    val testAlarm: () -> Unit,
    val battery: () -> Unit,
    val setMode: (Int) -> Unit,
    val share: (String) -> Unit,
    val ctxEnable: () -> Unit
)

class MainActivity : ComponentActivity() {

    private val keepOnState = mutableStateOf(false)
    private lateinit var permLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>
    private lateinit var ctxPermLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>

    // WLAN-Scan und GPS der Kontext-Erkennung laufen nur bei sichtbarer App (kein Hintergrund-Standort)
    override fun onStart() { super.onStart(); Situation.visible = true }
    override fun onStop() { Situation.visible = false; super.onStop() }

    /** Kontext-Erkennung einschalten: fehlende Berechtigungen anfragen (egal wie die Antwort ausfaellt, laeuft sie mit dem Rest). */
    private fun enableContext() {
        val missing = Situation.missingPermissions(this)
        if (missing.isEmpty()) Situation.setOn(this, true) else ctxPermLauncher.launch(missing)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ekg.ctx = applicationContext
        Lang.load(applicationContext)
        val prefs = getSharedPreferences("mwekg", Context.MODE_PRIVATE)
        Ekg.soundOn = prefs.getBoolean("sound", false)
        Ekg.nightOn = prefs.getBoolean("night", false)
        keepOnState.value = prefs.getBoolean("keepOn", true)
        applyKeepOn()
        permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (EkgService.hasBlePermissions(this)) launchService()
            else {
                Ekg.msg = "Ohne Bluetooth-Berechtigung (und auf Android 10/11 ohne Standort) kann die App das Gerät nicht finden."
                Ekg.publish()
            }
        }
        ctxPermLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            Situation.setOn(this, true)
        }
        Situation.ensureLoaded(applicationContext)
        Ekg.publish()
        val actions = Actions(
            connectToggle = { if (EkgService.running) stopService() else startMonitoring() },
            record = { if (Ekg.rec.on || Ekg.recWanted) Ekg.userStopRec() else Ekg.startRec() },
            sound = {
                Ekg.soundOn = !Ekg.soundOn
                prefs.edit().putBoolean("sound", Ekg.soundOn).apply()
                Ekg.publish()
            },
            night = {
                Ekg.setNight(!Ekg.nightOn)
                prefs.edit().putBoolean("night", Ekg.nightOn).apply()
            },
            keepOn = {
                keepOnState.value = !keepOnState.value
                prefs.edit().putBoolean("keepOn", keepOnState.value).apply()
                applyKeepOn()
            },
            ack = { Ekg.ackAlarm() },
            testAlarm = { sendToService(EkgService.ACTION_TEST_ALARM) },
            battery = { askBatteryExemption() },
            setMode = { m -> Ekg.setMode(m) },
            share = { uri -> shareFile(uri) },
            ctxEnable = { enableContext() }
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = BG, modifier = Modifier.fillMaxSize()) {
                    MainScreen(actions, keepOnState.value)
                }
            }
        }
    }

    private fun applyKeepOn() {
        if (keepOnState.value) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun neededPermissions(): Array<String> {
        val l = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            l.add(Manifest.permission.BLUETOOTH_SCAN)
            l.add(Manifest.permission.BLUETOOTH_CONNECT)
            l.add(Manifest.permission.ACCESS_FINE_LOCATION)   // ab 0.29 noetig, sonst findet die Suche das Geraet nicht
        } else l.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l.toTypedArray()
    }

    private fun startMonitoring() {
        val missing = neededPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
        else launchService()
    }

    private fun launchService() {
        Ekg.msg = ""
        ContextCompat.startForegroundService(this, Intent(this, EkgService::class.java).setAction(EkgService.ACTION_CONNECT))
    }

    private fun stopService() {
        startService(Intent(this, EkgService::class.java).setAction(EkgService.ACTION_STOP))
    }

    private fun sendToService(action: String) {
        ContextCompat.startForegroundService(this, Intent(this, EkgService::class.java).setAction(action))
    }

    private fun shareFile(uri: String) {
        try {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/csv"
            i.putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i, "EKG-Datei teilen"))
        } catch (e: Exception) {
            Ekg.msg = "Teilen nicht möglich: " + (e.message ?: e.toString())
            Ekg.publish()
        }
    }

    private fun askBatteryExemption() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } else {
                Ekg.msg = "Akku-Optimierung ist für diese App schon ausgeschaltet."
                Ekg.publish()
            }
        } catch (e: Exception) {
            Ekg.msg = "Akku-Einstellung konnte nicht geöffnet werden: " + (e.message ?: e.toString())
            Ekg.publish()
        }
    }
}

// ============================ Oberflaeche ============================

@Composable
fun MainScreen(a: Actions, keepOn: Boolean) {
    val u = Ekg.ui.value
    var confirmElec by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val ctxLang = androidx.compose.ui.platform.LocalContext.current
    var secretN by remember { mutableStateOf(0) }
    var secretT by remember { mutableStateOf(0L) }
    Column(
        Modifier
            .fillMaxSize()
            .background(BG)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        Box(Modifier.fillMaxWidth().background(Color(0xFF78350F)).padding(8.dp)) {
            Text(tr("TEST-APP · nur zum Testen und Ausprobieren · kein Medizinprodukt · nicht zur Überwachung oder Anwendung an Menschen · Elektroden nur mit Batterie, ohne USB zum PC"),
                color = Color(0xFFFDE68A), fontSize = 11.sp, fontWeight = FontWeight.Bold
            )
        }
        if (u.alarmActive) {
            Row(
                Modifier.fillMaxWidth().background(if (u.alarmAcked) Color(0xFF7F1D1D) else Color(0xFFB91C1C)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (u.alarmAcked) "ALARM (quittiert): " else "ALARM: ") + u.alarmText,
                        color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp
                    )
                    if (u.alarmDetail.isNotEmpty()) Text(u.alarmDetail, color = Color(0xFFFEE2E2), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (!u.alarmAcked) {
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = a.ack, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF7F1D1D))) {
                        Text(tr("Quittieren"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // Kopf: Herzfrequenz und Chips
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("MAD WORLD LAB 73 · MAX30003 · " + Proto.APP_VERSION + " TEST", color = Color(0xFF8FB4D4), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { showSettings = true }) { Text(tr("Einstellungen"), color = AMBER) }
            }
            Text(
                u.fwText,
                color = when (u.fwLevel) { 1 -> Color(0xFF86EFAC); 2 -> Color(0xFFFDE68A); 3 -> Color(0xFFFCA5A5); else -> Color(0xFF8FB4D4) },
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (u.connected && u.hr > 0) f0(u.hr) else "--", color = GREEN, fontSize = 54.sp, fontWeight = FontWeight.Bold)
                Text(tr(" /min"), color = Color(0xFF8FB4D4), fontSize = 16.sp, modifier = Modifier.padding(bottom = 10.dp))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (Ekg.testsVisible.value) Chip("TESTFELD AN", Color(0xFF4C1D95), Color(0xFFE9D5FF))
                Chip(u.connText, Color(0xFF1F2933), Color(0xFFCBD5E1))
                Chip(u.motionText, if (u.motionLvl >= 2) Color(0xFF3B2F0B) else Color(0xFF1F2933), if (u.motionLvl >= 2) Color(0xFFFDE68A) else Color(0xFF8FB4D4))
                val (sb, sf) = when (u.sysLevel) {
                    1 -> Pair(Color(0xFF14532D), Color(0xFF86EFAC))
                    2 -> Pair(Color(0xFF7F1D1D), Color(0xFFFECACA))
                    else -> Pair(Color(0xFF2A3542), Color(0xFF8FB4D4))
                }
                Chip(u.sysText, sb, sf)
                if (u.sigCls >= 0) {
                    val names = arrayOf("SIGNAL GUT", "SIGNAL FRAGLICH", "SIGNAL GESTÖRT")
                    val cb = arrayOf(Color(0xFF14532D), Color(0xFF713F12), Color(0xFF7F1D1D))
                    Chip(names[u.sigCls], cb[u.sigCls], Color(0xFFF1F5F9))
                }
                if (u.recOn) Chip("● AUFNAHME " + (u.recSecs / 60) + ":" + String.format("%02d", u.recSecs % 60), Color(0xFF7F1D1D), Color(0xFFFECACA))
            }
            if (u.msg.isNotEmpty()) Text(u.msg, color = AMBER, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
        // Knoepfe
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tog("BLUETOOTH", if (EkgService.running) "VERBUNDEN/AN" else "AUS", EkgService.running, a.connectToggle, Modifier.weight(1f))
                Tog("AUFNAHME", if (u.recOn) "LÄUFT" else "AUS", u.recOn, a.record, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tog("ALARMTON", if (u.soundOn) "AN" else "AUS", u.soundOn, a.sound, Modifier.weight(1f))
                Tog("BILDSCHIRM", if (keepOn) "BLEIBT AN" else "AUS", keepOn, a.keepOn, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tog("NACHTRUHE (still, nur aufzeichnen)", if (u.nightOn) "AN" else "AUS", u.nightOn, a.night, Modifier.weight(1f))
            }
            Text(tr("QUELLE"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    val t = System.currentTimeMillis()
                    secretN = if (t - secretT > 3000) 1 else secretN + 1
                    secretT = t
                    if (secretN >= 7) {
                        secretN = 0
                        Ekg.testsVisible.value = !Ekg.testsVisible.value
                        if (!Ekg.testsVisible.value) TestSource.stop()
                    }
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tog("KALIBRIERUNG", if (u.mode == 0) "AKTIV" else "antippen", u.mode == 0, { a.setMode(0) }, Modifier.weight(1f), neutral = true)
                Tog("SIMULATION", if (u.mode == 1) "AKTIV" else "antippen", u.mode == 1, { a.setMode(1) }, Modifier.weight(1f), neutral = true)
                Tog("ELEKTRODEN", if (u.mode == 2) "AKTIV" else "antippen", u.mode == 2, { confirmElec = true }, Modifier.weight(1f), neutral = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = a.testAlarm) { Text(tr("Alarm testen"), color = AMBER) }
                TextButton(onClick = a.battery) { Text(tr("Akku-Optimierung aus"), color = AMBER) }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (Ekg.testsVisible.value) TestCard(u)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("Abstand zwischen den Schlägen in Millisekunden (ms)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (EcgView.end.value >= 0) {
                Button(
                    onClick = { EcgView.live() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8), contentColor = Color.White),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) { Text(tr("JETZT"), fontWeight = FontWeight.ExtraBold) }
            }
        }
        EcgCanvas(Modifier.fillMaxWidth().height(270.dp))
        OverlayCard(u)

        // Bewertung
        Card2 {
            val lvl = u.verdictLvl
            val bg = when (lvl) { 0 -> Color(0xFF14532D); 1 -> Color(0xFF713F12); 2 -> Color(0xFF7F1D1D); else -> Color(0xFF1F2933) }
            Box(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(8.dp)).padding(12.dp)) {
                Column {
                    Text(u.verdictText, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    if (lvl >= 0) Text(u.kindText, color = Color(0xFFE2E8F0), fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            // Zeile "Grund:" mit allen Bewertungsgruenden samt Messwert und Grenze (wie Web-App V19)
            if (lvl >= 0) {
                val bad = u.reasons.filter { it.l >= 1 }
                Text(
                    if (bad.isEmpty()) tr("Alle geprüften Werte liegen innerhalb der Grenzen (Einzelheiten unten).")
                    else tr("Grund:") + " " + bad.joinToString(" | ") { tr(it.t) },
                    color = TXT, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text("Signalgüte (60 s): " + u.sigText, color = MUT, fontSize = 12.sp)
            for (r in u.reasons) {
                val c = when (r.l) { 0 -> GREEN; 1 -> AMBER; else -> RED }
                Row(Modifier.padding(top = 4.dp)) {
                    Text(tr("● "), color = c, fontSize = 13.sp)
                    Text(r.t, color = TXT, fontSize = 13.sp)
                }
            }
            Text(tr("Automatische Faustregel-Auswertung. Keine Diagnose, kein Medizinprodukt. Herzfehler und Herzinfarkt erkennt die App nicht. Keine Warnung heißt nicht, dass alles in Ordnung ist. Bei Beschwerden wie Brustschmerz, Atemnot oder Ohnmacht sofort ärztliche Hilfe / Notruf."),
                color = MUT, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }

        // Verlauf der Abstaende (Tachogramm)
        TachoCard(u)

        // Bewegung gegen EKG (bewusst unter den Schlag-Karten: der Schlag ist wichtiger)
        MotionCard()

        // Kontext: Ort und Aktivitaet (Schaetzung, lernend; Standard aus)
        SituationCard(a.ctxEnable)

        // Temperatur (Sensor AS6221 am Geraet, ab Sketch V40)
        TempCard(u.connected)

        // Abstaende
        Fold("ABSTÄNDE ZWISCHEN DEN HERZSCHLÄGEN (Liste der letzten 20)", u.rrSummary) {
            Text(u.rrSummary, color = MUT, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
            for (r in u.rrRows) {
                val c = when (r.level) { 0 -> GREEN; 1 -> AMBER; 2 -> RED; else -> MUT }
                Row {
                    Text("vor " + f1(r.ago) + " s", color = MUT, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(78.dp))
                    Text(f0(r.ms) + " ms", color = TXT, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, modifier = Modifier.width(72.dp))
                    Text(f0(r.hr) + "/min", color = MUT, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(66.dp))
                    Text((if (r.devPct >= 0) "+" else "") + f0(r.devPct) + " %", color = MUT, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(52.dp))
                    Text(r.label, color = c, fontSize = 12.sp)
                }
            }
        }

        // Situationsspeicher
        Fold("SITUATIONSSPEICHER (Taste BOOT am Gerät)", u.evText.take(110)) {
            Text(u.evText, color = TXT, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            if (Ekg.savedFiles.isNotEmpty()) {
                Text("Gespeichert im Ordner Download/MadWorldEKG auf dem Handy (App \"Eigene Dateien\" > Download > MadWorldEKG). \"Teilen\" schickt die Datei zum Beispiel per Quick Share an den PC:", color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                for (f in Ekg.savedFiles.take(8)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.label, color = TXT, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        TextButton(onClick = { a.share(f.uri) }) { Text(tr("Teilen"), color = AMBER) }
                    }
                }
            }
        }

        // Alarmliste
        Card2 {
            Text(tr("ALARME (gespeichert, neueste zuerst)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (u.alarmLog.isEmpty()) Text(tr("Keine Alarme aufgezeichnet."), color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            for (l in u.alarmLog) Text(l, color = TXT, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            if (u.alarmLog.isNotEmpty()) TextButton(onClick = { Ekg.alarmLogClear() }) { Text(tr("Alarmliste löschen"), color = AMBER) }
        }

        // Rhythmus-Protokoll (ab Sketch V35)
        Fold("RHYTHMUS-PROTOKOLL (Nachholen nach Verbindungsabbruch)", u.syncText.lines().firstOrNull() ?: "") {
            Text(tr("Das Gerät merkt sich jeden Schlagabstand und Auffälligkeiten (Marker) auch ohne Handy. Nach dem Wiederverbinden holt die App das Fehlende nach."), color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Text(u.syncText, color = TXT, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            TextButton(onClick = { Ekg.saveHistory() }) { Text(tr("Gesamtverlauf als Datei speichern"), color = AMBER) }
            TextButton(onClick = { Ekg.exportEdfZip() }) { Text(tr("Alle Tage als EDF+ (ZIP) exportieren"), color = AMBER) }
        }

        // Geraet
        Fold("GERÄT (Sketch, Uhr, Zähler)", u.fwText) {
            Text(u.fwText + "  (App erwartet Sketch " + Proto.EXPECT_FW + ")", color = TXT, fontSize = 13.sp)
            if (u.clockText.isNotEmpty()) Text(u.clockText, color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            if (u.counters.isNotEmpty()) Text(u.counters, color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }

        // Ereignisse
        Fold("EREIGNISSE (Protokoll der App)", Ekg.logLines.firstOrNull() ?: "") {
            for (l in Ekg.logLines.take(20)) Text(l, color = Color(0xFFA9BCCD), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }

        Box(Modifier.padding(12.dp).fillMaxWidth().background(Color(0xFF2A2108), RoundedCornerShape(8.dp)).padding(10.dp)) {
            Text(tr("SICHERHEIT: Keine Elektroden an Menschen, solange die Elektronik über USB mit einem PC verbunden ist oder keine geeignete medizinische elektrische Isolation nachgewiesen wurde. Dieses Gerät und diese App sind ein Experiment, kein Medizinprodukt. Die Werte sind nicht für Gesundheitsentscheidungen gedacht."),
                color = Color(0xFFFDE68A), fontSize = 12.sp)
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(tr("Einstellungen")) },
            text = {
                Column {
                    Text(tr("Sprache"), fontWeight = FontWeight.Bold)
                    for ((code, name) in Lang.langs) {
                        Row(
                            Modifier.fillMaxWidth().clickable { Lang.set(ctxLang, code) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.RadioButton(selected = Lang.code.value == code, onClick = { Lang.set(ctxLang, code) })
                            Text(name)
                        }
                    }
                    Text(tr("Die Sprache gilt für feste Texte der Oberfläche. Auswertungstexte des Systems (zum Beispiel die Begründung eines Alarms) folgen schrittweise."), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text(tr("Schließen")) } }
        )
    }

    if (confirmElec) {
        AlertDialog(
            onDismissRequest = { confirmElec = false },
            title = { Text(tr("Elektroden-Modus")) },
            text = {
                Text(tr("Elektroden am Körper nur mit Batterie, OHNE USB-Verbindung zum PC. Eine medizinische Isolation ist nicht nachgewiesen. Dieses Gerät ist ein Experiment und kein Medizinprodukt."))
            },
            confirmButton = {
                TextButton(onClick = { confirmElec = false; a.setMode(2) }) { Text(tr("Verstanden, ELEKTRODEN einschalten")) }
            },
            dismissButton = { TextButton(onClick = { confirmElec = false }) { Text(tr("Abbrechen")) } }
        )
    }
}

@Composable
fun Chip(text: String, bg: Color, fg: Color) {
    Box(Modifier.background(bg, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(tr(text), color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Tog(label: String, value: String, on: Boolean, onClick: () -> Unit, modifier: Modifier, neutral: Boolean = false) {
    val container = if (on) Color(0xFF15803D) else if (neutral) Color(0xFF1F2933) else Color(0xFF991B1B)
    Button(
        onClick = onClick, modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color.White),
        shape = RoundedCornerShape(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 5.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(label), fontSize = 10.sp, maxLines = 1)
            Text(tr(value), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

@Composable
fun Card2(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().background(CARD, RoundedCornerShape(10.dp)).padding(12.dp)
    ) { content() }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun OverlayCard(u: UiState) {
    Card2 {
        Text(tr("ALLE SCHLÄGE ÜBEREINANDER (an der R-Zacke ausgerichtet)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        OverlayCanvas(Modifier.fillMaxWidth().height(230.dp).padding(top = 6.dp))
        val o = Ekg.overlay
        Text(
            if (o == null) "Noch zu wenige gültige Schläge: " + Ekg.ovAccepted + " akzeptiert (mindestens 5 nötig). Erkannt: " + Ekg.ovDetected +
                ", nicht gewertet: " + Ekg.ovWhy + "."
            else o.waves.size.toString() + " Schläge übereinander · weiß = Median-Schlag · grün = normal · rot = " + o.nOut +
                " abweichend (vorzeitig oder andere Form). Faustregel, keine Diagnose.",
            color = MUT, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
fun OverlayCanvas(modifier: Modifier) {
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = 0xFF8FA2B4.toInt()
        }
    }
    Canvas(modifier.background(Color(0xFF05080B))) {
        Ekg.tick.value
        val o = Ekg.overlay ?: return@Canvas
        val w = size.width
        val h = size.height
        val len = o.tmpl.size
        var mn = Double.MAX_VALUE
        var mx = -Double.MAX_VALUE
        for (wv in o.waves) for (v in wv) {
            if (v < mn) mn = v
            if (v > mx) mx = v
        }
        val padv = (mx - mn) * 0.08 + 50.0
        val y0 = mn - padv
        val y1 = mx + padv
        fun ox(j: Int): Float = j.toFloat() / (len - 1) * w
        fun oy(v: Double): Float = (h - ((v - y0) / (y1 - y0)) * h).toFloat()
        paint.textSize = 11.sp.toPx()
        val pre = Math.round(0.30 * FS).toInt()
        for (t in doubleArrayOf(-0.2, 0.0, 0.2, 0.4)) {
            val x = ox(pre + Math.round(t * FS).toInt())
            drawLine(if (t == 0.0) Color(0xFF2B4054) else Color(0xFF14202C), Offset(x, 0f), Offset(x, h), 1f)
            val txt = (if (t > 0) "+" else "") + String.format(Locale.US, "%.1f", t) + " s"
            drawContext.canvas.nativeCanvas.drawText(txt, x + 4.dp.toPx(), h - 6.dp.toPx(), paint)
        }
        drawLine(Color(0xFF14202C), Offset(0f, oy(0.0)), Offset(w, oy(0.0)), 1f)
        for (pass in 0..1) {
            for (k in o.waves.indices) {
                if (o.out[k] != (pass == 1)) continue
                val path = Path()
                val wv = o.waves[k]
                for (j in 0 until len) {
                    val x = ox(j)
                    val y = oy(wv[j])
                    if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, if (pass == 1) RED.copy(alpha = 0.9f) else GREEN.copy(alpha = 0.28f), style = Stroke(width = if (pass == 1) 3f else 2.5f))
            }
        }
        val tp = Path()
        for (j in 0 until len) {
            val x = ox(j)
            val y = oy(o.tmpl[j])
            if (j == 0) tp.moveTo(x, y) else tp.lineTo(x, y)
        }
        drawPath(tp, Color(0xFFF1F5F9), style = Stroke(width = 6f))
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun TachoCard(u: UiState) {
    Card2 {
        Text(tr("VERLAUF DER ABSTÄNDE (Tachogramm: jeder Punkt = ein Herzschlag)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        TachoCanvas(Modifier.fillMaxWidth().height(300.dp).padding(top = 6.dp))
        Text(tr("Links in Millisekunden, rechts in Prozent vom Durchschnitt. Gelbe gestrichelte Linie = Durchschnitt, grünes Band = Durchschnitt ±20 %. Rote Punkte liegen außerhalb des Bands oder sind Pausen ab 2 s. Der Maßstab passt sich den letzten 60 Schlägen an, damit die Schwankungen groß zu sehen sind. Ein kurzer Abstand mit langem danach ist ein vorzeitiger Schlag."),
            color = MUT, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
fun TachoCanvas(modifier: Modifier) {
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = 0xFF8FA2B4.toInt()
        }
    }
    Canvas(modifier.background(Color(0xFF05080B))) {
        Ekg.tick.value
        val w = size.width
        val h = size.height
        val ms = Ekg.rr.takeLast(60).map { it.ms }
        if (ms.size < 2) {
            paint.textSize = 12.sp.toPx()
            drawContext.canvas.nativeCanvas.drawText(tr("noch zu wenige Schläge"), 12.dp.toPx(), h / 2f, paint)
            return@Canvas
        }
        val mean = avg(ms)
        // Maßstab: an die Daten anpassen (mindestens 300 ms Spanne, damit Schwankungen gross erscheinen)
        var lo = (ms.minOrNull() ?: mean)
        var hi = (ms.maxOrNull() ?: mean)
        lo = min(lo, mean * 0.8)
        hi = max(hi, mean * 1.2)
        var span = hi - lo
        if (span < 300.0) {
            val m = (hi + lo) / 2.0
            lo = m - 150.0
            hi = m + 150.0
            span = 300.0
        }
        val padv = span * 0.08
        lo -= padv
        hi += padv
        val leftM = 52.dp.toPx()
        val rightM = 52.dp.toPx()
        val topM = 8.dp.toPx()
        val botM = 8.dp.toPx()
        fun ty(v: Double): Float = (topM + (1.0 - (v - lo) / (hi - lo)) * (h - topM - botM)).toFloat()
        fun tx(i: Int): Float = leftM + i.toFloat() / (ms.size - 1) * (w - leftM - rightM)
        // Band Durchschnitt +-20 %
        drawRect(GREEN.copy(alpha = 0.10f), Offset(leftM, ty(mean * 1.2)), Size(w - leftM - rightM, ty(mean * 0.8) - ty(mean * 1.2)))
        // Hilfslinien: links ms, rechts % vom Durchschnitt
        val rawSpan = hi - lo
        val step = if (rawSpan <= 350.0) 50.0 else if (rawSpan <= 700.0) 100.0 else if (rawSpan <= 1400.0) 200.0 else 400.0
        paint.textSize = 11.sp.toPx()
        var g = Math.ceil(lo / step) * step
        while (g <= hi) {
            val y = ty(g)
            drawLine(Color(0xFF1D2C3C), Offset(leftM, y), Offset(w - rightM, y), 1f)
            paint.textAlign = android.graphics.Paint.Align.RIGHT
            paint.color = 0xFF8FA2B4.toInt()
            drawContext.canvas.nativeCanvas.drawText(f0(g) + " ms", leftM - 6.dp.toPx(), y + 4.dp.toPx(), paint)
            val pc = (g - mean) / mean * 100.0
            paint.textAlign = android.graphics.Paint.Align.LEFT
            drawContext.canvas.nativeCanvas.drawText((if (pc >= 0) "+" else "") + f0(pc) + " %", w - rightM + 6.dp.toPx(), y + 4.dp.toPx(), paint)
            g += step
        }
        // Durchschnittslinie (gestrichelt, gelb) mit Beschriftung
        val ym = ty(mean)
        drawLine(
            AMBER, Offset(leftM, ym), Offset(w - rightM, ym), 3f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
        )
        paint.textAlign = android.graphics.Paint.Align.LEFT
        paint.color = AMBER.toArgb()
        paint.isFakeBoldText = true
        drawContext.canvas.nativeCanvas.drawText("Ø " + f0(mean) + " ms = 0 %", leftM + 6.dp.toPx(), ym - 6.dp.toPx(), paint)
        paint.isFakeBoldText = false
        // Verlauf
        val path = Path()
        for (i in ms.indices) {
            val x = tx(i)
            val y = ty(ms[i])
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, GREEN, style = Stroke(width = 3f))
        paint.textAlign = android.graphics.Paint.Align.CENTER
        for (i in ms.indices) {
            val m = ms[i]
            val out = abs(m - mean) > 0.2 * mean || m >= 2000
            drawCircle(if (out) RED else GREEN, 4.5.dp.toPx(), Offset(tx(i), ty(m)))
            if (out || i == ms.size - 1) {
                paint.color = (if (out) RED else Color(0xFFCBD5E1)).toArgb()
                val pc = (m - mean) / mean * 100.0
                val label = f0(m) + " (" + (if (pc >= 0) "+" else "") + f0(pc) + " %)"
                val lx = min(w - rightM - 30.dp.toPx(), max(leftM + 30.dp.toPx(), tx(i)))
                val ly = if (m >= mean) max(topM + 12.dp.toPx(), ty(m) - 9.dp.toPx()) else min(h - 2.dp.toPx(), ty(m) + 18.dp.toPx())
                drawContext.canvas.nativeCanvas.drawText(label, lx, ly, paint)
            }
        }
        paint.color = 0xFF8FA2B4.toInt()
        paint.textAlign = android.graphics.Paint.Align.LEFT
    }
}

@Composable
fun EcgCanvas(modifier: Modifier) {
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
        }
    }
    val viewEnd = EcgView.end.value                      // Zustand lesen: Anzeige aendert sich beim Wischen
    val clockFmt = remember { java.text.SimpleDateFormat("HH:mm:ss", Locale.GERMANY) }
    Box(modifier.background(Color(0xFF05080B))) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                // Wischen nach rechts = zurueck in die Vergangenheit, nach links = wieder vor
                detectHorizontalDragGestures { _, dragAmount ->
                    EcgView.drag((dragAmount / size.width * 8 * FS).toLong(), 8L * FS)
                }
            }
        ) {
            Ekg.tick.value                               // Zustand lesen: bei jedem Takt neu zeichnen
            val w = size.width
            val h = size.height
            if (!Ekg.haveData) return@Canvas
            val show = 8 * FS
            val endSeq = if (viewEnd < 0) Ekg.head else maxOf(minOf(viewEnd, Ekg.head), Ekg.first + show)
            val n = min(endSeq - Ekg.first, show.toLong()).toInt()
            if (n < 2) return@Canvas
            val off = endSeq - n
            var mn = Int.MAX_VALUE
            var mx = Int.MIN_VALUE
            for (k in 0 until n) {
                val v = Ekg.sample(off + k)
                if (v < mn) mn = v
                if (v > mx) mx = v
            }
            var lo = mn.toFloat()
            var hi = mx.toFloat()
            if (hi - lo < 500f) {
                val m = (hi + lo) / 2f
                lo = m - 250f
                hi = m + 250f
            }
            val pad = (hi - lo) * 0.12f
            val y0 = lo - pad
            val y1 = hi + pad
            fun px(seq: Long): Float = w - ((endSeq - 1 - seq).toFloat() / show) * w
            val topM = 46.sp.toPx()                       // oben Platz fuer zwei Zeilen Abstaende (die Ueberschrift steht ueber dem Feld)
            val botM = 20.sp.toPx()                       // unten Platz fuer die Uhrzeit
            fun py(v: Float): Float = (h - botM) - ((v - y0) / (y1 - y0)) * (h - botM - topM)
            // Raster: jede Sekunde senkrecht
            for (i in 0..8) {
                val x = w - (i * FS.toFloat() / show) * w
                drawLine(Color(0xFF14202C), Offset(x, 0f), Offset(x, h - botM), 1f)
            }
            // Gestoerte Sekunden schraffieren
            val s0 = (off / FS)
            val s1 = ((endSeq - 1) / FS)
            var sc = s0
            while (sc <= s1) {
                if (Ekg.sq[sc] == 2) {
                    val xa = px(maxOf(sc * FS, off))
                    val xb = px(minOf((sc + 1) * FS, endSeq - 1))
                    drawLine(Color(0x22FBBF24), Offset(xa, 0f), Offset(xa, h - botM), maxOf(xb - xa, 1f))
                }
                sc++
            }
            // Kurve
            val path = Path()
            for (k in 0 until n) {
                val x = px(off + k)
                val y = py(Ekg.sample(off + k).toFloat())
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, GREEN, style = Stroke(width = 3f))
            // Schlagmarken und Abstaende
            val bs = Ekg.beats.filter { it >= off && it < endSeq }
            for (b in bs) {
                val bq = Ekg.snapBeat(b)                          // Marke sitzt auf der R-Spitze, nicht auf der erkannten Stelle
                val x = px(bq)
                drawLine(RED.copy(alpha = 0.65f), Offset(x, 0f), Offset(x, h - botM), 2f)
                drawCircle(RED, 7f, Offset(x, py(Ekg.sample(bq).toFloat())))
            }
            val medv = if (Ekg.rr.size >= 3) median(Ekg.rr.takeLast(20).map { it.ms }) else 0.0
            paint.textSize = 12.sp.toPx()
            for (k in 1 until bs.size) {
                val ms = ((bs[k] - bs[k - 1]) * 1000.0 / FS)
                val xa = px(bs[k - 1])
                val xb = px(bs[k])
                val c = if (ms >= 2000) RED else if (medv > 0 && ms < 0.85 * medv) Color(0xFFFB923C)
                else if (medv > 0 && ms > 1.15 * medv) Color(0xFFFDE047) else Color(0xFF9FB4C7)
                paint.color = c.toArgb()
                val ty = (17 + (k % 2) * 17).sp.toPx()          // abwechselnd obere und untere Zeile: kein Ueberlappen
                drawContext.canvas.nativeCanvas.drawText(f0(ms), (xa + xb) / 2f, ty, paint)
                drawLine(c, Offset(xa, ty + 4.sp.toPx()), Offset(xb, ty + 4.sp.toPx()), 2f)
            }
            // Uhrzeit unter der Kurve: alle 2 s, aus der Handyuhr zurueckgerechnet
            paint.textSize = 11.sp.toPx()
            paint.color = Color(0xFF9FB4C7).toArgb()
            var ts = ((off / (2 * FS)) + 1) * (2 * FS)
            while (ts < endSeq) {
                val x = px(ts)
                if (x > 28.dp.toPx() && x < w - 28.dp.toPx()) {
                    val t = Ekg.lastEcgMs - (Ekg.head - ts) * 1000L / FS
                    drawLine(Color(0xFF3B4A5A), Offset(x, h - botM), Offset(x, h - botM + 5.dp.toPx()), 2f)
                    drawContext.canvas.nativeCanvas.drawText(clockFmt.format(java.util.Date(t)), x, h - 4.sp.toPx(), paint)
                }
                ts += 2 * FS
            }
        }
    }
}
