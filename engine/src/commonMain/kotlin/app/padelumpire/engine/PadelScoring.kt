package app.padelumpire.engine

/**
 * The single deterministic padel scoring engine. Voice, taps, spoken readouts,
 * notifications and analysis all go through here. Pure Kotlin, no Android.
 */
object PadelScoring {

    fun initial(config: MatchConfig): MatchState = MatchState(config = config, server = config.firstServer)

    /** Replays a rally list from scratch. Undo is "replay all but the last rally". */
    fun replay(config: MatchConfig, rallies: List<Rally>): MatchState {
        var s = initial(config)
        for (r in rallies) {
            if (s.isOver) break
            s = award(s, r.winner).after
        }
        return s
    }

    /** All transitions of a match, in order (used by analysis). */
    fun transitions(config: MatchConfig, rallies: List<Rally>): List<Transition> {
        val out = ArrayList<Transition>(rallies.size)
        var s = initial(config)
        for (r in rallies) {
            if (s.isOver) break
            val t = award(s, r.winner)
            out += t
            s = t.after
        }
        return out
    }

    fun award(state: MatchState, winner: Team, simulate: Boolean = false): Transition {
        check(!state.isOver) { "Match is already over" }
        val cfg = state.config
        var pUs = state.pointsUs + if (winner == Team.US) 1 else 0
        var pThem = state.pointsThem + if (winner == Team.THEM) 1 else 0
        val p = if (winner == Team.US) pUs else pThem
        val o = if (winner == Team.US) pThem else pUs
        val rallies = state.ralliesPlayed + 1

        if (state.inTiebreak) {
            val target = if (state.inMatchTiebreak) cfg.matchTiebreakPoints else cfg.tiebreakPoints
            val first = state.tiebreakFirstServer ?: state.server
            if (p >= target && p - o >= 2) {
                val result = if (state.inMatchTiebreak) {
                    SetResult(
                        us = if (winner == Team.US) 1 else 0,
                        them = if (winner == Team.THEM) 1 else 0,
                        tiebreakUs = pUs, tiebreakThem = pThem, matchTiebreak = true,
                    )
                } else {
                    SetResult(
                        us = state.gamesUs + if (winner == Team.US) 1 else 0,
                        them = state.gamesThem + if (winner == Team.THEM) 1 else 0,
                        tiebreakUs = pUs, tiebreakThem = pThem,
                    )
                }
                // The team that received first in the tiebreak serves the next game.
                return finishSet(state, winner, result, nextServer = first.other(), rallies = rallies, simulate = simulate)
            }
            val n = pUs + pThem
            val nextServer = if (((n + 1) / 2) % 2 == 0) first else first.other()
            val after = state.copy(pointsUs = pUs, pointsThem = pThem, server = nextServer, ralliesPlayed = rallies)
            return Transition(state, after, winner, changeEnds = n % 6 == 0)
        }

        val gameWon = when (cfg.deuceRule) {
            DeuceRule.GOLDEN_POINT -> p >= 4 && p > o
            DeuceRule.ADVANTAGE -> p >= 4 && p - o >= 2
            DeuceRule.STAR_POINT -> (p >= 4 && p - o >= 2) || state.isStarPoint
        }
        if (!gameWon) {
            val after = state.copy(pointsUs = pUs, pointsThem = pThem, ralliesPlayed = rallies)
            return Transition(state, after, winner)
        }

        val gUs = state.gamesUs + if (winner == Team.US) 1 else 0
        val gThem = state.gamesThem + if (winner == Team.THEM) 1 else 0
        val g = if (winner == Team.US) gUs else gThem
        val og = if (winner == Team.US) gThem else gUs
        val nextServer = state.server.other()

        if (g >= cfg.gamesPerSet && g - og >= 2) {
            return finishSet(state, winner, SetResult(gUs, gThem), nextServer, rallies, simulate)
                .copy(gameWinner = winner)
        }
        val tiebreak = gUs == cfg.gamesPerSet && gThem == cfg.gamesPerSet
        val after = state.copy(
            pointsUs = 0, pointsThem = 0, gamesUs = gUs, gamesThem = gThem,
            server = nextServer, inTiebreak = tiebreak,
            tiebreakFirstServer = if (tiebreak) nextServer else null,
            ralliesPlayed = rallies,
        )
        return Transition(
            state, after, winner, gameWinner = winner,
            tiebreakStarted = tiebreak, changeEnds = (gUs + gThem) % 2 == 1,
        )
    }

    private fun finishSet(
        state: MatchState, winner: Team, result: SetResult, nextServer: Team, rallies: Int, simulate: Boolean,
    ): Transition {
        val cfg = state.config
        val sUs = state.setsUs + if (winner == Team.US) 1 else 0
        val sThem = state.setsThem + if (winner == Team.THEM) 1 else 0
        val matchOver = sUs >= cfg.setsToWin || sThem >= cfg.setsToWin
        val matchTb = !matchOver && cfg.finalSetMatchTiebreak &&
            sUs == cfg.setsToWin - 1 && sThem == cfg.setsToWin - 1
        val after = state.copy(
            pointsUs = 0, pointsThem = 0, gamesUs = 0, gamesThem = 0,
            setsUs = sUs, setsThem = sThem,
            completedSets = state.completedSets + result,
            inTiebreak = matchTb, inMatchTiebreak = matchTb,
            server = nextServer,
            tiebreakFirstServer = if (matchTb) nextServer else null,
            winner = if (matchOver) winner else null,
            ralliesPlayed = rallies,
        )
        val totalGames = if (result.matchTiebreak) 0 else result.us + result.them
        return Transition(
            state, after, winner,
            gameWinner = winner, setWinner = winner,
            matchWinner = if (matchOver) winner else null,
            matchTiebreakStarted = matchTb,
            changeEnds = !matchOver && totalGames % 2 == 1,
        )
    }
}
