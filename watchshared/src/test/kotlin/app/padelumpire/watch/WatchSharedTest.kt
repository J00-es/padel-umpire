package app.padelumpire.watch

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchSharedTest {
    /** Feeds [ms] of 100 Hz samples; [w] gives the gyro vector and [a] the accelerometer at a time. */
    private fun feed(d: SwingDetector, from: Long, ms: Long, w: (Long) -> FloatArray, a: (Long) -> FloatArray = { floatArrayOf(0f, 0f, 9.81f) }) {
        var t = from
        while (t < from + ms) {
            val av = a(t); d.accel(t, av[0], av[1], av[2])
            val g = w(t); d.gyro(t, g[0], g[1], g[2])
            t += 10
        }
    }

    /** A swing: rotation about [axis] rising to [peak] rad/s and back, over [len] ms. */
    private fun swing(at: Long, len: Long, peak: Float, axis: FloatArray): (Long) -> FloatArray = { t ->
        val k = if (t in at until at + len) sin(PI * (t - at) / len).toFloat() * peak else 0.3f
        floatArrayOf(axis[0] * k, axis[1] * k, axis[2] * k)
    }

    @Test fun walkingAndWavingAreNotSwings() {
        val got = mutableListOf<Swing>()
        val d = SwingDetector { got += it }
        feed(d, 0, 10_000, { t -> val v = (sin(t / 150.0) * 3).toFloat(); floatArrayOf(v, v / 2, 0f) })
        assertEquals(0, got.size)
    }

    @Test fun oneSwingIsCountedOnce() {
        val got = mutableListOf<Swing>()
        val d = SwingDetector { got += it }
        feed(d, 0, 2000, swing(500, 300, 20f, floatArrayOf(0f, 0f, 1f)))
        assertEquals(1, got.size)
        val s = got[0]
        assertTrue(s.peakGyro in 19f..20.1f, "peak ${s.peakGyro}")
        assertTrue(s.gz > 0.99f)
        assertEquals(66, s.power)
    }

    @Test fun twoSwingsInARallyAreTwoShots() {
        val got = mutableListOf<Swing>()
        val d = SwingDetector { got += it }
        val a = swing(200, 250, 15f, floatArrayOf(1f, 0f, 0f))
        val b = swing(1500, 250, 25f, floatArrayOf(0f, 1f, 0f))
        feed(d, 0, 3000, { t -> if (t < 1000) a(t) else b(t) })
        assertEquals(2, got.size)
        assertTrue(got[1].gy > 0.99f)
    }

    private fun sw(gx: Float, gz: Float, az: Float, peak: Float = 18f) = Swing(0, peak, gx, 0f, gz, 0f, 0f, az, 20f, 300)

    @Test fun classifierNeedsTeachingThenNamesShots() {
        val c = ShotClassifier()
        assertNull(c.classify(sw(1f, 0f, 1f)))
        repeat(5) { c.add(Example(ShotType.FOREHAND, sw(0.95f, 0.1f, 1f))) }
        assertNull(c.classify(sw(1f, 0f, 1f)), "one type is not enough")
        repeat(5) { c.add(Example(ShotType.SMASH, sw(0.1f, 0.95f, -1f, 28f))) }
        assertEquals(ShotType.FOREHAND, c.classify(sw(0.9f, 0.15f, 0.9f)))
        assertEquals(ShotType.SMASH, c.classify(sw(0.15f, 0.9f, -0.9f, 26f)))
        val back = ShotClassifier.decode(c.encode())
        assertEquals(10, back.examples.size)
        assertEquals(ShotType.SMASH, back.classify(sw(0.15f, 0.9f, -0.9f, 26f)))
    }

    @Test fun scoreRoundTripsAndMomentsBuzzRight() {
        val a = WatchScore("m1", "BLUE", "RED", "30", "15", 4, 3, 1, 0, 2, "us", "KIM", "R", rallies = 40)
        assertEquals(a, WatchScore.decode(a.encode()))
        assertEquals(Moment.POINT, moment(a, a.copy(pointsA = "40", rallies = 41)))
        assertEquals(Moment.GAME, moment(a, a.copy(gamesA = 5, pointsA = "0", pointsB = "0", rallies = 41)))
        assertEquals(Moment.SET, moment(a, a.copy(setsA = 2, gamesA = 0, gamesB = 0, rallies = 41)))
        assertEquals(Moment.MATCH, moment(a, a.copy(setsA = 2, winner = "us", rallies = 41)))
        assertEquals(Moment.NONE, moment(a, a.copy(matchId = "m2")))
    }

    @Test fun countryFieldsRoundTripAndOlderPhoneDefaults() {
        val oldJson = """{"matchId":"m","nameA":"BLUE","nameB":"RED","pointsA":"0","pointsB":"0","gamesA":0,"gamesB":0,"setsA":0,"setsB":0,"setNumber":1,"server":"us"}"""
        val old = WatchScore.decode(oldJson)!!
        assertEquals("", old.playerCountry(true, 0))
        assertEquals("", old.serverCountry)
        assertEquals("us", old.uprightTeamAt(true))
        assertEquals("them", old.uprightTeamAt(false))
        assertEquals("them", old.copy(nearTeam = "them").uprightTeamAt(true))
        assertEquals("us", old.copy(nearTeam = "them").uprightTeamAt(false))
        val current = old.copy(playersA = listOf("KIM", "LILY"), playersB = listOf("PERE", "IRINA"),
            countriesA = listOf("PH", "KR"), countriesB = listOf("ES", ""), serverCountry = "PH")
        assertEquals(current, WatchScore.decode(current.encode()))
        assertEquals("ES", current.playerCountry(false, 0))
        assertEquals("", current.playerCountry(false, 1))
        assertEquals("", current.playerCountry(true, 9))
        assertEquals(Moment.NONE, moment(old, current))
    }

    @Test fun matchSummaryPerSet() {
        var m = MatchMotion("m1", 0)
        m = m.withShot(Shot(sw(1f, 0f, 1f, 15f), 1, ShotType.FOREHAND)).withShot(Shot(sw(0f, 1f, -1f, 30f), 2, ShotType.SMASH))
        m = m.withHeart(1, 120).withHeart(1, 140).withHeart(2, 160).withHeart(2, 999)
        val s = m.summary()
        assertEquals(2, s.shots); assertEquals(100, s.maxPower); assertEquals(160, s.maxHeart); assertEquals(140, s.avgHeart)
        assertEquals(listOf(1, 2), m.setSummaries().map { it.first })
        assertEquals(130, m.setSummaries()[0].second.avgHeart)
        assertEquals(m, MatchMotion.decode(m.encode()))
    }

    @Test fun phoneCopyStaysSmallAndKeepsWhatThePhoneUses() {
        var m = MatchMotion("m1", 5)
        repeat(1800) { i -> m = m.withShot(Shot(sw(1f, 0f, 1f, 10.25f + i % 20), 1 + i / 700, ShotType.entries[i % 7])) }
        m = m.withHeart(1, 120).withHeart(2, 150)
        assertTrue(m.encode().length > 100_000) // the full file no longer fits one message
        val phone = m.encodeForPhone()
        assertTrue(phone.length < 100_000, "phone copy is ${phone.length} bytes")
        val back = MatchMotion.decode(phone)!!
        assertEquals(m.summary().copy(earlyPower = 0, latePower = 0), back.summary().copy(earlyPower = 0, latePower = 0))
        assertEquals(m.setSummaries().map { it.first }, back.setSummaries().map { it.first })
        assertEquals(m.heart, back.heart)
    }

    @Test fun syncFollowsEachTapUntilThePhoneConfirmsIt() {
        val t = SyncTracker()
        t.heard(emptyList())
        assertEquals(Sync.SYNCED, t.state(0))
        t.sent("a1", "point:us", 1_000)
        t.sent("a2", "point:them", 1_100)
        assertEquals(Sync.SENDING, t.state(1_200))
        // A score that doesn't name the tap (a point by voice) is not its confirmation.
        assertEquals(false, t.heard(listOf("zz")))
        assertEquals(Sync.SENDING, t.state(1_300))
        // Both confirmed by one score, as when two quick taps arrive together.
        assertEquals(true, t.heard(listOf("a1", "a2")))
        assertEquals(Sync.SYNCED, t.state(9_000))
    }

    @Test fun lateTapIsSentAgainOnceThenGivenUp() {
        val t = SyncTracker()
        t.heard(emptyList())
        t.sent("a1", "point:us", 0)
        assertEquals(0, t.toResend(1_000).size)
        assertEquals(Sync.LATE, t.state(1_600))
        assertEquals(listOf("a1"), t.toResend(1_600).map { it.id })
        assertEquals(0, t.toResend(2_000).size)
        assertEquals(false, t.gaveUp(4_000))
        assertTrue(t.gaveUp(4_500))
        t.gone()
        assertEquals(Sync.LOST, t.state(4_600))
        t.heard(emptyList())
        assertEquals(Sync.SYNCED, t.state(4_700))
    }

    @Test fun olderPhoneIsNeverSentTheSameTapTwice() {
        val t = SyncTracker()
        t.heard(null)
        t.sent("a1", "point:us", 0)
        assertEquals(0, t.toResend(2_000).size)
        assertEquals(true, t.heard(null))
        assertEquals(Sync.SYNCED, t.state(2_100))
    }

    @Test fun oneMissedCheckIsLateTwoAreLost() {
        val t = SyncTracker()
        t.heard(emptyList())
        t.missedBeat()
        assertEquals(Sync.LATE, t.state(0))
        t.missedBeat()
        assertEquals(Sync.LOST, t.state(0))
    }

    @Test fun acksRoundTripAndOlderPhonesHaveNone() {
        val a = WatchScore("m1", "BLUE", "RED", "30", "15", 4, 3, 1, 0, 2, "us", acks = listOf("k-1"))
        assertEquals(listOf("k-1"), WatchScore.decode(a.encode())?.acks)
        assertNull(WatchScore.decode("""{"matchId":"m","nameA":"","nameB":"","pointsA":"0","pointsB":"0","gamesA":0,"gamesB":0,"setsA":0,"setsB":0,"setNumber":1,"server":"us"}""")!!.acks)
        assertEquals("point:them:#k-1", WatchProtocol.numbered(WatchProtocol.POINT_THEM, "k-1"))
    }
}
