package app.padelumpire.ui.v3

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.padelumpire.R

/** Colours of the esports look: blue side against red side, violet in between, volt green for actions. */
object E {
    val Bg = Color(0xFF0B0A16)
    val Panel = Color(0xC70B0A16)
    val Chip = Color(0xFF241C45)
    val Edge = Color(0xFF3A2F66)
    val Blue = Color(0xFF2F8BFF)
    val BlueText = Color(0xFF35A0FF)
    val BlueDeep = Color(0xFF132A66)
    val Red = Color(0xFFFF3550)
    val RedDeep = Color(0xFF5A0F22)
    val Violet = Color(0xFF7B5CFF)
    val Volt = Color(0xFF7BE33D)
    val VoltShade = Color(0xFF4FA81F)
    val VoltInk = Color(0xFF0E2A05)
    val Ball = Color(0xFFD7FF3D)
    val Text = Color(0xFFFFFFFF)
    val Muted = Color(0xFFB9B2DA)
    val Dim = Color(0xFF8E8AA8)
    val Warn = Color(0xFFFF8A3D)
}

/** Rubik, heavy italic: every number and label in the esports look. */
val Rubik = FontFamily(
    Font(R.font.rubik_black_italic, FontWeight.Black, FontStyle.Italic),
    Font(R.font.rubik_extrabold_italic, FontWeight.ExtraBold, FontStyle.Italic),
    Font(R.font.rubik_bold, FontWeight.Bold, FontStyle.Normal),
)

/** Heavy italic text with an optional glow in [glow]. */
@Composable
fun IText(
    text: String,
    size: TextUnit,
    color: Color = E.Text,
    glow: Color? = null,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    maxLines: Int = 1,
    weight: FontWeight = FontWeight.Black,
) {
    Text(
        text, modifier = modifier, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, softWrap = maxLines > 1,
        textAlign = align,
        style = TextStyle(
            fontFamily = Rubik, fontWeight = weight, fontStyle = FontStyle.Italic, fontSize = size, lineHeight = size * 1.05f,
            letterSpacing = (-0.3).sp,
            shadow = glow?.let { Shadow(color = it, offset = Offset.Zero, blurRadius = 28f) },
            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
        ),
    )
}

/** Switches off V3's looping animations (background pulse, characters). Tests set it false, as they never settle otherwise. */
object V3Motion { @Volatile var enabled = true }

/**
 * The diagonal split background: blue and violet on Team A's side, dark crimson to red on Team B's,
 * with a slowly pulsing light band where they meet. [solo] gives one player's colour instead (player card).
 */
@Composable
fun EsportsBackground(modifier: Modifier = Modifier, solo: Color? = null, animate: Boolean = true) {
    val pulse: Float = if (animate && V3Motion.enabled) {
        val p by rememberInfiniteTransition(label = "band").animateFloat(
            0.65f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Reverse), label = "bandAlpha",
        )
        p
    } else 1f
    val brush = if (solo == null) Brush.linearGradient(
        0f to Color(0xFF1F6BFF), 0.30f to Color(0xFF4B35F0), 0.44f to Color(0xFF6A2BEF),
        0.52f to Color(0xFF1A0E2E), 0.68f to Color(0xFF5A0F1E), 1f to Color(0xFFC3142C),
        start = Offset(0f, 0f), end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    ) else Brush.linearGradient(
        0f to solo, 0.34f to Color(0xFF4B35F0), 0.56f to Color(0xFF2A1460), 0.78f to E.Bg,
        start = Offset(0f, 0f), end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
    Box(modifier.fillMaxSize().background(E.Bg).background(brush)) {
        Canvas(Modifier.fillMaxSize()) {
            val bandW = size.minDimension * 0.28f
            val cx = size.width * 0.42f
            rotate(24f, Offset(cx, size.height / 2f)) {
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0xFF9B6BFF).copy(alpha = 0.40f * pulse), Color.Transparent),
                        startX = cx - bandW / 2f, endX = cx + bandW / 2f,
                    ),
                    topLeft = Offset(cx - bandW / 2f, -size.height),
                    size = androidx.compose.ui.geometry.Size(bandW, size.height * 3f),
                )
            }
        }
    }
}
