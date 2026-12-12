package app.padelumpire.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Player(
    val id: String = Platform.newId(),
    val name: String,
    val email: String? = null,
    val photoUrl: String? = null,
    /** Google account subject id when the player signed in with Google on this phone. */
    val googleId: String? = null,
    val team: Team? = null,
)

@Serializable
enum class EntryKind { SPEECH, COMMAND, IGNORED, ANNOUNCER, SYSTEM }

/** One line of the match transcript. Text only: raw audio is never stored. */
@Serializable
data class TranscriptEntry(
    val atMillis: Long,
    val kind: EntryKind,
    val text: String,
    /** Number of rallies already played when this was said (links talk to the next rally). */
    val rallyIndex: Int,
    val score: String,
    val note: String? = null,
)

@Serializable
data class MatchRecord(
    val id: String = Platform.newId(),
    val startedAt: Long,
    val config: MatchConfig = MatchConfig(),
    val names: TeamNames = TeamNames(),
    val players: List<Player> = emptyList(),
    /** Player names on court and who serves first in each team. */
    val lineup: Lineup = Lineup(),
    val rallies: List<Rally> = emptyList(),
    val transcript: List<TranscriptEntry> = emptyList(),
    val undoCount: Int = 0,
    val endedAt: Long? = null,
    val version: Int = 1,
    /** Stopped with "Quit game" before the end: kept in Your matches as unfinished. */
    val quit: Boolean = false,
)

/** Mutable match in progress. All changes go through [PadelScoring]; undo is a replay without the last rally. */
class MatchSession(record: MatchRecord) {
    var record: MatchRecord = record
        private set
    var state: MatchState = PadelScoring.replay(record.config, record.rallies)
        private set

    fun award(team: Team, source: RallySource, nowMs: Long, reason: String? = null): ScoreEvent.Point? {
        if (state.isOver) return null
        val t = PadelScoring.award(state, team)
        beforeEdit = null
        record = record.copy(
            rallies = record.rallies + Rally(team, nowMs, source, reason),
            endedAt = if (t.matchWinner != null) nowMs else null,
        )
        state = t.after
        return ScoreEvent.Point(t)
    }

    /** The match as it was before the last "Edit score", while no point has been scored since. */
    private var beforeEdit: MatchRecord? = null
    val canUndoEdit: Boolean get() = beforeEdit != null

    /**
     * "Edit score": puts the match straight at [t]. Real rallies are kept as far as they fit and the rest is filled in.
     * False (and nothing changed) when that score cannot happen. Undo right after puts everything back as it was.
     */
    fun setScore(t: ScoreTarget, nowMs: Long): Boolean {
        val (cfg, rallies) = ScoreEdit.build(record.config, record.rallies, t, nowMs) ?: return false
        val before = record
        val next = PadelScoring.replay(cfg, rallies)
        record = record.copy(config = cfg, rallies = rallies, endedAt = if (next.isOver) nowMs else null)
        state = next
        beforeEdit = before
        return true
    }

    /** Takes back the last "Edit score". Null when the last change was not an edit. */
    fun undoEdit(): ScoreEvent.Reset? {
        val b = beforeEdit ?: return null
        beforeEdit = null
        record = record.copy(config = b.config, rallies = b.rallies, endedAt = b.endedAt, undoCount = record.undoCount + 1)
        state = PadelScoring.replay(record.config, record.rallies)
        return ScoreEvent.Reset(state)
    }

    fun undo(): ScoreEvent.Undo? {
        beforeEdit = null
        if (record.rallies.isEmpty()) return null
        val removed = record.rallies.last()
        record = record.copy(rallies = record.rallies.dropLast(1), undoCount = record.undoCount + 1, endedAt = null)
        state = PadelScoring.replay(record.config, record.rallies)
        return ScoreEvent.Undo(state, removed)
    }

    fun log(kind: EntryKind, text: String, nowMs: Long, note: String? = null) {
        record = record.copy(
            transcript = record.transcript + TranscriptEntry(nowMs, kind, text, record.rallies.size, ScoreText.compact(state), note),
        )
    }

    /** Makes [team] the server of the current game by switching who served first; every rally is kept. */
    fun setServer(team: Team): Boolean {
        if (state.isOver || state.server == team) return false
        updateConfig(record.config.copy(firstServer = record.config.firstServer.other()))
        return true
    }

    /** Makes [team] the first server of the match and replays every rally from there. */
    fun setFirstServer(team: Team): Boolean {
        if (record.config.firstServer == team) return false
        updateConfig(record.config.copy(firstServer = team))
        return true
    }

    /**
     * "One more set": a finished match carries on into another set, and a match in progress
     * needs one more set to win. Open play is already endless, so it changes nothing there.
     */
    fun addSet(): Boolean {
        val c = record.config
        if (c.open) return false
        if (!state.isOver && c.setsToWin >= MatchConfig.MAX_SETS_TO_WIN) { updateConfig(c.copy(setsToWin = MatchConfig.OPEN)); return true }
        // A finished match: the leader's set count must no longer be enough.
        val need = if (state.isOver) maxOf(state.setsUs, state.setsThem) + 1 else c.setsToWin + 1
        updateConfig(c.copy(setsToWin = if (need > MatchConfig.MAX_SETS_TO_WIN) MatchConfig.OPEN else need))
        return true
    }

    /** Changes the rules and replays every rally under them. */
    fun updateConfig(config: MatchConfig) {
        beforeEdit = null
        record = record.copy(config = config)
        state = PadelScoring.replay(config, record.rallies)
        if (!state.isOver) record = record.copy(endedAt = null)
    }

    /** "Quit game": the match stops here and is kept as unfinished. */
    fun quit(nowMs: Long) { record = record.copy(quit = true, endedAt = nowMs) }

    fun pointsWon(team: Team) = record.rallies.count { it.winner == team }

    fun updatePlayers(players: List<Player>) { record = record.copy(players = players) }
    fun updateNames(names: TeamNames) { record = record.copy(names = names) }
    fun updateLineup(l: Lineup) { record = record.copy(lineup = l) }

    /** Who serves and receives now, by name position. Null once the match is over. */
    fun serveView(): ServeView? = Rotation.serve(record.config, record.rallies, record.lineup)
}

