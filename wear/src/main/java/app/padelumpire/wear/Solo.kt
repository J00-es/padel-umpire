package app.padelumpire.wear

import android.content.Context
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.MatchConfig
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.PadelScoring
import app.padelumpire.engine.Rally
import app.padelumpire.engine.Team
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import app.padelumpire.watch.Moment
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watch.WatchScore
import app.padelumpire.watch.moment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Quick match: a match kept on the watch alone, with no phone. It uses the same scoring engine as the phone and the
 * web app (engine/), and the same screens as a phone match: the watch makes the score itself instead of receiving it.
 * It is kept on the watch, so it survives the app closing, until it is ended.
 *
 * Every quick match that was played (won, ended, or replaced by a new one) waits in an outbox as the phone's own
 * match record, and goes to the phone the next time PadelPop is open there; the phone adds it to Your matches and
 * says so, and only then does the watch forget it.
 */
object Solo {
    private val _score = MutableStateFlow<WatchScore?>(null)
    /** The quick match's score, or null when there is none (then the watch follows the phone). */
    val score: StateFlow<WatchScore?> = _score

    private var app: Context? = null
    private var id = ""
    private var config = MatchConfig()
    private var rallies = mutableListOf<Team>()
    private var times = mutableListOf<Long>()
    private var startedAt = 0L
    private var askServe = true

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("solo", Context.MODE_PRIVATE)

