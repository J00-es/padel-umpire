package app.padelumpire.input

import android.content.Context
import android.hardware.input.InputManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import app.padelumpire.MatchController
import app.padelumpire.SettingsRepo
import app.padelumpire.engine.ClickAction
import app.padelumpire.engine.ClickDecoder
import app.padelumpire.engine.Team
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the clicker last did, for the test line in Settings and the score screen. */
data class ClickerStatus(
    val connected: List<String> = emptyList(),
    val lastKey: String = "",
    val pending: Int = 0,
    val lastAction: ClickAction? = null,
    val at: Long = 0,
)

/**
 * A Bluetooth camera remote (the kind sold for selfies) is a tiny keyboard: a press sends
 * volume up and/or enter. While the app is on screen those keys score the match:
 * 1 press = Team A, 2 = Team B, 3 = undo, 4 or a long hold = read the score.
 *
 * Only keys from external devices are used, so the phone's own volume buttons keep working.
 */
class Clicker(
    private val ctx: Context,
    private val settings: SettingsRepo,
    private val controller: () -> MatchController,
    private val now: () -> Long = SystemClock::uptimeMillis,
) {
    private val main = Handler(Looper.getMainLooper())
    private val decoder = ClickDecoder()
    private val _status = MutableStateFlow(ClickerStatus())
    val status: StateFlow<ClickerStatus> = _status
    private var tone: ToneGenerator? = null
    /** The last pattern answered "Who serves first?" rather than scoring. */
    private var servePick = false

    /** Tests set this to treat every key as coming from a remote. */
    var treatAllAsExternal = false

    private val tick = object : Runnable {
        override fun run() {
            val a = decoder.poll(now())
            if (a != null) act(a, decoder.replaced)
            else if (decoder.pending > 0) main.postDelayed(this, 60)
        }
    }

    /** Called from the Activity before anything else sees the key. True = the key was used. */
    fun onKey(e: KeyEvent): Boolean {
        val s = settings.value
        if (!s.clickerEnabled || e.keyCode !in KEYS || !fromRemote(e)) return false
        decoder.gapMs = s.clickerGapMs
        decoder.swapTeams = s.clickerSwap
        val t = now()
        when (e.action) {
            KeyEvent.ACTION_DOWN -> {
                if (e.repeatCount == 0) {
                    val before = decoder.pending
                    decoder.down(e.keyCode, t)
                    if (decoder.pending > before) beep()
                }
                update(key = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_"))
            }
            KeyEvent.ACTION_UP -> {
                decoder.up(e.keyCode, t)?.let { act(it); return true }
                update()
            }
        }
        main.removeCallbacks(tick)
        main.postDelayed(tick, decoder.gapMs + 30)
        return true
    }

    private fun act(a: ClickAction, replaced: ClickAction? = null) {
        main.removeCallbacks(tick)
        val c = controller()
        // A late press joined the presses before it: take back the point they gave, quietly, then do the whole pattern.
        val late = replaced == ClickAction.POINT_A || replaced == ClickAction.POINT_B
        if (late && !servePick && c.record.rallies.isNotEmpty()) c.undo(quiet = true)
        // Before the first point the clicker answers "Who serves first?": 1 press Team A, 2 presses Team B.
        val point = a == ClickAction.POINT_A || a == ClickAction.POINT_B
        if (point && (c.ui.value.askServe || (late && servePick))) {
            servePick = true
            c.chooseFirstServer(if (a == ClickAction.POINT_A) Team.US else Team.THEM)
            _status.value = _status.value.copy(pending = 0, lastAction = a, at = System.currentTimeMillis())
            return
        }
        servePick = false
        when (a) {
            ClickAction.POINT_A -> c.tap(Team.US)
            ClickAction.POINT_B -> c.tap(Team.THEM)
            ClickAction.UNDO -> c.undo()
            ClickAction.SCORE -> c.readScore()
        }
        _status.value = _status.value.copy(pending = 0, lastAction = a, at = System.currentTimeMillis())
    }

    private fun update(key: String? = null) {
        _status.value = _status.value.copy(pending = decoder.pending, lastKey = key ?: _status.value.lastKey)
    }

    private fun beep() {
        if (!settings.value.clickerTick) return
        runCatching {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 60).also { tone = it }
            t.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
        }
    }

    private fun fromRemote(e: KeyEvent): Boolean {
        if (treatAllAsExternal) return true
        val d = e.device ?: InputDevice.getDevice(e.deviceId) ?: return false
        return isExternal(d)
    }

    // ---- Which remotes are connected ----

    private val im = ctx.getSystemService(InputManager::class.java)
    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = refresh()
        override fun onInputDeviceRemoved(id: Int) = refresh()
        override fun onInputDeviceChanged(id: Int) = refresh()
    }

    fun start() {
        im?.registerInputDeviceListener(listener, main)
        refresh()
    }

    fun refresh() {
        val names = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
            .filter { isExternal(it) && it.sources and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD }
            .map { it.name }
        _status.value = _status.value.copy(connected = names)
    }

    companion object {
        val KEYS = setOf(
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_FOCUS,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        )

        fun isExternal(d: InputDevice): Boolean = if (Build.VERSION.SDK_INT >= 29) d.isExternal
        else runCatching { InputDevice::class.java.getMethod("isExternal").invoke(d) as Boolean }.getOrDefault(false)
    }
}
