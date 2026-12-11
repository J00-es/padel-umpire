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
    val liveServer by lazy { LiveScoreServer(this) }

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepo(this)
        store = MatchStore(File(filesDir, "matches"))
        announcer = Announcer(this, settings)
        notifier = ScoreNotifier(this, settings)
        controller = MatchController(store, settings, announcer, notifier)
        if (settings.value.liveScoreboard) liveServer.start()
    }
}
