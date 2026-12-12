package app.padelumpire.engine

enum class ClickAction { POINT_A, POINT_B, UNDO, SCORE }

/**
 * Turns presses of a Bluetooth camera remote (or any one-button clicker) into scoring actions:
 * 1 press = point Team A, 2 = point Team B, 3 = undo, 4 or a long hold = read the score.
 *
 * Remotes often send two keys for one press (volume up and enter), and repeat a key while it is held,
 * so keys that go down together count as one press. The caller feeds key downs and ups and calls
 * [poll] a little after [gapMs] to collect the finished pattern.
 *
 * Bluetooth remotes can deliver a press late, which used to split three quick presses into "two" and then "one".
 * So a press that comes within [lateMs] of a finished one-or-two-press pattern joins it: [poll] then returns the
 * pattern for all the presses and [replaced] says which action it takes the place of (the caller takes that one back).
 */
class ClickDecoder(
    var gapMs: Long = 550,
    private val holdMs: Long = 700,
    private val mergeMs: Long = 120,
    var swapTeams: Boolean = false,
    var lateMs: Long = 450,
) {
    /** Keys already seen in the press being made (a second key within [mergeMs] is the same press). */
    private val pressKeys = HashSet<Int>()
    private var lastCount = 0
    private var lastAt = Long.MIN_VALUE / 2
    private var joined: ClickAction? = null

    /** Set by [poll] when the action it returned replaces the one it returned before (a late press joined it). */
    var replaced: ClickAction? = null
        private set

    private val held = HashMap<Int, Long>()
    private var count = 0
    private var pressStart = 0L
    private var lastDown = Long.MIN_VALUE / 2
    private var lastUp = Long.MIN_VALUE / 2

    /** A key went down. Auto-repeats (a key already down) are ignored. */
    fun down(key: Int, t: Long) {
        if (key in held) return
        // A remote that sends two keys per press sends different keys; the same key again is a new press.
        val samePress = held.isNotEmpty() || (t - lastDown < mergeMs && key !in pressKeys)
        held[key] = t
        if (samePress) { pressKeys += key; return }
        pressKeys.clear(); pressKeys += key
        if (count == 0 && lastCount in 1..2 && t - lastAt < lateMs) {
            // A late press: carry on the pattern that just finished.
            count = lastCount
            joined = action(lastCount)
        }
        lastCount = 0
        lastDown = t
        pressStart = t
        count++
    }

    /** A key came up. Returns [ClickAction.SCORE] straight away for a long hold. */
    fun up(key: Int, t: Long): ClickAction? {
        if (held.remove(key) == null) return null
        if (held.isNotEmpty()) return null
        lastUp = t
        if (count > 0 && t - pressStart >= holdMs) { reset(); joined = null; lastCount = 0; return ClickAction.SCORE }
        return null
    }

    /** The finished pattern once no press has come for [gapMs], else null. */
    fun poll(t: Long): ClickAction? {
        // A remote that never sent the key up: forget it after a few seconds.
        held.entries.removeAll { t - it.value > 3_000 }
        if (count == 0 || held.isNotEmpty() || t - lastUp < gapMs) return null
        val a = action(count)
        replaced = joined
        joined = null
        lastCount = count
        lastAt = t
        reset()
        return a
    }

    private fun action(n: Int) = when (n) {
        1 -> if (swapTeams) ClickAction.POINT_B else ClickAction.POINT_A
        2 -> if (swapTeams) ClickAction.POINT_A else ClickAction.POINT_B
        3 -> ClickAction.UNDO
        else -> ClickAction.SCORE
    }

    /** Presses counted so far in the pattern being entered. */
    val pending: Int get() = count

    private fun reset() { count = 0 }
}
