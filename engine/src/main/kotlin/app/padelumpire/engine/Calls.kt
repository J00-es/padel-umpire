package app.padelumpire.engine

import kotlinx.serialization.Serializable

/** One spoken piece. [clip] names a pre-rendered voice clip; [text] is what is said (and the TTS fallback). */
data class Seg(val clip: String?, val text: String)

data class Announcement(val segs: List<Seg>) {
    val text: String get() = segs.joinToString(" ") { it.text }
}

@Serializable
enum class CallOrder { OURS_FIRST, SERVER_FIRST }

@Serializable
data class TeamNames(val us: String = "Us", val them: String = "Them") {
    /** Pre-rendered clips only exist for the default "us / them" wording. */
    val isDefault: Boolean get() = us.equals("Us", true) && them.equals("Them", true)
    fun of(t: Team) = if (t == Team.US) us else them
}

data class CallSettings(
    val names: TeamNames = TeamNames(),
    val order: CallOrder = CallOrder.OURS_FIRST,
    val announceChangeEnds: Boolean = true,
)

/**
 * Builds everything the umpire says. Calm British umpire wording; short calls for ordinary rallies.
 */
object Calls {
    private val WORDS = listOf(
        "love", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty",
    )
    private val POINT_WORDS = listOf("love", "fifteen", "thirty", "forty")
    const val MAX_TB_CLIP = 10

    fun num(n: Int, zero: String = "love"): String = if (n == 0) zero else WORDS.getOrElse(n) { n.toString() }
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    private fun first(state: MatchState, s: CallSettings): Team =
        if (s.order == CallOrder.SERVER_FIRST) state.server else Team.US

    /** The short call after an ordinary rally, e.g. "Thirty, fifteen." */
    fun pointCall(state: MatchState, s: CallSettings): Seg {
        val a = first(state, s)
        val b = a.other()
        val pa = state.points(a)
        val pb = state.points(b)
        if (state.inTiebreak) {
            return if (pa == pb) {
                Seg(if (pa <= MAX_TB_CLIP) "tb_all_$pa" else null, "${cap(num(pa, "zero"))} all.")
            } else {
                val clip = if (pa <= MAX_TB_CLIP && pb <= MAX_TB_CLIP) "tb_${pa}_$pb" else null
                Seg(clip, "${cap(num(pa, "zero"))}, ${num(pb, "zero")}.")
            }
        }
        if (state.isGoldenPoint) return Seg("golden_point", "Deuce. Golden point.")
        if (state.isDeuce) return Seg("deuce", "Deuce.")
        state.advantage?.let { adv ->
            return if (s.names.isDefault) {
                Seg(if (adv == Team.US) "adv_us" else "adv_them", "Advantage ${if (adv == Team.US) "us" else "them"}.")
            } else Seg(null, "Advantage ${s.names.of(adv)}.")
        }
        val ia = minOf(pa, 3)
        val ib = minOf(pb, 3)
        return if (ia == ib) Seg("pts_all_$ia", "${cap(POINT_WORDS[ia])} all.")
        else Seg("pts_${ia}_$ib", "${cap(POINT_WORDS[ia])}, ${POINT_WORDS[ib]}.")
    }

    fun gamesStatus(state: MatchState, s: CallSettings): Seg {
        val gu = state.gamesUs
        val gt = state.gamesThem
        if (gu == gt) {
            return if (gu == 0) Seg("games_all_0", "New set.") else Seg("games_all_$gu", "${cap(num(gu))} ${if (gu == 1) "game" else "games"} all.")
        }
        val leader = if (gu > gt) Team.US else Team.THEM
        val hi = maxOf(gu, gt)
        val lo = minOf(gu, gt)
        val game = if (hi == 1) "game" else "games"
        return if (s.names.isDefault) {
            val who = if (leader == Team.US) "We" else "They"
            Seg("games_lead_${if (leader == Team.US) "us" else "them"}_${hi}_$lo", "$who lead ${num(hi)} $game to ${num(lo)}.")
        } else Seg(null, "${s.names.of(leader)} lead ${num(hi)} $game to ${num(lo)}.")
    }

