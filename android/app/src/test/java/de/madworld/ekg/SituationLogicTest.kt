package de.madworld.ekg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SituationLogicTest {
    private val pc = mapOf("a" to -50, "b" to -60, "c" to -70)
    private val ex = listOf(
        Example(1, Feat(wifi = pc, motionLvl = 0, tilt = 40f), Ort.COMPUTER, Akt.CALM, "t"),
        Example(2, Feat(wifi = pc, motionLvl = 0, tilt = 45f), Ort.COMPUTER, Akt.CALM, "t"),
        Example(3, Feat(wifi = pc, motionLvl = 0, tilt = 42f), Ort.COMPUTER, Akt.CALM, "t")
    )

    @Test fun noDataIsUnknown() {
        assertEquals(Ort.UNKNOWN, Decide.place(Feat(), ex).label)
        assertEquals(Akt.UNKNOWN, Decide.act(Feat(), ex).label)
    }

    @Test fun unseenWifiIsUnknownNotGuess() {
        val other = Feat(wifi = mapOf("x" to -50, "y" to -60, "z" to -70), motionLvl = 0)
        assertEquals(Ort.UNKNOWN, Decide.place(other, ex).label)
    }

    @Test fun learnedPlaceIsRecognised() {
        val v = Decide.place(Feat(wifi = mapOf("a" to -52, "b" to -61, "c" to -69), motionLvl = 0), ex)
        assertEquals(Ort.COMPUTER, v.label)
        assertTrue(v.conf >= Ctx.CONF_MIN)
    }

    @Test fun oneWeakExampleIsTooUncertain() {
        val one = listOf(ex[0])
        val half = Feat(wifi = mapOf("a" to -50, "q" to -60, "r" to -70, "s" to -50))
        assertEquals(Ort.UNKNOWN, Decide.place(half, one).label)
    }

    @Test fun lowConfidenceBecomesUnknown() {
        assertEquals(Ort.UNKNOWN, Decide.pick(listOf(Vote(Ort.COMPUTER, 0.4, "x"))).label)
        assertEquals(Ort.UNKNOWN, Decide.pick(listOf(Vote(Ort.COMPUTER, 0.55, "x"), Vote(Ort.BED, 0.54, "y"))).label)
    }

    @Test fun vehicleIsNeverCarBusTrain() {
        for (l in Ort.standard) for (w in listOf("Auto", "Bus", "Zug", "Bahn", "PKW")) assertFalse(l.contains(w, true))
        var seen = false
        for (v in listOf(25f, 40f, 80f, 130f, 250f)) {
            val r = Rules.place(Feat(speedKmh = v, motionLvl = 0))
            assertEquals(Ort.VEHICLE, r?.label)
            seen = true
        }
        assertTrue(seen)
        // schnell, aber Gehmuster/Schritte: widerspruechlich -> nichts behaupten
        assertEquals(null, Rules.place(Feat(speedKmh = 60f, motionLvl = MotionLvl.WALKING, stepsPm = 110f)))
        // Radfahrer/Laeufer: nicht Fahrzeug
        assertEquals(Ort.OUTSIDE, Rules.place(Feat(speedKmh = 12f, motionLvl = 1))?.label)
    }

    @Test fun gpsSpeedIsNotExertion() {
        val v = Decide.act(Feat(speedKmh = 90f, motionLvl = MotionLvl.STILL, stepsPm = 0f), emptyList())
        assertEquals(Akt.CALM, v.label)
        assertTrue(v.conf < 0.7)
    }

    @Test fun phoneLyingStillIsNotCalm() {
        val f = Feat(motionLvl = MotionLvl.STILL, stillSec = 900, tilt = 3f, stepsPm = 0f)
        assertEquals(Akt.PHONE_DOWN, Decide.act(f, emptyList()).label)
        // auch wenn ein Lernbeispiel "liegend"/"ruhig" nahelegt: Handy abgelegt hat Vorrang
        val e = listOf(Example(1, Feat(motionLvl = 0, tilt = 3f), Ort.BED, Akt.LYING, "t"))
        assertEquals(Akt.PHONE_DOWN, Decide.act(f, e).label)
        // kurz still = nicht abgelegt
        assertEquals(Akt.CALM, Decide.act(Feat(motionLvl = 0, stillSec = 60, tilt = 3f), emptyList()).label)
    }

    @Test fun stillTrackerIgnoresShortBlips() {
        val s = StillTracker()
        var t = 0L
        while (t < 700_000) { s.update(t, MotionLvl.STILL); t += 500 }
        s.update(t, MotionLvl.LIGHT); t += 500
        s.update(t, MotionLvl.STILL); t += 500
        assertTrue(s.seconds(t) >= 700)
        for (i in 0 until 8) { s.update(t, MotionLvl.MOVING); t += 500 }      // 4 s Bewegung: Zaehler beginnt neu
        assertEquals(0, s.seconds(t))
    }

    @Test fun noFlickerOnShortDisturbance() {
        val d = Debouncer(4, 120_000, 0.15, 900_000)
        var t = 0L
        var changes = 0
        fun vote(l: String, c: Double = 0.8) { t += 60_000; if (d.add(t, l, c)) changes++ }
        repeat(6) { vote(Ort.COMPUTER) }
        assertEquals(Ort.COMPUTER, d.current)
        val base = changes
        vote(Ort.OUTSIDE); vote(Ort.COMPUTER); vote(Ort.UNKNOWN, 0.0); vote(Ort.COMPUTER); vote(Ort.BED, 0.6); vote(Ort.COMPUTER)
        assertEquals(Ort.COMPUTER, d.current)
        assertEquals(base, changes)
    }

    @Test fun switchesAfterDwellAndMajority() {
        val d = Debouncer(4, 120_000, 0.15, 900_000)
        var t = 0L
        repeat(5) { t += 60_000; d.add(t, Ort.COMPUTER, 0.8) }
        // ein einziger neuer Wert reicht nicht, auch nicht zwei (Anteil / Verweildauer)
        t += 60_000; assertFalse(d.add(t, Ort.COUCH, 0.8))
        t += 60_000; assertFalse(d.add(t, Ort.COUCH, 0.8))
        assertEquals(Ort.COMPUTER, d.current)
        var sw = false
        repeat(3) { t += 60_000; if (d.add(t, Ort.COUCH, 0.8)) sw = true }
        assertTrue(sw)
        assertEquals(Ort.COUCH, d.current)
    }

    @Test fun staleLosesConfidence() {
        val d = Debouncer(4, 120_000, 0.15, 600_000)
        var t = 1_000_000L
        repeat(6) { t += 60_000; d.add(t, Ort.COMPUTER, 0.8) }
        val c0 = d.confAt(t)
        assertTrue(c0 > 0.5)
        assertEquals(Ort.COMPUTER, d.shown(t + 60_000))
        assertTrue(d.confAt(t + 450_000) < c0)
        assertEquals(Ort.UNKNOWN, d.shown(t + 700_000))
        assertEquals(0.0, d.confAt(t + 700_000), 0.0)
        assertEquals(1.0, Ctx.fresh(1000, 60_000), 0.0)
        assertEquals(0.0, Ctx.fresh(200_000, 60_000), 0.0)
        assertTrue(Ctx.fresh(90_000, 60_000) in 0.0..1.0)
    }

    @Test fun staleSourceWeakensPlace() {
        val fresh = Decide.place(Feat(wifi = mapOf("a" to -52, "b" to -61, "c" to -69), wifiW = 1.0), ex)
        val old = Decide.place(Feat(wifi = mapOf("a" to -52, "b" to -61, "c" to -69), wifiW = 0.3), ex)
        assertTrue(old.conf < fresh.conf)
    }

    @Test fun adaptiveSlowsWhenCalmAndSpeedsUpOnChange() {
        var i = 60_000L
        repeat(10) { i = Adaptive.next(i, true, false) }
        assertEquals(Adaptive.MAX_MS, i)
        assertEquals(Adaptive.MIN_MS, Adaptive.next(i, true, true))
        assertEquals(60_000L, Adaptive.next(Adaptive.MAX_MS, false, false))
    }

    @Test fun logAndExamplesSurviveEncodeDecode() {
        val l = CtxLog()
        l.add(CtxSample(1000, Ort.VEHICLE, 70, Akt.CALM, 55, "GPS+Beschleunigung", false, 0))
        l.add(CtxSample(2000, "Küche, \"links\"", 90, Akt.PHONE_DOWN, 80, "vom Nutzer bestätigt", true, -1))
        val l2 = CtxLog()
        assertEquals(2, l2.decode(l.encode()))
        assertEquals("Küche, \"links\"", l2.items[1].place)
        assertEquals(-1, l2.items[1].ekgQ)
        assertEquals(1000L, l2.at(1500, 1000)!!.t)
        assertEquals(null, l2.at(500, 1000))
        val e2 = ExampleCodec.decode(ExampleCodec.encode(ex + Example(9, Feat(speedKmh = 50f, lat = 51.0, lon = 7.0, motionLvl = 3, accSd = 0.2f, stepsPm = 100f, tilt = 80f, stillSec = 3), "x", "y", "z")))
        assertEquals(4, e2.size)
        assertEquals(mapOf("a" to -50, "b" to -60, "c" to -70), e2[0].f.wifi)
        assertEquals(3, e2[3].f.motionLvl)
        assertEquals(51.0, e2[3].f.lat, 0.0)
    }

    @Test fun statsCountOnlyKnownConfirmations() {
        val s = CtxStats()
        s.record(Ort.COMPUTER, Akt.CALM, Ort.COMPUTER, Akt.CALM)
        s.record(Ort.UNKNOWN, Akt.CALM, Ort.BED, Akt.LYING)
        s.record(Ort.BED, Akt.CALM, Ort.UNKNOWN, Akt.UNKNOWN)
        assertEquals(2, s.pN); assertEquals(1, s.pHit); assertEquals(1, s.pUnk)
        assertEquals(2, s.aN); assertEquals(1, s.aHit)
        val s2 = CtxStats(); s2.decode(s.encode()); assertEquals(1, s2.pHit)
    }

    @Test fun postureAndSteps() {
        val p = Posture()
        repeat(100) { p.feed(0f, 0f, 9.81f) }
        assertEquals(0f, p.tilt(), 1f)
        val q = Posture()
        repeat(100) { q.feed(0f, 0f, -9.81f) }
        assertTrue(Ctx.isFlat(q.tilt()))
        val st = StepTracker()
        st.start(0)
        assertTrue(st.perMin(10_000).isNaN())
        assertEquals(0f, st.perMin(200_000), 0f)
        for (i in 0..20) st.feed(300_000L + i * 500L, 1000f + i)
        assertEquals(120f, st.perMin(310_000), 5f)
    }
}
