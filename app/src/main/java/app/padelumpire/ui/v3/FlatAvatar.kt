package app.padelumpire.ui.v3

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

enum class HairStyle { SHORT, BUN, CURLY, CAP }

/** How a player's character looks. Colours are picked from the fixed palettes below. */
data class AvatarLook(
    val skin: Color = SKINS[1],
    val hair: Color = HAIRS[1],
    val shirt: Color = KITS[0],
    val style: HairStyle = HairStyle.BUN,
) {
    companion object {
        val SKINS = listOf(Color(0xFFF8DCC6), Color(0xFFF4C7A5), Color(0xFFCF9670), Color(0xFF8E5E40))
        val HAIRS = listOf(Color(0xFF2F2445), Color(0xFF5A3A2A), Color(0xFFD98545), Color(0xFFF2CF6A))
        val KITS = listOf(E.Blue, E.Red, Color(0xFF9B5CFF), E.Volt)
        val KIT_NAMES = listOf("BLUE", "RED", "VIOLET", "VOLT")

        /** A stable look for a player we know only by name, in their team's kit colour (PadelPop's name hash). */
        fun forName(name: String, kit: Color): AvatarLook {
            var h = 0L
            for (c in name.trim().uppercase()) h = (h * 31 + c.code) and 0xFFFFFFFFL
            return AvatarLook(SKINS[(h % 4).toInt()], HAIRS[((h / 4) % 4).toInt()], kit, HairStyle.entries[((h / 16) % 4).toInt()])
        }
    }
}

/** The phone owner's own character and card details, kept on this phone only. */
class ProfileStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("v3_profile", Context.MODE_PRIVATE)

    var name: String
        get() = p.getString("name", "") ?: ""
        set(v) = p.edit().putString("name", v.trim().take(16)).apply()
    var skin: Int
        get() = p.getInt("skin", 1)
        set(v) = p.edit().putInt("skin", v).apply()
    var hair: Int
        get() = p.getInt("hair", 1)
        set(v) = p.edit().putInt("hair", v).apply()
    var kit: Int
        get() = p.getInt("kit", 0)
        set(v) = p.edit().putInt("kit", v).apply()
    var style: Int
        get() = p.getInt("style", 1)
        set(v) = p.edit().putInt("style", v).apply()
    /** "LEFT" (revés) or "RIGHT" (drive). */
    var side: String
        get() = p.getString("side", "LEFT") ?: "LEFT"
        set(v) = p.edit().putString("side", v).apply()
    var level: String
        get() = p.getString("level", "") ?: ""
        set(v) = p.edit().putString("level", v.trim().take(5)).apply()

    fun look(shirt: Color? = null) = AvatarLook(
        AvatarLook.SKINS[skin.coerceIn(0, 3)], AvatarLook.HAIRS[hair.coerceIn(0, 3)],
        shirt ?: AvatarLook.KITS[kit.coerceIn(0, 3)], HairStyle.entries[style.coerceIn(0, 3)],
    )
}

private object Shapes {
    fun p(d: String): Path = PathParser().parsePathString(d).toPath()
    val body = p("M20 104 C20 84 32 72 50 72 C68 72 80 84 80 104 Z")
    val bodyShade = p("M50 72 C68 72 80 84 80 104 L50 104 Z")
    val collar = p("M40 74 C44 82 56 82 60 74 C57 72.6 53.5 72 50 72 C46.5 72 43 72.6 40 74 Z")
    val fringe = p("M29 45 C28 31 38 24.5 50.5 24.5 C63 24.5 72 31.5 71 45 C68 39 63 35 56 34 C53 38 44 40.5 36 40 C33 41.5 30.5 43 29 45 Z")
    val fringeShine = p("M40 28.5 C44 27 49 26.5 53 27")
    val cap = p("M28.5 41 C28.5 29 38 22.5 50 22.5 C62 22.5 71.5 29 71.5 41 Z")
    val capShade = p("M50 22.5 C62 22.5 71.5 29 71.5 41 L50 41 Z")
    val brim = p("M60 41 L84 41 C84 44.5 81 46 76 46 L60 44 Z")
    val mouth = p("M46 55 Q49 58 52 55")
    val racketShade = p("M76 53.2 A6.8 8.8 0 0 1 76 70.8 Z")
}

private fun Color.lighter(f: Float) = lerp(this, Color.White, f)
private fun Color.darker(f: Float) = lerp(this, Color.Black, f)

/**
 * A flat geometric character: no outlines, one shade layer, dot eyes, sparkles.
 * It bobs, turns its head, blinks and swings a padel racket. [bg] draws the round team-tinted frame.
 */
@Composable
fun FlatAvatar(
    look: AvatarLook,
    size: Dp,
    modifier: Modifier = Modifier,
    bg: Color? = Color(0xFF1A1440),
    ring: Color? = null,
    animate: Boolean = true,
    description: String = "",
    /** 0 = facing you, 1 = a three-quarter turn (the face slides over, the far eye and cheek shrink, an ear shows). */
    turn: Float = 0f,
) {
    // Each character starts at its own point of the loop, so a group does not move in step.
    val offset = remember { (Math.random() * 3.0).toFloat() }
    val time: Float = if (animate && V3Motion.enabled) {
        val t by rememberInfiniteTransition(label = "avatar").animateFloat(
            0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "avatarClock",
        )
        t + offset
    } else 0.8f
    var m = modifier.size(size).semantics { if (description.isNotBlank()) contentDescription = description }
    if (bg != null) m = m.clip(CircleShape)
    if (ring != null) m = m.border(2.dp, ring, CircleShape)
    Canvas(m) {
        val k = this.size.minDimension / 100f
        scale(k, k, pivot = Offset.Zero) { drawCharacter(look, bg, time, turn) }
    }
}

