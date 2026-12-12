package app.padelumpire.engine

/**
 * A score set by hand on the "Edit score" screen: the finished sets, the games of the set being played
 * and the points of the game being played (raw counts: 3-3 is 40-40, 4-3 is advantage; tiebreak points as they are).
 * [server] is who serves the next point, or null to keep it as it falls.
 */
data class ScoreTarget(
    val sets: List<SetResult> = emptyList(),
    val gamesUs: Int = 0,
    val gamesThem: Int = 0,
    val pointsUs: Int = 0,
    val pointsThem: Int = 0,
    val server: Team? = null,
) {
    companion object {
        fun of(s: MatchState) = ScoreTarget(s.completedSets, s.gamesUs, s.gamesThem, s.pointsUs, s.pointsThem, if (s.isOver) null else s.server)
    }
}

/**
 * Turns a hand-set score back into rallies, so the one scoring engine, the calls and the serve rotation all keep working.
 * Real rallies are kept wherever they still fit: going back keeps the rallies up to that score, and adding a missed
 * point or game keeps everything before it. Only the missing part is filled in, as rallies marked [RallySource.EDIT].
 */
object ScoreEdit {
    private const val MAX_STEPS = 2_000

    /** A finished set as the editor offers it: 7-6 gets a 7-5 tiebreak to the winner, match tiebreaks keep their points. */
    fun set(us: Int, them: Int, config: MatchConfig): SetResult {
        val g = config.gamesPerSet
        return if (maxOf(us, them) == g + 1 && minOf(us, them) == g) {
            val tb = config.tiebreakPoints
            if (us > them) SetResult(us, them, tb, tb - 2) else SetResult(us, them, tb - 2, tb)
        } else SetResult(us, them)
    }

    /** True when [s] is a set that can have been won under [config]. */
    fun isFinished(s: SetResult, config: MatchConfig): Boolean {
        if (s.matchTiebreak) return true
        val g = config.gamesPerSet
        val hi = maxOf(s.us, s.them); val lo = minOf(s.us, s.them)
        return (hi == g && lo <= g - 2) || (hi == g + 1 && (lo == g - 1 || lo == g))
    }

    /**
     * The rallies (and rules, as the first server may change) that reach [t], or null when that score cannot happen.
     * [rallies] are the match's real rallies, kept as far as they fit.
     */
    fun build(config: MatchConfig, rallies: List<Rally>, t: ScoreTarget, nowMs: Long): Pair<MatchConfig, List<Rally>>? {
        val firsts = listOf(config.firstServer, config.firstServer.other())
        for (first in firsts) {
            val cfg = config.copy(firstServer = first)
            // States after each prefix of the real rallies, newest first: keep as many real rallies as possible.
            val states = ArrayList<MatchState>(rallies.size + 1)
            var s = PadelScoring.initial(cfg)
            states += s
            for (r in rallies) { if (s.isOver) break; s = PadelScoring.award(s, r.winner).after; states += s }
            for (k in states.indices.reversed()) {
                val base = states[k]
                val fill = fill(base, t) ?: continue
                val out = rallies.take(k) + fill.mapIndexed { i, w -> Rally(w, nowMs + i, RallySource.EDIT) }
                val end = PadelScoring.replay(cfg, out)
                if (matches(end, t)) return cfg to out
                // The serve did not come out right with this first server: try the other one.
                if (matches(end, t.copy(server = null))) break
            }
        }
        return null
    }

    private fun matches(s: MatchState, t: ScoreTarget): Boolean =
        s.completedSets == t.sets && s.gamesUs == t.gamesUs && s.gamesThem == t.gamesThem &&
            s.pointsUs == t.pointsUs && s.pointsThem == t.pointsThem && (t.server == null || s.isOver || s.server == t.server)

    /** Point winners that take [base] to [t], or null if [base] is not on the way there. */
    private fun fill(base: MatchState, t: ScoreTarget): List<Team>? {
        val done = base.completedSets
        if (done.size > t.sets.size || done != t.sets.take(done.size)) return null
        val b = Builder(base)
        // A set already under way must finish (or carry on) from where it is; points mid-game only carry on in the same game.
        for (i in done.size until t.sets.size) if (!b.finishSet(t.sets[i])) return null
        if (!b.current(t)) return null
        return b.out
    }

    private class Builder(var s: MatchState) {
        val out = ArrayList<Team>()
        private var steps = 0

        fun point(w: Team): Boolean {
            if (s.isOver || ++steps > MAX_STEPS) return false
            s = PadelScoring.award(s, w).after; out += w; return true
        }


