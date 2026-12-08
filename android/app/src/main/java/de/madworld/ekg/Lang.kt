// MadWorld EKG (Android) - Sprache der Oberflaeche.
// Alle Texte stehen im Quelltext auf Deutsch (auch die von der Auswertung erzeugten). Angezeigt wird immer ueber tr():
//  - tr("deutscher Text") sucht den Text in der Textdatenbank (Texts.kt, Texts2.kt; Schluessel = deutscher Text) und liefert die Sprache,
//  - Schluessel mit Platzhaltern {0}, {1} ... passen auf Texte mit Zahlen oder Namen ("Herzfrequenz sehr niedrig ({0}/min)"),
//  - mehrzeilige Texte werden zeilenweise uebersetzt,
//  - fehlt eine Uebersetzung, bleibt der deutsche Text stehen (nie ein Fehler).
// Die Logik der App (Erkennung, Alarmregeln, Tests) arbeitet immer mit den deutschen Originaltexten; uebersetzt wird erst beim Anzeigen.
// Neue Sprache: in langs eintragen und in der Textdatenbank je Eintrag ein Paar "Code" to "Text" ergaenzen.
package de.madworld.ekg

import android.content.Context
import androidx.compose.runtime.mutableStateOf

object Lang {
    val code = mutableStateOf("de")
    val langs = listOf("de" to "Deutsch", "en" to "English", "fr" to "Français", "es" to "Español")

    fun load(ctx: Context) {
        val c = ctx.getSharedPreferences("mwekg", Context.MODE_PRIVATE).getString("lang", "de") ?: "de"
        code.value = if (langs.any { it.first == c }) c else "de"
    }

    fun set(ctx: Context, c: String) {
        code.value = c
        ctx.getSharedPreferences("mwekg", Context.MODE_PRIVATE).edit().putString("lang", c).apply()
    }
}

/** Schluessel mit Platzhaltern, vorbereitet als regulaerer Ausdruck. */
private class Pat(val re: Regex, val key: String)

private object Tmpl {
    val pats: List<Pat> by lazy {
        val out = ArrayList<Pat>()
        val ph = Regex("""\{(\d+)\}""")
        for (k in Texts.all.keys) {
            if (!ph.containsMatchIn(k)) continue
            val sb = StringBuilder("^")
            var last = 0
            for (m in ph.findAll(k)) {
                sb.append(Regex.escape(k.substring(last, m.range.first)))
                sb.append("(.*?)")
                last = m.range.last + 1
            }
            sb.append(Regex.escape(k.substring(last)))
            sb.append("$")
            out.add(Pat(Regex(sb.toString(), RegexOption.DOT_MATCHES_ALL), k))
        }
        // laengere (spezifischere) Schluessel zuerst
        out.sortByDescending { it.key.length }
        out
    }
}

private fun lookup(de: String, c: String): String? = Texts.all[de]?.get(c)

/** Text in der gewaehlten Sprache. Liest den Zustand, damit sich die Oberflaeche beim Umstellen neu zeichnet. */
fun tr(de: String): String {
    val c = Lang.code.value
    if (c == "de" || de.isEmpty()) return de
    lookup(de, c)?.let { return it }
    // Vorspann/Nachspann aus Leerzeichen behalten
    val core = de.trim()
    if (core.isNotEmpty() && core != de) {
        lookup(core, c)?.let { return de.substring(0, de.indexOf(core)) + it + de.substring(de.indexOf(core) + core.length) }
    }
    if (de.contains('\n')) return de.split('\n').joinToString("\n") { tr(it) }
    // Zeit-/Datumsvorspann ("02.12. 03:22:52  Text" oder "03:23:13  Text")
    Rx.stamp.matchEntire(de)?.let { m -> return m.groupValues[1] + tr(m.groupValues[2]) }
    // Zusatz in eckigen Klammern am Ende ("Text [Handy ruhig]")
    Rx.bracket.matchEntire(de)?.let { m -> return tr(m.groupValues[1]) + " [" + tr(m.groupValues[2]) + "]" }
    // Vorspann "TEST: "
    if (de.startsWith("TEST: ")) return tr("TEST:") + " " + tr(de.substring(6))
    // Begruendung "stark unregelmaessiger Rhythmus: Teil1; Teil2": Vorspann getrennt, Teile einzeln
    if (de.startsWith("stark unregelmäßiger Rhythmus: ")) return tr("stark unregelmäßiger Rhythmus:") + " " + tr(de.substring(31))
    for (p in Tmpl.pats) {
        val m = p.re.matchEntire(de) ?: continue
        // Vorlage beginnt mit Platzhalter und der haengt an einer Liste ("A; B" oder "A | B"): nicht passend, erst unten je Teil uebersetzen
        if (p.key.startsWith("{") && m.groupValues[1].let { it.contains("; ") || it.contains(" | ") }) continue
        val t = lookup(p.key, c) ?: continue
        var out = t
        for (i in 1 until m.groupValues.size) out = out.replace("{" + (i - 1) + "}", tr(m.groupValues[i]))
        return out
    }
    // zusammengesetzte Listen: je Teil uebersetzen
    for (sep in listOf(" | ", "; ")) {
        if (de.contains(sep)) {
            val parts = de.split(sep)
            val outp = parts.map { tr(it) }
            if (outp != parts) return outp.joinToString(sep)
        }
    }
    return de
}

private object Rx {
    val stamp = Regex("""^((?:\d\d\.\d\d\. )?\d\d:\d\d:\d\d {1,2})(.+)$""", RegexOption.DOT_MATCHES_ALL)
    val bracket = Regex("""^(.+) \[([^\]]+)\]$""", RegexOption.DOT_MATCHES_ALL)
}

/** Vorlage mit Platzhaltern {0}, {1} ... uebersetzen und fuellen; Text-Argumente werden mit uebersetzt, Zahlen bleiben. */
fun trf(template: String, vararg args: Any?): String {
    var out = tr(template)
    for ((i, a) in args.withIndex()) out = out.replace("{" + i + "}", if (a is String) tr(a) else a.toString())
    return out
}
