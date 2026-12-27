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
    enum class Status { UNKNOWN, CONNECTED, NO_PHONE }

    private val _score = MutableStateFlow<WatchScore?>(null)
    val score: StateFlow<WatchScore?> = _score
    private val _status = MutableStateFlow(Status.UNKNOWN)
    val status: StateFlow<Status> = _status

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false
    private var lastOwnTap = 0L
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
                    ?.let { read(DataMapItem.fromDataItem(it).dataMap.getString("json")) }
                items.release()
            }
        }
        hello()
    }

    private fun hello() = scope.launch { send(WatchProtocol.HELLO) }

    /** For tests and the preview. */
    fun show(s: WatchScore?) { _score.value = s; if (s != null) _status.value = Status.CONNECTED }

    private fun read(json: String?) {
        val s = json?.let { WatchScore.decode(it) } ?: return
        val before = _score.value
        _score.value = s
        _status.value = Status.CONNECTED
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
        if (cmd == WatchProtocol.POINT_US || cmd == WatchProtocol.POINT_THEM) lastOwnTap = SystemClock.uptimeMillis()
        return sendTo(WatchProtocol.COMMAND_PATH, cmd.toByteArray())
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
