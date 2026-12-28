package app.padelumpire.wear

import android.content.Context
import android.os.SystemClock
import app.padelumpire.watch.Moment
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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

    /** What the watch shows and counts shots against: a quick match on the watch when there is one, else the phone's. */
    val current: StateFlow<WatchScore?> = combine(score, Solo.score) { phone, solo -> solo ?: phone }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), SharingStarted.Eagerly, null)
    private var started = false
    private var lastOwnTap = 0L
    /** When the phone app last sent a score (it answers "hello" and every point or undo with one). */
    @Volatile private var lastHeard = 0L
    private lateinit var app: Context

    private val listener = DataClient.OnDataChangedListener { events ->
        val changed = events.filter { it.type == DataEvent.TYPE_CHANGED }
        changed.lastOrNull { it.dataItem.uri.path == WatchProtocol.SYNCED_PATH }
            ?.let { synced(DataMapItem.fromDataItem(it.dataItem).dataMap.getString("ids")) }
        changed.lastOrNull { it.dataItem.uri.path == WatchProtocol.SCORE_PATH }
            ?.let { read(DataMapItem.fromDataItem(it.dataItem).dataMap.getString("json")) }
    }

    private fun synced(ids: String?) { if (ids != null && ::app.isInitialized) Solo.forget(app, ids) }

    private var lastSync = 0L

    /** The phone app is open: hand it the quick matches played on the watch alone (and their shots), at most every 10 s. */
    private fun sendQuickMatches() {
        if (!::app.isInitialized) return
        val now = SystemClock.uptimeMillis()
        if (now - lastSync < 10_000) return
        val box = Solo.outbox(app)
        if (box.isEmpty()) return
        lastSync = now
        scope.launch {
            val store = MotionStore(app)
            for ((id, rec) in box) {
                store.match(id)?.let { sendTo(WatchProtocol.STATS_PATH, it.encodeForPhone().toByteArray()) }
                sendTo(WatchProtocol.MATCH_PATH, rec.toByteArray())
            }
        }
    }

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (started) { hello(); return }
        started = true
        runCatching { Wearable.getDataClient(app).addListener(listener) }
        scope.launch {
            runCatching {
                val items = Wearable.getDataClient(app).dataItems.await()
                items.lastOrNull { it.uri.path == WatchProtocol.SYNCED_PATH }?.let { synced(DataMapItem.fromDataItem(it).dataMap.getString("ids")) }
                items.filter { it.uri.path == WatchProtocol.SCORE_PATH }.lastOrNull()
                    ?.let { read(DataMapItem.fromDataItem(it).dataMap.getString("json")) }
                items.release()
            }
        }
        hello()
    }

    private fun hello() = scope.launch { if (send(WatchProtocol.HELLO)) expectAnswer(SystemClock.uptimeMillis(), 3_000) }

    /** The phone app answers within a moment when it is open; if it doesn't, say so on the watch instead of a score that looks stuck. */
    private fun expectAnswer(sentAt: Long, waitMs: Long) = scope.launch {
        delay(waitMs)
        if (lastHeard < sentAt && _status.value != Status.NO_PHONE) _status.value = Status.NO_APP
    }

    /** For tests and the preview. */
    fun show(s: WatchScore?, status: Status = Status.CONNECTED) { _score.value = s; if (s != null) _status.value = status }

    private fun read(json: String?) {
        val s = json?.let { WatchScore.decode(it) } ?: return
        val before = _score.value
        _score.value = s
        lastHeard = SystemClock.uptimeMillis()
        _status.value = Status.CONNECTED
        sendQuickMatches()
        if (!::app.isInitialized) return
        when (moment(before, s)) {
            Moment.MATCH -> Buzz.match(app)
            Moment.SET -> Buzz.set(app)
            Moment.GAME -> Buzz.game(app)
            // A point the watch itself scored already ticked; points from the phone (voice, taps, clicker) buzz once.
            Moment.POINT -> if (SystemClock.uptimeMillis() - lastOwnTap > 1500) Buzz.point(app)
            Moment.NONE -> {}
        }
    }

    /** Sends one command to the phone. Returns false when no phone is connected. */
    suspend fun send(cmd: String): Boolean {
        if (!::app.isInitialized) return false
        val now = SystemClock.uptimeMillis()
        val point = cmd == WatchProtocol.POINT_US || cmd == WatchProtocol.POINT_THEM
        if (point) lastOwnTap = now
        val ok = sendTo(WatchProtocol.COMMAND_PATH, cmd.toByteArray())
        // A point (or an undo with points to take back) always changes the score, so the phone always answers it.
        if (ok && (point || (cmd == WatchProtocol.UNDO && (_score.value?.rallies ?: 0) > 0))) expectAnswer(now, 2_500)
        return ok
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
        if (!ok) _status.value = Status.NO_PHONE
        return ok
    }

    fun command(cmd: String) = scope.launch { send(cmd) }

    /** Sends stats on the link's own scope, so a send started as the service stops still completes. */
    fun postStats(json: String) = scope.launch { sendStats(json) }
}
