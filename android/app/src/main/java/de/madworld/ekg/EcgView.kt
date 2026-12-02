// MadWorld EKG (Android) - Blickrichtung der EKG-Kurve: live (rechts am aktuellen Ende) oder mit dem Finger zurueckgewischt.
package de.madworld.ekg

import androidx.compose.runtime.mutableStateOf

object EcgView {
    /** Sample-Nummer am rechten Rand, solange zurueckgewischt wurde; -1 = live. */
    val end = mutableStateOf(-1L)

    fun back() = end.value >= 0

    fun live() { end.value = -1L }

    /** Wischt um dSamples zurueck (positiv) oder vor (negativ). Erreicht man das aktuelle Ende, geht die Anzeige nicht von selbst weiter. */
    fun drag(dSamples: Long, show: Long) {
        if (!Ekg.haveData) return
        val cur = if (end.value < 0) Ekg.head else end.value
        var nw = cur - dSamples
        val lo = Ekg.first + show
        if (nw < lo) nw = lo
        if (nw >= Ekg.head - 2) end.value = -1L else end.value = nw
    }
}
