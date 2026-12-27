package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineTest {
    private fun record(cfg: MatchConfig, vararg w: Team) =
        MatchRecord(startedAt = 0, config = cfg, rallies = w.mapIndexed { i, t -> Rally(t, i * 1000L) },
            lineup = Lineup("Ana", "Bea", "Carl", "Dan", firstServerUs = Side.RIGHT, firstServerThem = Side.LEFT))

    @Test fun serversTakeTurnsByPlayer() {
        // Four love games: US serves game 1 (right player), THEM game 2 (left), US game 3 (left), THEM game 4 (right).
        val pts = Timeline.of(record(MatchConfig(), *Array(16) { US }))
        assertEquals(US to Side.RIGHT, pts[0].server to pts[0].serverSide)
        assertEquals(THEM to Side.LEFT, pts[4].server to pts[4].serverSide)
        assertEquals(US to Side.LEFT, pts[8].server to pts[8].serverSide)
        assertEquals(THEM to Side.RIGHT, pts[12].server to pts[12].serverSide)
        assertEquals(US, pts[3].gameWinner)
        assertEquals("40–0", pts[3].label)
    }

    @Test fun breakAndGoldenPointsAreMarked() {
        val pts = Timeline.of(record(MatchConfig(deuceRule = DeuceRule.GOLDEN_POINT), US, US, US, THEM, THEM, THEM, THEM))
        // 40-0 for the server is not a break point; at 40-40 golden point the receiver can break.
        assertFalse(pts[3].breakPoint)
        assertTrue(pts[6].goldenPoint)
        assertTrue(pts[6].breakPoint)
        assertTrue(pts[6].pressure)
        assertEquals(THEM, pts[6].gameWinner)
    }

    @Test fun setAndMatchPoints() {
        // One set to win: 5-0 then 40-0 is set and match point.
        val pts = Timeline.of(record(MatchConfig(setsToWin = 1), *Array(24) { US }))
        assertTrue(pts[23].setPoint)
        assertTrue(pts[23].matchPoint)
        assertEquals(US, pts[23].matchWinner)
        assertFalse(pts[19].matchPoint)
    }

    @Test fun boxesAndGamePoints() {
        val pts = Timeline.of(record(MatchConfig(), US, US, US, THEM))
        assertEquals(listOf(Side.RIGHT, Side.LEFT, Side.RIGHT, Side.LEFT), pts.map { it.box })
        assertTrue(pts[3].gamePointUs)
        assertFalse(pts[3].gamePointThem)
    }
}
