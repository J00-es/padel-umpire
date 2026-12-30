package app.padelumpire.engine

import kotlinx.serialization.Serializable

@Serializable
enum class Team {
    US, THEM;

    fun other(): Team = if (this == US) THEM else US
}

@Serializable
enum class DeuceRule { ADVANTAGE, GOLDEN_POINT, STAR_POINT }

@Serializable
enum class MatchKind { FRIENDLY, COMPETITIVE }

@Serializable
enum class RallySource { VOICE, TAP,
    /** Filled in by "Edit score" to reach a score typed by hand. */
    EDIT }

/**
 * Rules for one match. Defaults: best of three sets, classic advantage,
 * 7-point tiebreak at 6-6 (win by two).
 */
@Serializable
data class MatchConfig(
    val setsToWin: Int = 2,
    val deuceRule: DeuceRule = DeuceRule.ADVANTAGE,
    val gamesPerSet: Int = 6,
    val tiebreakPoints: Int = 7,
    /** When true and sets are level one short of the finish, the deciding set is a 10-point match tiebreak. */
    val finalSetMatchTiebreak: Boolean = false,
    val matchTiebreakPoints: Int = 10,
    val firstServer: Team = Team.US,
    val matchKind: MatchKind = MatchKind.FRIENDLY,
) {
    /** Open play: no set count, keep going until you start a new match. */
    val open: Boolean get() = setsToWin >= OPEN

    /** "best of 3" style number, or null for open play. */
    val bestOf: Int? get() = if (open) null else setsToWin * 2 - 1

    companion object {
        const val OPEN = 99
        /** The longest best-of the app offers: best of seven. */
        const val MAX_SETS_TO_WIN = 4
    }

    init {
        require(setsToWin in 1..OPEN) { "setsToWin must be 1..$OPEN" }
        require(gamesPerSet in 1..9)
        require(tiebreakPoints in 3..15)
    }
}

/** One recorded rally. The whole match is just an ordered list of these. */
@Serializable
data class Rally(
    val winner: Team,
    val atMillis: Long,
    val source: RallySource = RallySource.TAP,
    /** Optional reason the player said, e.g. "smash", "net", "out". */
    val reason: String? = null,
)

@Serializable
data class SetResult(
    val us: Int,
    val them: Int,
    /** Tiebreak points (us, them) when the set was decided by a tiebreak. */
    val tiebreakUs: Int? = null,
    val tiebreakThem: Int? = null,
    val matchTiebreak: Boolean = false,
) {
    val winner: Team get() = if (us > them) Team.US else Team.THEM

    fun label(): String = when {
        matchTiebreak -> "[${tiebreakUs}–${tiebreakThem}]"
        tiebreakUs != null && tiebreakThem != null -> "$us–$them(${minOf(tiebreakUs, tiebreakThem)})"
        else -> "$us–$them"
    }
}

/** Immutable snapshot of the match. */
data class MatchState(
    val config: MatchConfig,
    /** Raw points won in the current game or tiebreak. */
    val pointsUs: Int = 0,
    val pointsThem: Int = 0,
    val gamesUs: Int = 0,
    val gamesThem: Int = 0,
    val setsUs: Int = 0,
    val setsThem: Int = 0,
    val completedSets: List<SetResult> = emptyList(),
    val inTiebreak: Boolean = false,
    val inMatchTiebreak: Boolean = false,
    /** Team serving the current point. */
    val server: Team = config.firstServer,
    /** Team that served the first point of the current tiebreak (or current game). */
    val tiebreakFirstServer: Team? = null,
    val winner: Team? = null,
    val ralliesPlayed: Int = 0,
) {
    val isOver: Boolean get() = winner != null
    val setNumber: Int get() = completedSets.size + 1

    fun points(t: Team) = if (t == Team.US) pointsUs else pointsThem
    fun games(t: Team) = if (t == Team.US) gamesUs else gamesThem
    fun sets(t: Team) = if (t == Team.US) setsUs else setsThem

    /** True at 40-40 (or beyond) in a normal game. */
    val isDeuce: Boolean
        get() = !inTiebreak && pointsUs >= 3 && pointsUs == pointsThem

    val isGoldenPoint: Boolean
        get() = isDeuce && config.deuceRule == DeuceRule.GOLDEN_POINT

    val isStarPoint: Boolean
        get() = isDeuce && config.deuceRule == DeuceRule.STAR_POINT && pointsUs >= 5

    val advantage: Team?
        get() = when {
            inTiebreak || config.deuceRule == DeuceRule.GOLDEN_POINT -> null
            pointsUs >= 3 && pointsThem >= 3 && pointsUs == pointsThem + 1 -> Team.US
            pointsUs >= 3 && pointsThem >= 3 && pointsThem == pointsUs + 1 -> Team.THEM
            else -> null
        }

    /** Display label for one team's points: "0", "15", "30", "40", "AD", or tiebreak numbers. */
    fun pointLabel(t: Team): String {
        if (inTiebreak) return points(t).toString()
        val p = points(t)
        val o = points(t.other())
        if (p >= 3 && o >= 3) {
            return when {
                config.deuceRule == DeuceRule.GOLDEN_POINT -> "40"
                p > o -> "AD"
                else -> "40"
            }
        }
        return when (p) { 0 -> "0"; 1 -> "15"; 2 -> "30"; else -> "40" }
    }

    /** Would [t] win the current game/tiebreak by winning the next point? */
    fun isGamePointFor(t: Team): Boolean {
        if (isOver) return false
        val next = PadelScoring.award(this, t, simulate = true)
        return next.gameWinner == t
    }

    /** A break point: the receiving team wins the game if it wins the next point (normal games only). */
    val isBreakPoint: Boolean get() = !inTiebreak && isGamePointFor(server.other())
}

/** What happened as a result of one rally. */
data class Transition(
    val before: MatchState,
    val after: MatchState,
    val pointWinner: Team,
    val gameWinner: Team? = null,
    val setWinner: Team? = null,
    val matchWinner: Team? = null,
    val tiebreakStarted: Boolean = false,
    val matchTiebreakStarted: Boolean = false,
    val changeEnds: Boolean = false,
)
