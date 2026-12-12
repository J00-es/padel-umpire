package app.padelumpire.wear

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

/** Different buzzes, so a player knows what happened without looking. */
object Buzz {
    private fun play(ctx: Context, vararg pattern: Long) {
        val v = ctx.getSystemService(Vibrator::class.java) ?: return
        if (!v.hasVibrator()) return
        if (pattern.size == 1) v.vibrate(VibrationEffect.createOneShot(pattern[0], VibrationEffect.DEFAULT_AMPLITUDE))
        else v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, *pattern), -1))
    }

    /** Your tap was sent. */
    fun tick(ctx: Context) = play(ctx, 25)
    fun undo(ctx: Context) = play(ctx, 25, 80, 25)
    fun point(ctx: Context) = play(ctx, 60)
    fun game(ctx: Context) = play(ctx, 120, 100, 120)
    fun set(ctx: Context) = play(ctx, 300, 120, 120, 120, 120)
    fun match(ctx: Context) = play(ctx, 500, 150, 500, 150, 500)
    fun swing(ctx: Context) = play(ctx, 15)
}
