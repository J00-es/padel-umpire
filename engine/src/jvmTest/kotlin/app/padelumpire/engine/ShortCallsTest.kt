package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PadelPop's short script, Arena's hype lines and the Blue / Red voice commands. */
class ShortCallsTest {
    private val en = CallSettings(short = true, announceServer = false)
    private val es = en.copy(lang = Lang.ES)

    private fun rallies(vararg w: Team) = w.mapIndexed { i, t -> Rally(t, i.toLong()) }
    private fun games(us: Int, them: Int): List<Team> {
        // Alternate games so no one gets a streak, then finish with the leader.
        val out = ArrayList<Team>()
        var a = us; var b = them
        while (a > 0 || b > 0) {
            if (b > 0 && (b >= a)) { repeat(4) { out += THEM }; b-- } else { repeat(4) { out += US }; a-- }
        }
        return out
    }
    private fun lastCall(cfg: MatchConfig, w: List<Team>, s: CallSettings = en) =
        ShortCalls.afterRally(PadelScoring.transitions(cfg, rallies(*w.toTypedArray())).last(), s).text

    @Test fun pointsAreUnchanged() {
        val cfg = MatchConfig()
        assertEquals("Fifteen, love.", lastCall(cfg, listOf(US)))
        assertEquals("Forty all.", lastCall(cfg, listOf(US, US, US, THEM, THEM, THEM)).let { if (it == "Deuce.") "Forty all." else it })
        assertEquals("Golden point.", lastCall(MatchConfig(deuceRule = DeuceRule.GOLDEN_POINT), listOf(US, US, US, THEM, THEM, THEM)))
        assertEquals("Advantage Blue.", lastCall(cfg, listOf(US, US, US, THEM, THEM, THEM, US)))
        assertEquals("Ventaja rojos.", lastCall(cfg, listOf(US, US, US, THEM, THEM, THEM, THEM), es))
    }

    @Test fun gamesAreBareNumbersLeaderFirst() {
        val cfg = MatchConfig()
        // 1-0: first game of the set, change of ends.
        assertEquals("Game, Blue. One love. Change ends.", lastCall(cfg, games(1, 0)))
        assertEquals("Game, Red. One all.", lastCall(cfg, games(1, 0) + List(4) { THEM }))
        assertEquals("Juego, azules. Uno cero. Cambio de lado.", lastCall(cfg, games(1, 0), es))
        // Custom team names are spoken as typed.
        val named = en.copy(names = TeamNames("Lily", "Jun"))
        assertEquals("Game, Lily. One love. Change ends.", lastCall(cfg, games(1, 0), named))
    }

    @Test fun setsAndMatch() {
        val one = MatchConfig(setsToWin = 1)
        assertEquals("Game, set and match, Blue!", lastCall(one, games(6, 4).dropLast(4) + List(4) { US }))
        val three = MatchConfig(setsToWin = 2)
        val set = games(6, 4).dropLast(4) + List(4) { US }
        assertTrue(lastCall(three, set).startsWith("Set, Blue. Six four."))
        assertEquals("Juego, set y partido, ¡rojos!", lastCall(one, List(24) { THEM }, es))
    }

    @Test fun serveCallIsOptionalAndShort() {
        val withServe = en.copy(announceServer = true)
        assertEquals("Game, Blue. One love. Change ends. Red serves.", lastCall(MatchConfig(), games(1, 0), withServe))
        val st = PadelScoring.initial(MatchConfig(firstServer = THEM))
        assertEquals("Red serves, from the right.", ShortCalls.whoServes(st, en, Side.RIGHT).text)
        assertEquals("Sacan rojos, desde la derecha.", ShortCalls.whoServes(st, es, Side.RIGHT).text)
        assertEquals("New match. Blue serves.", Calls.newMatch(MatchConfig(), en).text)
    }

    @Test fun readoutUndoAndRefusal() {
        val cfg = MatchConfig()
        val st = PadelScoring.replay(cfg, rallies(*(games(4, 3) + listOf(THEM, THEM, US)).toTypedArray()))
        assertEquals("Thirty, fifteen. Games four three.", Calls.fullScore(st, en).text)
        assertEquals("Back to thirty, fifteen.", Calls.undo(st, en).text)
        assertEquals("Not possible. It's thirty, fifteen.", Calls.noMatch(st, en).text)
        assertEquals("Volvemos a treinta, quince.", Calls.undo(st, es).text)
        // Every clip id used has a clip in the catalog.
        val cat = ShortCalls.clipCatalog(Lang.EN) + Calls.clipCatalog(Lang.EN)
        for (a in listOf(Calls.fullScore(st, en), Calls.undo(st, en), Calls.noMatch(st, en))) {
            a.segs.mapNotNull { it.clip }.forEach { assertTrue(it, it in cat) }
        }
    }

