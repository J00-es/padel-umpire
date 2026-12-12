package app.padelumpire.audio

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import app.padelumpire.SettingsRepo
import app.padelumpire.VoiceChoice
import app.padelumpire.engine.Announcement
import app.padelumpire.engine.Seg
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.Locale

interface Speaker {
    /** True from the moment speech starts until shortly after it ends. The mic pauses while true. */
    val speaking: StateFlow<Boolean>
    fun say(a: Announcement)
}

/**
 * Plays pre-rendered umpire clips (bundled Kokoro voices or clips you recorded yourself),
 * falling back to the phone's British system voice for anything without a clip.
 * Output goes to whatever is the current media output, including a Bluetooth speaker.
 */
class Announcer(private val ctx: Context, private val settings: SettingsRepo) : Speaker {
    private val main = Handler(Looper.getMainLooper())
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val _speaking = MutableStateFlow(false)
    override val speaking: StateFlow<Boolean> = _speaking

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var generation = 0
    private val players = mutableListOf<MediaPlayer>()
    private var focus: AudioFocusRequest? = null

    private val lang get() = forced?.second ?: settings.value.voiceLang
    private var ttsLang: app.padelumpire.engine.Lang? = null

    /** One folder of recorded clips per language. */
    val myVoiceDir: File get() = File(ctx.filesDir, if (lang == app.padelumpire.engine.Lang.ES) "myvoice_es" else "myvoice").apply { mkdirs() }

    init { initTts() }

