// MadWorld EKG (Android) - Karte "Temperatur": aktuelle Temperatur gross, Minimum/Maximum seit Geraetestart und EINE Verlaufsgrafik
// mit nichtlinearer Zeitachse (V41: rechts fein, letzte 10 Minuten, nach links immer groeber bis 7 Tage; Abschnittsgrenzen gepunktet und beschriftet;
// mindestens 0,5 Grad Spanne; Luecken unterbrechen die Linie; rechts = jetzt). Daten und Paketformat siehe Temp.kt, Rechnung in TempLogic.kt.
package de.madworld.ekg

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Temperatur in 1/100 Grad als Text mit 2 Nachkommastellen (Komma ausser bei Englisch). */
fun tfmt(v: Int): String {
    val s = String.format(Locale.US, "%.2f", v / 100.0)
    return if (Lang.code.value == "en") s else s.replace('.', ',')
}

private fun tfmt1(v: Double): String {
    val s = String.format(Locale.US, "%.1f", v / 100.0)
    return if (Lang.code.value == "en") s else s.replace('.', ',')
}

@Composable
fun TempCard(connected: Boolean) {
    TempData.ver.value                                   // lesen: bei jeder neuen Meldung neu zeichnen
    val c = TempData.cur
    val h = TempData.hist
    Card2 {
        Text(tr("TEMPERATUR (Sensor am Gerät)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        if (c == null && h == null) {
            Text(
                if (connected) "Das Gerät meldet noch keine Temperatur (Sketch älter als V40?)." else "Nicht verbunden.",
                color = MUT, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
            )
        } else if (c != null && !c.present) {
            Text("Kein Temperatursensor gefunden (AS6221: SDA D25, SCL D26, 3V3, GND prüfen)", color = AMBER, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        } else if (c != null && !c.valid) {
            Text("Temperatursensor gefunden, aber noch kein gültiger Messwert.", color = AMBER, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        } else if (c != null) {
            if (c.implausible) Text(
                tr("Messwert über 43 Grad: kann keine Körpertemperatur sein, wird nicht im Verlauf gespeichert."),
                color = AMBER, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp)
            )
            Text(tfmt(c.c) + " °C", color = TXT, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            Text(
                tr("Minimum") + " " + tfmt(c.mn) + " · " + tr("Maximum") + " " + tfmt(c.mx) + " " + tr("seit dem Gerätestart") +
                    " · " + tr("Sensor I²C") + " 0x" + Integer.toHexString(c.addr).uppercase(),
                color = MUT, fontSize = 12.sp
            )
        }
        if (c != null || h != null) {
            TempChart()
            Text(
                tr("Zeitachse nicht linear: rechts fein (letzte Minuten), nach links immer gröber bis 7 Tage."),
                color = MUT, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (TempData.has.value) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { TempData.requestHistory() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8), contentColor = Color.White),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) { Text("Verlauf neu laden", fontWeight = FontWeight.Bold) }
        }
        Text(
            "Hauttemperatur an der Messstelle, keine Fiebermessung, kein Medizinprodukt; Verlauf liegt nur im Arbeitsspeicher des Geräts, nach Neustart beginnt er neu.",
            color = MUT, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/** Abschnittsgrenzen: Einheiten von rechts (31, 51, 61, 79, 97, 105, 113 von 113) und Beschriftung. */
private val CUT_UNITS = intArrayOf(31, 51, 61, 79, 97, 105, 113)
private val CUT_LABEL = arrayOf("10 min", "30 min", "1 h", "6 h", "1 Tag", "3 Tage", "7 Tage")

/** Verlauf ueber die ganze Breite mit nichtlinearer Zeitachse, rechts = jetzt. Das Alter des laufenden Platzes wird beim Zeichnen um die seit dem Empfang vergangene Zeit erhoeht. */
@Composable
private fun TempChart() {
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = 0xFF8FA2B4.toInt()
        }
    }
    Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(150.dp).background(Color(0xFF05080B))) {
        TempData.ver.value
        val w = size.width
        val hh = size.height
        val x0 = 44.dp.toPx()
        val x1 = w - 10.dp.toPx()
        val y0 = 14.dp.toPx()
        val y1 = hh - 36.dp.toPx()
        paint.textSize = 11.sp.toPx()
        val nc = drawContext.canvas.nativeCanvas
        val hist = TempData.hist
        if (hist == null) {
            paint.textAlign = android.graphics.Paint.Align.LEFT
            nc.drawText(tr("noch keine Daten"), x0 + 6.dp.toPx(), hh / 2f, paint)
            return@Canvas
        }
        val nw = (x1 - x0).toInt().coerceIn(120, 600)            // Spaltenzahl = Breite in Bildpunkten
        val extra = ((System.currentTimeMillis() - TempData.histAt) / 1000L).toInt().coerceAtLeast(0)
        val v = TempAxis.columns(hist, nw, extra)
        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE
        for (x in v) if (x != TempAxis.NONE) {
            if (x < lo) lo = x.toDouble()
            if (x > hi) hi = x.toDouble()
        }
        val have = lo <= hi
        if (have && hi - lo < 50.0) {                   // mindestens 0,5 Grad Spanne
            val m = (hi + lo) / 2.0
            lo = m - 25.0
            hi = m + 25.0
        }
        val axis = Color(0xFF1D2C3A)
        drawLine(axis, Offset(x0, y0), Offset(x0, y1), 1f)
        drawLine(axis, Offset(x0, y1), Offset(x1, y1), 1f)
        // Abschnittsgrenzen gepunktet, Beschriftung in zwei Reihen (sonst ueberlappen die Tage)
        val dots = PathEffect.dashPathEffect(floatArrayOf(3f, 5f))
        for (i in CUT_UNITS.indices) {
            val gx = x1 - CUT_UNITS[i] / 113f * (x1 - x0)
            drawLine(axis, Offset(gx, y0), Offset(gx, y1), 1f, pathEffect = dots)
            paint.textAlign = android.graphics.Paint.Align.CENTER
            nc.drawText(tr(CUT_LABEL[i]), gx, y1 + (14 + 14 * (i % 2)).dp.toPx(), paint)
        }
        if (!have) {
            paint.textAlign = android.graphics.Paint.Align.LEFT
            nc.drawText(tr("keine Messwerte in diesem Zeitraum"), x0 + 6.dp.toPx(), (y0 + y1) / 2f, paint)
            return@Canvas
        }
        fun yy(x: Double): Float = (y1 - (x - lo) / (hi - lo) * (y1 - y0)).toFloat()
        paint.textAlign = android.graphics.Paint.Align.RIGHT
        nc.drawText(tfmt1(hi), x0 - 4.dp.toPx(), y0 + 8.dp.toPx(), paint)
        nc.drawText(tfmt1(lo), x0 - 4.dp.toPx(), y1, paint)
        val step = (x1 - x0) / nw
        val path = Path()
        var pen = false
        for (j in 0 until nw) {
            if (v[j] == TempAxis.NONE) { pen = false; continue }
            val px = x0 + (j + 0.5f) * step
            val py = yy(v[j].toDouble())
            if (pen) path.lineTo(px, py) else path.moveTo(px, py)
            pen = true
        }
        drawPath(path, Color(0xFF3DDC97), style = Stroke(width = 3f))
        // einzelne Messpunkte ohne Nachbarn (Linie sieht dort nichts) als Punkt zeigen
        for (j in 0 until nw) {
            if (v[j] != TempAxis.NONE && (j == 0 || v[j - 1] == TempAxis.NONE) && (j == nw - 1 || v[j + 1] == TempAxis.NONE))
                drawCircle(Color(0xFF3DDC97), 2.5f, Offset(x0 + (j + 0.5f) * step, yy(v[j].toDouble())))
        }
        paint.textAlign = android.graphics.Paint.Align.RIGHT
        nc.drawText(tr("jetzt"), x1, y0 - 3.dp.toPx(), paint)
    }
}
