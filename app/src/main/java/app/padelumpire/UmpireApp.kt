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
            getSystemService(android.media.AudioManager::class.java).adjustStreamVolume(
                android.media.AudioManager.STREAM_MUSIC,
                if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0,
            )
            if (up) getSystemService(android.media.AudioManager::class.java).adjustStreamVolume(
                android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, 0)
        }
        if (settings.value.liveScoreboard) liveServer.start()
    }
}
