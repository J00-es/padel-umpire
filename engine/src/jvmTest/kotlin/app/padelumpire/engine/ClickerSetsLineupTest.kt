package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickDecoderTest {
    private val VOL = 24
    private val ENTER = 66

    private fun press(d: ClickDecoder, t: Long, vararg keys: Int, hold: Long = 80): Long {
        keys.forEach { d.down(it, t) }
        keys.forEach { d.up(it, t + hold) }
        return t + hold
    }

    @Test fun onePressIsTeamA() {
        val d = ClickDecoder()
        val end = press(d, 0, VOL)
        assertNull(d.poll(end + 100))
        assertEquals(ClickAction.POINT_A, d.poll(end + 600))
        assertNull(d.poll(end + 1200))
    }

    @Test fun twoThreeFourPresses() {
        for ((n, want) in listOf(2 to ClickAction.POINT_B, 3 to ClickAction.UNDO, 4 to ClickAction.SCORE)) {
            val d = ClickDecoder()
            var t = 0L
            repeat(n) { t = press(d, t, VOL) + 200 }
            assertNull("still waiting after $n", d.poll(t))
            assertEquals(want, d.poll(t + 600))
        }
    }

    @Test fun remoteSendingTwoKeysPerPressCountsOnce() {
        val d = ClickDecoder()
        // Many camera remotes send volume up and enter together.
        d.down(VOL, 0); d.down(ENTER, 15); d.up(VOL, 70); d.up(ENTER, 80)
        assertEquals(ClickAction.POINT_A, d.poll(700))
    }

    @Test fun autoRepeatAndLongHold() {
        val d = ClickDecoder()
        d.down(VOL, 0); d.down(VOL, 50); d.down(VOL, 100)
        assertEquals(ClickAction.SCORE, d.up(VOL, 900))
        assertNull(d.poll(2000))
    }

    @Test fun quickPressesOfTheSameKeyAreNotMerged() {
        val d = ClickDecoder()
        // Three very quick taps: 90 ms apart, each held 40 ms.
        var t = 0L
        repeat(3) { press(d, t, VOL, hold = 40); t += 90 }
        assertEquals(ClickAction.UNDO, d.poll(t + 700))
    }

    @Test fun aLatePressJoinsThePatternThatJustEnded() {
        val d = ClickDecoder()
        var t = press(d, 0, VOL) + 200
        t = press(d, t, VOL)
        // The third press arrives late: "two" has already been decided...
        assertEquals(ClickAction.POINT_B, d.poll(t + 560))
        assertNull(d.replaced)
        // ...but it comes right after, so it joins: three presses, which take the place of "two".
        val end = press(d, t + 700, VOL)
        assertEquals(ClickAction.UNDO, d.poll(end + 600))
        assertEquals(ClickAction.POINT_B, d.replaced)
    }

    @Test fun aPressLaterOnIsANewPattern() {
        val d = ClickDecoder()
        val t = press(d, 0, VOL)
        assertEquals(ClickAction.POINT_A, d.poll(t + 600))
        val end = press(d, t + 3000, VOL)
        assertEquals(ClickAction.POINT_A, d.poll(end + 600))
        assertNull(d.replaced)
    }

    @Test fun swapTeams() {
        val d = ClickDecoder(swapTeams = true)
        assertEquals(ClickAction.POINT_B, d.poll(press(d, 0, VOL) + 600))
    }
}

class SetsFormatTest {
    private fun play(cfg: MatchConfig, sets: List<Team>): MatchState {
        val rallies = ArrayList<Rally>()
        for (w in sets) repeat(24) { rallies += Rally(w, 0) } // 6 games of 4 points
        return PadelScoring.replay(cfg, rallies)
    }

    @Test fun bestOfSevenNeedsFourSets() {
        val cfg = MatchConfig(setsToWin = 4)
        assertEquals(7, cfg.bestOf)
        assertFalse(play(cfg, listOf(US, US, US)).isOver)
        assertEquals(US, play(cfg, listOf(US, US, THEM, US, US)).winner)
    }

    @Test fun openPlayNeverEnds() {
        val cfg = MatchConfig(setsToWin = MatchConfig.OPEN)
        assertTrue(cfg.open)
        assertNull(cfg.bestOf)
        val s = play(cfg, listOf(US, US, US, THEM, US))
        assertFalse(s.isOver)
        assertEquals(4, s.setsUs)
        assertEquals(6, s.setNumber)
    }

    @Test fun oneMoreSetReopensAFinishedMatch() {
        val rallies = ArrayList<Rally>()
        repeat(48) { rallies += Rally(US, 0) }
        val m = MatchSession(MatchRecord(startedAt = 0, config = MatchConfig(setsToWin = 2), rallies = rallies))
        assertTrue(m.state.isOver)
        assertTrue(m.addSet())
        assertFalse(m.state.isOver)
        assertEquals(3, m.record.config.setsToWin)
        assertEquals(3, m.state.setNumber)
        assertEquals(48, m.record.rallies.size)
    }

