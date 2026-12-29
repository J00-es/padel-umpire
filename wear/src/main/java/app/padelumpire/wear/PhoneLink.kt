package app.padelumpire.wear

import android.content.Context
import android.os.SystemClock
import app.padelumpire.watch.Moment
import app.padelumpire.watch.Sync
import app.padelumpire.watch.SyncTracker
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watch.WatchScore
import app.padelumpire.watch.moment
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * The watch's side of the link to PadelPop on the phone. The phone owns the match: the watch shows the score the
 * phone publishes and sends it taps. Buzzes for games, sets and the match happen here, so they come even when the
 * watch shows its watch face.
 */
object PhoneLink {
    /**
     * CONNECTED: the phone app answered. NO_APP: the phone is in reach but PadelPop isn't open on it, so taps can't
     * score (the score shown may be old). NO_PHONE: the phone is out of reach.
     */
    enum class Status { UNKNOWN, CONNECTED, NO_APP, NO_PHONE }

    private val _score = MutableStateFlow<WatchScore?>(null)
    val score: StateFlow<WatchScore?> = _score
    private val _status = MutableStateFlow(Status.UNKNOWN)
    val status: StateFlow<Status> = _status

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false

    /** Does the phone have what the watch shows? Follows every tap until the phone confirms it. */
    private val _sync = MutableStateFlow(Sync.LATE)
    val sync: StateFlow<Sync> = _sync
    private val tracker = SyncTracker()
    private val session = (SystemClock.elapsedRealtime() xor System.nanoTime()).toString(36).takeLast(5)
    private var counter = 0
    /** When the phone app last sent a score (it answers "hello" and every point or undo with one). */
    @Volatile private var lastHeard = 0L
    private lateinit var app: Context

