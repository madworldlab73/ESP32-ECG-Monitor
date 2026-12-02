// MadWorld EKG (Android) - Karte "Bewegung gegen EKG".
// Ganz oben die EKG-Lichtschiene (gruen = in Ordnung, gelb = Signal fraglich, orange = Rhythmus-Befund, rot = Stoerung),
// darunter ein gemeinsamer Graph: Puls (vorne, dick, nach Zustand eingefaerbt), Beschleunigung, Drehung; unten das Band Bewegung.
package de.madworld.ekg

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Zustand eines Zeitabschnitts: -1 keine Elektroden-Messung, 0 in Ordnung, 1 Signal fraglich, 2 Rhythmus-Befund, 3 Stoerung. */
private fun stateColor(st: Int): Color = when (st) {
    0 -> Color(0xFF22C55E)
    1 -> Color(0xFFFACC15)
    2 -> Color(0xFFFB923C)
    3 -> Color(0xFFEF4444)
    else -> Color(0xFF4B5563)
}

/** Spaltenweise Zusammenfassung des gewaehlten Zeitfensters (je Spalte Maximum bzw. Mittelwert). */
private class Cols(val n: Int, val t0: Long, val t1: Long) {
    val acc = FloatArray(n) { Float.NaN }
    val gyro = FloatArray(n) { Float.NaN }
    val hr = FloatArray(n) { Float.NaN }
    val lvl = IntArray(n) { -1 }
    val flags = IntArray(n)
    val has = BooleanArray(n)

    fun state(k: Int): Int {
        if (!has[k]) return -2
        val f = flags[k]
        if (f and MotionBin.F_ELEC == 0) return -1
        return if (f and MotionBin.F_PROBLEM != 0) 3 else if (f and MotionBin.F_RHYTHM != 0) 2 else if (f and MotionBin.F_DOUBT != 0) 1 else 0
    }
}

private fun buildCols(h: MotionHist, windowMs: Long): Cols {
    val secs = (windowMs / 1000).toInt()
    val n = if (secs < 300) secs else 300            // 2 min: eine Spalte je Sekunde, so entstehen keine Luecken
    val t1 = if (h.bins.isEmpty()) System.currentTimeMillis() else h.bins.last().t
    val c = Cols(n, t1 - windowMs, t1)
    val hrSum = FloatArray(n)
    val hrN = IntArray(n)
    for (i in h.firstIndexFrom(c.t0) until h.bins.size) {
        val b = h.bins[i]
        val k = (((b.t - c.t0).toDouble() / windowMs) * (n - 1)).toInt().coerceIn(0, n - 1)
        c.has[k] = true
        if (c.acc[k].isNaN() || b.acc > c.acc[k]) c.acc[k] = b.acc
        if (!b.gyro.isNaN() && (c.gyro[k].isNaN() || b.gyro > c.gyro[k])) c.gyro[k] = b.gyro
        if (b.hr > 0f) { hrSum[k] += b.hr; hrN[k]++ }
        if (b.lvl > c.lvl[k]) c.lvl[k] = b.lvl
        c.flags[k] = c.flags[k] or b.flags
    }
    for (k in 0 until n) if (hrN[k] > 0) c.hr[k] = hrSum[k] / hrN[k]
    return c
}

private fun DrawScope.shade(c: Cols) {
    val cw = size.width / c.n
    for (k in 0 until c.n) {
        val st = c.state(k)
        if (st == 3) drawRect(Color(0x40EF4444), Offset(k * cw, 0f), Size(cw + 1f, size.height))
        else if (st == 2) drawRect(Color(0x33FB923C), Offset(k * cw, 0f), Size(cw + 1f, size.height))
    }
}

/** Linie durch die Spalten. Einzelne Punkte werden als Punkt gezeichnet. colorOf: Farbe je Spalte (sonst color). */
private fun DrawScope.line(c: Cols, v: FloatArray, lo: Float, hi: Float, color: Color, width: Float, colorOf: ((Int) -> Color)? = null) {
    val cw = size.width / c.n
    fun px(k: Int) = k * cw + cw / 2
    fun py(x: Float) = size.height - ((x - lo) / (hi - lo)).coerceIn(0f, 1f) * (size.height - 8f) - 4f
    for (k in 0 until c.n) {
        val x = v[k]
        if (x.isNaN()) continue
        val col = colorOf?.invoke(k) ?: color
        val prev = if (k > 0) v[k - 1] else Float.NaN
        if (!prev.isNaN()) drawLine(col, Offset(px(k - 1), py(prev)), Offset(px(k), py(x)), strokeWidth = width, cap = StrokeCap.Round)
        else drawCircle(col, width * 0.9f, Offset(px(k), py(x)))
    }
}

