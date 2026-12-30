package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoringTest {
    private var clock = 1_000_000L
    private fun session(cfg: MatchConfig = MatchConfig()) = MatchSession(MatchRecord(startedAt = 0, config = cfg))
    private fun MatchSession.p(vararg w: Team) = w.map { award(it, RallySource.TAP, clock++)!!.t }.last()
    private fun MatchSession.game(w: Team) = repeat(4) { award(w, RallySource.TAP, clock++) }
    private fun MatchSession.games(w: Team, n: Int) = repeat(n) { game(w) }
    private val calls = CallSettings(order = CallOrder.OURS_FIRST, announceServer = false)

    @Test fun defaultsAreBestOfThreeAdvantageTiebreakAtSix() {
        val c = MatchConfig()
        assertEquals(2, c.setsToWin)
        assertEquals(DeuceRule.ADVANTAGE, c.deuceRule)
        assertEquals(6, c.gamesPerSet)
        assertEquals(7, c.tiebreakPoints)
    }

    @Test fun ordinaryPointsAndCalls() {
        val m = session()
        m.p(US); assertEquals("15–0", ScoreText.points(m.state))
        m.p(US); m.p(THEM)
        assertEquals("30–15", ScoreText.points(m.state))
        assertEquals("Thirty, fifteen.", Calls.pointCall(m.state, calls).text)
        assertEquals("30–15 points · 0–0 games · 0–0 sets", ScoreText.compact(m.state))
    }

    @Test fun fortyAllAdvantageRule() {
        val m = session()
        m.p(US, US, US, THEM, THEM, THEM)
        assertTrue(m.state.isDeuce)
        assertEquals("40–40", ScoreText.points(m.state))
        assertEquals("Deuce.", Calls.pointCall(m.state, calls).text)
        m.p(US)
        assertEquals("AD–40", ScoreText.points(m.state))
        assertEquals(US, m.state.advantage)
        assertEquals("Advantage Team A.", Calls.pointCall(m.state, calls).text)
        m.p(THEM) // back to deuce
        assertTrue(m.state.isDeuce)
        m.p(THEM)
        assertEquals("40–AD", ScoreText.points(m.state))
        assertEquals("Advantage Team B.", Calls.pointCall(m.state, calls).text)
        val t = m.p(THEM)
        assertEquals(THEM, t.gameWinner)
        assertEquals(0, m.state.gamesUs); assertEquals(1, m.state.gamesThem)
        assertEquals("0–0", ScoreText.points(m.state))
    }

    @Test fun starPointAfterTwoLostAdvantages() {
        val m = session(MatchConfig(deuceRule = DeuceRule.STAR_POINT))
        m.p(US, US, US, THEM, THEM, THEM)
        assertFalse(m.state.isStarPoint)
        m.p(US, THEM)
        assertFalse(m.state.isStarPoint)
        m.p(THEM, US)
        assertTrue(m.state.isStarPoint)
        m.p(THEM)
        assertEquals(1, m.state.gamesThem)
    }

    @Test fun fortyAllGoldenPointRule() {
        val m = session(MatchConfig(deuceRule = DeuceRule.GOLDEN_POINT))
        m.p(US, US, US, THEM, THEM, THEM)
        assertTrue(m.state.isGoldenPoint)
        assertEquals("Deuce. Golden point.", Calls.pointCall(m.state, calls).text)
        assertNull(m.state.advantage)
        val t = m.p(US)
        assertEquals(US, t.gameWinner) // one point decides it, no advantage
        assertEquals(1, m.state.gamesUs)
    }

    @Test fun serviceAlternatesEachGame() {
        val m = session(MatchConfig(firstServer = THEM))
        assertEquals(THEM, m.state.server)
        m.game(US); assertEquals(US, m.state.server)
        m.game(US); assertEquals(THEM, m.state.server)
    }

    @Test fun tiebreakAtSixAllWinByTwo() {
        val m = session()
        repeat(5) { m.game(US); m.game(THEM) } // 5-5
        m.game(US); m.game(THEM) // 6-6
        assertTrue(m.state.inTiebreak)
        assertEquals("Six games all.", Calls.gamesStatus(m.state, calls).text)
        val first = m.state.server
        // Tiebreak serve order: A, B, B, A, A, B, B ...
        val order = mutableListOf(m.state.server)
        repeat(6) { i -> m.p(if (i % 2 == 0) US else THEM); order += m.state.server }
        assertEquals(listOf(first, first.other(), first.other(), first, first, first.other(), first.other()), order)
        assertEquals("TB 3–3", ScoreText.points(m.state))
        m.p(US, US, US) // 6-3
        assertTrue(m.state.inTiebreak)
        m.p(THEM, THEM, THEM) // 6-6
        val notYet = m.p(US) // 7-6 is not enough
        assertNull(notYet.setWinner)
        m.p(THEM, US) // 8-7
        assertTrue(m.state.inTiebreak)
        val t = m.p(US) // 9-7
        assertEquals(US, t.setWinner)
        assertEquals("7–6(7)", m.state.completedSets.single().label())
        assertEquals(1, m.state.setsUs)
        assertEquals(first.other(), m.state.server) // receiver of first TB point serves next set
        assertFalse(m.state.inTiebreak)
    }

    @Test fun tiebreakSevenFive() {
        val m = session()
        repeat(6) { m.game(US); m.game(THEM) }
        repeat(5) { m.p(US); m.p(THEM) } // 5-5
        m.p(US); val t = m.p(US)
        assertEquals(US, t.setWinner)
        assertEquals(SetResult(7, 6, 7, 5), m.state.completedSets.single())
    }

    @Test fun setNeedsTwoGameLead() {
        val m = session()
        repeat(5) { m.game(US); m.game(THEM) }
        val t = m.p(US, US, US, US) // 6-5
        assertNull(t.setWinner)
        val t2 = m.p(US, US, US, US) // 7-5
        assertEquals(US, t2.setWinner)
    }

    @Test fun matchEndsAtTwoSetsAndRejectsFurtherPoints() {
        val m = session()
        m.games(US, 6)
        m.games(THEM, 6)
        assertEquals(1, m.state.setsUs); assertEquals(1, m.state.setsThem)
        m.games(US, 5)
        val t = m.p(US, US, US, US)
        assertEquals(US, t.matchWinner)
        assertTrue(m.state.isOver)
        assertEquals("Final · 6–0 0–6 6–0 · 2–1 sets", ScoreText.compact(m.state))
        assertNull(m.award(THEM, RallySource.VOICE, clock++))
        assertEquals(
            "Game, set and match, Team A. Two sets to one.",
            Calls.afterRally(t, calls).text,
        )
    }

    @Test fun undoAcrossSetBoundary() {
        val m = session()
        repeat(4) { m.game(US); m.game(THEM) } // 4-4
        m.game(US); m.p(US, US, US) // 5-4, 40-0
        val beforeSet = m.state
        val t = m.p(US)
        assertEquals(US, t.setWinner)
        assertEquals(1, m.state.setsUs)
        val u = m.undo()!!
        assertEquals(beforeSet, m.state)
        assertEquals(beforeSet, u.state)
        assertEquals(0, m.state.setsUs)
        assertEquals(5, m.state.gamesUs); assertEquals(4, m.state.gamesThem)
        assertEquals("40–0", ScoreText.points(m.state))
        assertTrue(m.state.completedSets.isEmpty())
        assertEquals("Correction. Forty, love. Team A leads five games to four. First set.", Calls.undo(m.state, calls).text)
    }

    @Test fun undoAcrossMatchEndReopensMatch() {
        val m = session(MatchConfig(setsToWin = 1))
        m.games(THEM, 5); m.p(THEM, THEM, THEM)
        m.p(THEM)
        assertTrue(m.state.isOver)
        m.undo()
        assertFalse(m.state.isOver)
        assertNull(m.record.endedAt)
        assertEquals("0–40", ScoreText.points(m.state))
        assertEquals(5, m.state.gamesThem)
    }

    @Test fun undoOnEmptyMatchIsNoop() {
        assertNull(session().undo())
    }

    @Test fun finalSetMatchTiebreakOption() {
        val m = session(MatchConfig(finalSetMatchTiebreak = true))
        m.games(US, 6); val t = run { m.games(THEM, 5); m.p(THEM, THEM, THEM, THEM) }
        assertTrue(t.matchTiebreakStarted)
        assertTrue(m.state.inMatchTiebreak)
        repeat(9) { m.p(US) }
        assertFalse(m.state.isOver) // 9-0, first to 10
        val end = m.p(US)
        assertEquals(US, end.matchWinner)
        assertEquals("[10–0]", m.state.completedSets.last().label())
    }

    @Test fun replayIsDeterministic() {
        val rnd = java.util.Random(7)
        val rallies = (1..300).map { Rally(if (rnd.nextBoolean()) US else THEM, it.toLong()) }
        val a = PadelScoring.replay(MatchConfig(), rallies)
        val b = PadelScoring.replay(MatchConfig(), rallies)
        assertEquals(a, b)
    }

    @Test fun changeEndsOnOddGames() {
        val m = session()
        m.p(US, US, US)
        val t = m.p(US) // 1-0 -> change ends
        assertTrue(t.changeEnds)
        assertEquals("Game, Team A. Team A leads one game to love. Change ends.", Calls.afterRally(t, calls).text)
        m.p(THEM, THEM, THEM)
        assertFalse(m.p(THEM).changeEnds) // 1-1
    }

    @Test fun fullScoreReadoutMatchesSpec() {
        val m = session()
        m.games(US, 6) // set 1 us
        m.games(THEM, 6) // set 2 them
        repeat(3) { m.game(US); m.game(THEM) }
        m.game(US) // 4-3
        m.p(US, US, THEM)
        assertEquals(
            "Thirty, fifteen. Team A leads four games to three. One set all.",
            Calls.fullScore(m.state, calls).text,
        )
    }

    @Test fun serverFirstCallOrder() {
        val m = session(MatchConfig(firstServer = THEM))
        m.p(US, US, THEM)
        assertEquals("Fifteen, thirty.", Calls.pointCall(m.state, CallSettings(order = CallOrder.SERVER_FIRST)).text)
        assertEquals("Thirty, fifteen.", Calls.pointCall(m.state, calls).text)
    }

    @Test fun customTeamNamesUseTextNotClips() {
        val s = CallSettings(names = TeamNames("Blue", "Red"), order = CallOrder.OURS_FIRST)
        val m = session()
        m.p(US, US, US, THEM, THEM, THEM, US)
        val seg = Calls.pointCall(m.state, s)
        assertEquals("Advantage Blue.", seg.text)
        assertNull(seg.clip)
    }

    @Test fun everyClipUsedInManyRandomMatchesExists() {
        for (lang in Lang.entries) for (seed in 1..60) {
            val catalog = Calls.clipCatalog(lang)
            val rnd = java.util.Random(seed.toLong())
            val cfg = MatchConfig(
                deuceRule = if (seed % 2 == 0) DeuceRule.ADVANTAGE else DeuceRule.GOLDEN_POINT,
                finalSetMatchTiebreak = seed % 3 == 0,
                setsToWin = 1 + seed % 3,
            )
            val m = session(cfg)
            while (!m.state.isOver) {
                val t = m.award(if (rnd.nextInt(100) < 50 + (seed % 7)) US else THEM, RallySource.TAP, clock++)!!.t
                for (order in CallOrder.entries) {
                    val cs = CallSettings(order = order, lang = lang)
                    val segs = Calls.afterRally(t, cs).segs + Calls.fullScore(t.after, cs).segs + Calls.undo(t.after, cs).segs +
                        Calls.whoServes(t.after, cs).segs + Calls.whatSet(t.after, cs).segs + Calls.whatGames(t.after, cs).segs +
                        Calls.noMatch(t.after, cs).segs + Calls.newMatch(cfg, cs).segs
                    for (seg in segs) {
                        if (seg.clip != null) {
                            assertTrue("missing clip ${seg.clip}", seg.clip in catalog)
                            assertEquals("clip text mismatch ${seg.clip}", catalog[seg.clip], seg.text)
                        }
                    }
                }
            }
        }
    }

    @Test fun serverIsAnnouncedBeforeEachGameAndScoreIsServerFirst() {
        val cs = CallSettings()
        val m = session(MatchConfig(firstServer = THEM))
        assertEquals("New match. Love all. Advantage scoring. Team B to serve.", Calls.newMatch(m.record.config, cs).text)
        m.p(US)
        assertEquals("Love, fifteen.", Calls.pointCall(m.state, cs).text) // Team B serves, so their score first
        val t = m.p(US, US, US)
        assertEquals("Game, Team A. Team A leads one game to love. Change ends. Team A to serve.", Calls.afterRally(t, cs).text)
        m.p(US)
        assertEquals("Fifteen, love.", Calls.pointCall(m.state, cs).text)
    }

    @Test fun spanishCalls() {
        val cs = CallSettings(lang = Lang.ES, order = CallOrder.OURS_FIRST)
        val m = session()
        m.p(US); assertEquals("Quince, nada.", Calls.pointCall(m.state, cs).text)
        m.p(THEM); assertEquals("Quince iguales.", Calls.pointCall(m.state, cs).text)
        m.p(US, US, THEM, THEM); assertEquals("Iguales.", Calls.pointCall(m.state, cs).text)
        m.p(THEM); assertEquals("Ventaja para el Equipo B.", Calls.pointCall(m.state, cs).text)
        val t = m.p(THEM)
        assertEquals("Juego para el Equipo B. Gana el Equipo B un juego a cero. Cambio de lado. Saca el Equipo B.", Calls.afterRally(t, cs).text)
        assertEquals("Cero iguales. Gana el Equipo B un juego a cero. Primer set.", Calls.fullScore(m.state, cs).text)
        assertEquals("0–0 puntos · 0–1 juegos · 0–0 sets", ScoreText.compact(m.state, Lang.ES))
        assertEquals("Juego Equipo B", AlertText.of(ScoreEvent.Point(t), TeamNames(), Lang.ES).title)
    }

    @Test fun setServerAndRuleChangeKeepEveryRally() {
        val m = session()
        m.p(US, THEM, US)
        assertEquals(US, m.state.server)
        assertTrue(m.setServer(THEM))
        assertEquals(THEM, m.state.server)
        assertEquals("30–15", ScoreText.points(m.state))
        assertFalse(m.setServer(THEM))
        m.p(US, THEM, THEM) // 40-40
        m.updateConfig(m.record.config.copy(deuceRule = DeuceRule.GOLDEN_POINT))
        assertTrue(m.state.isGoldenPoint)
        assertEquals(3, m.pointsWon(US)); assertEquals(3, m.pointsWon(THEM))
    }
}
