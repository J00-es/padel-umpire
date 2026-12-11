package app.padelumpire.engine

/** Compact score strings shared by the screen, notifications and exports. Always "us–them" order. */
object ScoreText {
    const val DASH = "–"

    fun points(s: MatchState): String =
        if (s.inTiebreak) "TB ${s.pointsUs}$DASH${s.pointsThem}" else "${s.pointLabel(Team.US)}$DASH${s.pointLabel(Team.THEM)}"

    fun games(s: MatchState) = "${s.gamesUs}$DASH${s.gamesThem}"
    fun sets(s: MatchState) = "${s.setsUs}$DASH${s.setsThem}"
    fun completedSets(s: MatchState) = s.completedSets.joinToString(" ") { it.label() }

    /** e.g. "30–15 points · 4–3 games · 1–1 sets" */
    fun compact(s: MatchState): String {
        if (s.isOver) return "Final · ${completedSets(s)} · ${sets(s)} sets"
        return "${points(s)} points · ${games(s)} games · ${sets(s)} sets"
    }
}

sealed interface ScoreEvent {
    val state: MatchState
    data class Point(val t: Transition) : ScoreEvent { override val state get() = t.after }
    data class Undo(override val state: MatchState, val removed: Rally) : ScoreEvent
    data class NewMatch(override val state: MatchState) : ScoreEvent
    data class Reset(override val state: MatchState) : ScoreEvent
}

data class AlertPayload(val title: String, val text: String, val subText: String?)

/** Text for the Fitbit-mirrored Android notification. One per score change; none for score readouts. */
object AlertText {
    fun of(e: ScoreEvent, names: TeamNames): AlertPayload {
        val s = e.state
        val title = when (e) {
            is ScoreEvent.Point -> {
                val t = e.t
                val who = names.of(t.pointWinner)
                when {
                    t.matchWinner != null -> "Match ${names.of(t.matchWinner)}"
                    t.setWinner != null -> "Set ${names.of(t.setWinner)}"
                    t.gameWinner != null -> "Game $who"
                    else -> "Point $who"
                }
            }
            is ScoreEvent.Undo -> "Undo"
            is ScoreEvent.NewMatch -> "New match"
            is ScoreEvent.Reset -> "Match reset"
        }
        val sub = if (s.completedSets.isNotEmpty() && !s.isOver) "Sets: ${ScoreText.completedSets(s)}" else null
        return AlertPayload(title, ScoreText.compact(s), sub)
    }
}