    fun setsStatus(state: MatchState, s: CallSettings): Seg? {
        val su = state.setsUs
        val st = state.setsThem
        if (state.config.setsToWin == 1) return null
        if (su == 0 && st == 0) return Seg("sets_first", "First set.")
        if (su == st) return Seg("sets_all_$su", "${cap(num(su))} set${if (su > 1) "s" else ""} all.")
        val leader = if (su > st) Team.US else Team.THEM
        val hi = maxOf(su, st)
        val lo = minOf(su, st)
        val set = if (hi == 1) "set" else "sets"
        return if (s.names.isDefault) {
            val who = if (leader == Team.US) "We" else "They"
            Seg("sets_lead_${if (leader == Team.US) "us" else "them"}_${hi}_$lo", "$who lead ${num(hi)} $set to ${num(lo)}.")
        } else Seg(null, "${s.names.of(leader)} lead ${num(hi)} $set to ${num(lo)}.")
    }

    /** What the umpire says after a rally. */
    fun afterRally(t: Transition, s: CallSettings): Announcement {
        val st = t.after
        val out = ArrayList<Seg>()
        val def = s.names.isDefault
        val wKey = if (t.pointWinner == Team.US) "us" else "them"
        when {
            t.matchWinner != null -> {
                val w = t.matchWinner
                val ws = st.sets(w)
                val ls = st.sets(w.other())
                val sets = "${num(ws)} set${if (ws == 1) "" else "s"} to ${num(ls)}"
                if (def) {
                    out += Seg("match_${wKey}_${ws}_$ls",
                        "Game, set and match. ${if (w == Team.US) "We win" else "They win"}, $sets.")
                } else out += Seg(null, "Game, set and match, ${s.names.of(w)}. $sets.")
            }
            t.setWinner != null -> {
                val r = st.completedSets.last()
                val w = t.setWinner
                if (r.matchTiebreak) {
                    out += if (def) Seg("set_${wKey}_tb", "Set to ${if (w == Team.US) "us" else "them"}.")
                    else Seg(null, "Set to ${s.names.of(w)}.")
                } else {
                    val wg = if (w == Team.US) r.us else r.them
                    val lg = if (w == Team.US) r.them else r.us
                    out += if (def) Seg("set_${wKey}_${wg}_$lg", "Set to ${if (w == Team.US) "us" else "them"}, ${num(wg)} ${num(lg)}.")
                    else Seg(null, "Set to ${s.names.of(w)}, ${num(wg)} ${num(lg)}.")
                }
                setsStatus(st, s)?.let { out += it }
                if (t.matchTiebreakStarted) out += Seg("match_tiebreak", "Match tiebreak.")
                if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", "Change ends.")
            }
            t.gameWinner != null -> {
                out += if (def) Seg("game_$wKey", if (t.pointWinner == Team.US) "Our game." else "Their game.")
                else Seg(null, "Game, ${s.names.of(t.pointWinner)}.")
                out += gamesStatus(st, s)
                if (t.tiebreakStarted) out += Seg("tiebreak", "Tiebreak.")
                if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", "Change ends.")
            }
            else -> {
                out += pointCall(st, s)
                if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", "Change ends.")
            }
        }
        return Announcement(out)
    }

    /** "What's the score?" — reads points, games in this set and sets, changing nothing. */
    fun fullScore(state: MatchState, s: CallSettings): Announcement {
        if (state.isOver) {
            val w = state.winner!!
            val sets = state.completedSets.joinToString(", ") { r ->
                if (r.matchTiebreak) "match tiebreak ${r.tiebreakUs} ${r.tiebreakThem}" else "${num(r.us)} ${num(r.them)}"
            }
            val who = if (s.names.isDefault) (if (w == Team.US) "We won" else "They won") else "${s.names.of(w)} won"
            return Announcement(listOf(Seg(null, "Match over. $who, ${num(state.sets(w))} sets to ${num(state.sets(w.other()))}. $sets.")))
        }
        val out = ArrayList<Seg>()
        if (state.inMatchTiebreak) out += Seg("match_tiebreak", "Match tiebreak.")
        else if (state.inTiebreak) out += Seg("tiebreak", "Tiebreak.")
        out += pointCall(state, s)
        if (!state.inMatchTiebreak) out += gamesStatus(state, s)
        setsStatus(state, s)?.let { out += it }
        return Announcement(out)
    }

