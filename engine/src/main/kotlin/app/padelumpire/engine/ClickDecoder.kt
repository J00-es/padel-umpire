package app.padelumpire.engine

enum class ClickAction { POINT_A, POINT_B, UNDO, SCORE }

/**
 * Turns presses of a Bluetooth camera remote (or any one-button clicker) into scoring actions:
 * 1 press = point Team A, 2 = point Team B, 3 = undo, 4 or a long hold = read the score.
 *
 * Remotes often send two keys for one press (volume up and enter), and repeat a key while it is held,
 * so keys that go down together count as one press. The caller feeds key downs and ups and calls
 * [poll] a little after [gapMs] to collect the finished pattern.
 */
class ClickDecoder(
    var gapMs: Long = 550,
    private val holdMs: Long = 700,
    private val mergeMs: Long = 120,
    var swapTeams: Boolean = false,
) {
    private val held = HashMap<Int, Long>()
    private var count = 0
    private var pressStart = 0L
    private var lastDown = Long.MIN_VALUE / 2
    private var lastUp = Long.MIN_VALUE / 2

    /** A key went down. Auto-repeats (a key already down) are ignored. */
    fun down(key: Int, t: Long) {
        if (key in held) return
        val samePress = held.isNotEmpty() || t - lastDown < mergeMs
        held[key] = t
        if (samePress) return
        lastDown = t
        pressStart = t
        count++
    }

    /** A key came up. Returns [ClickAction.SCORE] straight away for a long hold. */
    fun up(key: Int, t: Long): ClickAction? {
        if (held.remove(key) == null) return null
        if (held.isNotEmpty()) return null
        lastUp = t
        if (count > 0 && t - pressStart >= holdMs) { reset(); return ClickAction.SCORE }
        return null
    }

    /** The finished pattern once no press has come for [gapMs], else null. */
    fun poll(t: Long): ClickAction? {
        // A remote that never sent the key up: forget it after a few seconds.
        held.entries.removeAll { t - it.value > 3_000 }
        if (count == 0 || held.isNotEmpty() || t - lastUp < gapMs) return null
        val a = when (count) {
            1 -> if (swapTeams) ClickAction.POINT_B else ClickAction.POINT_A
            2 -> if (swapTeams) ClickAction.POINT_A else ClickAction.POINT_B
            3 -> ClickAction.UNDO
            else -> ClickAction.SCORE
        }
        reset()
        return a
    }

    /** Presses counted so far in the pattern being entered. */
    val pending: Int get() = count

    private fun reset() { count = 0 }
}