    /** Picks up a quick match left on the watch. */
    fun load(ctx: Context) {
        app = ctx.applicationContext
        if (_score.value != null) return
        val p = prefs(ctx)
        id = p.getString("id", null) ?: return
        config = MatchConfig(
            setsToWin = p.getInt("sets", 2).coerceIn(1, MatchConfig.MAX_SETS_TO_WIN + 2),
            deuceRule = if (p.getBoolean("golden", false)) DeuceRule.GOLDEN_POINT else DeuceRule.ADVANTAGE,
            firstServer = if (p.getString("first", "US") == "THEM") Team.THEM else Team.US,
        )
        rallies = p.getString("rallies", "").orEmpty().map { if (it == 'B') Team.THEM else Team.US }.toMutableList()
        times = p.getString("times", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toMutableList()
        while (times.size < rallies.size) times += System.currentTimeMillis()
        startedAt = p.getLong("startedAt", System.currentTimeMillis())
        askServe = p.getBoolean("ask", true)
        publish()
    }

    /** Golden point or advantage, as last chosen on the watch. */
    fun golden(ctx: Context) = prefs(ctx).getBoolean("goldenPick", false)
    fun setGolden(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("goldenPick", on).apply()

    /** Starts a quick match: 1 set, or best of 3. Asks who serves first. */
    fun start(ctx: Context, setsToWin: Int, golden: Boolean) {
        app = ctx.applicationContext
        if (_score.value != null) archive()
        config = MatchConfig(setsToWin = setsToWin, deuceRule = if (golden) DeuceRule.GOLDEN_POINT else DeuceRule.ADVANTAGE)
        newMatch()
    }

    private fun newMatch() {
        startedAt = System.currentTimeMillis()
        id = "watch-$startedAt"
        rallies.clear(); times.clear()
        askServe = true
        save(); publish()
    }

    fun end() {
        if (_score.value != null) archive()
        id = ""
        app?.let { prefs(it).edit().remove("id").apply() }
        _score.value = null
    }

    /** Takes a command meant for the phone when a quick match is on. Returns false when there is none. */
    fun handle(cmd: String): Boolean {
        if (_score.value == null) return false
        val before = _score.value
        val parts = cmd.split(':')
        val team = { x: String? -> if (x == "them") Team.THEM else Team.US }
        val state = state()
        when (parts[0]) {
            "point" -> if (!askServe && !state.isOver) add(team(parts.getOrNull(1)))
            WatchProtocol.UNDO -> drop()
            "serve", "first" -> {
                val t = team(parts.getOrNull(1))
                // Before the first point: who starts. Later: the serve was wrong all along, so swap the order.
                if (askServe) { config = config.copy(firstServer = t); askServe = false }
                else if (state.server != t) config = config.copy(firstServer = config.firstServer.other())
            }
            WatchProtocol.SKIP_SERVE -> askServe = false
            WatchProtocol.NEW_MATCH -> { archive(); newMatch(); return true }
            WatchProtocol.ONE_MORE_SET -> if (state.isOver) config = config.copy(setsToWin = config.setsToWin + 1)
            WatchProtocol.END_MATCH -> { end(); return true }
            "edit" -> if (parts.getOrNull(1) == "points") {
                val t = team(parts.getOrNull(2))
                if (parts.getOrNull(3) == "+1") { if (!askServe && !state.isOver) add(t) }
                else if (rallies.lastOrNull() == t) drop()
            }
            else -> return true // voice, language, read: there is no umpire on the watch
        }
        save(); publish()
        val after = _score.value
        app?.let { ctx ->
            if (after != null) when (moment(before, after)) {
                Moment.MATCH -> { Buzz.match(ctx); archive() }
                Moment.SET -> Buzz.set(ctx)
                Moment.GAME -> Buzz.game(ctx)
                else -> {}
            }
        }
        return true
    }

    private fun add(t: Team) { rallies += t; times += System.currentTimeMillis() }
    private fun drop() { if (rallies.isNotEmpty()) { rallies.removeAt(rallies.lastIndex); times.removeAt(times.lastIndex) } }

    // ---------- Waiting for the phone ----------

    private val json = Json { encodeDefaults = true }

    /** Puts this match in the outbox as the phone's match record (again, if it changed). Nothing to send without a point. */
    private fun archive() {
        val ctx = app ?: return
        if (rallies.isEmpty() || id.isEmpty()) return
        val over = state().isOver
        val rec = MatchRecord(
            id = id, startedAt = startedAt, config = config,
            rallies = rallies.indices.map { Rally(rallies[it], times.getOrElse(it) { startedAt }) },
            endedAt = times.lastOrNull() ?: System.currentTimeMillis(),
            quit = !over,
        )
        val box = outboxMap(ctx).put(id, json.encodeToString(MatchRecord.serializer(), rec))
        prefs(ctx).edit().putString("outbox", box.toString()).apply()
    }

    private fun outboxMap(ctx: Context) = runCatching { JSONObject(prefs(ctx).getString("outbox", "{}")!!) }.getOrDefault(JSONObject())

    /** Quick matches the phone doesn't have yet: id to match record (JSON). */
    fun outbox(ctx: Context): Map<String, String> = outboxMap(ctx).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }

    /** The phone kept these: forget them. */
    fun forget(ctx: Context, idsJson: String) {
        val ids = runCatching { JSONArray(idsJson).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())
        val o = outboxMap(ctx)
        if (ids.none { o.has(it) }) return
        ids.forEach { o.remove(it) }
        prefs(ctx).edit().putString("outbox", o.toString()).apply()
    }

    private fun state(): MatchState {
        var s = PadelScoring.initial(config)
        for (r in rallies) { if (s.isOver) break; s = PadelScoring.award(s, r).after }
        return s
    }

    private fun save() {
        val ctx = app ?: return
        prefs(ctx).edit()
            .putString("id", id).putInt("sets", config.setsToWin).putBoolean("golden", config.deuceRule == DeuceRule.GOLDEN_POINT)
            .putString("first", config.firstServer.name).putBoolean("ask", askServe)
            .putString("rallies", rallies.joinToString("") { if (it == Team.US) "A" else "B" })
            .putString("times", times.joinToString(",")).putLong("startedAt", startedAt)
            .apply()
    }

    private fun publish() { _score.value = toWatch(state()) }

    private fun toWatch(s: MatchState): WatchScore {
        val tr = Lang.tr(Lang.cur)
        val teamA = tr("BLUE", "AZULES"); val teamB = tr("RED", "ROJOS")
        val side = { t: Team -> if (t == Team.US) "us" else "them" }
        // The serve goes from the right on even points of the game (or tiebreak), from the left on odd ones.
        val box = if (s.isOver || askServe) null else if ((s.pointsUs + s.pointsThem) % 2 == 0) "R" else "L"
        val badge = when {
            s.isOver -> ""
            s.inMatchTiebreak -> tr("SUPER TIEBREAK", "SÚPER TIE-BREAK")
            s.inTiebreak -> "TIEBREAK"
            s.isGoldenPoint -> tr("GOLDEN POINT", "PUNTO DE ORO")
            s.isDeuce -> tr("DEUCE", "IGUALES")
            s.advantage != null -> "AD " + if (s.advantage == Team.US) teamA else teamB
            s.isBreakPoint -> tr("BREAK POINT", "BOLA DE BREAK")
            else -> ""
        }
        return WatchScore(
            matchId = id, nameA = teamA, nameB = teamB,
            pointsA = s.pointLabel(Team.US), pointsB = s.pointLabel(Team.THEM),
            gamesA = s.gamesUs, gamesB = s.gamesThem, setsA = s.setsUs, setsB = s.setsThem, setNumber = s.setNumber,
            server = if (s.isOver) null else side(s.server),
            box = box, badge = badge,
            winner = s.winner?.let(side),
            sets = s.completedSets.joinToString(" ") { it.label() },
            rallies = rallies.size,
            lang = Lang.cur, askServe = askServe, voiceOn = false,
            teamA = teamA, teamB = teamB,
        )
    }

    /** For tests. */
    fun reset() { id = ""; rallies.clear(); times.clear(); askServe = true; config = MatchConfig(); _score.value = null }
}
