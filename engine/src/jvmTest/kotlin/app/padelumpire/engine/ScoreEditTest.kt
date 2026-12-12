package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreEditTest {
    private val cfg = MatchConfig()
    private fun session(vararg w: Team) = MatchSession(MatchRecord(startedAt = 0, config = cfg, rallies = w.map { Rally(it, 0) }))
    private fun games(t: Team, n: Int) = Array(4 * n) { t }

    private fun check(s: MatchSession, t: ScoreTarget) {
        assertTrue("setScore $t", s.setScore(t, 1000))
        val st = s.state
        assertEquals(t.sets, st.completedSets)
        assertEquals(t.gamesUs to t.gamesThem, st.gamesUs to st.gamesThem)
        assertEquals(t.pointsUs to t.pointsThem, st.pointsUs to st.pointsThem)
        if (t.server != null) assertEquals(t.server, st.server)
    }

    @Test fun theUsersScreenshotScore() {
        // Set 1 won 6-2, set 2 at 5-0, 40-15, Team A serving.
        val t = ScoreTarget(listOf(SetResult(6, 2)), 5, 0, 3, 1, US)
        check(session(), t)
        check(session(THEM, US, US), t)
        check(session(*games(THEM, 9)), t)
    }

    @Test fun everyScoreInASetCanBeSet() {
        for (gu in 0..6) for (gt in 0..6) for (pu in 0..4) for (pt in 0..4) {
            if (gu == 6 && gt < 5 || gt == 6 && gu < 5) continue
            val tb = gu == 6 && gt == 6
            if (!tb && (pu == 4 && pt != 3 || pt == 4 && pu != 3)) continue
            for (server in listOf(US, THEM)) check(session(US, THEM), ScoreTarget(emptyList(), gu, gt, pu, pt, server))
        }
    }

    @Test fun finishedSetsIncludingTiebreaks() {
        val sets = listOf(ScoreEdit.set(7, 6, cfg), ScoreEdit.set(4, 6, cfg))
        check(MatchSession(MatchRecord(startedAt = 0, config = MatchConfig(setsToWin = 3))), ScoreTarget(sets, 2, 2, 0, 0, THEM))
        check(session(), ScoreTarget(listOf(ScoreEdit.set(7, 5, cfg)), 0, 0, 0, 0))
    }

    @Test fun goingBackKeepsTheRealRallies() {
        val s = session(US, THEM, US, US, US, THEM) // game to A, then 0-15 in game 2
        val first = s.record.rallies
        check(s, ScoreTarget(emptyList(), 1, 0, 0, 0))
        assertEquals(first.take(5), s.record.rallies)
        assertTrue(s.record.rallies.none { it.source == RallySource.EDIT })
    }

    @Test fun addingAMissedPointKeepsEverythingBefore() {
        val s = session(US, THEM, US)
        val first = s.record.rallies
        check(s, ScoreTarget(emptyList(), 0, 0, 3, 1))
        assertEquals(first, s.record.rallies.take(3))
        assertEquals(RallySource.EDIT, s.record.rallies.last().source)
    }

    @Test fun backToLoveAllAndImpossibleScores() {
        val s = session(*games(US, 3))
        check(s, ScoreTarget())
        assertTrue(s.record.rallies.isEmpty())
        assertFalse(s.setScore(ScoreTarget(listOf(SetResult(6, 5)), 0, 0, 0, 0), 0))
        assertFalse(s.setScore(ScoreTarget(emptyList(), 0, 0, 5, 0), 0))
        assertFalse(MatchSession(MatchRecord(startedAt = 0, config = cfg.copy(deuceRule = DeuceRule.GOLDEN_POINT)))
            .setScore(ScoreTarget(emptyList(), 0, 0, 4, 3), 0))
    }

    @Test fun undoRightAfterAnEditPutsItBack() {
        val s = session(US, US, THEM)
        val before = s.record.rallies
        check(s, ScoreTarget(emptyList(), 4, 1, 0, 0))
        assertTrue(s.canUndoEdit)
        assertNotNull(s.undoEdit())
        assertEquals(before, s.record.rallies)
        assertNull(s.undoEdit())
        // After a point the edit is part of the match and undo removes points one by one.
        check(s, ScoreTarget(emptyList(), 4, 1, 0, 0))
        s.award(US, RallySource.TAP, 0)
        assertFalse(s.canUndoEdit)
    }

    @Test fun finishingTheMatchByEdit() {
        val s = session()
        check(s, ScoreTarget(listOf(SetResult(6, 0), SetResult(6, 1)), 0, 0, 0, 0))
        assertEquals(US, s.state.winner)
    }
}

