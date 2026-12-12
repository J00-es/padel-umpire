package app.padelumpire

import android.app.Application
import app.padelumpire.audio.Announcer
import app.padelumpire.engine.MatchStore
import app.padelumpire.share.LiveScoreServer
import java.io.File

class UmpireApp : Application() {
    lateinit var settings: SettingsRepo
    lateinit var store: MatchStore
    lateinit var announcer: Announcer
    lateinit var notifier: ScoreNotifier
    lateinit var controller: MatchController
    lateinit var aiHelper: app.padelumpire.ai.AiHelper
    val liveServer by lazy { LiveScoreServer(this) }
    lateinit var clicker: app.padelumpire.input.Clicker

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepo(this)
        app.padelumpire.ui.UiLang.current = settings.value.language
        store = MatchStore(File(filesDir, "matches"))
        announcer = Announcer(this, settings)
        notifier = ScoreNotifier(this, settings)
        aiHelper = app.padelumpire.ai.ClaudeAiHelper({ settings.aiKey }, { settings.value.aiModel })
        controller = MatchController(store, settings, announcer, notifier, ai = aiHelper)
        controller.onStopListening = { app.padelumpire.voice.ListeningService.stop(this) }
        controller.onVolume = { up ->
            val am = getSystemService(android.media.AudioManager::class.java)
            val music = android.media.AudioManager.STREAM_MUSIC
            val atMax = am.getStreamVolume(music) >= am.getStreamMaxVolume(music)
            if (up && atMax || !up && settings.value.umpireLoudness > 100) {
                // Phone already at full volume (or coming down from a boost): change the umpire's own boost.
                val step = if (up) 50 else -50
                settings.update { it.copy(umpireLoudness = (it.umpireLoudness + step).coerceIn(app.padelumpire.audio.Announcer.MIN_LOUDNESS, app.padelumpire.audio.Announcer.MAX_LOUDNESS)) }
            } else repeat(2) {
                am.adjustStreamVolume(music, if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0)
            }
        }
        clicker = app.padelumpire.input.Clicker(this, settings, { controller }).also { it.start() }
        if (settings.value.liveScoreboard) liveServer.start()
        // PadelPop only: the watch app link lives in the v3 flavor's sources.
        if (BuildConfig.V3) runCatching {
            Class.forName("app.padelumpire.watchlink.WatchLink").getMethod("start", UmpireApp::class.java).invoke(null, this)
        }
    }
}
