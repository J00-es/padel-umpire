package app.padelumpire.ui

import app.padelumpire.BuildConfig
import app.padelumpire.ui.pop.PadelPop
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.MatchesScreen
import app.padelumpire.ui.v3.PlayerCardScreen
import app.padelumpire.ui.v3.VersusScoreScreen
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.UmpireApp
import app.padelumpire.engine.MatchRecord
import app.padelumpire.share.ShareCard
import app.padelumpire.voice.ListeningService
import app.padelumpire.voice.MicState

sealed interface Screen {
    data object Score : Screen
    data object NewMatch : Screen
    data object Settings : Screen
    data object History : Screen
    data class Analysis(val id: String) : Screen
    data object Players : Screen
    data object Fitbit : Screen
    data object MyVoice : Screen
    data object Help : Screen
    /** V3 only: your player card and character. */
    data object PlayerCard : Screen
    /** V3 only: every match on this phone as esports cards. */
    data object Matches : Screen
    // PadelPop (v3) only:
    data object Intro : Screen
    data object Home : Screen
    data object AddPlayers : Screen
    data object Versus : Screen
    /** Settings while a match is paused (the panel's Settings button). */
    data object Paused : Screen
    data object Announcer : Screen
    data object Controls : Screen
    data object Rules : Screen
    /** Scoreboard theme picker (opened from the paused settings or Controls). */
    data object Theme : Screen
}

class MainActivity : ComponentActivity() {
    val app get() = application as UmpireApp
    private var screen by mutableStateOf(if (BuildConfig.V3) PadelPop.start else Screen.Score)
    var dimmed by mutableStateOf(false)

    private var afterMicPermission: (() -> Unit)? = null
    private var afterNotifPermission: ((Boolean) -> Unit)? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) afterMicPermission?.invoke() else Toast.makeText(this, tr("Microphone permission is needed for voice scoring. The buttons still work.", "Hace falta el permiso de micrófono para la voz. Los botones siguen funcionando."), Toast.LENGTH_LONG).show()
        afterMicPermission = null
    }
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        afterNotifPermission?.invoke(ok); afterNotifPermission = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            UmpireTheme {
                val settings by app.settings.flow.collectAsStateWithLifecycle()
                val mic by ListeningService.status.collectAsStateWithLifecycle()
                UiLang.current = settings.language
                val clicker by app.clicker.status.collectAsStateWithLifecycle()
                // Keep the screen on while listening, or while a clicker is connected: its keys only reach the app on screen.
                val courtside = settings.courtsideMode &&
                    (mic.state != MicState.OFF || (settings.clickerEnabled && clicker.connected.isNotEmpty()))
                LaunchedEffect(courtside) { applyCourtside(courtside) }
                val v3 = BuildConfig.V3
                // PadelPop has its own way back (scoreboard -> paused settings -> home); the classic app returns to the score.
                val backTo = if (v3) PadelPop.back(screen) else Screen.Score.takeIf { screen != Screen.Score }
                BackHandler(enabled = backTo != null) { backTo?.let { screen = it } }
                val goTo: (Screen) -> Unit = { s -> screen = if (v3) PadelPop.redirect(screen, s) else s }
                Box(Modifier.fillMaxSize().background(if (v3) E.Bg else C.Court).safeDrawingPadding()) {
                    if (v3 && PadelPop.handles(screen)) PadelPop.Content(this@MainActivity, screen, goTo)
                    else when (val s = screen) {
                        Screen.Score -> if (v3) VersusScoreScreen(this@MainActivity, goTo)
                            else ScoreScreen(this@MainActivity, goTo)
                        Screen.PlayerCard -> PlayerCardScreen(this@MainActivity, goTo)
                        Screen.Matches -> MatchesScreen(this@MainActivity, goTo)
                        Screen.NewMatch -> NewMatchScreen(this@MainActivity, goTo)
                        Screen.Settings -> SettingsScreen(this@MainActivity, goTo)
                        Screen.History -> HistoryScreen(this@MainActivity, goTo)
                        is Screen.Analysis -> AnalysisScreen(this@MainActivity, s.id, goTo)
                        Screen.Players -> PlayersScreen(this@MainActivity, goTo)
                        Screen.Fitbit -> FitbitScreen(this@MainActivity, goTo)
                        Screen.MyVoice -> MyVoiceScreen(this@MainActivity, goTo)
                        Screen.Help -> HelpScreen(goTo)
                        else -> {}
                    }
                }
            }
        }
    }

    /** A Bluetooth clicker's keys go to the scorer before buttons or the system volume see them. */
    // Overriding the Activity method is public API; lint only trips over the androidx copy in ComponentActivity.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        app.clicker.onKey(event) || super.dispatchKeyEvent(event)

    override fun onResume() {
        super.onResume()
        app.clicker.refresh()
    }

    private var lastCourtside: Boolean? = null
    private fun applyCourtside(on: Boolean) {
        if (lastCourtside == on) return
        lastCourtside = on
        // Courtside mode: keep the screen awake and show over the lock screen while listening.
        // This is the most reliable way to keep voice scoring alive on every phone.
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(on)
        if (!on) setDim(false)
    }

    fun setDim(on: Boolean) {
        dimmed = on
        val lp = window.attributes
        lp.screenBrightness = if (on) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    fun startListening() {
        val go = {
            ensureNotifications { ListeningService.start(this) }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) go()
        else { afterMicPermission = go; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    fun stopListening() = ListeningService.stop(this)

    fun withMic(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
        else { afterMicPermission = action; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    /** Asks for notification permission (Android 13+) then runs [then] either way. */
    fun ensureNotifications(then: (Boolean) -> Unit = {}) {
        if (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) { then(true); return }
        afterNotifPermission = then
        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Opens the share sheet with the score picture of the current match (or [record]). */
    fun shareScore(record: MatchRecord = app.controller.record) {
        runCatching { startActivity(ShareCard.intent(this, record, UiLang.current)) }
            .onFailure { toast(tr("Could not make the picture: ${it.message}", "No se pudo crear la imagen: ${it.message}")) }
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
