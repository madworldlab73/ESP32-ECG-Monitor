// MadWorld EKG (Android) - Karte "Kontext": Vorschlag fuer Ort und Aktivitaet, Bestaetigen / Korrigieren / Eigene Bezeichnung, Trefferquote.
// Logik siehe SituationEngine.kt und SituationLogic.kt. Vorschlaege sind Schaetzungen, keine Diagnose, kein Medizinprodukt.
package de.madworld.ekg

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SituationCard(onEnable: () -> Unit) {
    Situation.rev.value                                  // lesen: bei jeder Aenderung neu zeichnen
    val c = LocalContext.current
    val on = Situation.on.value
    var showAsk by remember { mutableStateOf(false) }
    var showCorrect by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val v = Situation.view(now)

    Card2 {
        Text(tr("KONTEXT (Schätzung, Ort und Aktivität)"), color = Color(0xFF8FB4D4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { if (on) Situation.setOn(c, false) else showAsk = true },
                colors = ButtonDefaults.buttonColors(containerColor = if (on) Color(0xFF15803D) else Color(0xFF991B1B), contentColor = Color.White),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) { Text(tr("Kontext-Erkennung") + ": " + (if (on) tr("AN") else tr("AUS")), fontWeight = FontWeight.Bold) }
        }
        if (!on) {
            Text(
                "Aus. Die App kann aus WLAN, Bluetooth-Umgebung, GPS und Handy-Bewegung vorschlagen, wo du bist und was das Handy zeigt, und lernt aus deinen Bestätigungen. Zum Einschalten werden Berechtigungen (Standort, Bluetooth-Suche, Aktivitätserkennung) angefragt.",
                color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            val ok = v.place != Ort.UNKNOWN
            Text("Ort: " + v.place, color = if (ok) TXT else MUT, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Text(unsure(v.placePct, v.place), color = MUT, fontSize = 12.sp)
            val oka = v.act != Akt.UNKNOWN
            Text("Aktivität: " + v.act, color = if (oka) TXT else MUT, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text(unsure(v.actPct, v.act), color = MUT, fontSize = 12.sp)
            if (v.place == Ort.VEHICLE) Text("Die Art des Fahrzeugs (Auto, Bus, Zug) wird nicht geschätzt.", color = MUT, fontSize = 11.sp)
            val srcs = if (v.user) "vom Nutzer bestätigt" else if (v.src.isEmpty()) "keine" else v.src.split('+').joinToString("; ")
            Text("Quellen: $srcs", color = MUT, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            val miss = Situation.missing(c)
            if (miss.isNotEmpty()) Text("Fehlt: " + miss.joinToString("; "), color = AMBER, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            if (Situation.msg.isNotEmpty()) Text(Situation.msg, color = AMBER, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { Situation.confirm() }) { Text(tr("Bestätigen"), color = AMBER) }
                TextButton(onClick = { showCorrect = true }) { Text(tr("Korrigieren"), color = AMBER) }
                TextButton(onClick = { showCustom = true }) { Text(tr("Eigene Bezeichnung"), color = AMBER) }
            }
            Text(Situation.stats.text(), color = MUT, fontSize = 12.sp)
            Text("Lernbeispiele: " + Situation.examples.size + " · Kontextwerte in der Zeitleiste: " + Situation.log.items.size, color = MUT, fontSize = 12.sp)
            TextButton(onClick = { Situation.exportCsv() }) { Text(tr("Kontext-Verlauf als Datei speichern"), color = AMBER) }
        }
        Text(
            "Vorschläge sind Schätzungen aus Handy-Sensoren und deinen Bestätigungen, keine Diagnose, kein Medizinprodukt. Der Kontext sagt nichts über die Qualität des EKG-Signals; die wird getrennt aus dem Signal selbst bestimmt. GPS-Bewegung heißt nicht körperliche Anstrengung. WLAN-Scan und GPS laufen nur bei sichtbarer App.",
            color = MUT, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)
        )
    }

    if (showAsk) {
        AlertDialog(
            onDismissRequest = { showAsk = false },
            title = { Text(tr("Kontext-Erkennung einschalten?")) },
            text = {
                Text(tr("Die App fragt: Standort (WLAN-Scan und grobes GPS, nur bei sichtbarer App), Bluetooth-Suche (kurze Fenster für die Umgebung, Adressen nur als Hash) und Aktivitätserkennung (Schrittzähler). Es wird kein Hintergrund-Standort genutzt und nichts hochgeladen; alles bleibt auf dem Handy. Lehnst du etwas ab, arbeitet die Erkennung mit dem Rest."), fontSize = 13.sp)
            },
            confirmButton = { TextButton(onClick = { showAsk = false; onEnable() }) { Text(tr("Berechtigungen anfragen und einschalten")) } },
            dismissButton = { TextButton(onClick = { showAsk = false }) { Text(tr("Abbrechen")) } }
        )
    }

    if (showCorrect) {
        var selP by remember { mutableStateOf(v.place) }
        var selA by remember { mutableStateOf(v.act) }
        AlertDialog(
            onDismissRequest = { showCorrect = false },
            title = { Text(tr("Korrigieren")) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(tr("Ort"), fontWeight = FontWeight.Bold)
                    for (p in Situation.allPlaces()) Choice(p, selP == p) { selP = p }
                    Text(tr("Aktivität"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    for (a in Akt.standard) Choice(a, selA == a) { selA = a }
                }
            },
            confirmButton = { TextButton(onClick = { showCorrect = false; Situation.correct(selP, selA) }) { Text(tr("Übernehmen")) } },
            dismissButton = { TextButton(onClick = { showCorrect = false }) { Text(tr("Abbrechen")) } }
        )
    }

    if (showCustom) {
        var nameP by remember { mutableStateOf("") }
        var nameA by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCustom = false },
            title = { Text(tr("Eigene Bezeichnung")) },
            text = {
                Column {
                    Text(tr("Eigener Ort (leer = Ort aus dem Vorschlag behalten)"), fontSize = 12.sp)
                    OutlinedTextField(value = nameP, onValueChange = { nameP = it.take(40) }, singleLine = true)
                    Text(tr("Eigene Aktivität (leer = Aktivität aus dem Vorschlag behalten)"), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    OutlinedTextField(value = nameA, onValueChange = { nameA = it.take(40) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showCustom = false
                    val p = Situation.addCustomPlace(nameP)
                    val a = nameA.replace('\n', ' ').replace('[', '(').replace(']', ')').trim().take(40)
                    if (p.isNotEmpty() || a.isNotEmpty()) Situation.correct(if (p.isNotEmpty()) p else v.place, if (a.isNotEmpty()) a else v.act)
                }) { Text(tr("Übernehmen")) }
            },
            dismissButton = { TextButton(onClick = { showCustom = false }) { Text(tr("Abbrechen")) } }
        )
    }
}

@Composable
private fun Choice(label: String, sel: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.RadioButton(selected = sel, onClick = onClick)
        Text(label, fontSize = 14.sp)
    }
}

/** Unsicherheit in Worten und Prozent. Unbekannt hat keine Sicherheit. */
private fun unsure(pct: Int, label: String): String =
    if (label == Ort.UNKNOWN) "Unbekannt: zu wenig oder zu unsichere Hinweise"
    else "Sicherheit: " + Ctx.words(pct / 100.0) + " (" + pct + " %)"
