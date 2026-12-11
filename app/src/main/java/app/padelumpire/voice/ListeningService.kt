package app.padelumpire.voice

import app.padelumpire.audio.ExternalMic
import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import app.padelumpire.ScoreNotifier
import app.padelumpire.UmpireApp
import app.padelumpire.engine.Calls
import app.padelumpire.engine.Lang
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class MicState(private val en: String, private val es: String, val ok: Boolean) {
    OFF("Not listening", "Sin escuchar", false),
    STARTING("Starting mic…", "Iniciando micro…", true),
    LISTENING("Listening", "Escuchando", true),
    HEARING("Hearing speech…", "Oyendo voz…", true),
    PAUSED_FOR_SPEECH("Paused while umpire speaks", "En pausa mientras habla el árbitro", true),
    RESTARTING("Restarting mic…", "Reiniciando micro…", true),
    ATTENTION("Mic needs attention", "El micro necesita atención", false),
    NO_PERMISSION("Microphone permission needed", "Falta el permiso de micrófono", false),
    UNAVAILABLE("Speech recognition unavailable", "Reconocimiento de voz no disponible", false);

    fun label(lang: Lang) = lang.t(en, es)
}

data class MicStatus(
    val state: MicState = MicState.OFF,
    val detail: String = "",
    val engine: String = "",
    val level: Float = 0f,
    val route: String = "",
)

/**
 * Foreground microphone service. Started from the visible app (Android requires that), it keeps
 * a SpeechRecognizer session running back-to-back, pauses while the umpire speaks, and raises
 * a loud "needs attention" alert instead of silently dropping points when the mic keeps failing.
 */
