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
import kotlinx.coroutines.launch

/**
 * PadelPop on the watch. Opens on the score: tap the top half for Blue, the bottom half for Red, press and hold to
 * undo. Swipe up for the menu (who serves, shot counting, teach me, this match's stats).
 */
class WatchActivity : ComponentActivity() {
    private var ambient by mutableStateOf(false)
    private lateinit var store: MotionStore

    private val askHeart = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startCounting() }

    private val ambientObserver = AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) { ambient = true }
        override fun onExitAmbient() { ambient = false }
    })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)
        store = MotionStore(this)
        PhoneLink.start(this)
        // A match can start on the phone while the watch app is open: start counting then.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var wasLive = false
                PhoneLink.score.collect { sc ->
                    val live = sc != null && sc.winner == null
                    if (live && !wasLive && store.tracking && !Motion.view.value.running) startCounting()
                    wasLive = live
                }
            }
        }
        setContent {
            WatchApp(
                ambient = ambient,
                tracking = store.tracking,
                onTracking = { on -> store.tracking = on; if (on) startCounting() else MotionService.stop(this) },
                onCommand = { cmd -> PhoneLink.command(cmd) },
                stats = { id -> store.match(id) },
                teachCounts = { store.classifier().let { c -> app.padelumpire.watch.ShotType.entries.associateWith { c.count(it) } } },
                onTeach = { type ->
                    Motion.teach = type
                    Motion.view.value = Motion.view.value.copy(teaching = type, taught = 0)
                    if (type != null) startCounting(force = true)
                    else if (PhoneLink.score.value?.let { it.winner == null } != true || !store.tracking) MotionService.stop(this)
                },
                onForget = { type -> store.classifier().also { it.clear(type) }.let { store.save(it) } },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        PhoneLink.start(this)
        if (store.tracking) startCounting()
    }

    /** Starts shot counting when a match is on (or when teaching). Asks once for heart rate; works without it. */
    private fun startCounting(force: Boolean = false) {
        val live = PhoneLink.score.value?.let { it.winner == null } == true
        if (!force && !live) return
        if (checkSelfPermission(Manifest.permission.BODY_SENSORS) != PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("motion", MODE_PRIVATE).getBoolean("askedHeart", false)
        ) {
            getSharedPreferences("motion", MODE_PRIVATE).edit().putBoolean("askedHeart", true).apply()
            askHeart.launch(Manifest.permission.BODY_SENSORS)
            return
        }
        runCatching { MotionService.start(this) }
    }
}
