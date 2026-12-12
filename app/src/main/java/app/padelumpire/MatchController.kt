package app.padelumpire

import app.padelumpire.ai.AiHelper
import app.padelumpire.ai.AiResult
import app.padelumpire.audio.Speaker
import app.padelumpire.engine.Action
import app.padelumpire.engine.Announcement
import app.padelumpire.engine.Calls
import app.padelumpire.engine.Command
import app.padelumpire.engine.CommandGate
import app.padelumpire.engine.CommandParser
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.EntryKind
import app.padelumpire.engine.Heard
import app.padelumpire.engine.Lang
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.MatchSession
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.MatchStore
import app.padelumpire.engine.Player
import app.padelumpire.engine.Question
import app.padelumpire.engine.RallySource
import app.padelumpire.engine.ScoreCallResolver
import app.padelumpire.engine.ScoreCallResult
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
    /** PadelPop: before the first point, ask who serves first. */
    val askServe: Boolean = false,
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
    /** Optional: reads free wording the built-in parser does not know. Used only when turned on in Settings. */
    private val ai: AiHelper? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastHeard = ""
    private var lastHeardCmd = false
    private var session: MatchSession = MatchSession(
        store.loadActive() ?: MatchRecord(startedAt = clock(), config = settings.value.matchConfig(), names = settings.value.names,
            players = settings.value.players),
    )
    private var gate = CommandGate(settings.value.duplicateWindowMs)
    private var parser = buildParser()
    private var armedUntil = 0L
    private var confirmNewMatchUntil = 0L
    private var lastSayAgainAt = 0L
    private var lastAnnouncement: Announcement? = null
    /** PadelPop asks who serves before the first point of a match. */
    private var askServe = BuildConfig.V3 && session.record.rallies.isEmpty()
    private val _ui = MutableStateFlow(snapshot(""))
    val ui: StateFlow<UiState> = _ui
    var lastAlertId: Int? = null
        private set

    /** Set by the app: "cucu, stop listening" and "cucu, louder / softer". */
    var onStopListening: (() -> Unit)? = null
    var onVolume: ((up: Boolean) -> Unit)? = null

    val state: MatchState get() = session.state
    val record: MatchRecord get() = session.record
    /** The umpire's spoken language. */
    private val lang: Lang get() = settings.value.voiceLang
    private val calls get() = settings.value.calls
    private val short: Boolean get() = settings.value.shortCalls

    private fun buildParser() = CommandParser(settings.value.names, settings.value.needWakeWord, settings.value.wakeWords)

    private fun snapshot(call: String, heard: String? = null, isCmd: Boolean = false): UiState {
        if (heard != null) { lastHeard = heard; lastHeardCmd = isCmd }
        return UiState(
            state = session.state, record = session.record, lastCall = call, lastHeard = lastHeard,
            lastHeardWasCommand = lastHeardCmd, recent = session.record.transcript.takeLast(40),
            askServe = askServe && session.record.rallies.isEmpty() && !session.state.isOver,
        )
    }

    // ---------- Actions ----------

    fun tap(team: Team) {
        gate.noteManualAction(clock())
        point(team, RallySource.TAP, null)
    }

    fun undo(fromVoice: Boolean = false, quiet: Boolean = false) {
        if (!fromVoice) gate.noteManualAction(clock())
        // Right after "Edit score", undo takes the whole edit back.
        session.undoEdit()?.let { r ->
            session.log(EntryKind.SYSTEM, "Undo: score edit taken back", clock())
            commit(r, if (quiet) null else Calls.fullScore(r.state, calls))
            return
        }
        val e = session.undo() ?: run { speak(Calls.nothingToUndo(lang)); return }
        session.log(EntryKind.SYSTEM, "Undo: removed ${e.removed.winner.name} point", clock())
        commit(e, if (quiet) null else Calls.undo(e.state, calls))
    }

    /**
     * "Edit score": puts the match straight at [t] (sets, games, points and who serves) and reads the new score.
     * False when that score cannot happen; nothing changes then.
     */
    fun setScore(t: app.padelumpire.engine.ScoreTarget): Boolean {
        gate.noteManualAction(clock())
        if (!session.setScore(t, clock())) return false
        askServe = false
        session.log(EntryKind.SYSTEM, "Score edited to ${app.padelumpire.engine.ScoreText.compact(session.state)}", clock())
        settings.update { it.copy(firstServer = session.record.config.firstServer) }
        commit(ScoreEvent.Reset(session.state), Calls.fullScore(session.state, calls))
        return true
    }

    /** The answer to "Who serves first?" before the first point. */
    fun chooseFirstServer(team: Team) {
        askServe = false
        setFirstServer(team)
    }

    /** Reads the score aloud. Changes nothing and posts no alert. */
    fun readScore() = answer(Calls.fullScore(session.state, calls))

    fun newMatch(players: List<Player> = settings.value.players) {
        archive()
        val s = settings.value
        session = MatchSession(MatchRecord(startedAt = clock(), config = s.matchConfig(), names = s.names, players = players,
            lineup = s.lineup))
        settingsChanged()
        confirmNewMatchUntil = 0
        val a = Calls.newMatch(session.state.config, calls)
        session.log(EntryKind.SYSTEM, "New match started", clock())
        askServe = BuildConfig.V3
        commit(ScoreEvent.NewMatch(session.state), a)
    }

    /**
     * "Quit game": the match stops where it is and is kept in Your matches as unfinished.
     * A fresh match (same names and rules, nothing said) takes its place.
     */
    fun quitMatch() {
        gate.noteManualAction(clock())
        session.quit(clock())
        session.log(EntryKind.SYSTEM, "Match quit at ${app.padelumpire.engine.ScoreText.compact(session.state)}", clock())
        archive()
        val s = settings.value
        session = MatchSession(MatchRecord(startedAt = clock(), config = s.matchConfig(), names = s.names, players = s.players, lineup = s.lineup))
        settingsChanged()
        store.saveActive(session.record)
        askServe = BuildConfig.V3
        _ui.value = snapshot("")
    }

    /** Clears every rally of the current match but keeps its rules and transcript. */
    fun resetMatch() {
        gate.noteManualAction(clock())
        while (session.undo() != null) { /* replay back to love all */ }
        session.log(EntryKind.SYSTEM, "Match reset to love all", clock())
        commit(ScoreEvent.Reset(session.state), Calls.fullScore(session.state, calls))
    }

    /** Makes [team] the server of the current game (voice, or the serve button). Rallies are kept. */
    fun setServer(team: Team) {
        if (session.setServer(team)) {
            settings.update { it.copy(firstServer = session.record.config.firstServer) }
            session.log(EntryKind.SYSTEM, "Server set to ${team.name}", clock())
        }
        answer(Calls.whoServes(session.state, calls))
    }

    /** Makes [team] the first server of the match ("start with team B"). Every rally is kept and replayed. */
    fun setFirstServer(team: Team) {
        if (session.setFirstServer(team)) session.log(EntryKind.SYSTEM, "First server set to ${team.name}", clock())
        settings.update { it.copy(firstServer = team) }
        answer(if (session.state.isOver) Calls.fullScore(session.state, calls) else Calls.whoServes(session.state, calls))
    }

    /** Changes the umpire's voice language and/or the language the microphone listens for. */
    fun setLanguages(voice: Lang?, listen: Lang?) {
        settings.update {
            it.copy(
                voiceLanguage = voice ?: it.voiceLanguage,
                listenLanguage = listen ?: it.listenLanguage,
                recognitionLanguage = if (listen != null) "" else it.recognitionLanguage,
            )
        }
        settingsChanged()
        session.log(EntryKind.SYSTEM, "Languages: umpire ${settings.value.voiceLang.code}, listening ${settings.value.listenLang.code}", clock())
        // Said in the new voice, so the players hear the change straight away.
        answer(Calls.fullScore(session.state, calls))
    }

    /** Switches advantage / golden point for the current match and replays it under the new rule. */
    fun setDeuceRule(rule: DeuceRule) {
        val before = session.state
        if (session.record.config.deuceRule != rule) {
            session.updateConfig(session.record.config.copy(deuceRule = rule))
            settings.update { it.copy(deuceRule = rule) }
            session.log(EntryKind.SYSTEM, "Rules changed to $rule", clock())
        }
        val a = Announcement(Calls.rulesChanged(session.record.config, lang).segs + Calls.fullScore(session.state, calls).segs)
        if (session.state != before) commit(ScoreEvent.RulesChanged(session.state), a) else answer(a)
    }

    /** "One more set": a finished match carries on, or the match in progress needs one more set. */
    fun oneMoreSet() {
        gate.noteManualAction(clock())
        if (session.addSet()) {
            val c = session.record.config
            session.log(EntryKind.SYSTEM, if (c.open) "Open play: keep playing sets" else "One more set: best of ${c.bestOf}", clock())
            commit(ScoreEvent.RulesChanged(session.state), Calls.oneMoreSet(session.state, calls))
        } else answer(Calls.oneMoreSet(session.state, calls))
    }

    /** Sets the number of sets for the match in progress (best of 1/3/5/7, or open play) and replays it. */
    fun setSetsToWin(n: Int) {
        val c = session.record.config
        if (c.setsToWin == n) return
        session.updateConfig(c.copy(setsToWin = n))
        settings.update { it.copy(setsToWin = n) }
        session.log(EntryKind.SYSTEM, "Sets changed: ${if (n >= app.padelumpire.engine.MatchConfig.OPEN) "open play" else "best of ${n * 2 - 1}"}", clock())
        persist()
        _ui.value = snapshot(_ui.value.lastCall)
    }

    /** Player names on court for this match; also remembered for the next match. */
    fun setLineup(l: app.padelumpire.engine.Lineup) {
        session.updateLineup(l)
        settings.update { it.copy(lineup = l) }
        persist()
        _ui.value = snapshot(_ui.value.lastCall)
    }

    fun serveView() = session.serveView()

    fun updateTeamNamesForCurrentMatch() {
        session.updateNames(settings.value.names)
        session.updatePlayers(settings.value.players)
        settingsChanged()
        persist()
        _ui.value = snapshot(_ui.value.lastCall)
    }

    /** Call after the wake word, language or duplicate window changed. */
    fun settingsChanged() {
        parser = buildParser()
        gate = CommandGate(settings.value.duplicateWindowMs)
    }

    // ---------- Voice ----------

    enum class VoiceOutcome { POINT, ANSWER, UNDO, ACTION, DUPLICATE, WAKE, NOT_UNDERSTOOD, CONVERSATION, EMPTY, ASKING_AI }

    /** One final recognition result. [sessionId] identifies the recognizer session it came from. */
    fun onSpeech(alternatives: List<String>, sessionId: Long): VoiceOutcome {
        val top = alternatives.firstOrNull()?.trim().orEmpty()
        if (top.isEmpty()) return VoiceOutcome.EMPTY
        val now = clock()
        val armed = now < armedUntil
        when (val heard = parser.parseAlternatives(alternatives, armed)) {
            Heard.Chatter -> {
                if (settings.value.transcribeConversation) {
                    session.log(EntryKind.SPEECH, top, now)
                    persist()
                }
                _ui.value = snapshot(_ui.value.lastCall, heard = top, isCmd = false)
                return VoiceOutcome.CONVERSATION
            }
            Heard.WakeOnly -> {
                armedUntil = now + ARM_WINDOW_MS
                session.log(EntryKind.COMMAND, top, now, "wake word")
                persist()
                speaker.say(Calls.listening(lang, short))
                _ui.value = snapshot(_ui.value.lastCall, heard = "$top …", isCmd = true)
                return VoiceOutcome.WAKE
            }
            is Heard.NotUnderstood -> {
                if (aiReady()) {
                    armedUntil = 0
                    session.log(EntryKind.COMMAND, top, now, "asking the AI helper")
                    persist()
                    _ui.value = snapshot(_ui.value.lastCall, heard = "$top (AI…)", isCmd = true)
                    val s = settings.value
                    ai!!.interpret(heard.rest, session.state, s.names, s.voiceLang, s.listenLang) { r -> onAi(r, top, sessionId) }
                    return VoiceOutcome.ASKING_AI
                }
                session.log(EntryKind.IGNORED, top, now, "not understood")
                persist()
                _ui.value = snapshot(_ui.value.lastCall, heard = "$top (?)", isCmd = false)
                sayAgain(now)
                return VoiceOutcome.NOT_UNDERSTOOD
            }
            is Heard.Cmd -> {
                armedUntil = 0
                val cmd = heard.command
                val verdict = gate.check(cmd, now, sessionId)
                if (verdict is CommandGate.Verdict.Reject) {
                    session.log(EntryKind.IGNORED, top, now, verdict.why)
                    persist()
                    _ui.value = snapshot(_ui.value.lastCall, heard = "$top (ignored: ${verdict.why})", isCmd = false)
                    return VoiceOutcome.DUPLICATE
                }
                session.log(EntryKind.COMMAND, top, now)
                _ui.value = snapshot(_ui.value.lastCall, heard = top, isCmd = true)
                return run(cmd)
            }
        }
    }

    private fun sayAgain(now: Long) {
        if (now - lastSayAgainAt > SAY_AGAIN_EVERY_MS) {
            lastSayAgainAt = now
            armedUntil = now + ARM_WINDOW_MS
            speaker.say(Calls.sayAgain(lang, short))
        }
    }

    private fun aiReady() = ai != null && settings.value.aiEnabled && settings.aiKey.isNotBlank()

    /** The AI helper's answer. Its commands pass the same duplicate gate as spoken ones. */
    private fun onAi(r: AiResult, top: String, sessionId: Long) {
        val now = clock()
        val cmds = (r as? AiResult.Ok)?.commands.orEmpty()
        if (cmds.isEmpty()) {
            val why = (r as? AiResult.Failed)?.why ?: "not a command"
            session.log(EntryKind.IGNORED, top, now, "AI helper: $why")
            persist()
            _ui.value = snapshot(_ui.value.lastCall, heard = "$top (?)", isCmd = false)
            sayAgain(now)
            return
        }
        val verdict = gate.check(cmds.first(), now, sessionId)
        if (verdict is CommandGate.Verdict.Reject) {
            session.log(EntryKind.IGNORED, top, now, verdict.why)
            persist()
            return
        }
        session.log(EntryKind.COMMAND, top, now, "AI helper: " + cmds.joinToString { it.toString() })
        _ui.value = snapshot(_ui.value.lastCall, heard = top, isCmd = true)
        // Language first, so whatever is said next is already in the new voice.
        cmds.sortedBy { if (it is Command.SetLanguage) 0 else 1 }.forEach { run(it) }
    }

    private fun run(cmd: Command): VoiceOutcome = when (cmd) {
        is Command.Point -> { point(cmd.team, RallySource.VOICE, cmd.reason); VoiceOutcome.POINT }
        is Command.ServePoint -> {
            val server = session.state.server
            point(if (cmd.serverWins) server else server.other(), RallySource.VOICE, cmd.reason); VoiceOutcome.POINT
        }
        is Command.ScoreCall -> when (val r = ScoreCallResolver.resolve(session.state, cmd.tokens, calls.order)) {
            is ScoreCallResult.Award -> { point(r.team, RallySource.VOICE, null); VoiceOutcome.POINT }
            ScoreCallResult.AlreadyCurrent -> { readScore(); VoiceOutcome.ANSWER }
            ScoreCallResult.Ambiguous -> { answer(Calls.whosePoint(lang, short)); armedUntil = clock() + ARM_WINDOW_MS; VoiceOutcome.NOT_UNDERSTOOD }
            ScoreCallResult.NoMatch -> {
                answer(if (session.state.isOver) Calls.matchOverNoPoint(lang) else Calls.noMatch(session.state, calls))
                VoiceOutcome.NOT_UNDERSTOOD
            }
        }
        is Command.Ask -> { ask(cmd.what); VoiceOutcome.ANSWER }
        Command.Undo -> {
            if (clock() < confirmNewMatchUntil) { confirmNewMatchUntil = 0; readScore() } else undo(fromVoice = true)
            VoiceOutcome.UNDO
        }
        is Command.SetServer -> { setServer(cmd.team); VoiceOutcome.ACTION }
        is Command.SetFirstServer -> { setFirstServer(cmd.team); VoiceOutcome.ACTION }
        is Command.SetLanguage -> { setLanguages(cmd.voice, cmd.listen); VoiceOutcome.ACTION }
        is Command.Do -> { act(cmd.what); VoiceOutcome.ACTION }
    }

    private fun ask(q: Question) {
        val s = session.state
        when (q) {
            Question.SCORE -> readScore()
            Question.SETS -> answer(Calls.whatSet(s, calls))
            Question.GAMES -> answer(Calls.whatGames(s, calls))
            Question.SERVER -> answer(if (s.isOver) Calls.fullScore(s, calls) else Calls.whoServes(s, calls, session.serveView()?.box))
            Question.TIME -> {
                val end = session.record.endedAt ?: clock()
                answer(Calls.minutesPlayed(((end - session.record.startedAt) / 60_000).toInt().coerceAtLeast(0), lang))
            }
            Question.POINTS -> answer(Calls.pointsWon(session.pointsWon(Team.US), session.pointsWon(Team.THEM), calls))
            Question.REPEAT -> lastAnnouncement?.let { speaker.say(it) } ?: readScore()
            Question.HELP -> answer(Calls.help(lang, short))
        }
    }

    private fun act(a: Action) {
        when (a) {
            Action.LET -> answer(Calls.let(lang, short))
            Action.QUIET -> { settings.update { it.copy(announceEveryPoint = false) }; answer(Calls.quiet(true, lang, short)) }
            Action.SPEAK -> { settings.update { it.copy(announceEveryPoint = true) }; answer(Calls.quiet(false, lang, short)) }
            Action.STOP_LISTENING -> { answer(Calls.micOff(lang)); onStopListening?.invoke() }
            Action.NEW_MATCH -> {
                confirmNewMatchUntil = clock() + CONFIRM_WINDOW_MS
                armedUntil = clock() + ARM_WINDOW_MS
                answer(Calls.confirmNewMatch(lang, short))
            }
            Action.CONFIRM -> if (clock() < confirmNewMatchUntil) newMatch() else answer(Calls.sayAgain(lang, short))
            Action.SWAP_SERVER -> setServer(session.state.server.other())
            Action.GOLDEN_RULE -> setDeuceRule(DeuceRule.GOLDEN_POINT)
            Action.ADVANTAGE_RULE -> setDeuceRule(DeuceRule.ADVANTAGE)
            Action.LOUDER -> { onVolume?.invoke(true); answer(Calls.volume(true, lang)) }
            Action.SOFTER -> { onVolume?.invoke(false); answer(Calls.volume(false, lang)) }
            Action.ONE_MORE_SET -> oneMoreSet()
        }
    }

    fun logSystem(text: String) {
        session.log(EntryKind.SYSTEM, text, clock())
        persist()
        _ui.value = snapshot(_ui.value.lastCall)
    }

    // ---------- Internals ----------

    private fun point(team: Team, source: RallySource, reason: String?) {
        val e = session.award(team, source, clock(), reason) ?: run { speak(Calls.matchOverNoPoint(lang)); return }
        askServe = false
        var call = Calls.afterRally(e.t, calls)
        // Arena adds one hype line on big moments; the biggest one wins.
        if (settings.value.voice == app.padelumpire.VoiceChoice.ARENA) {
            app.padelumpire.engine.Hype.detect(session.record.config, session.record.rallies)?.let { k ->
                call = Announcement(call.segs + app.padelumpire.engine.Hype.seg(k, e.t.matchWinner, calls))
            }
        }
        val quiet = !settings.value.announceEveryPoint && e.t.gameWinner == null
        lastAnnouncement = call
        commit(e, if (quiet) null else call, displayCall = call.text)
    }

    private fun commit(e: ScoreEvent, a: Announcement?, displayCall: String? = a?.text) {
        if (a != null) { session.log(EntryKind.ANNOUNCER, a.text, clock()); lastAnnouncement = a }
        persist()
        if (session.state.isOver || e is ScoreEvent.NewMatch) archive()
        lastAlertId = notifier.onScoreEvent(e, session.record.names) ?: lastAlertId
        if (a != null) speaker.say(a)
        _ui.value = snapshot(displayCall ?: "")
    }

    /** Says something that does not change the score: logged, never an alert. */
    private fun answer(a: Announcement) {
        session.log(EntryKind.ANNOUNCER, a.text, clock())
        persist()
        lastAnnouncement = a
        speak(a)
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

    companion object {
        /** After "cucu" on its own, the next utterance within this time is taken as the command. */
        const val ARM_WINDOW_MS = 9_000L
        const val CONFIRM_WINDOW_MS = 30_000L
        const val SAY_AGAIN_EVERY_MS = 6_000L
    }
}
