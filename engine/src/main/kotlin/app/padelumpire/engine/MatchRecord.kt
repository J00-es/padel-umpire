package app.padelumpire.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class Player(
    val id: String = UUID.randomUUID().toString(),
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
    val id: String = UUID.randomUUID().toString(),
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
        record = record.copy(
            rallies = record.rallies + Rally(team, nowMs, source, reason),
            endedAt = if (t.matchWinner != null) nowMs else null,
        )
        state = t.after
        return ScoreEvent.Point(t)
    }

    fun undo(): ScoreEvent.Undo? {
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

/** Local JSON storage. Every change is written atomically so a restart never loses the score. */
class MatchStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val active get() = File(dir, "active_match.json")
    private val historyDir get() = File(dir, "history").apply { mkdirs() }

    init { dir.mkdirs() }

    fun saveActive(r: MatchRecord) = writeAtomic(active, json.encodeToString(MatchRecord.serializer(), r))

    fun loadActive(): MatchRecord? = read(active)

    fun clearActive() { active.delete() }

    fun archive(r: MatchRecord) {
        if (r.rallies.isEmpty() && r.transcript.none { it.kind == EntryKind.SPEECH }) return
        writeAtomic(File(historyDir, "${r.id}.json"), json.encodeToString(MatchRecord.serializer(), r))
    }

    fun history(): List<MatchRecord> = (historyDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
        .mapNotNull { read(it) }
        .sortedByDescending { it.startedAt }

    fun load(id: String): MatchRecord? = read(File(historyDir, "$id.json")) ?: loadActive()?.takeIf { it.id == id }

    fun delete(id: String) { File(historyDir, "$id.json").delete() }

    fun encode(r: MatchRecord): String = json.encodeToString(MatchRecord.serializer(), r)

    private fun read(f: File): MatchRecord? = try {
        if (f.exists()) json.decodeFromString(MatchRecord.serializer(), f.readText()) else null
    } catch (e: Exception) {
        // Fall back to the previous good copy if the main file is damaged.
        val bak = File(f.path + ".bak")
        if (bak.exists()) runCatching { json.decodeFromString(MatchRecord.serializer(), bak.readText()) }.getOrNull() else null
    }

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (f.exists()) f.copyTo(File(f.path + ".bak"), overwrite = true)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
}
