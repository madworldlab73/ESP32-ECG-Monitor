package de.madworld.ekg

import java.io.File
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class EdfTest {
    @Test
    fun writesValidEdfAndSplitsAtMidnight() {
        val dir = File(System.getProperty("java.io.tmpdir"), "edftest_" + System.nanoTime())
        val tz = TimeZone.getTimeZone("UTC")
        val e = EdfDay(dir, tz)
        // 2026-12-08 23:59:58 UTC
        val t0 = 1796774398000L
        e.begin(t0)
        e.annot(t0, "Test Ereignis")
        for (i in 0 until FS * 6) e.add(if (i == 5) 40000 else i % 100 - 50)   // 6 s, 40000 wird begrenzt
        e.end()
        // Luecke, gleiche Datei des Folgetags weiterfuehren
        e.begin(t0 + 20000)
        for (i in 0 until FS * 2 + 10) e.add(7)
        e.end()
        val fs = dir.listFiles()!!.sortedBy { it.name }
        assertEquals(2, fs.size)
        assertEquals("EKG_20261208.edf", fs[0].name)
        assertEquals("EKG_20261209.edf", fs[1].name)
        val b0 = fs[0].readBytes()
        assertEquals(EdfDay.HDR + 2 * EdfDay.REC_BYTES, b0.size)
        assertEquals("EDF+D", String(b0, 192, 5))
        assertEquals("2       ", String(b0, 236, 8))
        val b1 = fs[1].readBytes()
        assertEquals(EdfDay.HDR + 7 * EdfDay.REC_BYTES, b1.size)
        assertEquals("7       ", String(b1, 236, 8))
    }

    private val FS = EdfDay.FS
}
