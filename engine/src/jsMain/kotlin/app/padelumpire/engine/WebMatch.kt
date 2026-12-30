@file:OptIn(ExperimentalJsExport::class)

package app.padelumpire.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The web app's settings: the part of the Android app's AppSettings that the web version uses.
 * Stored as JSON in the browser (and in the player's own Google Drive when they back up).
 */
@Serializable
data class WebSettings(
    val language: Lang = Lang.EN,
    val voiceLanguage: Lang? = null,
    val listenLanguage: Lang? = null,
    val usName: String = "Team A",
    val themName: String = "Team B",
    val deuceRule: DeuceRule = DeuceRule.ADVANTAGE,
    val setsToWin: Int = 2,
    val finalSetMatchTiebreak: Boolean = false,
    val firstServer: Team = Team.US,
    val scoreOrder: CallOrder = CallOrder.SERVER_FIRST,
    val announceChangeEnds: Boolean = true,
    val announceServer: Boolean = true,
    val announceEveryPoint: Boolean = true,
    /** george, emma, arena or system. */
    val voice: String = "george",
    val transcribeConversation: Boolean = false,
    val duplicateWindowMs: Long = 2500,
    val needWakeWord: Boolean = false,
    val extraWakeWords: String = "",
    val umpireLoudness: Int = 150,
    val lineup: Lineup = Lineup(),
    val shortCalls: Boolean = true,
    val shortServeCall: Boolean = false,
    val voiceEnabled: Boolean = true,
    val matchKind: MatchKind = MatchKind.FRIENDLY,
) {
    val names get() = TeamNames(usName.ifBlank { "Team A" }, themName.ifBlank { "Team B" })
    val voiceLang: Lang get() = voiceLanguage ?: language
    val listenLang: Lang get() = listenLanguage ?: language
    // The umpire says Blue and Red (or Team A and B), never the typed names: only those words are recorded in every
    // voice, and anything without a recording would have to fall back to the phone's own, different voice.
    // Català and 한국어 are recorded for the short script only.
    val short get() = shortCalls || voiceLang.webOnly
    val calls get() = CallSettings(
        TeamNames(), scoreOrder, announceChangeEnds, if (short) shortServeCall else announceServer, voiceLang, short = short,
    )
    val wakeWords get() = extraWakeWords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    fun matchConfig() = MatchConfig(
        setsToWin = setsToWin, deuceRule = deuceRule, finalSetMatchTiebreak = finalSetMatchTiebreak, firstServer = firstServer, matchKind = matchKind,
    )
}

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

/**
 * One match in the web app: the same flow as the Android MatchController (taps, voice, the announcer, storage),
 * with plain strings in and out so the TypeScript side stays simple.
 *
 * After every call the page reads [takeEffects]: clips to play, the record to save, settings to store.
 * Times are milliseconds since 1970 as numbers.
 */
@JsExport
class WebMatch(activeJson: String?, settingsJson: String?, nowMs: Double) {
    private var settings: WebSettings =
        settingsJson?.let { runCatching { json.decodeFromString(WebSettings.serializer(), it) }.getOrNull() } ?: WebSettings()
    private var now: Long = nowMs.toLong()
    private var session = MatchSession(
        activeJson?.let { runCatching { json.decodeFromString(MatchRecord.serializer(), it) }.getOrNull() } ?: freshRecord(),
    )
    private var gate = CommandGate(settings.duplicateWindowMs)
    private var parser = buildParser()
    private var armedUntil = 0L
    private var confirmNewMatchUntil = 0L
    private var lastSayAgainAt = 0L
    private var lastAnnouncement: Announcement? = null
    private var lastCall = ""
    private var lastHeard = ""
    private var lastHeardCmd = false
    /** "Who serves first?" shows on the board until a point is scored or someone answers it. */
    private var askServe = session.record.rallies.isEmpty() && !session.state.isOver

    // Effects collected since the last takeEffects().
    private val speak = mutableListOf<Announcement>()
    private val archived = mutableListOf<MatchRecord>()
    private var settingsChanged = false
    private var stopListening = false
    private var volume = 0

    private val lang get() = settings.voiceLang
    private val calls get() = settings.calls
    private val short get() = settings.short

    private fun freshRecord() = MatchRecord(
        startedAt = now, config = settings.matchConfig(), names = settings.names, lineup = settings.lineup,
    )

    private fun buildParser() = CommandParser(settings.names, settings.needWakeWord, settings.wakeWords)

    private fun at(ms: Double) { now = ms.toLong() }

    // ---------- Settings ----------

    fun settingsJson(): String = json.encodeToString(WebSettings.serializer(), settings)

    /** New settings from the page. Team names and rules apply to the match in progress too. */
    fun applySettings(settingsJson: String, nowMs: Double) {
        at(nowMs)
        val n = runCatching { json.decodeFromString(WebSettings.serializer(), settingsJson) }.getOrNull() ?: return
        val old = settings
        settings = n
        if (old.names != n.names) session.updateNames(n.names)
        if (old.lineup != n.lineup) session.updateLineup(n.lineup)
        val c = session.record.config
        val want = c.copy(deuceRule = n.deuceRule, setsToWin = n.setsToWin, finalSetMatchTiebreak = n.finalSetMatchTiebreak, matchKind = n.matchKind)
        if (want != c) session.updateConfig(want)
        if (n.firstServer != c.firstServer) session.setFirstServer(n.firstServer)
        rebuild()
        persist()
    }

    private fun update(f: (WebSettings) -> WebSettings) {
        settings = f(settings)
        settingsChanged = true
    }

    private fun rebuild() {
        parser = buildParser()
        gate = CommandGate(settings.duplicateWindowMs)
    }

    // ---------- Actions ----------

    /** team: "US" or "THEM". */
    fun tap(team: String, nowMs: Double) {
        at(nowMs)
        gate.noteManualAction(now)
        point(Team.valueOf(team), RallySource.TAP, null)
    }

    fun undo(nowMs: Double) {
        at(nowMs)
        gate.noteManualAction(now)
        undoInternal()
    }

    /** Takes the last point or score edit back in silence: a press or tap that turned out to be the start of a double. */
    fun undoQuiet(nowMs: Double) {
        at(nowMs)
        if (session.undoEdit() != null) { session.log(EntryKind.SYSTEM, "Score edit taken back (double tap)", now); persist(); lastCall = ""; return }
        val e = session.undo() ?: return
        session.log(EntryKind.SYSTEM, "${e.removed.winner.name} point taken back (a press or tap that joined the next one)", now)
        persist()
        lastCall = ""
    }

    private fun undoInternal() {
        session.undoEdit()?.let { r ->
            session.log(EntryKind.SYSTEM, "Undo: score edit taken back", now)
            commit(r, Calls.fullScore(r.state, calls))
            return
        }
        val e = session.undo() ?: run { say(Calls.nothingToUndo(lang)); return }
        session.log(EntryKind.SYSTEM, "Undo: removed ${e.removed.winner.name} point", now)
        commit(e, Calls.undo(e.state, calls))
    }

    fun readScore(nowMs: Double) { at(nowMs); answer(Calls.fullScore(session.state, calls)) }

    fun newMatch(nowMs: Double) {
        at(nowMs)
        archive()
        session = MatchSession(freshRecord())
        rebuild()
        askServe = true
        confirmNewMatchUntil = 0
        session.log(EntryKind.SYSTEM, "New match started", now)
        commit(ScoreEvent.NewMatch(session.state), Calls.newMatch(session.state.config, calls))
    }

    /** Stops the match where it is (kept in history as unfinished) and starts a fresh one in silence. */
    fun quitMatch(nowMs: Double) {
        at(nowMs)
        gate.noteManualAction(now)
        session.quit(now)
        session.log(EntryKind.SYSTEM, "Match quit at ${ScoreText.compact(session.state)}", now)
        archive()
        session = MatchSession(freshRecord())
        rebuild()
        askServe = true
        lastCall = ""
    }

    /** The answer to "Who serves first?" before the first point. */
    fun chooseFirstServer(team: String, nowMs: Double) {
        at(nowMs)
        askServe = false
        val t = Team.valueOf(team)
        if (session.setFirstServer(t)) session.log(EntryKind.SYSTEM, "First server set to ${t.name}", now)
        update { it.copy(firstServer = t) }
        persist()
    }

    /** Closes "Who serves first?" without changing anything. */
    fun dismissServe() { askServe = false }

    /**
     * What "Edit score" needs to start from and to check its steppers: the rules and the score as raw counts.
     * {"gamesPerSet","tiebreakPoints","matchTiebreakPoints","setsToWin","open","finalSetMatchTiebreak","deuceRule",
     *  "sets":[{"us","them","tiebreakUs","tiebreakThem","matchTiebreak"}],"gamesUs","gamesThem","pointsUs","pointsThem","server"}
     */
    fun editStart(): String {
        val c = session.record.config
        val s = session.state
        return buildJsonObject {
            put("gamesPerSet", c.gamesPerSet); put("tiebreakPoints", c.tiebreakPoints); put("matchTiebreakPoints", c.matchTiebreakPoints)
            put("setsToWin", c.setsToWin); put("open", c.open); put("finalSetMatchTiebreak", c.finalSetMatchTiebreak)
            put("deuceRule", c.deuceRule.name)
            put("sets", JsonArray(s.completedSets.map { setJson(it) }))
            put("gamesUs", s.gamesUs); put("gamesThem", s.gamesThem)
            put("pointsUs", s.pointsUs); put("pointsThem", s.pointsThem)
            put("server", s.server.name)
        }.toString()
    }

    /** A finished set as the editor offers it (7-6 gets a 7-5 tiebreak to the winner). */
    fun editSet(us: Int, them: Int): String = setJson(ScoreEdit.set(us, them, session.record.config)).toString()

    /** True when the score in [targetJson] (same shape as [editStart]) can happen under this match's rules. */
    fun canReach(targetJson: String): Boolean {
        val t = target(targetJson) ?: return false
        return ScoreEdit.build(session.record.config, emptyList(), t, 0) != null
    }

    /** "Edit score": puts the match straight at [targetJson]. False, and nothing changed, when that score can't happen. */
    fun setScore(targetJson: String, nowMs: Double): Boolean {
        at(nowMs)
        val t = target(targetJson) ?: return false
        gate.noteManualAction(now)
        if (!session.setScore(t, now)) return false
        askServe = false
        session.log(EntryKind.SYSTEM, "Score edited to ${ScoreText.compact(session.state)}", now)
        if (settings.firstServer != session.record.config.firstServer) update { it.copy(firstServer = session.record.config.firstServer) }
        commit(ScoreEvent.Reset(session.state), Calls.fullScore(session.state, calls))
        return true
    }

    private fun setJson(r: SetResult) = buildJsonObject {
        put("us", r.us); put("them", r.them)
        put("tiebreakUs", r.tiebreakUs); put("tiebreakThem", r.tiebreakThem); put("matchTiebreak", r.matchTiebreak)
    }

    private fun target(targetJson: String): ScoreTarget? = runCatching {
        val o = json.parseToJsonElement(targetJson) as JsonObject
        fun int(k: String) = (o[k] as JsonPrimitive).content.toInt()
        fun intOrNull(e: kotlinx.serialization.json.JsonElement?) = (e as? JsonPrimitive)?.content?.toIntOrNull()
        val sets = (o["sets"] as JsonArray).map {
            val x = it as JsonObject
            SetResult(
                (x["us"] as JsonPrimitive).content.toInt(), (x["them"] as JsonPrimitive).content.toInt(),
                intOrNull(x["tiebreakUs"]), intOrNull(x["tiebreakThem"]), (x["matchTiebreak"] as? JsonPrimitive)?.content == "true",
            )
        }
        val server = (o["server"] as? JsonPrimitive)?.content?.takeIf { it == "US" || it == "THEM" }?.let { Team.valueOf(it) }
        ScoreTarget(sets, int("gamesUs"), int("gamesThem"), int("pointsUs"), int("pointsThem"), server)
    }.getOrNull()

    fun setServer(team: String, nowMs: Double) { at(nowMs); setServerInternal(Team.valueOf(team)) }

    private fun setServerInternal(team: Team) {
        if (session.setServer(team)) {
            update { it.copy(firstServer = session.record.config.firstServer) }
            session.log(EntryKind.SYSTEM, "Server set to ${team.name}", now)
        }
        answer(Calls.whoServes(session.state, calls))
    }

    fun oneMoreSet(nowMs: Double) { at(nowMs); oneMoreSetInternal() }

    private fun oneMoreSetInternal() {
        gate.noteManualAction(now)
        if (session.addSet()) {
            val c = session.record.config
            session.log(EntryKind.SYSTEM, if (c.open) "Open play: keep playing sets" else "One more set: best of ${c.bestOf}", now)
            commit(ScoreEvent.RulesChanged(session.state), Calls.oneMoreSet(session.state, calls))
        } else answer(Calls.oneMoreSet(session.state, calls))
    }

    private fun setDeuceRule(rule: DeuceRule) {
        val before = session.state
        if (session.record.config.deuceRule != rule) {
            session.updateConfig(session.record.config.copy(deuceRule = rule))
            update { it.copy(deuceRule = rule) }
            session.log(EntryKind.SYSTEM, "Rules changed to $rule", now)
        }
        val a = Announcement(Calls.rulesChanged(session.record.config, lang).segs + Calls.fullScore(session.state, calls).segs)
        if (session.state != before) commit(ScoreEvent.RulesChanged(session.state), a) else answer(a)
    }

    private fun setLanguages(voice: Lang?, listen: Lang?) {
        update { it.copy(voiceLanguage = voice ?: it.voiceLanguage, listenLanguage = listen ?: it.listenLanguage) }
        rebuild()
        session.log(EntryKind.SYSTEM, "Languages: umpire ${settings.voiceLang.code}, listening ${settings.listenLang.code}", now)
        answer(Calls.fullScore(session.state, calls))
    }

    // ---------- Voice ----------

    /**
     * One final speech-recognition result (up to three alternatives). [sessionId] numbers the recognizer run it came from.
     * Returns what happened: POINT, ANSWER, UNDO, ACTION, DUPLICATE, WAKE, NOT_UNDERSTOOD, CONVERSATION or EMPTY.
     */
    fun onSpeech(alternatives: Array<String>, sessionId: Double, nowMs: Double): String {
        at(nowMs)
        val alts = alternatives.toList()
        val top = alts.firstOrNull()?.trim().orEmpty()
        if (top.isEmpty()) return "EMPTY"
        val armed = now < armedUntil
        when (val heard = parser.parseAlternatives(alts, armed)) {
            Heard.Chatter -> {
                if (settings.transcribeConversation) { session.log(EntryKind.SPEECH, top, now); persist() }
                heard(top, false)
                return "CONVERSATION"
            }
            Heard.WakeOnly -> {
                armedUntil = now + ARM_WINDOW_MS
                session.log(EntryKind.COMMAND, top, now, "wake word")
                persist()
                speak += Calls.listening(lang, short)
                heard("$top …", true)
                return "WAKE"
            }
            is Heard.NotUnderstood -> {
                session.log(EntryKind.IGNORED, top, now, "not understood")
                persist()
                heard("$top (?)", false)
                sayAgain()
                return "NOT_UNDERSTOOD"
            }
            is Heard.Cmd -> {
                armedUntil = 0
                val cmd = heard.command
                val verdict = gate.check(cmd, now, sessionId.toLong())
                if (verdict is CommandGate.Verdict.Reject) {
                    session.log(EntryKind.IGNORED, top, now, verdict.why)
                    persist()
                    heard("$top (ignored: ${verdict.why})", false)
                    return "DUPLICATE"
                }
                session.log(EntryKind.COMMAND, top, now)
                heard(top, true)
                return run(cmd)
            }
        }
    }

    private fun heard(text: String, cmd: Boolean) { lastHeard = text; lastHeardCmd = cmd }

    private fun sayAgain() {
        if (now - lastSayAgainAt > SAY_AGAIN_EVERY_MS) {
            lastSayAgainAt = now
            armedUntil = now + ARM_WINDOW_MS
            speak += Calls.sayAgain(lang, short)
        }
    }

    private fun run(cmd: Command): String = when (cmd) {
        is Command.Point -> { point(cmd.team, RallySource.VOICE, cmd.reason); "POINT" }
        is Command.ServePoint -> {
            val server = session.state.server
            point(if (cmd.serverWins) server else server.other(), RallySource.VOICE, cmd.reason); "POINT"
        }
        is Command.ScoreCall -> when (val r = ScoreCallResolver.resolve(session.state, cmd.tokens, calls.order)) {
            is ScoreCallResult.Award -> { point(r.team, RallySource.VOICE, null); "POINT" }
            ScoreCallResult.AlreadyCurrent -> { answer(Calls.fullScore(session.state, calls)); "ANSWER" }
            ScoreCallResult.Ambiguous -> { answer(Calls.whosePoint(lang, short)); armedUntil = now + ARM_WINDOW_MS; "NOT_UNDERSTOOD" }
            ScoreCallResult.NoMatch -> {
                answer(if (session.state.isOver) Calls.matchOverNoPoint(lang) else Calls.noMatch(session.state, calls))
                "NOT_UNDERSTOOD"
            }
        }
        is Command.Ask -> { ask(cmd.what); "ANSWER" }
        Command.Undo -> {
            if (now < confirmNewMatchUntil) { confirmNewMatchUntil = 0; answer(Calls.fullScore(session.state, calls)) } else undoInternal()
            "UNDO"
        }
        is Command.SetServer -> { setServerInternal(cmd.team); "ACTION" }
        is Command.SetFirstServer -> {
            if (session.setFirstServer(cmd.team)) session.log(EntryKind.SYSTEM, "First server set to ${cmd.team.name}", now)
            update { it.copy(firstServer = cmd.team) }
            answer(if (session.state.isOver) Calls.fullScore(session.state, calls) else Calls.whoServes(session.state, calls))
            "ACTION"
        }
        is Command.SetLanguage -> { setLanguages(cmd.voice, cmd.listen); "ACTION" }
        is Command.Do -> { act(cmd.what); "ACTION" }
    }

    private fun ask(q: Question) {
        val s = session.state
        when (q) {
            Question.SCORE -> answer(Calls.fullScore(s, calls))
            Question.SETS -> answer(Calls.whatSet(s, calls))
            Question.GAMES -> answer(Calls.whatGames(s, calls))
            Question.SERVER -> answer(if (s.isOver) Calls.fullScore(s, calls) else Calls.whoServes(s, calls, session.serveView()?.box))
            Question.TIME -> {
                val end = session.record.endedAt ?: now
                answer(Calls.minutesPlayed(((end - session.record.startedAt) / 60_000).toInt().coerceAtLeast(0), lang))
            }
            Question.POINTS -> answer(Calls.pointsWon(session.pointsWon(Team.US), session.pointsWon(Team.THEM), calls))
            Question.REPEAT -> lastAnnouncement?.let { speak += it } ?: answer(Calls.fullScore(s, calls))
            Question.HELP -> answer(Calls.help(lang, short))
        }
    }

    private fun act(a: Action) {
        when (a) {
            Action.LET -> answer(Calls.let(lang, short))
            Action.QUIET -> { update { it.copy(announceEveryPoint = false) }; answer(Calls.quiet(true, lang, short)) }
            Action.SPEAK -> { update { it.copy(announceEveryPoint = true) }; answer(Calls.quiet(false, lang, short)) }
            Action.STOP_LISTENING -> { answer(Calls.micOff(lang)); stopListening = true }
            Action.NEW_MATCH -> {
                confirmNewMatchUntil = now + CONFIRM_WINDOW_MS
                armedUntil = now + ARM_WINDOW_MS
                answer(Calls.confirmNewMatch(lang, short))
            }
            Action.CONFIRM -> if (now < confirmNewMatchUntil) newMatch(now.toDouble()) else answer(Calls.sayAgain(lang, short))
            Action.SWAP_SERVER -> setServerInternal(session.state.server.other())
            Action.GOLDEN_RULE -> setDeuceRule(DeuceRule.GOLDEN_POINT)
            Action.ADVANTAGE_RULE -> setDeuceRule(DeuceRule.ADVANTAGE)
            Action.LOUDER -> { volume = 1; answer(Calls.volume(true, lang)) }
            Action.SOFTER -> { volume = -1; answer(Calls.volume(false, lang)) }
            Action.ONE_MORE_SET -> oneMoreSetInternal()
        }
    }

    // ---------- Internals ----------

    private fun point(team: Team, source: RallySource, reason: String?) {
        val e = session.award(team, source, now, reason) ?: run { say(Calls.matchOverNoPoint(lang)); return }
        askServe = false
        var call = Calls.afterRally(e.t, calls)
        // Arena adds one hype line on big moments; the biggest one wins.
        if (settings.voice == "arena") {
            Hype.detect(session.record.config, session.record.rallies)?.let { k ->
                call = Announcement(call.segs + Hype.seg(k, e.t.matchWinner, calls))
            }
        }
        val quiet = !settings.announceEveryPoint && e.t.gameWinner == null
        lastAnnouncement = call
        commit(e, if (quiet) null else call, displayCall = call.text)
    }

    private fun commit(e: ScoreEvent, a: Announcement?, displayCall: String? = a?.text) {
        if (a != null) { session.log(EntryKind.ANNOUNCER, a.text, now); lastAnnouncement = a }
        persist()
        if (session.state.isOver || e is ScoreEvent.NewMatch) archive()
        if (a != null) speak += a
        lastCall = displayCall ?: ""
    }

    private fun answer(a: Announcement) {
        session.log(EntryKind.ANNOUNCER, a.text, now)
        persist()
        lastAnnouncement = a
        say(a)
    }

    private fun say(a: Announcement) { speak += a; lastCall = a.text }

    private fun persist() { if (session.record.rallies.isNotEmpty()) archived += session.record }

    private fun archive() {
        val r = session.record
        if (r.rallies.isEmpty() && r.transcript.none { it.kind == EntryKind.SPEECH }) return
        archived += r
    }

    // ---------- Output ----------

    /**
     * Everything to do since the last call, as JSON:
     * {"speak":[[{"clip":"pts_1_0","text":"Fifteen, love."}]], "active":{record}, "archive":[{record}],
     *  "settings":{…} or null, "stopListening":false, "volume":0}
     */
    fun takeEffects(): String {
        val out = buildJsonObject {
            put("speak", buildJsonArray {
                speak.forEach { a ->
                    add(buildJsonArray { a.segs.forEach { s -> add(buildJsonObject { put("clip", s.clip); put("text", s.text) }) } })
                }
            })
            put("active", json.encodeToJsonElement(MatchRecord.serializer(), session.record))
            // Several snapshots of one match in one batch: keep the newest.
            put("archive", JsonArray(archived.associateBy { it.id }.values.map { json.encodeToJsonElement(MatchRecord.serializer(), it) }))
            put("settings", if (settingsChanged) json.encodeToJsonElement(WebSettings.serializer(), settings) else kotlinx.serialization.json.JsonNull)
            put("stopListening", stopListening)
            put("volume", volume)
        }
        speak.clear(); archived.clear(); settingsChanged = false; stopListening = false; volume = 0
        return out.toString()
    }

    /** What the scoreboard shows, as JSON. */
    fun view(): String {
        val s = session.state
        val r = session.record
        val names = r.names
        val serve = session.serveView()
        return buildJsonObject {
            put("id", r.id)
            put("pointsUs", s.pointLabel(Team.US)); put("pointsThem", s.pointLabel(Team.THEM))
            put("gamesUs", s.gamesUs); put("gamesThem", s.gamesThem)
            put("setsUs", s.setsUs); put("setsThem", s.setsThem)
            put("completedSets", JsonArray(s.completedSets.map { JsonObject(mapOf("us" to JsonPrimitive(it.us), "them" to JsonPrimitive(it.them), "label" to JsonPrimitive(it.label()))) }))
            put("inTiebreak", s.inTiebreak); put("inMatchTiebreak", s.inMatchTiebreak)
            put("server", s.server.name)
            put("box", if (s.isOver) null else serve?.box?.name)
            put("serverName", serve?.let { r.lineup.name(it.serverTeam, it.serverSide) }?.takeIf { it.isNotBlank() })
            put("winner", s.winner?.name)
            put("isDeuce", s.isDeuce); put("isGoldenPoint", s.isGoldenPoint); put("isStarPoint", s.isStarPoint)
            put("advantage", s.advantage?.name)
            put("gamePointUs", s.isGamePointFor(Team.US)); put("gamePointThem", s.isGamePointFor(Team.THEM))
            put("breakPoint", s.isBreakPoint)
            put("setNumber", s.setNumber)
            put("rallies", r.rallies.size)
            put("nameUs", names.label(Team.US, settings.language)); put("nameThem", names.label(Team.THEM, settings.language))
            put("defaultNames", names.isDefault)
            put("bestOf", r.config.bestOf)
            put("deuceRule", r.config.deuceRule.name); put("matchKind", r.config.matchKind.name)
            put("startedAt", r.startedAt.toDouble())
            put("compact", ScoreText.compact(s, settings.language))
            put("lastCall", lastCall)
            put("lastHeard", lastHeard)
            put("lastHeardWasCommand", lastHeardCmd)
            put("canUndoEdit", session.canUndoEdit)
            put("askServe", askServe && r.rallies.isEmpty() && !s.isOver)
            put("firstServer", r.config.firstServer.name)
        }.toString()
    }

    companion object {
        const val ARM_WINDOW_MS = 9_000L
        const val CONFIRM_WINDOW_MS = 30_000L
        const val SAY_AGAIN_EVERY_MS = 6_000L
    }
}

/** Helpers for the history screen. */
@JsExport
object WebHistory {
    /** One line per match: {"id","startedAt","names","result","winner","sets","quit","rallies","minutes"}. */
    fun summary(recordJson: String, langCode: String): String {
        val r = json.decodeFromString(MatchRecord.serializer(), recordJson)
        val lang = Lang.of(langCode)
        val s = PadelScoring.replay(r.config, r.rallies)
        return buildJsonObject {
            put("id", r.id)
            put("startedAt", r.startedAt.toDouble())
            put("nameUs", r.names.label(Team.US, lang)); put("nameThem", r.names.label(Team.THEM, lang))
            put("sets", ScoreText.completedSets(s))
            put("compact", ScoreText.compact(s, lang))
            put("winner", s.winner?.name)
            put("quit", r.quit)
            put("rallies", r.rallies.size)
            put("minutes", r.endedAt?.let { ((it - r.startedAt) / 60_000).toInt() })
        }.toString()
    }

    /** The full plain-text match report (stats, insights, set by set, transcript). */
    fun report(recordJson: String, langCode: String): String {
        val r = json.decodeFromString(MatchRecord.serializer(), recordJson)
        val lang = Lang.of(langCode)
        return MatchAnalyzer.report(r, MatchAnalyzer.analyze(r, lang), lang)
    }

    /**
     * Every point of the match for the insights report: {"config","names","lineup","sets","winner","points":[...]}.
     * Each point: w (US/THEM), t (ms), r (reason), e (filled in by Edit score), s (set), gu/gt (games before), l (points
     * before), sv (server team), ss (server side), tb, mtb, bp, gp, du (deuce), pr (pressure), sp (set point), mp (match
     * point), gpu/gpt (game point for US/THEM), bx (serve box), gw/sw/mw (game, set, match won by).
     */
    fun timeline(recordJson: String, langCode: String): String {
        val r = json.decodeFromString(MatchRecord.serializer(), recordJson)
        val lang = Lang.of(langCode)
        val end = PadelScoring.replay(r.config, r.rallies)
        return buildJsonObject {
            put("id", r.id)
            put("startedAt", r.startedAt.toDouble())
            r.endedAt?.let { put("endedAt", it.toDouble()) }
            put("quit", r.quit)
            put("undos", r.undoCount)
            put("nameUs", r.names.label(Team.US, lang)); put("nameThem", r.names.label(Team.THEM, lang))
            put("lineup", buildJsonObject {
                put("usLeft", r.lineup.usLeft); put("usRight", r.lineup.usRight)
                put("themLeft", r.lineup.themLeft); put("themRight", r.lineup.themRight)
            })
            put("bestOf", r.config.bestOf ?: 0)
            put("golden", r.config.deuceRule == DeuceRule.GOLDEN_POINT)
            put("winner", end.winner?.name)
            put("setsUs", end.setsUs); put("setsThem", end.setsThem)
            put("gamesUs", end.gamesUs); put("gamesThem", end.gamesThem)
            put("now", ScoreText.points(end))
            put("sets", buildJsonArray {
                end.completedSets.forEach { s -> add(buildJsonObject {
                    put("us", s.us); put("them", s.them); put("label", s.label())
                    s.tiebreakUs?.let { put("tbUs", it) }; s.tiebreakThem?.let { put("tbThem", it) }
                    put("mtb", s.matchTiebreak)
                }) }
            })
            put("points", buildJsonArray {
                Timeline.of(r).forEach { p -> add(buildJsonObject {
                    put("w", p.winner.name); put("t", p.atMillis.toDouble())
                    p.reason?.let { put("r", it) }
                    if (p.edited) put("e", true)
                    put("s", p.set); put("gu", p.gamesUs); put("gt", p.gamesThem); put("l", p.label)
                    put("sv", p.server.name); put("ss", p.serverSide.name)
                    if (p.tiebreak) put("tb", true); if (p.matchTiebreak) put("mtb", true)
                    if (p.breakPoint) put("bp", true); if (p.goldenPoint) put("gp", true); if (p.deuce) put("du", true)
                    if (p.pressure) put("pr", true); if (p.setPoint) put("sp", true); if (p.matchPoint) put("mp", true)
                    if (p.gamePointUs) put("gpu", true); if (p.gamePointThem) put("gpt", true); put("bx", p.box.name)
                    p.gameWinner?.let { put("gw", it.name) }; p.setWinner?.let { put("sw", it.name) }; p.matchWinner?.let { put("mw", it.name) }
                }) }
            })
        }.toString()
    }

    /** The voice-command guide for the help screen: [[heading, [lines]]]. */
    fun commandGuide(langCode: String): String = JsonArray(CommandGuide.sections(Lang.of(langCode)).map { (h, lines) ->
        JsonArray(listOf(JsonPrimitive(h), JsonArray(lines.map { JsonPrimitive(it) })))
    }).toString()

    /** Every umpire line a person can record in their own voice, most used first: [[clip, text]]. Short calls first when [short]. */
    fun recordList(langCode: String, short: Boolean): String {
        val lang = Lang.of(langCode)
        val full = if (lang.webOnly) ShortCalls.voiceCatalog(lang) else Calls.clipCatalog(lang)
        val brief = ShortCalls.clipCatalog(lang)
        val prio = listOf("s_", "pts_", "deuce", "golden", "adv_", "game_", "games_all", "games_lead", "tiebreak", "set_", "sets_", "match_",
            "change_ends", "correction", "new_match", "tb_all", "tb_")
        fun rank(k: String) = prio.indexOfFirst { k.startsWith(it) }.let { if (it < 0) 99 else it }
        val all = LinkedHashMap<String, String>()
        (if (short) listOf(brief, full) else listOf(full, brief)).forEach { all.putAll(it) }
        return JsonArray(all.entries.sortedBy { if (short && brief.containsKey(it.key)) -1 else rank(it.key) }
            .map { JsonArray(listOf(JsonPrimitive(it.key), JsonPrimitive(it.value))) }).toString()
    }

    /** A short sample in the chosen voice, for the voice picker: [{"clip","text"}]. */
    fun sample(settingsJson: String): String {
        val s = runCatching { json.decodeFromString(WebSettings.serializer(), settingsJson) }.getOrNull() ?: WebSettings()
        val st = PadelScoring.replay(s.matchConfig(), listOf(Rally(Team.US, 0), Rally(Team.US, 0), Rally(Team.THEM, 0)))
        return JsonArray(Calls.fullScore(st, s.calls).segs.map { JsonObject(mapOf("clip" to (it.clip?.let(::JsonPrimitive) ?: kotlinx.serialization.json.JsonNull), "text" to JsonPrimitive(it.text))) }).toString()
    }
}