    fun undo(state: MatchState, s: CallSettings): Announcement =
        Announcement(listOf(Seg("correction", "Correction.")) + fullScore(state, s).segs)

    fun newMatch(config: MatchConfig): Announcement {
        val rule = if (config.deuceRule == DeuceRule.ADVANTAGE) Seg("rules_adv", "Advantage scoring.")
        else Seg("rules_golden", "Golden point scoring.")
        return Announcement(listOf(Seg("new_match", "New match. Love all."), rule))
    }

    /** Every clip the app can play, with its text. Used to render the bundled voice. */
    fun clipCatalog(): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        for (a in 0..3) for (b in 0..3) {
            if (a == b) m["pts_all_$a"] = "${cap(POINT_WORDS[a])} all."
            else m["pts_${a}_$b"] = "${cap(POINT_WORDS[a])}, ${POINT_WORDS[b]}."
        }
        m["deuce"] = "Deuce."
        m["golden_point"] = "Deuce. Golden point."
        m["adv_us"] = "Advantage us."
        m["adv_them"] = "Advantage them."
        m["game_us"] = "Our game."
        m["game_them"] = "Their game."
        m["games_all_0"] = "New set."
        for (g in 1..6) m["games_all_$g"] = "${cap(num(g))} ${if (g == 1) "game" else "games"} all."
        for (who in listOf("us", "them")) for (hi in 1..7) for (lo in 0 until hi) {
            if (hi == 7 && lo < 5) continue
            val w = if (who == "us") "We" else "They"
            m["games_lead_${who}_${hi}_$lo"] = "$w lead ${num(hi)} ${if (hi == 1) "game" else "games"} to ${num(lo)}."
        }
        m["tiebreak"] = "Tiebreak."
        m["match_tiebreak"] = "Match tiebreak."
        for (a in 0..MAX_TB_CLIP) for (b in 0..MAX_TB_CLIP) {
            if (a == b) m["tb_all_$a"] = "${cap(num(a, "zero"))} all."
            else m["tb_${a}_$b"] = "${cap(num(a, "zero"))}, ${num(b, "zero")}."
        }
        for (who in listOf("us", "them")) {
            for ((wg, lg) in listOf(6 to 0, 6 to 1, 6 to 2, 6 to 3, 6 to 4, 7 to 5, 7 to 6)) {
                m["set_${who}_${wg}_$lg"] = "Set to $who, ${num(wg)} ${num(lg)}."
            }
            m["set_${who}_tb"] = "Set to $who."
            for (hi in 1..2) for (lo in 0 until hi) {
                val w = if (who == "us") "We" else "They"
                m["sets_lead_${who}_${hi}_$lo"] = "$w lead ${num(hi)} ${if (hi == 1) "set" else "sets"} to ${num(lo)}."
            }
            for ((ws, ls) in listOf(1 to 0, 2 to 0, 2 to 1, 3 to 0, 3 to 1, 3 to 2)) {
                m["match_${who}_${ws}_$ls"] = "Game, set and match. ${if (who == "us") "We win" else "They win"}, " +
                    "${num(ws)} set${if (ws == 1) "" else "s"} to ${num(ls)}."
            }
        }
        m["sets_first"] = "First set."
        m["sets_all_1"] = "One set all."
        m["sets_all_2"] = "Two sets all."
        m["change_ends"] = "Change ends."
        m["correction"] = "Correction."
        m["new_match"] = "New match. Love all."
        m["rules_adv"] = "Advantage scoring."
        m["rules_golden"] = "Golden point scoring."
        m["listening"] = "Listening."
        m["mic_attention"] = "Microphone needs attention."
        m["preview"] = "Good afternoon. I'll be your umpire today. Thirty, fifteen. We lead four games to three. One set all."
        return m
    }
}
