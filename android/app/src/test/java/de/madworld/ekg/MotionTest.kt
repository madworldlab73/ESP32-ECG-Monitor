package de.madworld.ekg

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class MotionTest {
    private fun run(f: (Double) -> Double): Int {
        val a = MotionAnalyzer()
        for (i in 0 until 150) {                 // 6 s bei 25 Hz
            val t = i * 40L
            a.feed(t, 0f, 0f, (9.81 * f(t / 1000.0)).toFloat())
        }
        return a.evaluate()
    }

    @Test fun stillPhone() = assertEquals(MotionLvl.STILL, run { 1.0 + 0.003 * sin(it * 50) })
    @Test fun walkingPattern() = assertEquals(MotionLvl.WALKING, run { 1.0 + 0.4 * sin(2 * PI * 1.8 * it) })
    @Test fun slowBigMotionIsMovingNotWalking() = assertEquals(MotionLvl.MOVING, run { 1.0 + 0.4 * sin(2 * PI * 0.4 * it) })
    @Test fun lightVibration() = assertEquals(MotionLvl.LIGHT, run { 1.0 + 0.05 * sin(2 * PI * 7.0 * it) })
    @Test fun tooFewSamplesGiveNoData() {
        val a = MotionAnalyzer()
        a.feed(0, 0f, 0f, 9.81f)
        assertEquals(MotionLvl.NONE, a.evaluate())
    }

    @Test fun binsSurviveEncodeDecode() {
        val h = MotionHist()
        h.add(MotionBin(1000, 0.1f, 20f, 70f, MotionLvl.MOVING, MotionBin.F_ELEC or MotionBin.F_PROBLEM))
        h.add(MotionBin(2000, 0.0f, Float.NaN, 0f, MotionLvl.NONE, 0))
        val g = MotionHist()
        assertEquals(2, g.decode(h.encode()))
        assertEquals(MotionLvl.MOVING, g.bins[0].lvl)
        assertEquals(MotionLvl.NONE, g.bins[1].lvl)
        assertEquals(MotionBin.F_PROBLEM or MotionBin.F_ELEC, g.bins[0].flags)
        assertEquals(0, MotionHist().decode(byteArrayOf(1, 2, 3)))
    }

    @Test fun statsCompareMovingAndCalm() {
        val h = MotionHist()
        var t = 0L
        for (i in 0 until 300) h.add(MotionBin(t++ * 1000, 0f, 0f, 70f, MotionLvl.STILL, MotionBin.F_ELEC or (if (i < 3) MotionBin.F_PROBLEM else 0)))
        for (i in 0 until 100) h.add(MotionBin(t++ * 1000, 0f, 0f, 70f, MotionLvl.WALKING, MotionBin.F_ELEC or (if (i < 30) MotionBin.F_PROBLEM else 0)))
        val s = h.stats(0)
        assertEquals(300, s.nCalm); assertEquals(3, s.probCalm)
        assertEquals(100, s.nMove); assertEquals(30, s.probMove)
        assertEquals(true, s.text("x").contains("30,0 %"))
    }
}