class ListeningService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private lateinit var app: UmpireApp
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false
    private var onDeviceFailed = false
    private var sessionId = 0L
    private var activeSession = -1L
    private var pausedForSpeech = false
    private var stopped = false
    private val errorTimes = ArrayDeque<Long>()
    private var attentionRaised = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastLevelAt = 0L
    private var routeLabel = "Phone microphone"
    private var routed = false
    private var externalId: Int? = null

    /** A DJI Mic receiver (or any USB / wired mic) plugged in or pulled out while listening. */
    private val deviceCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = onDevicesChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = onDevicesChanged()
    }

    private fun onDevicesChanged() {
        if (stopped) return
        val now = if (app.settings.value.useExternalMic) ExternalMic.find(getSystemService(AudioManager::class.java))?.id else null
        if (now == externalId) return
        unrouteAudio()
        routeAudio()
        app.controller.logSystem("Microphone changed: $routeLabel")
        publish(_status.value.state, _status.value.detail)
        // Restart the recognizer so it records from the new mic.
        if (!pausedForSpeech) { runCatching { recognizer?.cancel() }; activeSession = -1; scheduleRestart(300) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as UmpireApp
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { shutdown(); return START_NOT_STICKY }
        if (recognizer != null) return START_STICKY

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            publish(MicState.NO_PERMISSION, tr("Allow microphone access, then tap Start Listening.", "Permite el acceso al micrófono y toca Empezar a escuchar."))
            stopSelf(); return START_NOT_STICKY
        }
        val n = app.notifier.listeningNotification(tr("Say “cucu, our point”, “cucu, their point”, “cucu, score” or “cucu, undo”.", "Di «cucu, punto nuestro», «cucu, punto suyo», «cucu, marcador» o «cucu, deshacer»."))
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(ScoreNotifier.ID_LISTEN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(ScoreNotifier.ID_LISTEN, n)
        } catch (e: Exception) {
            // Android refuses a microphone service that was not started from the visible app.
            Log.w(TAG, "startForeground failed", e)
            publish(MicState.ATTENTION, tr("Open the app and tap Start Listening (Android blocks mic start from the background).", "Abre la app y toca Empezar a escuchar (Android bloquea el micro en segundo plano)."))
            stopSelf(); return START_NOT_STICKY
        }
        stopped = false
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PadelUmpire:listening").apply { acquire(4 * 60 * 60 * 1000L) }
        routeAudio()
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(deviceCallback, main)
        scope.launch {
            app.announcer.speaking.collect { speaking -> if (speaking) pauseForSpeech() else resumeAfterSpeech() }
        }
        publish(MicState.STARTING, "")
        app.controller.logSystem("Listening started ($routeLabel)")
        createRecognizer()
        listen()
        return START_STICKY
    }

    // ---------- Recognizer lifecycle ----------

    private fun createRecognizer() {
        recognizer?.destroy()
        recognizer = null
        val wantOnDevice = app.settings.value.preferOnDevice && !onDeviceFailed &&
            Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        if (!wantOnDevice && !SpeechRecognizer.isRecognitionAvailable(this)) {
            publish(MicState.UNAVAILABLE, tr("No speech recognizer on this phone. Install/enable Google app speech services, or use the buttons.", "Este teléfono no tiene reconocimiento de voz. Instala o activa los servicios de voz de Google, o usa los botones."))
            raiseAttention("No speech recognition service. Use the buttons.")
            return
        }
        onDevice = wantOnDevice
        recognizer = (if (wantOnDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        else SpeechRecognizer.createSpeechRecognizer(this)).apply { setRecognitionListener(listener) }
    }

    private fun tr(en: String, es: String) = app.settings.value.language.t(en, es)

    private fun engineLabel() = if (onDevice) "On-device recognizer" else "System recognizer (offline preferred)"

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, app.settings.value.preferOnDevice)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, app.settings.value.recognizerTag(java.util.Locale.getDefault().toLanguageTag()))
        // Android 13+: nudge the recognizer towards the wake word and the usual commands.
        if (Build.VERSION.SDK_INT >= 33) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(BIAS))
    }

    private fun listen() {
        main.removeCallbacks(restartRunnable)
        main.removeCallbacks(watchdog)
        if (stopped || pausedForSpeech) return
        val r = recognizer ?: run { createRecognizer(); recognizer } ?: return
        activeSession = ++sessionId
        try {
            r.startListening(intent())
        } catch (e: Exception) {
            Log.w(TAG, "startListening", e)
            onFailure("Recognizer failed to start", recreate = true)
            return
        }
        main.postDelayed(watchdog, 20_000)
    }

    private val restartRunnable = Runnable { listen() }

    /** Some recognizers hang without calling back; recreate them. */
    private val watchdog = Runnable { onFailure("Recognizer stopped responding", recreate = true) }

    private fun scheduleRestart(delayMs: Long) {
        main.removeCallbacks(restartRunnable)
        if (!stopped && !pausedForSpeech) main.postDelayed(restartRunnable, delayMs)
    }

    private fun pauseForSpeech() {
        if (stopped) return
        pausedForSpeech = true
        main.removeCallbacks(restartRunnable)
        main.removeCallbacks(watchdog)
        activeSession = -1 // anything still arriving belongs to the umpire's own voice
        runCatching { recognizer?.cancel() }
        publish(MicState.PAUSED_FOR_SPEECH, "")
    }

    private fun resumeAfterSpeech() {
        if (stopped || !pausedForSpeech) return
        pausedForSpeech = false
        publish(MicState.RESTARTING, "")
        scheduleRestart(200)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { publish(MicState.LISTENING, "") }
        override fun onBeginningOfSpeech() { healthy(); publish(MicState.HEARING, "") }
        override fun onRmsChanged(rmsdB: Float) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastLevelAt > 120) {
                lastLevelAt = now
                val s = _status.value
                if (s.state == MicState.LISTENING || s.state == MicState.HEARING) _status.value = s.copy(level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onResults(results: Bundle?) {
            main.removeCallbacks(watchdog)
            val sid = activeSession
            if (sid < 0 || pausedForSpeech || stopped) return
            activeSession = -1
            healthy()
            val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (alts.isNotEmpty()) app.controller.onSpeech(alts, sid)
            scheduleRestart(120)
        }

        override fun onError(error: Int) {
            main.removeCallbacks(watchdog)
            if (stopped || pausedForSpeech) return
            activeSession = -1
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { healthy(); scheduleRestart(80) }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    publish(MicState.NO_PERMISSION, tr("Microphone permission was removed.", "Se ha quitado el permiso de micrófono."))
                    raiseAttention("Microphone permission missing. Voice scoring stopped.")
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> onFailure("Recognizer busy", recreate = true)
                SpeechRecognizer.ERROR_AUDIO -> onFailure("Microphone busy or unavailable (another app may be using it)", recreate = false, delay = 1000)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    onFailure("Recognizer needs network (no offline language pack?)", recreate = false, delay = 1500)
                12, 13 -> { // ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE (API 31+)
                    if (onDevice) { onDeviceFailed = true; app.controller.logSystem("On-device language unavailable; switched to system recognizer") }
                    onFailure("Language pack missing", recreate = true)
                }
                10 -> onFailure("Recognizer rate-limited", recreate = false, delay = 2500) // ERROR_TOO_MANY_REQUESTS
                else -> onFailure("Recognizer error $error", recreate = error == 11 || error == SpeechRecognizer.ERROR_CLIENT, delay = 300)
            }
        }
    }

    private fun healthy() {
        errorTimes.clear()
        if (attentionRaised) {
            attentionRaised = false
            app.notifier.clearMicAttention()
            app.controller.logSystem("Microphone recovered")
        }
    }

    private fun onFailure(why: String, recreate: Boolean, delay: Long = 400) {
        val now = SystemClock.elapsedRealtime()
        errorTimes.addLast(now)
        while (errorTimes.isNotEmpty() && now - errorTimes.first() > 30_000) errorTimes.removeFirst()
        if (errorTimes.size >= 6) {
            publish(MicState.ATTENTION, tr("$why. Still retrying every few seconds; use the big buttons meanwhile.", "$why. Sigo reintentando; usa los botones grandes mientras tanto."))
            raiseAttention(tr("$why. Voice scoring is unreliable right now; use the buttons.", "$why. La voz no es fiable ahora mismo; usa los botones."))
            if (recreate) createRecognizer()
            scheduleRestart(5000)
            return
        }
        publish(MicState.RESTARTING, why)
        if (recreate) main.postDelayed({ if (!stopped) { createRecognizer(); scheduleRestart(100) } }, delay)
        else scheduleRestart(delay)
    }

    private fun raiseAttention(text: String) {
        if (attentionRaised) return
        attentionRaised = true
        app.notifier.micAttention(text)
        app.controller.logSystem("Mic attention: $text")
        app.announcer.say(Calls.micAttention(app.settings.value.voiceLang))
        runCatching {
            val v = getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
        }
    }

    // ---------- Bluetooth mic ----------

    private fun routeAudio() {
        val am = getSystemService(AudioManager::class.java)
        routeLabel = "Phone microphone"
        externalId = null
        // A plugged-in mic (DJI Mic receiver, USB, wired) wins: Android records from it by default, and on
        // Android 12+ it is also made the communication device when the phone offers it as one.
        if (app.settings.value.useExternalMic) {
            val ext = ExternalMic.find(am)
            if (ext != null) {
                externalId = ext.id
                routeLabel = "External mic: ${ExternalMic.label(ext)}"
                if (Build.VERSION.SDK_INT >= 31) runCatching {
                    am.availableCommunicationDevices.firstOrNull { it.type == ext.type }?.let { routed = am.setCommunicationDevice(it) }
                }
                return
            }
        }
        if (!app.settings.value.useBluetoothMic) return
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                val dev = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (dev != null && am.setCommunicationDevice(dev)) { routed = true; routeLabel = "Bluetooth mic: ${dev.productName}" }
                else routeLabel = "Phone microphone (no Bluetooth headset mic found)"
            } else {
                @Suppress("DEPRECATION")
                if (am.isBluetoothScoAvailableOffCall) {
                    am.startBluetoothSco(); @Suppress("DEPRECATION") run { am.isBluetoothScoOn = true }; routed = true
                    routeLabel = "Bluetooth mic (SCO)"
                } else routeLabel = "Phone microphone (Bluetooth mic not supported)"
            }
        } catch (e: Exception) {
            routeLabel = "Phone microphone (Bluetooth routing failed)"
        }
    }

    private fun unrouteAudio() {
        if (!routed) return
        routed = false
        val am = getSystemService(AudioManager::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else { @Suppress("DEPRECATION") am.stopBluetoothSco(); @Suppress("DEPRECATION") run { am.isBluetoothScoOn = false } }
        }
    }

    // ---------- Status ----------

    private fun publish(state: MicState, detail: String) {
        _status.value = MicStatus(state, detail, if (recognizer != null) engineLabel() else "", 0f, routeLabel)
    }

    private fun shutdown() {
        stopped = true
        main.removeCallbacksAndMessages(null)
        runCatching { recognizer?.cancel() }
        recognizer?.destroy()
        recognizer = null
        runCatching { getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(deviceCallback) }
        unrouteAudio()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        app.notifier.clearMicAttention()
        if (_status.value.state != MicState.OFF) app.controller.logSystem("Listening stopped")
        _status.value = MicStatus(MicState.OFF)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (!stopped) {
            // Killed by the system rather than by the user: say so loudly.
            stopped = true
            recognizer?.destroy(); recognizer = null
            runCatching { getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(deviceCallback) }
            unrouteAudio()
            wakeLock?.let { if (it.isHeld) it.release() }
            _status.value = MicStatus(MicState.ATTENTION, tr("Android stopped the listening service. Tap Start Listening.", "Android paró el servicio de escucha. Toca Empezar a escuchar."))
            app.notifier.micAttention(tr("Android stopped voice scoring. Open the app and tap Start Listening.", "Android paró la voz. Abre la app y toca Empezar a escuchar."))
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ListeningService"
        private val BIAS = listOf(
            "cucu", "cucu our point", "cucu their point", "cucu score", "cucu undo", "cucu deuce", "cucu advantage", "cucu game",
            "cucu who serves", "cucu what set", "cucu punto nuestro", "cucu punto suyo", "cucu marcador", "cucu deshacer",
            "cucu iguales", "cucu ventaja", "cucu juego", "cucu quién saca", "Team A", "Team B", "Equipo A", "Equipo B",
            "gamja", "guma", "gamja our point", "guma their point", "cucu start with Team B", "cucu speak Spanish",
            "cucu scores in Spanish", "cucu I'll speak English",
        )
        const val ACTION_STOP = "app.padelumpire.STOP_LISTENING"
        private val _status = MutableStateFlow(MicStatus())
        val status: StateFlow<MicStatus> = _status

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, ListeningService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, ListeningService::class.java).setAction(ACTION_STOP))
        }
    }
}
