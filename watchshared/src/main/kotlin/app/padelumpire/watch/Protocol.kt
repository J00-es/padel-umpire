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
    /** A new match with the same players (the phone then asks who serves first). */
    const val NEW_MATCH = "new"
    /** One more set after the match ended. */
    const val ONE_MORE_SET = "more"
    /** Ends the match now. */
    const val END_MATCH = "quit"
    /** The phone says the score out loud. */
    const val READ = "read"
    /** Start without choosing who serves first. */
    const val SKIP_SERVE = "skipserve"
    const val VOICE_ON = "voice:on"
    const val VOICE_OFF = "voice:off"
    const val LOUDER = "vol:+"
    const val SOFTER = "vol:-"
    /** The umpire's language: "lang:EN", "lang:ES", "lang:CA". */
    fun lang(code: String) = "lang:$code"
    /** Who serves first: the team and the player, by the side they play ("first:us:LEFT"). */
    fun first(team: String, side: String) = "first:$team:$side"
    /** Correct the current individual serving, without changing the serving team or the score. */
    fun serverPlayer(team: String, side: String) = "serverplayer:$team:$side"
    /** One step on a number: kind is points, games or sets; team us or them; delta +1 or -1 ("edit:games:us:-1"). */
    fun edit(kind: String, team: String, delta: Int) = "edit:$kind:$team:${if (delta > 0) "+1" else "-1"}"

    val LANGUAGES = listOf("EN" to "English", "ES" to "Español", "CA" to "Català")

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
    /** The phone is waiting for who serves first. */
    val askServe: Boolean = false,
    /** Blue's players by side: left, then right ("" when not named). */
    val playersA: List<String> = emptyList(),
    val playersB: List<String> = emptyList(),
    /** The umpire's voice is on, and its language ("EN", "ES", "CA"). */
    val voiceOn: Boolean = true,
    val voiceLang: String = "EN",
    /** The umpire's voice, for example "GEORGE". */
    val voiceName: String = "",
    /** The teams' own names: BLUE and RED unless renamed on the phone. */
    val teamA: String = "BLUE",
    val teamB: String = "RED",
    /** Before the first point: the four players' avatars as small PNGs in base64 (Blue left, Blue right, Red left, Red right). */
    val avatars: List<String> = emptyList(),
    /** The phone's scoreboard theme (court, aerial, midnight, sunlight, clash, arcade): the watch can use the same colours. */
    val theme: String = "",
    /** The server's position in their team's lineup, independent of the current service box. */
    val serverPlayerSide: String? = null,
    /** Optional ISO country codes by lineup slot. Older phones omit these fields. */
    val countriesA: List<String> = emptyList(),
    val countriesB: List<String> = emptyList(),
    val serverCountry: String = "",
    /** The holder’s team is nearest (bottom) in an upright view; old phones default to Team A. */
    val nearTeam: String = "us",
    val stage: String = "",
    val draft: String = "",
    val drill: String = "",
    val formatLabel: String = "",

) {
    val nearIsUs: Boolean get() = nearTeam != "them"
    fun uprightTeamAt(bottom: Boolean): String = if (bottom == nearIsUs) "us" else "them"
    fun playerCountry(us: Boolean, index: Int): String =
        (if (us) countriesA else countriesB).getOrElse(index) { "" }
    /** "LEFT" or "RIGHT", spelled out, for the serve pill. */
    val side: String? get() = when (box) { "L" -> "LEFT"; "R" -> "RIGHT"; else -> null }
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
