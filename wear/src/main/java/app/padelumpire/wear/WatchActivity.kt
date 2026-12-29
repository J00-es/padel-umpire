package app.padelumpire.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * PadelPop on the watch. Opens on the score: tap the top half for Blue, the bottom half for Red, press and hold to
 * undo. Swipe up for the menu (who serves, shot counting, teach me, this match's stats).
 */
class WatchActivity : ComponentActivity() {
    private var ambient by mutableStateOf(false)
    private lateinit var store: MotionStore

    private val askHeart = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startMatch(force = Motion.teach != null) }

    // Made only on a watch: building it on a phone already crashes (the watch's shared library is missing).
    private val ambientObserver by lazy { AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) { ambient = true }
        override fun onExitAmbient() { ambient = false }
    }) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The watch app shares the phone app's id (Wear OS needs that to link them), so installing this file on a
        // phone replaces PadelPop there. Ambient mode only exists on watches and crashes a phone, so on a phone
        // show how to get the phone app back instead of starting.
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            setContent { NotAWatch() }
            return
        }
        lifecycle.addObserver(ambientObserver)
        store = MotionStore(this)
        PhoneLink.start(this)
        // A match can start on the phone while the watch app is open: keep PadelPop on screen (and count) then.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var wasLive = false
                PhoneLink.score.collect { sc ->
                    val live = sc != null && sc.winner == null
                    if (live && !wasLive) startMatch()
                    wasLive = live
                }
            }
        }
        // Checks that the phone is still there while PadelPop is on screen, less often when the screen is dimmed.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(if (ambient) 27_000 else 7_000)
                    PhoneLink.beat()
                }
            }
        }
        setContent {
            WatchApp(
                ambient = ambient,
                tracking = store.tracking,
                onTracking = { on -> store.tracking = on; if (live() || Motion.teach != null) startMatch() },
                onCommand = { cmd -> PhoneLink.command(cmd) },
                stats = { id -> store.match(id) },
                teachCounts = { store.classifier().let { c -> app.padelumpire.watch.ShotType.entries.associateWith { c.count(it) } } },
                onTeach = { type ->
                    Motion.teach = type
                    Motion.view.value = Motion.view.value.copy(teaching = type, taught = 0)
                    if (type != null) startMatch(force = true)
                    else if (live()) startMatch() else MotionService.stop(this)
                },
                onForget = { type -> store.classifier().also { it.clear(type) }.let { store.save(it) } },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::store.isInitialized) return
        PhoneLink.start(this)
        if (live()) startMatch()
    }

    private fun live() = PhoneLink.score.value?.let { it.winner == null } == true

    /**
     * While a match is on (or when teaching): keeps PadelPop on screen for the match, and counts shots when shot
     * counting is on. Asks once for heart rate when counting; works without it.
     */
    private fun startMatch(force: Boolean = false) {
        if (!force && !live()) return
        if ((store.tracking || Motion.teach != null) && checkSelfPermission(Manifest.permission.BODY_SENSORS) != PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("motion", MODE_PRIVATE).getBoolean("askedHeart", false)
        ) {
            getSharedPreferences("motion", MODE_PRIVATE).edit().putBoolean("askedHeart", true).apply()
            askHeart.launch(Manifest.permission.BODY_SENSORS)
            return
        }
        runCatching { MotionService.start(this) }
    }
}
