package de.madworld.ekg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RhythmLogTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun decodeShortAndLongRecordsAcrossChunks() {
        val d = RlogDecode.Decoder()
        // 100, 120, Lueckensatz 300 (255, 44, 1), Unterbrechung (255, 0, 0), 90
        val all = bytes(100, 120, 255, 44, 1, 255, 0, 0, 90)
        d.feed(all, 0, 4)            // endet mitten im Lueckensatz
        d.feed(all, 4, 3)            // endet mitten in der Unterbrechung
        d.feed(all, 7, 2)
        assertEquals(listOf(100, 120, 300, 0, 90), d.items)
    }

    @Test
    fun anchorGoesBackwardsAndStopsAtBreak() {
        val items = listOf(77, 0, 100, 120, 90)
        val r = RlogDecode.anchor(items, 10_000)
        assertEquals(3, r.size)
        assertEquals(10_000L, r[2].seq)
        assertEquals(10_000L - 90, r[1].seq)
        assertEquals(10_000L - 90 - 120, r[0].seq)
        assertEquals(100, r[0].rr)
    }

    @Test
    fun anchorWithBreakAsLastItemGivesNothing() {
        assertTrue(RlogDecode.anchor(listOf(100, 0), 5000).isEmpty())
    }

    @Test
    fun histDropsDuplicatesWithin300ms() {
        val h = RhythmHist()
        assertTrue(h.addBeat(1_000_000, 800.0))
        assertFalse(h.addBeat(1_000_150, 800.0))
        assertFalse(h.addBeat(999_900, 800.0))
        assertTrue(h.addBeat(1_000_800, 790.0))
        assertEquals(2, h.size())
    }

    @Test
    fun histSurvivesEncodeDecode() {
        val h = RhythmHist()
        h.addBeat(1_000_000, 800.0)
        h.addBeat(1_000_800, 790.0)
        h.addMark(1_000_400, Mk.PREM, 3)
        val g = RhythmHist()
        assertEquals(2, g.decode(h.encode()))
        assertEquals(1, g.marks.size)
        assertEquals(Mk.PREM, g.marks[0].type)
        assertEquals(790.0, g.beats[1_000_800L]!!, 0.01)
        // kaputte Datei darf nicht abstuerzen
        assertEquals(0, RhythmHist().decode(bytes(1, 2, 3)))
    }

    @Test
    fun coveredDetectsLiveBeatsWithinTolerance() {
        val h = RhythmHist()
        h.addBeat(10_000, 800.0)
        h.addBeat(10_800, 800.0)
        assertTrue(h.isCovered(10_400, 1200))
        assertTrue(h.isCovered(11_700, 1200))
        assertFalse(h.isCovered(13_000, 1200))
    }

    @Test
    fun marksDedupeSameTypeNearbyOnly() {
        val h = RhythmHist()
        assertTrue(h.addMark(10_000, Mk.PAUSE, 0))
        assertFalse(h.addMark(10_500, Mk.PAUSE, 0))
        assertTrue(h.addMark(10_500, Mk.PREM, 0))
        assertTrue(h.addMark(20_000, Mk.PAUSE, 0))
    }
}
