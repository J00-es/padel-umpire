package app.padelumpire.wear

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/**
 * The website's drifting starfield (web/src/pop.css, .pop-bg::before/::after): the same stars, two depth layers that
 * drift down and to the left at their own speed (19 s and 8 s per tile). Like the website it is only for screens before a match starts,
 * never behind the score, and never in ambient mode. Tiles are half the phone size so a round watch face shows
 * about as many stars as a phone screen does.
 */
@Composable
fun Starfield(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "stars")
    val far by t.animateFloat(0f, 1f, infiniteRepeatable(tween(19_000, easing = LinearEasing), RepeatMode.Restart), label = "far")
    val near by t.animateFloat(0f, 1f, infiniteRepeatable(tween(8_000, easing = LinearEasing), RepeatMode.Restart), label = "near")
    Canvas(modifier) {
        layer(FAR, 210.dp.toPx(), far, 0.82f)
        layer(NEAR, 260.dp.toPx(), near, 0.92f)
    }
}

private fun DrawScope.layer(stars: List<Star>, tile: Float, phase: Float, alpha: Float) {
    val shift = phase * tile
    for (s in stars) {
        val c = Color(s.argb)
        // The CSS star is a solid dot of s.r px with a soft edge; draw it a touch larger so it reads on a watch.
        val r = (s.r + 0.3f) * density
        // Start one tile up and right, like the CSS layer, and repeat the tile over the whole screen.
        var x = (s.x / 100f) * tile - shift
        while (x < -r) x += tile
        while (x - tile > -r) x -= tile
        var y0 = (s.y / 100f) * tile + shift
        while (y0 - tile > -r) y0 -= tile
        while (x < size.width + r) {
            var y = y0
            while (y < size.height + r) {
                drawCircle(c, r, Offset(x, y), alpha = alpha)
                y += tile
            }
            x += tile
        }
    }
}

private class Star(val x: Float, val y: Float, val argb: Long, val r: Float)

private val FAR = listOf(
    Star(2.7f, 61.5f, 0x99FFFFFF, 0.9f),
    Star(57.9f, 54.6f, 0x88BBD9FF, 0.8f),
    Star(15.4f, 51.8f, 0x99E4CEFF, 0.9f),
    Star(12.9f, 66.5f, 0x99FFFFFF, 0.6f),
    Star(97.5f, 69.5f, 0x88BBD9FF, 0.5f),
    Star(72.6f, 44.6f, 0x99E4CEFF, 0.5f),
    Star(58.8f, 30.3f, 0x99FFFFFF, 0.9f),
    Star(76.0f, 10.8f, 0x88BBD9FF, 0.6f),
    Star(91.8f, 20.6f, 0x99E4CEFF, 0.6f),
    Star(63.8f, 47.3f, 0x99FFFFFF, 0.9f),
    Star(75.4f, 91.8f, 0x88BBD9FF, 0.8f),
    Star(52.4f, 96.8f, 0x99E4CEFF, 0.9f),
    Star(14.4f, 62.3f, 0x99FFFFFF, 0.8f),
    Star(3.5f, 53.3f, 0x88BBD9FF, 0.9f),
    Star(67.2f, 81.4f, 0x99E4CEFF, 0.7f),
    Star(64.7f, 22.1f, 0x99FFFFFF, 0.6f),
    Star(9.2f, 20.2f, 0x88BBD9FF, 0.9f),
    Star(9.7f, 5.8f, 0x99E4CEFF, 0.5f),
    Star(44.8f, 68.0f, 0x99FFFFFF, 0.5f),
    Star(16.5f, 73.4f, 0x88BBD9FF, 0.7f),
    Star(56.4f, 64.2f, 0x99E4CEFF, 0.7f),
    Star(55.1f, 74.1f, 0x99FFFFFF, 0.9f),
    Star(7.2f, 21.4f, 0x88BBD9FF, 0.5f),
    Star(62.3f, 16.2f, 0x99E4CEFF, 0.6f),
    Star(10.1f, 95.2f, 0x99FFFFFF, 0.8f),
    Star(88.1f, 86.3f, 0x88BBD9FF, 0.9f),
    Star(31.6f, 28.6f, 0x99E4CEFF, 0.5f),
    Star(94.2f, 54.9f, 0x99FFFFFF, 0.6f),
    Star(19.5f, 30.0f, 0x88BBD9FF, 0.5f),
    Star(21.5f, 50.3f, 0x99E4CEFF, 0.9f),
    Star(82.6f, 88.1f, 0x99FFFFFF, 0.9f),
    Star(66.5f, 6.9f, 0x88BBD9FF, 0.8f),
    Star(86.3f, 65.9f, 0x99E4CEFF, 0.9f),
    Star(90.0f, 69.9f, 0x99FFFFFF, 0.5f),
    Star(37.9f, 52.5f, 0x88BBD9FF, 0.9f),
    Star(21.9f, 79.4f, 0x99E4CEFF, 0.6f),
    Star(10.7f, 12.2f, 0x99FFFFFF, 0.5f),
    Star(19.7f, 55.1f, 0x88BBD9FF, 0.9f),
    Star(96.7f, 16.4f, 0x99E4CEFF, 0.7f),
)
private val NEAR = listOf(
    Star(10.9f, 39.3f, 0xE8FFFFFF, 1.4f),
    Star(44.1f, 78.5f, 0xE8C5E7FF, 1.5f),
    Star(89.1f, 64.0f, 0xD9FEE4FF, 1.6f),
    Star(7.0f, 97.8f, 0xDCE4DDFF, 1.6f),
    Star(19.6f, 37.6f, 0xE8FFFFFF, 1.7f),
    Star(84.3f, 78.3f, 0xE8C5E7FF, 1.5f),
    Star(54.2f, 27.2f, 0xD9FEE4FF, 1.1f),
    Star(45.2f, 39.7f, 0xDCE4DDFF, 1.0f),
    Star(12.5f, 96.7f, 0xE8FFFFFF, 1.6f),
    Star(68.3f, 82.5f, 0xE8C5E7FF, 0.9f),
    Star(3.2f, 21.2f, 0xD9FEE4FF, 1.7f),
    Star(51.5f, 33.1f, 0xDCE4DDFF, 1.4f),
    Star(19.0f, 74.2f, 0xE8FFFFFF, 0.9f),
    Star(20.7f, 21.2f, 0xE8C5E7FF, 0.9f),
    Star(42.1f, 28.0f, 0xD9FEE4FF, 1.6f),
    Star(2.1f, 38.5f, 0xDCE4DDFF, 0.9f),
    Star(82.1f, 11.4f, 0xE8FFFFFF, 1.1f),
    Star(83.2f, 26.7f, 0xE8C5E7FF, 1.1f),
    Star(15.4f, 52.2f, 0xD9FEE4FF, 1.5f),
    Star(17.9f, 3.5f, 0xDCE4DDFF, 0.9f),
    Star(87.9f, 16.5f, 0xE8FFFFFF, 1.3f),
    Star(51.3f, 74.9f, 0xE8C5E7FF, 1.5f),
    Star(35.2f, 55.7f, 0xD9FEE4FF, 1.2f),
)
