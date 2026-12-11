package app.padelumpire.engine

/** Compact score strings shared by the screen, notifications and exports. Always "us–them" order. */
object ScoreText {
    const val DASH = "–"

    fun points(s: MatchState): String =
        if (s.inTiebreak) "TB ${s.pointsUs}$DASH${s.pointsThem}" else "${s.pointLabel(Team.US)}$DASH${s.pointLabel(Team.THEM)}"

    fun games(s: MatchState) = "${s.gamesUs}$DASH${s.gamesThem}"
    fun sets(s: MatchState) = "${s.setsUs}$DASH${s.setsThem}"
    fun completedSets(s: MatchState) = s.completedSets.joinToString(" ") { it.label() }

    /** e.g. "30–15 points · 4–3 games · 1–1 sets" / "30–15 puntos · 4–3 juegos · 1–1 sets" */
    fun compact(s: MatchState, lang: Lang = Lang.EN): String {
        if (s.isOver) return "Final · ${completedSets(s)} · ${sets(s)} sets"
        return "${points(s)} ${lang.t("points", "puntos")} · ${games(s)} ${lang.t("games", "juegos")} · ${sets(s)} sets"
    }
}

sealed interface ScoreEvent {
    val state: MatchState
    data class Point(val t: Transition) : ScoreEvent { override val state get() = t.after }
    data class Undo(override val state: MatchState, val removed: Rally) : ScoreEvent
    data class NewMatch(override val state: MatchState) : ScoreEvent
    data class Reset(override val state: MatchState) : ScoreEvent
    /** The deuce rule or first server was changed mid-match and the rallies were replayed. */
    data class RulesChanged(override val state: MatchState) : ScoreEvent
}

data class AlertPayload(val title: String, val text: String, val subText: String?)

/** Text for the Fitbit-mirrored Android notification. One per score change; none for score readouts. */
object AlertText {
    fun of(e: ScoreEvent, names: TeamNames, lang: Lang = Lang.EN): AlertPayload {
        val s = e.state
        fun n(t: Team) = names.label(t, lang)
        val title = when (e) {
            is ScoreEvent.Point -> {
                val t = e.t
                when {
                    t.matchWinner != null -> "${lang.t("Match", "Partido")} ${n(t.matchWinner)}"
                    t.setWinner != null -> "Set ${n(t.setWinner)}"
                    t.gameWinner != null -> "${lang.t("Game", "Juego")} ${n(t.pointWinner)}"
                    else -> "${lang.t("Point", "Punto")} ${n(t.pointWinner)}"
                }
            }
            is ScoreEvent.Undo -> lang.t("Undo", "Deshacer")
            is ScoreEvent.NewMatch -> lang.t("New match", "Nuevo partido")
            is ScoreEvent.Reset -> lang.t("Match reset", "Partido reiniciado")
            is ScoreEvent.RulesChanged -> lang.t("Rules changed", "Reglas cambiadas")
        }
        val sub = if (s.completedSets.isNotEmpty() && !s.isOver) "Sets: ${ScoreText.completedSets(s)}" else null
        return AlertPayload(title, ScoreText.compact(s, lang), sub)
    }
}
