package app.padelumpire.ui.pop

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.R
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.Slant
import app.padelumpire.ui.v3.V3Motion

/** PadelPop colours on top of the esports set in [E]. */
object P {
    val Yellow = Color(0xFFE6FF1A)
    val Purple = Color(0xFF6A2BEF)
    val Indigo = Color(0xFF4B35F0)
    val Card = Color(0xFF17142A)
    val CardEdge = Color(0xFF2C2750)
    val Tile = Color(0xCC0B0A16)
    val Panel = Color(0xC70B0A16)
    val Sub = Color(0xFF2E5A12)
    val ToggleOff = Color(0xFF3A3466)
}

/** The studio card's pixel font (Press Start 2P, SIL Open Font License). */
val PixelFont = FontFamily(Font(R.font.press_start_2p))

/** Animations run unless the tests switch them off or the phone has "Remove animations" on. Off: every screen shows its end state. */
fun popMotion(ctx: Context): Boolean = V3Motion.enabled &&
    runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) != 0f

/** Tests only: hold the animated scenes at this many seconds, to take a picture of one moment. */
object PopFreeze { var at: Float? = null }

/** Seconds since this screen appeared, running up to [until]. With motion off it is [until] straight away. */
@Composable
fun rememberClock(until: Float, motion: Boolean): State<Float> {
    val frozen = PopFreeze.at
    val t = remember { mutableFloatStateOf(frozen ?: if (motion) 0f else until) }
    LaunchedEffect(motion) {
        if (!motion || frozen != null) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (t.floatValue < until) {
            val now = withFrameNanos { it }
            t.floatValue = ((now - start) / 1e9f).coerceAtMost(until)
        }
    }
    return t
}

fun clamp01(x: Float) = x.coerceIn(0f, 1f)

/** CSS cubic-bezier(x1, y1, x2, y2) easing at progress [p]. */
fun bezier(x1: Float, y1: Float, x2: Float, y2: Float, p: Float): Float {
    if (p <= 0f) return 0f
    if (p >= 1f) return 1f
    var lo = 0f; var hi = 1f; var u = p
    repeat(24) {
        u = (lo + hi) / 2f
        val x = 3 * (1 - u) * (1 - u) * u * x1 + 3 * (1 - u) * u * u * x2 + u * u * u
        if (x < p) lo = u else hi = u
    }
    return 3 * (1 - u) * (1 - u) * u * y1 + 3 * (1 - u) * u * u * y2 + u * u * u
}

/** Piecewise-linear keyframes: [stops] are (time 0..1, value). */
fun keys(p: Float, vararg stops: Pair<Float, Float>): Float {
    if (p <= stops.first().first) return stops.first().second
    for (i in 1 until stops.size) {
        val (t0, v0) = stops[i - 1]; val (t1, v1) = stops[i]
        if (p <= t1) return v0 + (v1 - v0) * ((p - t0) / (t1 - t0)).coerceIn(0f, 1f)
    }
    return stops.last().second
}

/**
 * Lays out [content] on a fixed design canvas ([w] x [h] dp, PadelPop's 844 x 390) and scales it to fit the screen,
 * centred. Used for the two animated scenes, whose timings and positions come straight from the design.
 */
@Composable
fun DesignFrame(w: Dp = 844.dp, h: Dp = 390.dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val k = minOf(maxWidth / w, maxHeight / h)
        Box(Modifier.requiredSize(w, h).graphicsLayer { scaleX = k; scaleY = k }) { content() }
    }
}

@Composable
fun Logo(width: Dp, modifier: Modifier = Modifier) {
    Image(
        painterResource(R.drawable.padelpop_logo), contentDescription = "PadelPop",
        modifier = modifier.width(width).height(width * (274f / 1258f)), contentScale = ContentScale.Fit,
    )
}

/** The big volt action: slanted, with a darker shade under it and a play mark. */
@Composable
fun VoltButton(title: String, sub: String?, modifier: Modifier = Modifier, height: Dp = 74.dp, size: Int = 30, onClick: () -> Unit) {
    Box(modifier.height(height)) {
        Box(Modifier.fillMaxSize().offset(y = 5.dp).clip(Slant).background(E.VoltShade))
        Row(
            Modifier.fillMaxSize().clip(Slant).background(E.Volt).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                IText(title, size.sp, color = E.VoltInk)
                if (sub != null) IText(sub, 13.sp, color = P.Sub, weight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
            }
            PlayMark(E.VoltInk, 22.dp)
        }
    }
}

@Composable
fun PlayMark(color: Color, size: Dp) {
    Box(Modifier.size(size).drawBehind {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(this@drawBehind.size.width * 0.18f, 0f); lineTo(this@drawBehind.size.width, this@drawBehind.size.height / 2f)
            lineTo(this@drawBehind.size.width * 0.18f, this@drawBehind.size.height); close()
        }
        drawPath(p, color)
    })
}

/** A dark tile with a title and a muted line under it. */
@Composable
fun PopTile(title: String, sub: String, modifier: Modifier = Modifier, height: Dp = 56.dp, subColor: Color = E.Dim, onClick: () -> Unit) {
    Column(
        modifier.height(height).clip(RoundedCornerShape(12.dp)).background(P.Tile).border(1.dp, E.Edge, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        IText(title, 14.sp)
        IText(sub, 10.sp, color = subColor, weight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
    }
}

/** A pill chip that is on (volt) or off. */
@Composable
fun PopChip(label: String, on: Boolean, modifier: Modifier = Modifier, onColor: Color = E.Volt, onInk: Color = E.VoltInk, onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (on) onColor else E.Chip)
            .border(1.dp, if (on) onColor else E.Edge, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = if (on) tr("on", "activado") else tr("off", "desactivado") }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { IText(label, 13.sp, color = if (on) onInk else E.Text) }
}

/** An on / off switch drawn like the design's (46 x 26). */
@Composable
fun PopToggle(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.size(46.dp, 26.dp).clip(CircleShape).background(if (on) E.Volt else P.ToggleOff)
            .clickable(role = Role.Switch) { onChange(!on) }
            .semantics { contentDescription = label; stateDescription = if (on) tr("on", "activado") else tr("off", "desactivado") },
    ) {
        Box(Modifier.padding(3.dp).offset(x = if (on) 20.dp else 0.dp).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

/** Back button and title, for the screens that are not cinematic. */
@Composable
fun PopHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(P.CardEdge)
                .clickable(onClickLabel = tr("Back", "Atrás"), onClick = onBack)
                .semantics { contentDescription = tr("Back", "Atrás") },
            contentAlignment = Alignment.Center,
        ) { IText("‹", 26.sp) }
        Spacer(Modifier.width(12.dp))
        IText(title, 28.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Dark card used on the controls sheet. */
@Composable
fun PopCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(P.Card).border(1.dp, P.CardEdge, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

fun Context.isLandscapeWide(wDp: Float, hDp: Float) = wDp > hDp
