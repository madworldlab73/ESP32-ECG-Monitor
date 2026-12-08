package de.madworld.ekg
import org.junit.Test
class TrTest {
    @Test fun t() {
        val ms = List(30) { if (it % 2 == 0) 400.0 else 900.0 } + List(5){ 500.0 }
        val a = analyze(ms, 12)!!
        val v = judge(a, true)
        Lang.code.value = "en"
        val sb = StringBuilder()
        for (r in v.reasons) sb.append(r.t).append("\n  -> ").append(tr(r.t)).append("\n")
        val joined = v.reasons.filter { it.l == 2 }.joinToString("; ") { it.t }
        sb.append("JOINED: ").append(tr(joined)).append("\n")
        sb.append(tr("Noch zu wenige gültige Schläge: 3 akzeptiert (mindestens 5 nötig). Erkannt: 4, nicht gewertet: 1 am Rand des Zeitfensters, 0 in gestörten Sekunden.")).append("\n")
        java.io.File("C:/Users/empty/AppData/Local/Temp/claude/694fbbe2bce21a9b/ce17e75b-5dbf-43ad-8dc3-c3b80eb137b6/scratchpad/tr.txt").writeText(sb.toString())
    }
}
