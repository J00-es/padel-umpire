package app.padelumpire.wear

import android.content.Context
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.ShotClassifier
import app.padelumpire.watch.ShotType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** What the motion side is doing, for the screens. */
data class MotionView(
    val running: Boolean = false,
    /** Shots in the current match. */
    val shots: Int = 0,
    val lastPower: Int = 0,
    val heart: Int = 0,
    /** "Teach me" mode: the shot being taught, and how many the player has done this session. */
    val teaching: ShotType? = null,
    val taught: Int = 0,
)

/** Files on the watch: this match's shots and the taught examples. Nothing leaves the watch except to your phone. */
class MotionStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "motion").apply { mkdirs() }
    private val prefs = ctx.getSharedPreferences("motion", Context.MODE_PRIVATE)

    var tracking: Boolean
        get() = prefs.getBoolean("tracking", true)
        set(v) { prefs.edit().putBoolean("tracking", v).apply() }

    fun classifier(): ShotClassifier = ShotClassifier.decode(File(dir, "examples.json").takeIf { it.exists() }?.readText())
    fun save(c: ShotClassifier) = File(dir, "examples.json").writeText(c.encode())

    fun match(id: String): MatchMotion? = MatchMotion.decode(File(dir, "match_${safe(id)}.json").takeIf { it.exists() }?.readText())
    fun save(m: MatchMotion) {
        File(dir, "match_${safe(m.matchId)}.json").writeText(m.encode())
        // Keep the last 20 matches on the watch; the phone keeps them all.
        dir.listFiles { f -> f.name.startsWith("match_") }?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
    }

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
}

object Motion {
    val view = MutableStateFlow(MotionView())
    val state: StateFlow<MotionView> get() = view
    /** Set by the Teach screen: the next swings are examples of this shot. */
    @Volatile var teach: ShotType? = null
}
