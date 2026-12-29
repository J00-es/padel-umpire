package app.padelumpire.wear

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Different buzzes, so a player knows what happened without looking. Strong by default: a light tick is lost while
 * running with a racket in the hand. Chosen on the watch under MATCH > Vibration.
 */
object Buzz {
    enum class Strength { STRONG, NORMAL, OFF }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("watch", Context.MODE_PRIVATE)
    fun strength(ctx: Context): Strength =
        runCatching { Strength.valueOf(prefs(ctx).getString("buzz", null) ?: "STRONG") }.getOrDefault(Strength.STRONG)
    fun setStrength(ctx: Context, s: Strength) = prefs(ctx).edit().putString("buzz", s.name).apply()

    /** [pattern]: buzz, pause, buzz, pause… in milliseconds. [soft] is for the light tick of a touch. */
    private fun play(ctx: Context, vararg pattern: Long, soft: Boolean = false) {
        val strength = strength(ctx)
        if (strength == Strength.OFF) return
        val v = ctx.getSystemService(Vibrator::class.java) ?: return
        if (!v.hasVibrator()) return
        val strong = strength == Strength.STRONG
        // Pauses keep their length, so the patterns stay easy to tell apart.
        val times = LongArray(pattern.size) { i -> if (i % 2 == 0 && !strong) (pattern[i] * 6 / 10).coerceAtLeast(20) else pattern[i] }
        val level = if (!v.hasAmplitudeControl()) VibrationEffect.DEFAULT_AMPLITUDE else if (strong) (if (soft) 190 else 255) else (if (soft) 110 else 170)
        val effect = if (times.size == 1) VibrationEffect.createOneShot(times[0], level)
            else VibrationEffect.createWaveform(times, IntArray(times.size) { if (it % 2 == 0) level else 0 }, -1)
        // Marked as an alarm: plain vibrations are dropped when the screen is dimmed or the watch face shows.
        if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        else @Suppress("DEPRECATION") v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    }

    /** Your tap was felt by the watch. The point itself buzzes when the phone confirms it. */
    fun tick(ctx: Context) = play(ctx, 35, soft = true)
    /** The point counted, on the phone too. */
    fun point(ctx: Context) = play(ctx, 110)
    fun undo(ctx: Context) = play(ctx, 60, 80, 60)
    fun game(ctx: Context) = play(ctx, 180, 120, 180)
    fun set(ctx: Context) = play(ctx, 350, 120, 160, 120, 160)
    fun match(ctx: Context) = play(ctx, 500, 150, 500, 150, 500)
    /** Not synced: look at the watch. Four quick ones, unlike anything the score does. */
    fun lost(ctx: Context) = play(ctx, 70, 60, 70, 60, 70, 60, 70)
    fun swing(ctx: Context) = play(ctx, 20, soft = true)
}
