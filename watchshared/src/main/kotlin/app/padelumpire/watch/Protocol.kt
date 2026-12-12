package app.padelumpire.watch

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * What PadelPop on the phone and the watch say to each other over Bluetooth (the Wear OS data layer).
 * The phone keeps the match: it publishes the score at [SCORE_PATH], and the watch sends short commands to
 * [COMMAND_PATH] and its shot statistics to [STATS_PATH]. Nothing goes through the internet.
 */
object WatchProtocol {
    const val SCORE_PATH = "/padelpop/score"
    const val COMMAND_PATH = "/padelpop/cmd"
    const val STATS_PATH = "/padelpop/stats"
    const val PREFIX = "/padelpop"

    const val POINT_US = "point:us"
    const val POINT_THEM = "point:them"
    const val UNDO = "undo"
    const val SERVE_US = "serve:us"
    const val SERVE_THEM = "serve:them"
    /** Asks the phone to publish the score again (the watch app just opened). */
    const val HELLO = "hello"

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
}

/** The score as the watch shows it. Team "us" is Blue (Team A), "them" is Red (Team B). */
@Serializable
data class WatchScore(
    val matchId: String,
    val nameA: String,
    val nameB: String,
    val pointsA: String,
    val pointsB: String,
    val gamesA: Int,
    val gamesB: Int,
    val setsA: Int,
    val setsB: Int,
    val setNumber: Int,
    /** "us", "them", or null once the match is over. */
    val server: String?,
    /** Who serves, short, for example "KIM". */
    val serverName: String = "",
    /** "L" or "R": the half the serve goes from. */
    val box: String? = null,
    /** DEUCE, TIEBREAK, MATCH POINT… or empty. */
    val badge: String = "",
    /** "us" or "them" when the match is won. */
    val winner: String? = null,
    /** Finished sets, for example "6-4 3-6". */
    val sets: String = "",
    val rallies: Int = 0,
    val lang: String = "en",
) {
    fun encode(): String = WatchProtocol.json.encodeToString(this)

    companion object {
        fun decode(s: String): WatchScore? = runCatching { WatchProtocol.json.decodeFromString<WatchScore>(s) }.getOrNull()
    }
}

/** What changed between two scores, so the watch can buzz differently for a point, a game, a set or the match. */
enum class Moment { NONE, POINT, GAME, SET, MATCH }

fun moment(before: WatchScore?, after: WatchScore): Moment = when {
    before == null || before.matchId != after.matchId -> Moment.NONE
    after.winner != null && before.winner == null -> Moment.MATCH
    after.setsA + after.setsB > before.setsA + before.setsB -> Moment.SET
    after.gamesA + after.gamesB != before.gamesA + before.gamesB || after.setNumber != before.setNumber -> Moment.GAME
    after.rallies > before.rallies -> Moment.POINT
    else -> Moment.NONE
}