    @Test fun oneMoreSetCommandAndClips() {
        val p = CommandParser(TeamNames())
        assertEquals(Heard.Cmd(Command.Do(Action.ONE_MORE_SET)), p.parse("cucu one more set"))
        assertEquals(Heard.Cmd(Command.Do(Action.ONE_MORE_SET)), p.parse("cucu otro set"))
        val st = play(MatchConfig(setsToWin = 4), listOf(US, US, THEM, US))
        val seg = Calls.setsStatus(st, CallSettings())!!
        assertEquals("sets_lead_us_3_1", seg.clip)
        assertTrue(Calls.clipCatalog(Lang.EN).containsKey("sets_lead_us_3_1"))
        assertTrue(Calls.clipCatalog(Lang.ES).containsKey("set_no_6"))
    }
}

class RotationTest {
    private val names = Lineup("Ana", "Bea", "Carl", "Dan")

    @Test fun teamsTakeTurnsAndPlayersAlternate() {
        val cfg = MatchConfig()
        val r = ArrayList<Rally>()
        fun view() = Rotation.serve(cfg, r, names)!!
        // Game 1: team A, first server is the right player (Bea).
        assertEquals(US, view().serverTeam); assertEquals(Side.RIGHT, view().serverSide); assertEquals(Side.RIGHT, view().box)
        r += Rally(US, 0)
        assertEquals(Side.LEFT, view().box)
        repeat(3) { r += Rally(US, 0) }
        // Game 2: team B's right player.
        assertEquals(THEM, view().serverTeam); assertEquals(Side.RIGHT, view().serverSide)
        repeat(4) { r += Rally(US, 0) }
        // Game 3: team A again, now the left player (Ana).
        assertEquals(US, view().serverTeam); assertEquals(Side.LEFT, view().serverSide); assertEquals(1, view().turn)
        repeat(4) { r += Rally(THEM, 0) }
        // Game 4: team B's left player.
        assertEquals(THEM, view().serverTeam); assertEquals(Side.LEFT, view().serverSide)
    }

    @Test fun makeServerAndSwapSides() {
        val cfg = MatchConfig()
        val v = Rotation.serve(cfg, emptyList(), names)!!
        val l = Rotation.makeServer(v, names, Side.LEFT)
        assertEquals(Side.LEFT, Rotation.serve(cfg, emptyList(), l)!!.serverSide)
        val swapped = names.swapSides(US)
        assertEquals("Bea", swapped.usLeft)
        // Bea still serves: she now stands on the left.
        assertEquals(Side.LEFT, Rotation.serve(cfg, emptyList(), swapped)!!.serverSide)
    }

    @Test fun oldRecordsWithoutLineupStillLoad() {
        val store = MatchStore(kotlin.io.path.createTempDirectory().toFile())
        val r = MatchRecord(startedAt = 1)
        val json = store.encode(r).replace(Regex(""","lineup":\{[^}]*\}"""), "")
        assertFalse(json.contains("lineup"))
        val back = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(MatchRecord.serializer(), json)
        assertTrue(back.lineup.isEmpty)
    }
}

class NoWakeWordTest {
    private val p = CommandParser(TeamNames(), requireWake = false)
    private fun point(s: String) = (p.parse(s) as? Heard.Cmd)?.command as? Command.Point

    @Test fun plainTeamPhrasesScore() {
        for (s in listOf("team a scored", "Team A scored!", "point team a", "team a won", "team a got it", "team a scored again",
            "our point", "punto equipo a", "punto para el equipo a", "equipo a marca", "team a wins the point"))
            assertEquals(s, US, point(s)?.team)
        for (s in listOf("team b scored", "team b got it", "their point", "punto equipo b", "point for team b"))
            assertEquals(s, THEM, point(s)?.team)
        assertEquals(Heard.Cmd(Command.Undo), p.parse("undo"))
        assertEquals(Heard.Cmd(Command.Ask(Question.SCORE)), p.parse("what's the score"))
    }

    @Test fun chatterAndTheUmpiresOwnWordsNeverScore() {
        for (s in listOf("we won", "they won", "we lost", "us", "them", "won", "lose", "ellos", "nosotros", "suyo", "nice shot",
            "that was out", "i think they scored earlier", "thirty fifteen", "fifteen love", "deuce", "game team a", "advantage team a",
            "game", "set team a", "ace", "double fault", "team a leads two games to one", "team a is playing well"))
            assertEquals(s, Heard.Chatter, p.parse(s))
    }

    @Test fun cucuStillUnlocksEverything() {
        assertEquals(Heard.Cmd(Command.Point(US)), p.parse("cucu we won"))
        assertTrue(p.parse("cucu thirty fifteen") is Heard.Cmd)
        assertEquals(Heard.Cmd(Command.ServePoint(true, "ace")), p.parse("cucu ace"))
    }
}
