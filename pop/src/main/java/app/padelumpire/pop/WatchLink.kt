package app.padelumpire.pop

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import app.padelumpire.watch.WatchProtocol
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONObject

/**
 * PadelPop 4's link to the PadelPop watch app (Wear OS), over Bluetooth through Google Play services.
 * The web app owns the match: it hands the score to [publish] whenever it changes, and the watch's taps and shot
 * statistics are passed to the web app (window.__pp.watch / watchStats), where they score like taps on the phone.
 * Phones without Play services or without a watch simply never hear anything.
 */
object WatchLink {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var web: WebView? = null

    /** The page that takes the watch's taps, while PadelPop is open. */
    fun attach(w: WebView?) { web = w }

    /** Puts the score where the watch reads it. */
    fun publish(ctx: Context, json: String) {
        runCatching {
            val req = PutDataMapRequest.create(WatchProtocol.SCORE_PATH).apply {
                dataMap.putString("json", json)
                dataMap.putLong("at", System.currentTimeMillis()) // the watch hears it even if the score is the same
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(ctx.applicationContext).putDataItem(req)
        }
    }

    /** Tells the watch which of its quick matches the phone now keeps. */
    fun synced(ctx: Context, idsJson: String) {
        runCatching {
            val req = PutDataMapRequest.create(WatchProtocol.SYNCED_PATH).apply {
                dataMap.putString("ids", idsJson)
                dataMap.putLong("at", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(ctx.applicationContext).putDataItem(req)
        }
    }

    /** One message from the watch, handed to the web app on the main thread. */
    fun handle(path: String, data: ByteArray) {
        val text = JSONObject.quote(String(data))
        val fn = when (path) {
            WatchProtocol.COMMAND_PATH -> "watch"
            WatchProtocol.STATS_PATH -> "watchStats"
            WatchProtocol.MATCH_PATH -> "watchMatch"
            else -> return
        }
        main.post { web?.evaluateJavascript("window.__pp&&__pp.$fn&&__pp.$fn($text)", null) }
    }
}

/** Hears the watch, even while PadelPop is in the background. Taps only score while PadelPop is open on the phone. */
class WatchListener : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) = WatchLink.handle(e.path, e.data)
}