@Composable
private fun PanelTitle(t: String) {
    Text(t, color = MUT, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

@Composable
fun MotionCard() {
    var win by remember { mutableStateOf(0) }
    val wins = listOf(2 to "2 min", 10 to "10 min", 60 to "1 h", 360 to "6 h")
    val rev = Ekg.motionRev.value                         // neu zeichnen, wenn ein neuer Punkt dazukommt
    val windowMs = wins[win].first * 60_000L
    val c = buildCols(Ekg.mhist, windowMs)
    val df = SimpleDateFormat(if (windowMs >= 3_600_000L) "HH:mm" else "HH:mm:ss", Locale.GERMANY)
    Card2 {
        Text(tr("EKG-ZUSTAND UND BEWEGUNG (Handy-Sensoren)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((i, w) in wins.withIndex()) {
                TextButton(onClick = { win = i }) {
                    Text(w.second, color = if (i == win) GREEN else MUT, fontWeight = if (i == win) FontWeight.ExtraBold else FontWeight.Normal)
                }
            }
        }
        if (Ekg.mhist.bins.size < 3) {
            Text(tr("Noch keine Sensordaten. Die App sammelt, solange sie läuft."), color = MUT, fontSize = 12.sp)
        } else {
            // 2) Gemeinsamer Graph: Puls vorne, dahinter Beschleunigung und Drehung
            var hmin = 1000f
            var hmax = 0f
            for (x in c.hr) if (!x.isNaN()) { if (x < hmin) hmin = x; if (x > hmax) hmax = x }
            if (hmax < hmin) { hmin = 50f; hmax = 100f }
            if (hmax - hmin < 20f) { val m = (hmax + hmin) / 2; hmin = m - 10f; hmax = m + 10f }
            var amax = 0.2f
            for (x in c.acc) if (!x.isNaN() && x > amax) amax = x
            var gmax = 60f
            var haveGyro = false
            for (x in c.gyro) if (!x.isNaN()) { haveGyro = true; if (x > gmax) gmax = x }
            PanelTitle("PULS (Herzfrequenz, Schläge pro Minute) · Farbe wie die Lichtschiene")
            Row {
                Text(tr("● Beschleunigung (B)"), color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(tr("   ● Drehung"), color = if (haveGyro) Color(0xFFC084FC) else MUT, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Canvas(Modifier.fillMaxWidth().height(250.dp).background(Color(0xFF05080B))) {
                    shade(c)
                    line(c, c.acc, 0f, amax, Color(0xFF38BDF8), 2f)                       // hinten
                    if (haveGyro) line(c, c.gyro, 0f, gmax, Color(0xFFC084FC), 2f)
                    line(c, c.hr, hmin, hmax, Color(0xFF22C55E), 6f) { k -> stateColor(c.state(k)) }  // Puls ganz vorne, dick
                }
                Text(hmax.toInt().toString(), color = Color(0xFF86EFAC), fontSize = 10.sp, modifier = Modifier.align(Alignment.TopStart).padding(start = 3.dp, top = 1.dp))
                Text(hmin.toInt().toString(), color = Color(0xFF86EFAC), fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 3.dp, bottom = 1.dp))
            }
            Text(
                "Skalen: Puls " + hmin.toInt() + " bis " + hmax.toInt() + " /min · B 0 bis " + String.format(Locale.GERMANY, "%.2f", amax) +
                    " g" + (if (haveGyro) " · Drehung 0 bis " + gmax.toInt() + " °/s" else " · kein Drehsensor"),
                color = MUT, fontSize = 10.sp
            )

            // Lichtschiene und Bewegung buendig unter dem Graphen (gleiche Breite, gleiche Zeitachse)
            Box(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                Canvas(Modifier.fillMaxWidth().height(22.dp).background(Color(0xFF05080B))) {
                    val cw = size.width / c.n
                    for (k in 0 until c.n) {
                        val st = c.state(k)
                        if (st == -2) continue
                        drawRect(stateColor(st), Offset(k * cw, 0f), Size(cw + 1f, size.height))
                    }
                }
                Text(tr("EKG-Lichtschiene"), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
            }
            Box(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Canvas(Modifier.fillMaxWidth().height(22.dp).background(Color(0xFF05080B))) {
                    val cw = size.width / c.n
                    for (k in 0 until c.n) {
                        val col = when (c.lvl[k]) {
                            MotionLvl.STILL -> Color(0xFF374151)
                            MotionLvl.LIGHT -> Color(0xFF1D4ED8)
                            MotionLvl.MOVING -> Color(0xFFD97706)
                            MotionLvl.WALKING -> Color(0xFF16A34A)
                            else -> Color.Transparent
                        }
                        drawRect(col, Offset(k * cw, 0f), Size(cw + 1f, size.height))
                    }
                }
                Text(tr("Bewegung"), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(df.format(Date(c.t0)), color = MUT, fontSize = 10.sp)
                Text(df.format(Date(c.t1)), color = MUT, fontSize = 10.sp)
            }
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("■ in Ordnung"), color = Color(0xFF22C55E), fontSize = 11.sp, fontWeight = FontWeight.Bold, softWrap = false)
                Text(tr("■ fraglich"), color = Color(0xFFFACC15), fontSize = 11.sp, fontWeight = FontWeight.Bold, softWrap = false)
                Text(tr("■ Rhythmus"), color = Color(0xFFFB923C), fontSize = 11.sp, fontWeight = FontWeight.Bold, softWrap = false)
                Text(tr("■ Störung"), color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold, softWrap = false)
            }
            Text(tr("Lichtschiene grau = keine Elektroden-Messung. Bewegung: grau ruhig · blau leicht · gelb bewegt · grün Schrittmuster (Gehen)."), color = MUT, fontSize = 10.sp)
            Text(Ekg.mhist.stats(c.t0).text("Auswertung dieses Zeitfensters"), color = TXT, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            Text(Ekg.mhist.stats(0).text("Auswertung der gespeicherten Zeit (bis 24 h)"), color = TXT, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        if (rev < 0) Text("")                                  // nur damit rev gelesen wird
    }
}