    @Test fun shortClipIdsAllExist() {
        val cat = ShortCalls.clipCatalog(Lang.EN) + Calls.clipCatalog(Lang.EN)
        val cfg = MatchConfig(setsToWin = 2)
        // A long random match: every call it makes must have a clip.
        val rnd = java.util.Random(7)
        val w = ArrayList<Team>()
        var st = PadelScoring.initial(cfg)
        while (!st.isOver) {
            val t = if (rnd.nextInt(10) < 5) US else THEM
            w += t
            val tr = PadelScoring.award(st, t)
            for (s in listOf(en, en.copy(announceServer = true))) {
                ShortCalls.afterRally(tr, s).segs.mapNotNull { it.clip }.forEach { assertTrue(it, it in cat) }
            }
            st = tr.after
        }
        assertEquals(ShortCalls.clipCatalog(Lang.EN).keys, ShortCalls.clipCatalog(Lang.ES).keys)
    }

    @Test fun hypeBiggestMomentWins() {
        val cfg = MatchConfig()
        assertEquals(HypeKind.OPENING, Hype.detect(cfg, rallies(US)))
        assertEquals(HypeKind.HAT_TRICK, Hype.detect(cfg, rallies(THEM, US, US, US)))
        assertNull(Hype.detect(cfg, rallies(THEM, US, US)))
        // Game to love on serve: clean sweep beats the streak of four.
        assertEquals(HypeKind.CLEAN_SWEEP, Hype.detect(cfg, rallies(US, US, US, US)))
        // Break: Red wins Blue's service game.
        assertEquals(HypeKind.BREAK, Hype.detect(cfg, rallies(US, THEM, THEM, THEM, THEM)))
        // From 0-40 down: comeback.
        assertEquals(HypeKind.COMEBACK, Hype.detect(cfg, rallies(THEM, THEM, THEM, US, US, US, US, US)))
        assertEquals(HypeKind.GOLDEN, Hype.detect(MatchConfig(deuceRule = DeuceRule.GOLDEN_POINT), rallies(US, THEM, US, THEM, US, THEM)))
        // Match point beats a streak.
        val one = MatchConfig(setsToWin = 1)
        val mp = List(20) { US } + listOf(THEM, US, US, US)
        assertEquals(HypeKind.MATCH_POINT, Hype.detect(one, rallies(*mp.toTypedArray())))
        assertEquals(HypeKind.VICTORY, Hype.detect(one, rallies(*List(24) { US }.toTypedArray())))
        assertEquals("VICTORY, BLUE!", Hype.seg(HypeKind.VICTORY, US, en).text)
        assertEquals("¡VICTORIA ROJA!", Hype.seg(HypeKind.VICTORY, THEM, es).text)
        assertEquals(HypeKind.ACE, Hype.detect(cfg, listOf(Rally(THEM, 0), Rally(US, 1, reason = "ace"))))
    }

    @Test fun blueAndRedCommands() {
        val p = CommandParser(requireWake = false)
        fun cmd(t: String) = (p.parse(t) as? Heard.Cmd)?.command
        assertEquals(Command.Point(US), cmd("point blue"))
        assertEquals(Command.Point(THEM), cmd("point red"))
        assertEquals(Command.Point(US), cmd("score A"))
        assertEquals(Command.Point(THEM), cmd("punto rojo"))
        assertEquals(Command.Point(US), cmd("punto para los azules"))
        assertEquals(Command.Point(US), cmd("punto A"))
        assertEquals(Command.Point(THEM), cmd("punto B"))
        // Bare colours and ordinary talk never score.
        assertEquals(Heard.Chatter, p.parse("red"))
        assertEquals(Heard.Chatter, p.parse("the blue one is nicer"))
        // With the wake word, "game blue" is a score call for Team A.
        val w = CommandParser()
        assertEquals(Command.ScoreCall(listOf("game", "us")), (w.parse("cucu game blue") as? Heard.Cmd)?.command)
        assertEquals(Command.ScoreCall(listOf("adv", "us")), (w.parse("cucu advantage A") as? Heard.Cmd)?.command)
        assertEquals(Command.ScoreCall(listOf("game", "us")), (w.parse("cucu juego azul") as? Heard.Cmd)?.command)
        assertEquals(Command.ScoreCall(listOf("adv", "us")), (w.parse("cucu ventaja A") as? Heard.Cmd)?.command)
    }
}