    private val listener = DataClient.OnDataChangedListener { events ->
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WatchProtocol.SCORE_PATH }
            .lastOrNull()?.let { read(DataMapItem.fromDataItem(it.dataItem).dataMap.getString("json")) }
    }

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (started) { hello(); return }
        started = true
        runCatching { Wearable.getDataClient(app).addListener(listener) }
        scope.launch {
            runCatching {
                val items = Wearable.getDataClient(app).dataItems.await()
                items.filter { it.uri.path == WatchProtocol.SCORE_PATH }.lastOrNull()
                    ?.let { read(DataMapItem.fromDataItem(it).dataMap.getString("json"), live = false) }
                items.release()
            }
        }
        hello()
    }

    private fun hello() = scope.launch { if (send(WatchProtocol.HELLO)) expectAnswer(SystemClock.uptimeMillis(), 3_000) }

    /** The phone app answers within a moment when it is open; if it doesn't, say so on the watch instead of a score that looks stuck. */
    private fun expectAnswer(sentAt: Long, waitMs: Long) = scope.launch {
        delay(waitMs)
        if (lastHeard < sentAt && _status.value != Status.NO_PHONE) lose(Status.NO_APP)
    }

    /** The link is down: say so on the screen, and once on the wrist. */
    private fun lose(why: Status) {
        val news = _sync.value != Sync.LOST && _score.value?.winner == null && _score.value != null
        tracker.gone()
        _status.value = why
        _sync.value = Sync.LOST
        if (news) Buzz.lost(app)
    }

    /**
     * Checks the link while PadelPop is on the watch screen, so "synced" is true even when nobody has scored for a
     * while, and the watch finds the phone again by itself.
     */
    suspend fun beat() {
        if (!started) return
        val at = SystemClock.uptimeMillis()
        if (!sendTo(WatchProtocol.COMMAND_PATH, WatchProtocol.BEAT.toByteArray())) return
        delay(3_000)
        if (lastHeard >= at) return
        tracker.missedBeat()
        if (tracker.state(SystemClock.uptimeMillis()) == Sync.LOST) { if (_status.value != Status.NO_PHONE) lose(Status.NO_APP) }
        else _sync.value = tracker.state(SystemClock.uptimeMillis())
    }

    /** For tests and the preview. */
    fun show(s: WatchScore?, status: Status = Status.CONNECTED, sync: Sync = if (status == Status.CONNECTED) Sync.SYNCED else Sync.LOST) {
        _score.value = s; _sync.value = sync; if (s != null) _status.value = status
    }

    /** [live] is false for the score kept from before: it is shown, but it doesn't mean the phone is there now. */
    private fun read(json: String?, live: Boolean = true) {
        val s = json?.let { WatchScore.decode(it) } ?: return
        if (!live) { if (_score.value == null) _score.value = s; return }
        val before = _score.value
        _score.value = s
        val confirmed = tracker.heard(s.acks)
        _sync.value = tracker.state(SystemClock.uptimeMillis())
        lastHeard = SystemClock.uptimeMillis()
        _status.value = Status.CONNECTED
        if (!::app.isInitialized) return
        when (moment(before, s)) {
            Moment.MATCH -> Buzz.match(app)
            Moment.SET -> Buzz.set(app)
            Moment.GAME -> Buzz.game(app)
            // Your own tap ticked when sent; this firmer buzz is the phone saying the point counted. Points from the
            // phone (voice, taps, clicker) feel the same: the score moved.
            Moment.POINT -> Buzz.point(app)
            Moment.NONE -> if (confirmed && before != null && before.matchId == s.matchId && s.rallies < before.rallies) Buzz.undo(app)
        }
    }

    /**
     * Sends one command to the phone and follows it until the phone confirms it: late after 1.5 s (then it is sent once
     * more, which can't count twice), given up after 4.5 s. Returns false when no phone is connected.
     */
    suspend fun send(cmd: String): Boolean {
        if (!::app.isInitialized) return false
        if (cmd == WatchProtocol.HELLO) return sendTo(WatchProtocol.COMMAND_PATH, cmd.toByteArray())
        val id = "$session-${++counter}"
        val full = WatchProtocol.numbered(cmd, id)
        tracker.sent(id, full, SystemClock.uptimeMillis())
        _sync.value = tracker.state(SystemClock.uptimeMillis())
        scope.launch {
            delay(SyncTracker.LATE_MS + 20)
            _sync.value = tracker.state(SystemClock.uptimeMillis())
            tracker.toResend(SystemClock.uptimeMillis()).forEach { sendTo(WatchProtocol.COMMAND_PATH, it.cmd.toByteArray()) }
            delay(SyncTracker.LOST_MS - SyncTracker.LATE_MS)
            if (tracker.gaveUp(SystemClock.uptimeMillis())) lose(if (_status.value == Status.NO_PHONE) Status.NO_PHONE else Status.NO_APP)
        }
        return sendTo(WatchProtocol.COMMAND_PATH, full.toByteArray())
    }

    suspend fun sendStats(json: String) = sendTo(WatchProtocol.STATS_PATH, json.toByteArray())

    /** The phone, once found: looking it up again on every tap made each tap slower. Found again if a send fails. */
    @Volatile private var phones: List<String> = emptyList()

    private suspend fun findPhones(): List<String> =
        Wearable.getNodeClient(app).connectedNodes.await().map { it.id }.also { phones = it }

    private suspend fun sendTo(path: String, data: ByteArray): Boolean {
        val client = Wearable.getMessageClient(app)
        suspend fun to(ids: List<String>) = ids.isNotEmpty() && ids.map { runCatching { client.sendMessage(it, path, data).await(); true }.getOrDefault(false) }.any { it }
        val ok = runCatching { to(phones) || to(findPhones()) }.getOrDefault(false)
        if (!ok) lose(Status.NO_PHONE)
        return ok
    }

    fun command(cmd: String) = scope.launch { send(cmd) }

    /** Sends stats on the link's own scope, so a send started as the service stops still completes. */
    fun postStats(json: String) = scope.launch { sendStats(json) }
}