        /** Would [w] winning the next point end the current game (or tiebreak)? */
        private fun pointEndsGame(w: Team): Boolean = s.isOver || PadelScoring.award(s, w, simulate = true).gameWinner != null

        /** Would [w] winning a whole game from here end the set? */
        private fun gameEndsSet(w: Team): Boolean {
            var x = s; val n = x.completedSets.size
            repeat(8) {
                if (x.isOver) return true
                val tr = PadelScoring.award(x, w, simulate = true); x = tr.after
                if (tr.setWinner != null) return true
                if (tr.gameWinner != null) return x.completedSets.size != n
            }
            return false
        }

        private fun game(w: Team): Boolean {
            val g = s.gamesUs + s.gamesThem; val n = s.completedSets.size
            while (s.gamesUs + s.gamesThem == g && s.completedSets.size == n && !s.isOver) if (!point(w)) return false
            return true
        }

        /**
         * Steps toward [tu]-[tt] one unit (point or game) at a time: the team with more to go first, never ending the
         * game or set early. With [finish], the last unit must end it.
         */
        private fun reach(cur: () -> Pair<Int, Int>, tu: Int, tt: Int, unit: (Team) -> Boolean, ends: (Team) -> Boolean, finish: Boolean): Boolean {
            while (true) {
                val (cu, ct) = cur()
                val ru = tu - cu; val rt = tt - ct
                if (ru == 0 && rt == 0) return true
                if (ru < 0 || rt < 0) return false
                val last = ru + rt == 1
                val order = if (ru >= rt) listOf(Team.US, Team.THEM) else listOf(Team.THEM, Team.US)
                val pick = order.firstOrNull { w ->
                    (if (w == Team.US) ru else rt) > 0 && (if (last && finish) ends(w) else !ends(w))
                } ?: return false
                if (!unit(pick)) return false
                // The finishing unit resets the count (a new game or set starts), so stop here.
                if (last && finish) return true
            }
        }

        fun finishSet(r: SetResult): Boolean {
            val n = s.completedSets.size
            if (r.matchTiebreak || s.inMatchTiebreak) {
                if (!s.inMatchTiebreak || !r.matchTiebreak) return false
                return reach({ s.pointsUs to s.pointsThem }, r.tiebreakUs ?: return false, r.tiebreakThem ?: return false, ::point, ::pointEndsGame, true) &&
                    s.completedSets.size == n + 1
            }
            val g = s.config.gamesPerSet
            if (r.tiebreakUs != null && r.tiebreakThem != null) {
                if (!s.inTiebreak && !reach({ s.gamesUs to s.gamesThem }, g, g, ::game, ::gameEndsSet, false)) return false
                if (!s.inTiebreak) return false
                return reach({ s.pointsUs to s.pointsThem }, r.tiebreakUs, r.tiebreakThem, ::point, ::pointEndsGame, true) && s.completedSets.size == n + 1
            }
            if (!finishGame()) return false
            return reach({ s.gamesUs to s.gamesThem }, r.us, r.them, ::game, ::gameEndsSet, true) && s.completedSets.size == n + 1
        }

        /** A game left half played can only be finished; give it to whoever leads (or to Team A at level). */
        private fun finishGame(): Boolean {
            if (s.pointsUs == 0 && s.pointsThem == 0) return true
            if (s.inTiebreak) return false
            val w = if (s.pointsThem > s.pointsUs) Team.THEM else Team.US
            return game(w)
        }

        fun current(t: ScoreTarget): Boolean {
            if (s.isOver) return t.gamesUs == 0 && t.gamesThem == 0 && t.pointsUs == 0 && t.pointsThem == 0
            if (s.inMatchTiebreak) return t.gamesUs == 0 && t.gamesThem == 0 &&
                reach({ s.pointsUs to s.pointsThem }, t.pointsUs, t.pointsThem, ::point, ::pointEndsGame, false)
            val samePointsGame = s.gamesUs == t.gamesUs && s.gamesThem == t.gamesThem
            if (!samePointsGame && !finishGame()) return false
            val g = s.config.gamesPerSet
            if (!s.inTiebreak && !reach({ s.gamesUs to s.gamesThem }, t.gamesUs, t.gamesThem, ::game, ::gameEndsSet, false)) return false
            if (s.gamesUs != t.gamesUs || s.gamesThem != t.gamesThem) return false
            if (s.inTiebreak != (t.gamesUs == g && t.gamesThem == g)) return false
            return reach({ s.pointsUs to s.pointsThem }, t.pointsUs, t.pointsThem, ::point, ::pointEndsGame, false)
        }
    }
}
