package app.padelumpire.engine

/**
 * Every point of a match with the score it was played at, who served it and what it meant.
 * The post-match insights report is built from this (the web app draws it; nothing is sent anywhere).
 */
data class TimelinePoint(
    val winner: Team,
    val atMillis: Long,
    val reason: String?,
    val edited: Boolean,
    /** Set number (1-based) and the score before the point. */
    val set: Int,
    val gamesUs: Int,
    val gamesThem: Int,
    val label: String,
    val server: Team,
    /** The serving player's own side in their team. */
    val serverSide: Side,
    val tiebreak: Boolean,
    val matchTiebreak: Boolean,
    val breakPoint: Boolean,
    val goldenPoint: Boolean,
    val deuce: Boolean,
    /** 30-30 or later, a game point, or the end of a tiebreak. */
    val pressure: Boolean,
    val setPoint: Boolean,
    val matchPoint: Boolean,
    /** Game point for each team before this point (both at a golden point). */
    val gamePointUs: Boolean,
    val gamePointThem: Boolean,
    /** The half the serve went from and to: RIGHT on the first point of a game, then alternating. */
    val box: Side,
    val gameWinner: Team?,
    val setWinner: Team?,
    val matchWinner: Team?,
)

object Timeline {
    fun of(r: MatchRecord): List<TimelinePoint> {
        val ts = PadelScoring.transitions(r.config, r.rallies)
        var turnsUs = 0
        var turnsThem = 0
        var prev: Team? = null
        return ts.mapIndexed { i, t ->
            val b = t.before
            val rally = r.rallies[i]
            val server = b.server
            if (server != prev) { if (server == Team.US) turnsUs++ else turnsThem++ }
            prev = server
            val turn = (if (server == Team.US) turnsUs else turnsThem) - 1
            val first = r.lineup.firstServer(server)
            val side = if (turn % 2 == 0) first else Lineup.other(first)
            val pressure = if (b.inTiebreak) maxOf(b.pointsUs, b.pointsThem) >= (if (b.inMatchTiebreak) 8 else 5)
            else (b.pointsUs >= 2 && b.pointsThem >= 2) || b.isGamePointFor(Team.US) || b.isGamePointFor(Team.THEM)
            fun closes(team: Team, what: (Transition) -> Team?) = what(PadelScoring.award(b, team, simulate = true)) == team
            val setPoint = closes(Team.US) { it.setWinner } || closes(Team.THEM) { it.setWinner }
            val matchPoint = closes(Team.US) { it.matchWinner } || closes(Team.THEM) { it.matchWinner }
            TimelinePoint(
                winner = t.pointWinner, atMillis = rally.atMillis, reason = rally.reason, edited = rally.source == RallySource.EDIT,
                set = b.setNumber, gamesUs = b.gamesUs, gamesThem = b.gamesThem, label = ScoreText.points(b),
                server = server, serverSide = side, tiebreak = b.inTiebreak, matchTiebreak = b.inMatchTiebreak,
                breakPoint = b.isBreakPoint, goldenPoint = b.isGoldenPoint, deuce = b.isDeuce, pressure = pressure,
                setPoint = setPoint, matchPoint = matchPoint,
                gamePointUs = b.isGamePointFor(Team.US), gamePointThem = b.isGamePointFor(Team.THEM),
                box = if ((b.pointsUs + b.pointsThem) % 2 == 0) Side.RIGHT else Side.LEFT,
                gameWinner = t.gameWinner, setWinner = t.setWinner, matchWinner = t.matchWinner,
            )
        }
    }
}
