package app.padelumpire.pop

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * window.PadelNative, used by web/src/native.ts: the things a WebView lacks. Calls from the page arrive on a
 * background thread and are moved to the main thread; answers go back through window.__pp.
 */
class Bridge(private val activity: MainActivity, private val web: WebView) {
    private val main = Handler(Looper.getMainLooper())

    /** True while the scoreboard or the clicker test wants the volume and media buttons. */
    @Volatile var clickerOn = false
        private set

    @JavascriptInterface
    fun clicker(on: Boolean) { clickerOn = on }

    /** The score for the PadelPop watch app. */
    @JavascriptInterface
    fun watchScore(json: String) = WatchLink.publish(activity, json)

    /** The watch matches now in Your matches (JSON array of ids): the watch forgets them. */
    @JavascriptInterface
    fun watchSynced(idsJson: String) = WatchLink.synced(activity, idsJson)

    @JavascriptInterface
    fun share(text: String) = main.post { activity.share(text) }.let {}

    /** Opens a page in the phone's browser (signing in with a passkey happens there). */
    @JavascriptInterface
    fun openUrl(url: String) = main.post {
        val u = Uri.parse(url)
        if (u.scheme == "https") try { activity.startActivity(Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)) } catch (_: ActivityNotFoundException) {}
    }.let {}

    // ---------- Files from the web app (match cards, training cards, video shorts): share sheet or gallery ----------

    private class Incoming(val file: File, val name: String, val mime: String, val out: OutputStream)
    private val incoming = mutableMapOf<Int, Incoming>()
    private var nextFile = 1

    @JavascriptInterface
    fun fileBegin(name: String, mime: String): Int = synchronized(incoming) {
        val dir = File(activity.cacheDir, "shared")
        if (incoming.isEmpty()) dir.deleteRecursively() // last time's files
        dir.mkdirs()
        val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80).ifEmpty { "padelpop" }
        val id = nextFile++
        val f = File(dir, "$id-$safe")
        incoming[id] = Incoming(f, safe, mime.ifEmpty { "application/octet-stream" }, f.outputStream().buffered())
        id
    }

    @JavascriptInterface
    fun fileChunk(id: Int, b64: String) {
        val inc = synchronized(incoming) { incoming[id] } ?: return
        inc.out.write(Base64.decode(b64, Base64.DEFAULT))
    }

    @JavascriptInterface
    fun fileEnd(id: Int, action: String, title: String) {
        val inc = synchronized(incoming) { incoming.remove(id) } ?: run { done(id, false); return }
        inc.out.close()
        main.post {
            val ok = try {
                if (action == "save") save(inc) else { shareFile(inc, title); true }
            } catch (e: Exception) { false }
            done(id, ok)
        }
    }

    private fun shareFile(inc: Incoming, title: String) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", inc.file)
        val send = Intent(Intent.ACTION_SEND).setType(inc.mime).putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(inc.name, uri)
        activity.startActivity(Intent.createChooser(send, title.ifEmpty { null }))
    }

    /** Pictures to Pictures/PadelPop, videos to Movies/PadelPop, anything else to Download. Older phones: share sheet. */
    private fun save(inc: Incoming): Boolean {
        if (Build.VERSION.SDK_INT < 29) { shareFile(inc, inc.name); return true }
        val (collection, dir) = when {
            inc.mime.startsWith("image/") -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_PICTURES
            inc.mime.startsWith("video/") -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_MOVIES
            else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to Environment.DIRECTORY_DOWNLOADS
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, inc.name)
            put(MediaStore.MediaColumns.MIME_TYPE, inc.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/PadelPop")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val r = activity.contentResolver
        val uri = r.insert(collection, values) ?: return false
        r.openOutputStream(uri)?.use { o -> inc.file.inputStream().use { it.copyTo(o) } } ?: return false
        r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        inc.file.delete()
        Toast.makeText(activity, "$dir/PadelPop", Toast.LENGTH_SHORT).show()
        return true
    }

    private fun done(id: Int, ok: Boolean) = js("window.__pp&&__pp.fileDone&&__pp.fileDone($id,$ok)")

    // ---------- Text to speech: the phone's own voices, for names and lines without a recorded clip ----------

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val ttsQueue = mutableListOf<() -> Unit>()

    private fun withTts(f: () -> Unit) {
        if (ttsReady) { f(); return }
        ttsQueue += f
        if (tts != null) return
        tts = TextToSpeech(activity) { status ->
            main.post {
                ttsReady = status == TextToSpeech.SUCCESS
                if (!ttsReady) { ttsQueue.clear(); return@post }
                tts?.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onDone(id: String) = ended(id)
                    @Deprecated("Deprecated in Java") override fun onError(id: String) = ended(id)
                    override fun onError(id: String, code: Int) = ended(id)
                    override fun onStop(id: String, interrupted: Boolean) = ended(id)
                })
                val q = ttsQueue.toList(); ttsQueue.clear(); q.forEach { it() }
            }
        }
    }

    private fun ended(id: String) = js("window.__pp&&__pp.ttsEnd(${id.toIntOrNull() ?: 0})")

    @JavascriptInterface
    fun speak(id: Int, text: String, lang: String, rate: Float, volume: Float) = main.post {
        withTts {
            val t = tts ?: return@withTts
            t.language = Locale.forLanguageTag(lang)
            t.setSpeechRate(rate.coerceIn(0.3f, 2f))
            val p = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f)) }
            if (t.speak(text, TextToSpeech.QUEUE_ADD, p, id.toString()) != TextToSpeech.SUCCESS) ended(id.toString())
        }
    }.let {}

    @JavascriptInterface
    fun stopSpeaking() = main.post { tts?.stop() }.let {}

    // ---------- Speech recognition: one Android session per start, like the browser's ----------

    private var rec: SpeechRecognizer? = null
    private var recId = 0

    @JavascriptInterface
    fun srStart(id: Int, lang: String, maxAlternatives: Int) = main.post {
        recId = id
        activity.withMic { ok ->
            if (recId != id) return@withMic
            if (!ok) { sr(id, "error", "not-allowed"); sr(id, "end"); recId = 0; return@withMic }
            if (!SpeechRecognizer.isRecognitionAvailable(activity)) { sr(id, "error", "service-not-allowed"); sr(id, "end"); recId = 0; return@withMic }
            val r = rec ?: SpeechRecognizer.createSpeechRecognizer(activity).also { rec = it }
            r.setRecognitionListener(Listener(id))
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxAlternatives.coerceIn(1, 5))
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activity.packageName)
                if (Build.VERSION.SDK_INT >= 33) putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
            })
        }
    }.let {}

    @JavascriptInterface
    fun srStop() = main.post { rec?.stopListening() }.let {}

    @JavascriptInterface
    fun srAbort() = main.post { recId = 0; rec?.cancel() }.let {}

    private inner class Listener(val id: Int) : RecognitionListener {
        private var done = false
        private fun finish() { if (!done && recId == id) { done = true; recId = 0; sr(id, "end") } }
        override fun onReadyForSpeech(params: Bundle?) { if (recId == id) sr(id, "start") }
        override fun onResults(results: Bundle?) {
            if (recId != id) return
            val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (alts.isNotEmpty()) sr(id, "result", JSONArray(alts).toString())
            finish()
        }
        override fun onError(error: Int) {
            if (recId != id) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> sr(id, "error", "no-speech")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> sr(id, "error", "not-allowed")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> sr(id, "error", "network")
                SpeechRecognizer.ERROR_AUDIO -> sr(id, "error", "audio-capture")
                else -> {
                    // A stuck recognizer: make a fresh one next time.
                    rec?.destroy(); rec = null
                    sr(id, "error", "aborted")
                }
            }
            finish()
        }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun sr(id: Int, type: String, data: String? = null) {
        val d = when {
            data == null -> "null"
            data.startsWith("[") -> data
            else -> JSONObject.quote(data)
        }
        js("window.__pp&&__pp.sr($id,'$type',$d)")
    }

    // ---------- ----------

    private fun js(code: String) = main.post { web.evaluateJavascript(code, null) }.let {}

    fun onPause() {
        // The microphone can't listen behind another app; the web app starts it again when it comes back.
        if (recId != 0) { val id = recId; recId = 0; rec?.cancel(); sr(id, "end") }
    }

    fun destroy() {
        synchronized(incoming) { incoming.values.forEach { runCatching { it.out.close() } }; incoming.clear() }
        rec?.destroy(); rec = null
        tts?.shutdown(); tts = null
    }
}