private fun wave(t: Float, period: Float): Float = sin(2f * PI.toFloat() * t / period)

private fun DrawScope.drawCharacter(look: AvatarLook, bg: Color?, t: Float, faceTurn: Float = 0f) {
    val skinDark = look.skin.darker(0.16f)
    val shirtDark = look.shirt.darker(0.22f)
    val hairLight = look.hair.lighter(0.3f)
    if (bg != null) {
        drawCircle(bg, 50f, Offset(50f, 50f))
        drawCircle(bg.lighter(0.10f), 40f, Offset(50f, 54f))
        drawCircle(bg.lighter(0.20f), 28f, Offset(50f, 58f))
    }
    // Sparkles
    listOf(Triple(16f, 30f, 1.4f), Triple(84f, 24f, 1.8f), Triple(82f, 62f, 1.1f), Triple(20f, 70f, 1.2f)).forEachIndexed { i, (x, y, r) ->
        val a = ((wave(t + i * 0.7f, 2.6f + i * 0.4f) + 1f) / 2f).coerceIn(0f, 1f)
        drawCircle(Color.White.copy(alpha = a * 0.9f), r, Offset(x, y))
    }
    val bob = -1.2f - 1.2f * wave(t, 2.6f)
    translate(0f, bob) {
        drawPath(Shapes.body, look.shirt)
        drawPath(Shapes.bodyShade, shirtDark)
        drawPath(Shapes.collar, skinDark)
        drawRoundRect(skinDark, Offset(45f, 60f), Size(10f, 16f), CornerRadius(4f, 4f))
        val tilt = 0.5f + 5.5f * wave(t, 4.4f)
        rotate(tilt, Offset(50f, 62f)) {
            when (look.style) {
                HairStyle.BUN -> {
                    drawCircle(look.hair, 8.5f, Offset(50f, 20f))
                    drawCircle(hairLight, 3f, Offset(47.5f, 17.5f))
                }
                HairStyle.CURLY -> {
                    listOf(Triple(32f, 40f, 9f), Triple(39f, 28f, 10f), Triple(52f, 24f, 11f), Triple(64f, 30f, 10f), Triple(69f, 42f, 8.5f))
                        .forEach { (x, y, r) -> drawCircle(look.hair, r, Offset(x, y)) }
                    drawCircle(hairLight, 3.5f, Offset(45f, 23f))
                }
                else -> Unit
            }
            drawCircle(skinDark, 21f, Offset(50f, 46f))
            drawCircle(look.skin, 19.6f, Offset(48.4f, 45.4f))
            // Turned head: the ear on the near side shows.
            if (faceTurn > 0.2f) drawOval(skinDark, Offset(30.5f - 4f, 48f - 5.5f), Size(8f, 11f))
            if (look.style == HairStyle.CAP) {
                drawPath(Shapes.cap, look.shirt)
                drawPath(Shapes.capShade, shirtDark)
                drawPath(Shapes.brim, shirtDark)
                drawCircle(shirtDark, 2.2f, Offset(50f, 23.5f))
            } else {
                drawPath(Shapes.fringe, look.hair)
                drawPath(Shapes.fringeShine, hairLight, style = Stroke(2.4f, cap = StrokeCap.Round))
            }
            val turn = 0.1f + 1.9f * wave(t, 4.4f) * (1f - faceTurn) + 4.5f * faceTurn
            translate(turn, 0f) {
                // Blink: a short squeeze near the end of each 3.9 s cycle.
                val c = (t % 3.9f) / 3.9f
                val eyeH = if (c in 0.90f..0.96f) 0.6f else 5.6f
                val ink = Color(0xFF2A2340)
                val farRx = 2.3f - 0.35f * faceTurn
                drawOval(ink, Offset(42.5f - farRx, 48f - eyeH / 2f), Size(farRx * 2f, eyeH))
                drawOval(ink, Offset(53.2f, 48f - eyeH / 2f), Size(4.6f, eyeH))
                drawCircle(Color(0xFFFF8FA3).copy(alpha = 0.45f), 3.2f - 0.6f * faceTurn, Offset(38f, 54f))
                drawCircle(Color(0xFFFF8FA3).copy(alpha = 0.45f), 3.2f, Offset(60f, 54f))
                drawPath(Shapes.mouth, ink, style = Stroke(1.8f, cap = StrokeCap.Round))
            }
        }
        val swing = 14f * wave(t, 2f)
        rotate(swing, Offset(76f, 92f)) {
            val frame = Color(0xFF3A3355)
            drawRoundRect(frame, Offset(74f, 73f), Size(4f, 17f), CornerRadius(2f, 2f))
            drawOval(frame, Offset(66.5f, 50.5f), Size(19f, 23f))
            drawOval(look.shirt.lighter(0.35f), Offset(69.2f, 53.2f), Size(13.6f, 17.6f))
            drawPath(Shapes.racketShade, look.shirt.lighter(0.15f))
            drawCircle(look.skin, 4.6f, Offset(76f, 90f))
        }
    }
}
