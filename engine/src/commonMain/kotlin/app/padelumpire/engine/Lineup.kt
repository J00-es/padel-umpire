package app.padelumpire.engine

import kotlinx.serialization.Serializable

/** Where a player stands, seen by their own team facing the net. */
@Serializable
enum class Side { LEFT, RIGHT }

/**
 * The four players on court. Each team has a left (revés) and a right (drive) player.
 * [firstServerUs] / [firstServerThem] say which of the two served that team's first service game.
 */
@Serializable
data class Lineup(
    val usLeft: String = "",
    val usRight: String = "",
    val themLeft: String = "",
    val themRight: String = "",
    val firstServerUs: Side = Side.RIGHT,
    val firstServerThem: Side = Side.RIGHT,
) {
    fun name(t: Team, side: Side): String = when (t) {
        Team.US -> if (side == Side.LEFT) usLeft else usRight
        Team.THEM -> if (side == Side.LEFT) themLeft else themRight
    }

    fun withName(t: Team, side: Side, name: String): Lineup {
        val n = name.trim().take(24)
        return when (t) {
            Team.US -> if (side == Side.LEFT) copy(usLeft = n) else copy(usRight = n)
            Team.THEM -> if (side == Side.LEFT) copy(themLeft = n) else copy(themRight = n)
        }
    }

    fun firstServer(t: Team): Side = if (t == Team.US) firstServerUs else firstServerThem

    /** Partners change sides: names swap, and so does who served first, so the rotation stays with the person. */
    fun swapSides(t: Team): Lineup = when (t) {
        Team.US -> copy(usLeft = usRight, usRight = usLeft, firstServerUs = other(firstServerUs))
        Team.THEM -> copy(themLeft = themRight, themRight = themLeft, firstServerThem = other(firstServerThem))
    }

    val isEmpty: Boolean get() = listOf(usLeft, usRight, themLeft, themRight).all { it.isBlank() }

    companion object {
        fun other(s: Side) = if (s == Side.LEFT) Side.RIGHT else Side.LEFT
    }
}

/** Who is serving and receiving right now, and from which half. */
data class ServeView(
    val serverTeam: Team,
    /** The serving player's own side (where they stand when not serving). */
    val serverSide: Side,
    /** The half the serve goes from and to: RIGHT on the first point of a game, then alternating. */
    val box: Side,
    /** The receiving player: the one standing on [box] of the receiving team. */
    val receiverSide: Side,
    /** How many service turns this team has had before the current one. */
    val turn: Int,
)

object Rotation {
    /**
     * In padel each team's two players take turns serving their team's service games
     * (and their turns in a tiebreak), so the server is found by counting service turns.
     */
    fun serve(config: MatchConfig, rallies: List<Rally>, lineup: Lineup): ServeView? {
        val ts = PadelScoring.transitions(config, rallies)
        val end = ts.lastOrNull()?.after ?: PadelScoring.initial(config)
        if (end.isOver) return null
        // Server for every point played so far, plus the coming one.
        val servers = ArrayList<Team>(ts.size + 1)
        ts.forEach { servers += it.before.server }
        servers += end.server
        var turnsUs = 0
        var turnsThem = 0
        var prev: Team? = null
        for (s in servers) {
            if (s != prev) { if (s == Team.US) turnsUs++ else turnsThem++ }
            prev = s
        }
        val team = end.server
        val turn = (if (team == Team.US) turnsUs else turnsThem) - 1
        val first = lineup.firstServer(team)
        val side = if (turn % 2 == 0) first else Lineup.other(first)
        val box = if ((end.pointsUs + end.pointsThem) % 2 == 0) Side.RIGHT else Side.LEFT
        return ServeView(team, side, box, box, turn)
    }

    /** Changes who serves first for [team] so that [side] is serving now. */
    fun makeServer(view: ServeView, lineup: Lineup, side: Side): Lineup {
        if (view.serverSide == side) return lineup
        return when (view.serverTeam) {
            Team.US -> lineup.copy(firstServerUs = Lineup.other(lineup.firstServerUs))
            Team.THEM -> lineup.copy(firstServerThem = Lineup.other(lineup.firstServerThem))
        }
    }
}
