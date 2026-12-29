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
    /** The watch checks the link while it is on screen; the phone answers like [HELLO], and shows that a watch is there. */
    const val BEAT = "hello:beat"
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

    /**
     * A command with its own number, so the phone can say which commands it took ([WatchScore.acks]) and never does
     * the same one twice when the watch sends it again. Older phones ignore the extra part.
     */
    fun numbered(cmd: String, id: String) = "$cmd:#$id"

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
    /** The numbers of the last commands the phone took. Null: an older phone, where any new score is the answer. */
    val acks: List<String>? = null,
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

/** Whether the watch and the phone agree right now, as the watch shows it. */
enum class Sync { SYNCED, SENDING, LATE, LOST }

/**
 * Follows the watch's commands until the phone confirms each one, and the link checks in between. Plain logic with the
 * time passed in, so it can be tested without a watch.
 */
class SyncTracker {
    class Pending(val id: String, val cmd: String, val sentAt: Long) { var resent = false }
    private val waiting = LinkedHashMap<String, Pending>()
    private var missedBeats = 0
    private var lost = false
    private var phoneNumbers = false

    @Synchronized fun sent(id: String, cmd: String, now: Long) { waiting[id] = Pending(id, cmd, now) }

    /** A score came from the phone, live. True when it confirmed at least one of the watch's commands. */
    @Synchronized fun heard(acks: List<String>?): Boolean {
        missedBeats = 0
        lost = false
        phoneNumbers = acks != null
        val before = waiting.size
        if (acks == null) waiting.clear() else acks.forEach { waiting.remove(it) }
        return waiting.size < before
    }

    @Synchronized fun missedBeat() { if (++missedBeats >= 2) lost = true }

    /** The phone is out of reach, or never answered: nothing is waiting any more. */
    @Synchronized fun gone() { waiting.clear(); lost = true }

    /** Commands to send once more: late, not sent again yet, and the phone knows numbers, so it can't count one twice. */
    @Synchronized fun toResend(now: Long): List<Pending> =
        if (!phoneNumbers) emptyList() else waiting.values.filter { !it.resent && now - it.sentAt >= LATE_MS }.onEach { it.resent = true }

    @Synchronized fun gaveUp(now: Long): Boolean = waiting.values.any { now - it.sentAt >= LOST_MS }

    @Synchronized fun state(now: Long): Sync = when {
        lost -> Sync.LOST
        waiting.values.any { now - it.sentAt >= LATE_MS } || missedBeats > 0 -> Sync.LATE
        waiting.isNotEmpty() -> Sync.SENDING
        else -> Sync.SYNCED
    }

    companion object {
        const val LATE_MS = 1_500L
        const val LOST_MS = 4_500L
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

