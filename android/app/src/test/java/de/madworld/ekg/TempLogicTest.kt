package de.madworld.ekg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests fuer TempLogic.kt: Spalten gegen golden.json (tasks/temp_v41), Pakete 0x13/0x14/0x12 wie die Firmware sie sendet, Flag Bit 2. */
class TempLogicTest {
    // kleiner JSON-Leser (org.json gibt es in reinen JVM-Tests nicht)
    private class J(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            return when (s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws()
                    if (s[i] == '}') { i++; return m }
                    while (true) { ws(); val k = value() as String; ws(); i++; m[k] = value(); ws(); if (s[i++] == '}') break }
                    m }
                '[' -> { i++; val l = ArrayList<Any?>(); ws()
                    if (s[i] == ']') { i++; return l }
                    while (true) { l.add(value()); ws(); if (s[i++] == ']') break }
                    l }
                '"' -> { val e = s.indexOf('"', i + 1); val r = s.substring(i + 1, e); i = e + 1; r }
                else -> { val st = i; while (i < s.length && s[i] !in ",]} \n\r\t") i++; s.substring(st, i).toDouble().let { if (it == Math.floor(it)) it.toLong().toInt() else it } }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun golden(): List<Map<String, Any?>> {
        val txt = javaClass.classLoader!!.getResourceAsStream("temp_golden.json")!!.readBytes().toString(Charsets.UTF_8)
        return (J(txt).value() as Map<String, Any?>)["cases"] as List<Map<String, Any?>>
    }

    @Suppress("UNCHECKED_CAST")
    private fun tiersOf(c: Map<String, Any?>): List<TempTier> =
        (c["tiers"] as List<Map<String, Any?>>).map { t ->
            TempTier(t["sec"] as Int, t["age"] as Int, (t["values"] as List<Any?>).map { it as Int }.toIntArray())
        }

    @Test fun spaltenGegenGolden() {
        val cases = golden()
        assertEquals(4, cases.size)
        var checked = 0
        for (c in cases) {
            val tiers = tiersOf(c)
            @Suppress("UNCHECKED_CAST") val cols = c["columns"] as Map<String, List<Any?>>
            assertEquals(listOf("113", "102", "128", "300"), cols.keys.toList())
            for ((ws, exp) in cols) {
                val w = ws.toInt()
                val got = TempAxis.columns(tiers, w)
                assertEquals(w, got.size)
                for (x in 0 until w) {
                    val e = exp[x] as Int
                    if (e == TempAxis.NONE || got[x] == TempAxis.NONE) assertEquals("${c["name"]} W=$w x=$x", e, got[x])
                    else assertTrue("${c["name"]} W=$w x=$x erwartet $e, bekommen ${got[x]}", Math.abs(e - got[x]) <= 1)
                    checked++
                }
            }
        }
        assertEquals(4 * (113 + 102 + 128 + 300), checked)
    }

    // Firmware-Paketbau (put16 little endian)
    private fun head(t: Int, n: Int, sec: Int, age: Int) = byteArrayOf(0x13, t.toByte(), n.toByte(), (n shr 8).toByte(), sec.toByte(), (sec shr 8).toByte(), age.toByte(), (age shr 8).toByte())
    private fun data(t: Int, start: Int, v: List<Int>): ByteArray {
        val p = ByteArray(5 + 2 * v.size)
        p[0] = 0x14; p[1] = t.toByte(); p[2] = start.toByte(); p[3] = (start shr 8).toByte(); p[4] = v.size.toByte()
        for ((i, x) in v.withIndex()) { p[5 + 2 * i] = x.toByte(); p[6 + 2 * i] = (x shr 8).toByte() }
        return p
    }

    @Test fun paketeZusammensetzen() {
        val asm = TempAssembler()
        val secs = intArrayOf(10, 60, 600, 3600)
        val ns = intArrayOf(18, 3, 1, 1)
        val ages = intArrayOf(9, 59, 179, 179)
        val exp = Array(4) { t -> IntArray(ns[t]) { if (it % 5 == 4) TempAxis.NONE else 3000 + 10 * t + it } }
        for (t in 0 until 4) {
            assertNull(asm.onPacket(head(t, ns[t], secs[t], ages[t])))
            var i = 0
            while (i < ns[t]) {                          // je 7 Werte wie die Firmware
                val n = minOf(7, ns[t] - i)
                assertNull(asm.onPacket(data(t, i, exp[t].slice(i until i + n))))
                i += n
            }
        }
        assertNull(asm.onPacket(byteArrayOf(0x10, 1, 2, 3, 4, 5)))   // altes/unbekanntes Paket wird ignoriert
        assertNull(asm.onPacket(byteArrayOf(0x11, 1, 2, 3, 4, 5)))
        val out = asm.onPacket(byteArrayOf(0x12, 4))
        assertNotNull(out)
        for (t in 0 until 4) {
            assertEquals(secs[t], out!![t].sec)
            assertEquals(ages[t], out[t].age)
            assertTrue(exp[t].contentEquals(out[t].values))
        }
        assertNull(asm.onPacket(byteArrayOf(0x12, 4)))   // zweites Ende ohne neue Koepfe liefert nichts
    }

    @Test fun zusammengesetztesErgebnisGleichGoldenSpalten() {
        val c = golden()[0]                              // "3 Minuten"
        val tiers = tiersOf(c)
        val asm = TempAssembler()
        var out: List<TempTier>? = null
        for ((t, ti) in tiers.withIndex()) {
            asm.onPacket(head(t, ti.values.size, ti.sec, ti.age))
            var i = 0
            while (i < ti.values.size) {
                val n = minOf(7, ti.values.size - i)
                asm.onPacket(data(t, i, ti.values.slice(i until i + n)))
                i += n
            }
        }
        out = asm.onPacket(byteArrayOf(0x12, 4))
        assertNotNull(out)
        assertTrue(TempAxis.columns(tiers, 113).contentEquals(TempAxis.columns(out!!, 113)))
    }

    @Test fun alterWandertMit() {
        val t = listOf(TempTier(10, 0, intArrayOf(3300, 3400)), TempTier(60, 0, intArrayOf()), TempTier(600, 0, intArrayOf()), TempTier(3600, 0, intArrayOf()))
        val a = TempAxis.columns(t, 113, 0)
        val b = TempAxis.columns(t, 113, 100)
        assertFalse(a.contentEquals(b))                  // 100 s spaeter liegt der Wert weiter links
    }

    @Test fun flagBit2Unplausibel() {
        fun pkt(f: Int) = byteArrayOf(f.toByte(), 0x48, 0x10, 0x11, 0, 0x0C, 0x20, 0x11)   // 43,52 Grad
        val a = TempCur.parse(pkt(7))!!
        assertTrue(a.present); assertTrue(a.valid); assertTrue(a.implausible)
        assertEquals(4368, a.c)
        val b = TempCur.parse(pkt(3))!!
        assertTrue(b.present); assertTrue(b.valid); assertFalse(b.implausible)
        val c = TempCur.parse(pkt(4))!!
        assertFalse(c.present); assertTrue(c.implausible)
        assertNull(TempCur.parse(byteArrayOf(7, 0)))
    }
}
