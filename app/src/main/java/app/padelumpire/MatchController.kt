package app.padelumpire

import app.padelumpire.audio.Speaker
import app.padelumpire.engine.Announcement
import app.padelumpire.engine.Calls
import app.padelumpire.engine.Command
import app.padelumpire.engine.CommandGate
import app.padelumpire.engine.CommandParser
import app.padelumpire.engine.EntryKind
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.MatchSession
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.MatchStore
import app.padelumpire.engine.Player
import app.padelumpire.engine.RallySource
import app.padelumpire.engine.ScoreEvent
import app.padelumpire.engine.Team
import app.padelumpire.engine.TranscriptEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class UiState(
    val state: MatchState,
    val record: MatchRecord,
    val lastCall: String = "",
    val lastHeard: String = "",
    val lastHeardWasCommand: Boolean = false,
    val recent: List<TranscriptEntry> = emptyList(),
)

/**
 * The one place where taps, voice, the announcer, storage and Fitbit alerts meet.
 * Every score change: engine -> save to disk -> alert -> announce -> UI.
 * Call from the main thread.
 */
class MatchController(
    private val store: MatchStore,
    private val settings: SettingsRepo,
    private val speaker: Speaker,
    private val notifier: ScoreNotifier,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastHeard = ""
    private var lastHeardCmd = false
    private var session: MatchSession = MatchSession(
        store.loadActive() ?: MatchRecord(startedAt = clock(), config = settings.value.matchConfig(), names = settings.value.names,
            players = settings.value.players),
    )
    private var gate = CommandGate(settings.value.duplicateWindowMs)
    private var parser = CommandParser(session.record.names)
    private val _ui = MutableStateFlow(snapshot(""))
    val ui: StateFlow<UiState> = _ui
    var lastAlertId: Int? = null
        private set

    val state: MatchState get() = session.state
    val record: MatchRecord get() = session.record

    private fun snapshot(call: String, heard: String? = null, isCmd: Boolean = false): UiState {
        if (heard != null) { lastHeard = heard; lastHeardCmd = isCmd }
        return UiState(
            state = session.state, record = session.record, lastCall = call, lastHeard = lastHeard,
            lastHeardWasCommand = lastHeardCmd, recent = session.record.transcript.takeLast(40),
        )
    }

    // ---------- Actions ----------

    fun tap(team: Team) {
        gate.noteManualAction(clock())
        point(team, RallySource.TAP, null)
    }

    fun undo(fromVoice: Boolean = false) {
        if (!fromVoice) gate.noteManualAction(clock())
        val e = session.undo() ?: run { speak(Announcement(listOf(app.padelumpire.engine.Seg(null, "Nothing to undo.")))); return }
        session.log(EntryKind.SYSTEM, "Undo: removed ${e.removed.winner.name} point", clock())
        commit(e, Calls.undo(e.state, settings.value.calls))
    }

    /** Reads the score aloud. Changes nothing and posts no alert. */
    fun readScore() {
        val a = Calls.fullScore(session.state, settings.value.calls)
        session.log(EntryKind.ANNOUNCER, a.text, clock())
        persist()
        speaker.say(a)
        _ui.value = snapshot(a.text)
    }

    fun newMatch(players: List<Player> = settings.value.players) {
        archive()
        val s = settings.value
        session = MatchSession(MatchRecord(startedAt = clock(), config = s.matchConfig(), names = s.names, players = players))
        parser = CommandParser(s.names)
        gate = CommandGate(s.duplicateWindowMs)
        val a = Calls.newMatch(session.state.config)
        session.log(EntryKind.SYSTEM, "New match started", clock())
        commit(ScoreEvent.NewMatch(session.state), a)
    }

    /** Clears every rally of the current match but keeps its rules and transcript. */
    fun resetMatch() {
        gate.noteManualAction(clock())
        while (session.undo() != null) { /* replay back to love all */ }
        session.log(EntryKind.SYSTEM, "Match reset to love all", clock())
        commit(ScoreEvent.Reset(session.state), Calls.fullScore(session.state, settings.value.calls))
    }

    fun updateTeamNamesForCurrentMatch() {
        session.updateNames(settings.value.names)
        session.updatePlayers(settings.value.players)
        parser = CommandParser(settings.value.names)
        persist()
        _ui.value = snapshot(_ui.value.lastCall)
    }

    // ---------- Voice ----------

    enum class VoiceOutcome { POINT, SCORE, UNDO, DUPLICATE, CONVERSATION, EMPTY }

    /** One final recognition result. [sessionId] identifies the recognizer session it came from. */
    fun onSpeech(alternatives: List<String>, sessionId: Long): VoiceOutcome {
        val top = alternatives.firstOrNull()?.trim().orEmpty()
        if (top.isEmpty()) return VoiceOutcome.EMPTY
        val now = clock()
        val cmd = parser.parseAlternatives(alternatives)
        if (cmd == null) {
            if (settings.value.transcribeConversation) {
                session.log(EntryKind.SPEECH, top, now)
                persist()
            }
            _ui.value = snapshot(_ui.value.lastCall, heard = top, isCmd = false)
            return VoiceOutcome.CONVERSATION
        }
        val verdict = gate.check(cmd, now, sessionId)
        if (verdict is CommandGate.Verdict.Reject) {
            session.log(EntryKind.IGNORED, top, now, verdict.why)
            persist()
            _ui.value = snapshot(_ui.value.lastCall, heard = "$top (ignored: ${verdict.why})", isCmd = false)
            return VoiceOutcome.DUPLICATE
        }
        session.log(EntryKind.COMMAND, top, now)
        _ui.value = snapshot(_ui.value.lastCall, heard = top, isCmd = true)
        return when (cmd) {
            is Command.Point -> { point(cmd.team, RallySource.VOICE, cmd.reason); VoiceOutcome.POINT }
            Command.Score -> { readScore(); VoiceOutcome.SCORE }
            Command.Undo -> { undo(fromVoice = true); VoiceOutcome.UNDO }
        }
    }

    fun logSystem(text: String) {
        session.log(EntryKind.SYSTEM, text, clock())
        persist()
        _ui.value = snapshot(_ui.value.lastCall)
    }

    // ---------- Internals ----------

    private fun point(team: Team, source: RallySource, reason: String?) {
        val e = session.award(team, source, clock(), reason) ?: run {
            speak(Announcement(listOf(app.padelumpire.engine.Seg(null, "The match is over. Say undo, or start a new match."))))
            return
        }
        val call = Calls.afterRally(e.t, settings.value.calls)
        val quiet = !settings.value.announceEveryPoint && e.t.gameWinner == null
        commit(e, if (quiet) null else call, displayCall = call.text)
    }

    private fun commit(e: ScoreEvent, a: Announcement?, displayCall: String? = a?.text) {
        if (a != null) session.log(EntryKind.ANNOUNCER, a.text, clock())
        persist()
        if (session.state.isOver || e is ScoreEvent.NewMatch) archive()
        lastAlertId = notifier.onScoreEvent(e, session.record.names) ?: lastAlertId
        if (a != null) speaker.say(a)
        _ui.value = snapshot(displayCall ?: "")
    }

    private fun speak(a: Announcement) {
        speaker.say(a)
        _ui.value = snapshot(a.text)
    }

    private fun persist() {
        store.saveActive(session.record)
        if (session.record.rallies.isNotEmpty()) store.archive(session.record)
    }

    private fun archive() = store.archive(session.record)
}
