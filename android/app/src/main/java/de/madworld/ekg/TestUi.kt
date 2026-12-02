// MadWorld EKG (Android) - geheimes Testfeld: erfundene Fehler live einspielen und sehen, ob das System sie erkennt.
// Sichtbar nach 7-maligem Antippen von "QUELLE".
package de.madworld.ekg

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TestCard(u: UiState) {
    val rv = TestSource.rev.value            // liest den Zustand: bei jeder Aenderung neu zeichnen
    Card2 {
        if (rv < 0) Text("")
        Text(tr("TESTS (geheim): erfundene Fehler einspielen"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Die App spielt erfundene EKG-Daten mit einem bekannten Fehler live in die normale Auswertung ein und zeigt, ob das System ihn erkennt. " +
                "Das sind keine Messungen. Der echte Verlauf und die Bewegungsdaten werden dabei nicht verändert. Zum Starten zuerst Bluetooth trennen.",
            color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
        )
        if (TestSource.results.isNotEmpty()) {
            Text(tr("ERGEBNISSE DES DURCHLAUFS"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            for ((t, l) in TestSource.results) Text(t, color = if (l == 1) GREEN else RED, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        val s = TestSource.scenario
        if (TestSource.active && s != null) {
            val (vt, vl) = TestSource.verdict()
            if (TestSource.runAll) Text("Durchlauf: Szenario " + s.id + " von " + Scenarios.list.size + ". Handy nicht anfassen, die App spielt alle nacheinander ab.", color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text("LÄUFT: " + s.title + " seit " + TestSource.elapsed().toInt() + " s", color = Color(0xFFFDE68A), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Text("Fehler: " + s.what, color = TXT, fontSize = 12.sp)
            Text("Erwartet: " + s.expect, color = TXT, fontSize = 12.sp)
            val said = Ekg.detectionText()
            Text("System meldet: " + (if (said.isBlank()) "nichts" else said), color = TXT, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            Text(
                "Ergebnis: " + vt,
                color = when (vl) { 1 -> GREEN; 2 -> RED; else -> MUT }, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp)
            )
            TextButton(onClick = { TestSource.stop() }) { Text(tr("Test beenden"), color = AMBER) }
        } else {
            if (Ekg.msg.isNotEmpty()) Text(Ekg.msg, color = AMBER, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                for (sc in Scenarios.list) {
                    Row {
                        TextButton(onClick = {
                            val err = TestSource.start(sc)
                            Ekg.msg = err
                            Ekg.publish()
                        }) { Text(sc.id.toString() + "  " + tr(sc.title), color = GREEN) }
                    }
                }
            }
            TextButton(onClick = {
                val err = TestSource.startAll()
                Ekg.msg = err
                Ekg.publish()
            }) { Text(tr("ALLE 11 NACHEINANDER ABSPIELEN (ca. 12 min, Ergebnisliste)"), color = Color(0xFFC084FC), fontWeight = FontWeight.Bold) }
            Text(tr("Weitere Datenquellen (zum Beispiel aufgezeichnete Herzdaten aus Dateien) folgen: Import und Umrechnung auf das Format des Geräts."), color = MUT, fontSize = 11.sp)
        }
    }
}
