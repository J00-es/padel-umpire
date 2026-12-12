package app.padelumpire.watchlink

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.padelumpire.UmpireApp
import app.padelumpire.WatchStatsStore
import app.padelumpire.engine.Team
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watchScore
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * PadelPop's link to the PadelPop watch app (Wear OS), over Bluetooth through Google Play services.
 * Publishes the score whenever it changes, and takes the watch's taps exactly like taps on the phone.
 * Phones without Play services or without a watch simply never hear anything.
 */
object WatchLink {
    private var started = false

    /** Called once when the app starts (PadelPop only). */
    @JvmStatic
    fun start(app: UmpireApp) {
        if (started) return
        started = true
        MainScope().launch {
            app.controller.ui.map { watchScore(it, app.controller.serveView()).encode() }.distinctUntilChanged().collect { publish(app, it) }
        }
    }

    private fun publish(ctx: Context, json: String) {
        runCatching {
            val req = PutDataMapRequest.create(WatchProtocol.SCORE_PATH).apply {
                dataMap.putString("json", json)
                dataMap.putLong("at", System.currentTimeMillis()) // the watch hears it even if the score is the same
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(ctx).putDataItem(req)
        }
    }

    /** One message from the watch. Runs the command on the main thread, like a tap. */
    fun handle(app: UmpireApp, path: String, data: ByteArray) {
        val text = String(data)
        Handler(Looper.getMainLooper()).post {
            when (path) {
                WatchProtocol.COMMAND_PATH -> command(app, text)
                WatchProtocol.STATS_PATH -> MatchMotion.decode(text)?.let { WatchStatsStore(app).save(it) }
            }
        }
    }

    fun command(app: UmpireApp, cmd: String) {
        val c = app.controller
        when (cmd) {
            WatchProtocol.POINT_US -> if (!c.state.isOver) c.tap(Team.US)
            WatchProtocol.POINT_THEM -> if (!c.state.isOver) c.tap(Team.THEM)
            WatchProtocol.UNDO -> c.undo()
            WatchProtocol.SERVE_US -> c.setServer(Team.US)
            WatchProtocol.SERVE_THEM -> c.setServer(Team.THEM)
            WatchProtocol.HELLO -> publish(app, watchScore(c.ui.value, c.serveView()).encode())
        }
    }
}

/** Wakes PadelPop when the watch sends something, even if the app is in the background. */
class WatchListener : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) {
        val app = application as? UmpireApp ?: return
        WatchLink.start(app)
        WatchLink.handle(app, e.path, e.data)
    }
}