    private fun initTts() {
        tts = TextToSpeech(ctx) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val t = tts ?: return@TextToSpeech
                t.setAudioAttributes(attrs)
                applyTtsLanguage()
            }
        }
    }

    /** British English or Castilian Spanish system voice, preferring a high-quality offline one. */
    private fun applyTtsLanguage() {
        val t = tts ?: return
        if (!ttsReady || ttsLang == lang) return
        ttsLang = lang
        val locale = if (lang == app.padelumpire.engine.Lang.ES) Locale("es", "ES") else Locale.UK
        t.language = locale
        runCatching {
            t.voices?.filter { it.locale.language == locale.language && it.locale.country == locale.country && !it.isNetworkConnectionRequired }
                ?.maxByOrNull { it.quality }?.let { t.voice = it }
        }
    }

    fun ttsAvailable() = ttsReady

    override fun say(a: Announcement) {
        main.post { start(a) }
    }

    /** Plays [a] in [voice] and [voiceLang] once, whatever is chosen in Settings (the announcer picker's Sample). */
    fun preview(a: Announcement, voice: VoiceChoice, voiceLang: app.padelumpire.engine.Lang) {
        main.post {
            forced = voice to voiceLang
            start(a)
            forced = null
        }
    }
    private var forced: Pair<VoiceChoice, app.padelumpire.engine.Lang>? = null

    /** Whether a clip exists for this voice choice. */
    fun clipFor(seg: Seg, voice: VoiceChoice): Source? {
        val id = seg.clip ?: return null
        return when (voice) {
            VoiceChoice.SYSTEM -> null
            VoiceChoice.MY_VOICE -> File(myVoiceDir, "$id.m4a").takeIf { it.exists() }?.let { Source.FileSrc(it) }
                ?: asset(VoiceChoice.GEORGE.folder(lang)!!, id)
            else -> asset(voice.folder(lang)!!, id)
        }
    }

    private fun asset(folder: String, id: String): Source? = try {
        Source.AssetSrc(ctx.assets.openFd("voice/$folder/$id.ogg"))
    } catch (_: Exception) { null }

    sealed interface Source {
        data class AssetSrc(val fd: AssetFileDescriptor) : Source
        data class FileSrc(val file: File) : Source
    }

    private sealed interface Item {
        data class Clips(val sources: List<Source>) : Item
        data class Tts(val text: String) : Item
    }

    private fun start(a: Announcement) {
        stopInternal()
        val gen = ++generation
        val voice = forced?.first ?: settings.value.voice
        // Group consecutive clips so they play back-to-back without gaps; text segments go to TTS.
        val items = mutableListOf<Item>()
        val run = mutableListOf<Source>()
        for (seg in a.segs) {
            val src = clipFor(seg, voice)
            if (src != null) run += src else {
                if (run.isNotEmpty()) { items += Item.Clips(run.toList()); run.clear() }
                items += Item.Tts(seg.text)
            }
        }
        if (run.isNotEmpty()) items += Item.Clips(run.toList())
        if (items.isEmpty()) return
        _speaking.value = true
        requestFocus()
        playNext(items, 0, gen)
    }

    private fun playNext(items: List<Item>, i: Int, gen: Int) {
        if (gen != generation) return
        if (i >= items.size) { finish(gen); return }
        when (val item = items[i]) {
            is Item.Clips -> playClips(item.sources, gen) { playNext(items, i + 1, gen) }
            is Item.Tts -> speakTts(item.text, gen) { playNext(items, i + 1, gen) }
        }
    }

    private fun playClips(sources: List<Source>, gen: Int, done: () -> Unit) {
        val chain = sources.mapNotNull { src ->
            runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    when (src) {
                        is Source.AssetSrc -> { setDataSource(src.fd.fileDescriptor, src.fd.startOffset, src.fd.length); src.fd.close() }
                        is Source.FileSrc -> setDataSource(src.file.absolutePath)
                    }
                    if (android.os.Build.VERSION.SDK_INT >= 28) phoneSpeaker()?.let { setPreferredDevice(it) }
                    prepare()
                    applyLoudness(this)
                }
            }.onFailure { Log.w(TAG, "clip failed", it) }.getOrNull()
        }
        if (chain.isEmpty()) { done(); return }
        players += chain
        for (k in 0 until chain.size - 1) chain[k].setNextMediaPlayer(chain[k + 1])
        chain.last().setOnCompletionListener { main.post { if (gen == generation) { releasePlayers(); done() } } }
        chain.forEach { mp -> mp.setOnErrorListener { _, _, _ -> main.post { if (gen == generation) { releasePlayers(); done() } }; true } }
        chain.first().start()
    }

    private val enhancers = mutableListOf<android.media.audiofx.LoudnessEnhancer>()

    /** Below 100% the clip plays quieter; above, a loudness enhancer boosts it (it limits peaks, so no clipping). */
    private fun applyLoudness(mp: MediaPlayer) {
        val pct = settings.value.umpireLoudness.coerceIn(MIN_LOUDNESS, MAX_LOUDNESS)
        if (pct <= 100) { mp.setVolume(pct / 100f, pct / 100f); return }
        runCatching {
            val e = android.media.audiofx.LoudnessEnhancer(mp.audioSessionId)
            e.setTargetGain(gainMb(pct))
            e.enabled = true
            enhancers += e
        }.onFailure { Log.w(TAG, "loudness enhancer unavailable", it) }
    }

    /** With a DJI receiver or USB mic plugged in, keep the umpire's clips on the phone speaker. */
    private fun phoneSpeaker(): android.media.AudioDeviceInfo? {
        if (!settings.value.umpireOnPhoneSpeaker) return null
        val am = ctx.getSystemService(android.media.AudioManager::class.java) ?: return null
        return if (ExternalMic.hasExternalOutput(am)) ExternalMic.phoneSpeaker(am) else null
    }

    private fun speakTts(text: String, gen: Int, done: () -> Unit) {
        val t = tts
        if (t == null || !ttsReady) { main.postDelayed({ done() }, 50); return }
        applyTtsLanguage()
        t.setSpeechRate(settings.value.systemSpeechRate)
        t.setPitch(0.95f)
        val id = "u$gen-${System.nanoTime()}"
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) main.post { if (gen == generation) done() } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { if (utteranceId == id) main.post { if (gen == generation) done() } }
        })
        val vol = (settings.value.umpireLoudness.coerceIn(MIN_LOUDNESS, MAX_LOUDNESS) / 100f).coerceAtMost(1f)
        t.speak(text, TextToSpeech.QUEUE_FLUSH, android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, vol) }, id)
    }

    private fun finish(gen: Int) {
        abandonFocus()
        // Small tail so the mic does not hear the end of our own voice.
        main.postDelayed({ if (gen == generation) _speaking.value = false }, 350)
    }

    fun stop() = main.post { stopInternal(); generation++; _speaking.value = false; abandonFocus() }

    private fun stopInternal() {
        releasePlayers()
        tts?.stop()
    }

    private fun releasePlayers() {
        players.forEach { runCatching { it.stop() }; it.release() }
        players.clear()
        enhancers.forEach { runCatching { it.release() } }
        enhancers.clear()
    }

    private fun requestFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
            focus = r
            am.requestAudioFocus(r)
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) focus?.let { am.abandonAudioFocusRequest(it) }
        focus = null
    }

    companion object {
        private const val TAG = "Announcer"
        const val MIN_LOUDNESS = 25
        const val MAX_LOUDNESS = 400
        /** 200% = +6 dB, 400% = +12 dB. */
        fun gainMb(pct: Int): Int = if (pct <= 100) 0 else (2000 * kotlin.math.log10(pct / 100.0)).toInt()
    }
}
