package app.padelumpire.ui.pop

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.AvatarLook
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.FlatAvatar
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.ProfileStore

private const val END = 7.2f

/** Lead = the player who serves first for that team; partner = the other one. */
private data class Duo(val lead: String, val partner: String, val leadLook: AvatarLook, val partnerLook: AvatarLook)

private fun duo(l: Lineup, t: Team, profile: ProfileStore): Duo {
    val first = l.firstServer(t)
    val other = if (first == Side.LEFT) Side.RIGHT else Side.LEFT
    val kit = teamColor(t)
    fun look(n: String, fallback: String) =
        if (profile.name.isNotBlank() && n.equals(profile.name, true)) profile.look(kit) else AvatarLook.forName(n.ifBlank { fallback }, kit)
    val a = l.name(t, first); val b = l.name(t, other)
    return Duo(a, b, look(a, "${t.name}1"), look(b, "${t.name}2"))
}

private val SlabL = GenericShape { s, _ -> moveTo(0f, 0f); lineTo(s.width, 0f); lineTo(s.width * .79f, s.height); lineTo(0f, s.height); close() }
private val SlabR = GenericShape { s, _ -> moveTo(s.width * .21f, 0f); lineTo(s.width, 0f); lineTo(s.width, s.height); lineTo(0f, s.height); close() }

/**
 * VS clash: the two team slabs smash together, VS stamps, the four players pop up; then the camera cuts to a
 * 2 vs 2 head-to-head close-up with the leads turned towards each other and the match format in the middle.
 * Tap to play: the match starts and the scoreboard opens.
 */
@Composable
fun VsClashScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val motion = remember { popMotion(ctx) }
    val t by rememberClock(END, motion)
    val st = act.app.settings.value
    val profile = remember { ProfileStore(act) }
    val l = st.lineup
    val blue = duo(l, Team.US, profile)
    val red = duo(l, Team.THEM, profile)
    // Names in court order (left · right), as on Add players and the scoreboard.
    fun names(t: Team) = listOf(l.name(t, Side.LEFT), l.name(t, Side.RIGHT)).filter { it.isNotBlank() }.joinToString(" · ").uppercase()
        .ifBlank { if (t == Team.US) tr("TEAM BLUE", "EQUIPO AZUL") else tr("TEAM RED", "EQUIPO ROJO") }
    val nameL = names(Team.US)
    val nameR = names(Team.THEM)
    val firstName = (if (st.firstServer == Team.US) blue.lead else red.lead).ifBlank {
        if (st.firstServer == Team.US) tr("BLUE", "AZULES") else tr("RED", "ROJOS")
    }.uppercase()
    val format = setsLabel(st.setsToWin)
    val rule = ruleLabel(st.deuceRule)
    val pulse = if (motion && t >= END) {
        val p by rememberInfiniteTransition(label = "vs").animateFloat(.5f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "vsPulse")
        p
    } else 1f

    BoxWithConstraints(
        Modifier.fillMaxSize().background(E.Bg).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = tr("Play", "Jugar"),
        ) { startMatch(act); go(Screen.Score) }
            .semantics { contentDescription = "$nameL VS $nameR. $format · $rule" },
    ) {
        // Close-up background fills the whole screen, beyond the design frame.
        val closeA = if (t < 2.55f) 0f else clamp01((t - 2.55f) / .25f)
        if (closeA > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = closeA }.background(
            Brush.radialGradient(listOf(Color(0xFF3A1C8A), Color(0xFF160B33), E.Bg), radius = 900f),
        ))
        // Held upright: Blue comes in from the top and Red from the bottom, instead of a small letterboxed strip.
        val portrait = maxHeight > maxWidth
        val (fw, fh) = if (portrait) PW to PH else 844.dp to 390.dp
        DesignFrame(fw, fh) {
            Box(Modifier.size(fw, fh)) {
                val serves = "$rule · $firstName " + tr("SERVES", "SACA")
                if (portrait) {
                    if (t < 2.85f) WideShotPortrait(t, blue, red, nameL, nameR, "$format · $rule")
                    if (closeA > 0f) CloseUpPortrait(t, closeA, blue, red, nameL, nameR, format, serves, pulse)
                } else {
                    if (t < 2.85f) WideShot(t, blue, red, nameL, nameR, "$format · $rule")
                    if (closeA > 0f) CloseUp(t, closeA, blue, red, nameL, nameR, format, serves, pulse)
                }
                val fp = (t - .7f) / .6f
                if (fp in 0f..1f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = keys(fp, 0f to 0f, .08f to .85f, 1f to 0f) }.background(Color.White))
            }
        }
    }
}

@Composable
private fun WideShot(t: Float, blue: Duo, red: Duo, nameL: String, nameR: String, line: String) {
    val zp = clamp01((t - 2.4f) / .45f)
    val ze = bezier(.6f, 0f, .9f, .5f, zp)
    val sp = (t - .7f) / .45f
    val shakeX = if (sp in 0f..1f) keys(sp, 0f to 0f, .15f to -9f, .3f to 8f, .45f to -6f, .6f to 5f, .8f to -2f, 1f to 0f) else 0f
    val shakeY = if (sp in 0f..1f) keys(sp, 0f to 0f, .15f to 5f, .3f to -6f, .45f to -3f, .6f to 4f, .8f to 1f, 1f to 0f) else 0f
    Box(
        Modifier.size(844.dp, 390.dp).graphicsLayer {
            alpha = 1f - ze; scaleX = 1f + .7f * ze; scaleY = 1f + .7f * ze
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, .55f)
            translationX = shakeX * density; translationY = shakeY * density
        },
    ) {
        val slab = bezier(.6f, 0f, .9f, .6f, clamp01((t - .15f) / .55f))
        Box(Modifier.size(470.dp, 390.dp).graphicsLayer { translationX = -520f * (1 - slab) * density }.clip(SlabL)
            .background(Brush.linearGradient(listOf(Color(0xFF1F6BFF), Color(0xFF4B35F0), Color(0xFF6A2BEF)))))
        Box(Modifier.offset(374.dp, 0.dp).size(470.dp, 390.dp).graphicsLayer { translationX = 520f * (1 - slab) * density }.clip(SlabR)
            .background(Brush.linearGradient(listOf(Color(0xFF7A0F25), Color(0xFFC3142C), Color(0xFFFF3550)))))
        // Sparks and the ring where they meet.
        val kp = (t - .72f) / .6f
        if (kp in 0f..1f) Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val u = size.width / 844f
            for (a in listOf(20f, 70f, 140f, 200f, 250f, 320f)) rotate(a, c) {
                val e = bezier(0f, 0f, .58f, 1f, kp)
                drawRoundRect(Color(0xFFFFF6C2).copy(alpha = 1 - e), Offset(c.x + 260f * u * e, c.y - 2.5f * u),
                    Size(70f * u * (.4f + .6f * e), 5f * u), CornerRadius(3f * u))
            }
        }
        val rp = (t - .7f) / .7f
        if (rp in 0f..1f) {
            val rs = .1f + 3.1f * bezier(0f, 0f, .58f, 1f, rp)
            Box(Modifier.offset(342.dp, 115.dp).size(160.dp).graphicsLayer { scaleX = rs; scaleY = rs; alpha = 1 - rp }.border(8.dp, Color(0xFFFFF6C2), CircleShape))
        }
        Team2(t, 1.15f, Team.US, blue, Modifier.offset(10.dp, 96.dp))
        Team2(t, 1.3f, Team.THEM, red, Modifier.offset(494.dp, 96.dp))
        // VS stamp.
        val vp = clamp01((t - .95f) / .45f)
        val ve = bezier(.2f, 1.4f, .4f, 1f, vp)
        val vs = keys(ve, 0f to 3.4f, .55f to .88f, 1f to 1f)
        IText("VS", 120.sp, glow = Color(0xFFFFF6C2), modifier = Modifier.align(Alignment.TopCenter).offset(y = 128.dp)
            .graphicsLayer { alpha = clamp01(vp / .55f); scaleX = vs; scaleY = vs; rotationZ = keys(ve, 0f to -12f, .55f to 0f) })
        val rise = clamp01((t - 1.55f) / .45f)
        Column(Modifier.align(Alignment.TopCenter).padding(top = 18.dp).graphicsLayer { alpha = rise; translationY = (1 - rise) * 16f * density },
            horizontalAlignment = Alignment.CenterHorizontally) {
            IText(tr("FRIENDLY MATCH", "PARTIDO AMISTOSO"), 12.sp, color = Color(0xFFE9E3FF))
            IText(line, 22.sp, glow = E.Violet)
        }
        IText(nameL, 34.sp, glow = E.Blue, modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 14.dp).graphicsLayer { alpha = rise })
        IText(nameR, 34.sp, glow = E.Red, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 14.dp).graphicsLayer { alpha = rise })
    }
}

/** Lead 230 in front, partner 150 behind it, popping up from below. */
@Composable
private fun Team2(t: Float, at: Float, team: Team, d: Duo, modifier: Modifier) {
    val p = bezier(.3f, 1.4f, .5f, 1f, clamp01((t - at) / .45f))
    val dir = if (team == Team.US) -1f else 1f
    Box(modifier.size(340.dp, 240.dp).graphicsLayer {
        alpha = clamp01((t - at) / .2f); translationX = dir * 60f * (1 - p) * density; translationY = 40f * (1 - p) * density
        val s = .7f + .3f * p; scaleX = s; scaleY = s
    }) {
        val (partnerX, leadX) = if (team == Team.US) 150.dp to 0.dp else 40.dp to 110.dp
        FlatAvatar(d.partnerLook, 150.dp, Modifier.offset(partnerX, 90.dp).mirror(team == Team.THEM), bg = null, description = d.partner)
        FlatAvatar(d.leadLook, 230.dp, Modifier.offset(leadX, 10.dp).mirror(team == Team.THEM), bg = null, description = d.lead)
    }
}

private fun Modifier.mirror(on: Boolean) = if (on) graphicsLayer { scaleX = -1f } else this

/** Darkens a drawn character, like the design's brightness(.82). */
private fun Modifier.dim(amount: Float) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = amount), blendMode = BlendMode.SrcAtop) }

@Composable
private fun CloseUp(t: Float, a: Float, blue: Duo, red: Duo, nameL: String, nameR: String, format: String, line: String, pulse: Float) {
    Box(Modifier.size(844.dp, 390.dp).graphicsLayer { alpha = a }) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0x551F6BFF), .38f to Color.Transparent, .62f to Color.Transparent, 1f to Color(0x55FF3550))))
        val beam = if (t >= END) 1f else .75f + .25f * kotlin.math.sin(t * 2.6f)
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 844f
            rotate(28f, Offset(355f * u, 200f * u)) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x888C5BFF).copy(alpha = .53f * beam), Color.Transparent), 310f * u, 400f * u),
                    Offset(310f * u, -160f * u), Size(90f * u, 720f * u))
            }
            rotate(-24f, Offset(500f * u, 200f * u)) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x66B07BFF).copy(alpha = .4f * beam), Color.Transparent), 470f * u, 530f * u),
                    Offset(470f * u, -160f * u), Size(60f * u, 720f * u))
            }
        }
        // Drift: a slow push in from 3.1 s.
        val drift = bezier(0f, 0f, .58f, 1f, clamp01((t - 3.1f) / 4f))
        Head(t, 2.7f, Team.US, red = false, look = blue.partnerLook, size = 320.dp, x = 20.dp, y = (-64).dp, drift = drift, dim = .18f, desc = blue.partner)
        Head(t, 2.7f, Team.THEM, red = true, look = red.partnerLook, size = 320.dp, x = (844 - 20 - 320).dp, y = (-64).dp, drift = drift, dim = .18f, desc = red.partner)
        Head(t, 2.55f, Team.US, red = false, look = blue.leadLook, size = 400.dp, x = (-140).dp, y = 20.dp, drift = drift, dim = 0f, desc = blue.lead)
        Head(t, 2.55f, Team.THEM, red = true, look = red.leadLook, size = 400.dp, x = (844 + 140 - 400).dp, y = 20.dp, drift = drift, dim = 0f, desc = red.lead)
        val mp = clamp01((t - 3f) / .45f)
        val me = bezier(.2f, 1.4f, .4f, 1f, mp)
        val ms = keys(me, 0f to 3.4f, .55f to .88f, 1f to 1f)
        Column(Modifier.fillMaxWidth().offset(y = 118.dp).graphicsLayer { alpha = clamp01(mp / .55f); scaleX = ms; scaleY = ms; rotationZ = keys(me, 0f to -12f, .55f to 0f) },
            horizontalAlignment = Alignment.CenterHorizontally) {
            IText(tr("MATCH FORMAT", "FORMATO"), 18.sp, color = E.Muted)
            IText(format, 58.sp, glow = Color(0xFF8C5BFF))
            IText(line, 15.sp, color = P.Yellow, modifier = Modifier.padding(top = 6.dp))
        }
        val nr = clamp01((t - 3.2f) / .4f)
        IText(nameL, 34.sp, glow = E.Blue, modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 16.dp).graphicsLayer { alpha = nr; translationY = (1 - nr) * 16f * density })
        IText(nameR, 34.sp, glow = E.Red, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 16.dp).graphicsLayer { alpha = nr; translationY = (1 - nr) * 16f * density })
        val tp = clamp01((t - 3.6f) / .4f)
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 70.dp).graphicsLayer { alpha = tp * pulse; translationY = (1 - tp) * 16f * density }
            .clip(RoundedCornerShape(50)).background(Color(0xCC0B0A16)).padding(horizontal = 18.dp, vertical = 8.dp)) {
            IText(tr("TAP TO PLAY", "TOCA PARA JUGAR"), 15.sp)
        }
    }
}

@Composable
private fun Head(t: Float, at: Float, team: Team, red: Boolean, look: AvatarLook, size: Dp, x: Dp, y: Dp, drift: Float, dim: Float, desc: String) {
    val p = clamp01((t - at) / .55f)
    val e = bezier(.2f, .9f, .3f, 1f, p)
    val dir = if (red) 1f else -1f
    val slide = keys(e, 0f to 360f, .7f to -16f, 1f to 0f) * dir
    FlatAvatar(
        look, size,
        Modifier.offset(x, y).graphicsLayer {
            translationX = (slide - dir * 26f * drift) * density
            val s = 1f + .06f * drift; scaleX = s * (if (red) -1f else 1f); scaleY = s
            // Red is flipped about the middle so the two sides mirror each other exactly.
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (red) .5f else .3f, .4f)
        }.then(if (dim > 0f) Modifier.dim(dim) else Modifier),
        bg = null, turn = 1f, description = desc,
    )
}

// ---- Portrait: the same scenes on a 390 x 844 frame ----

private val PW = 390.dp
private val PH = 844.dp

private val SlabTop = GenericShape { s, _ -> moveTo(0f, 0f); lineTo(s.width, 0f); lineTo(s.width, s.height * .79f); lineTo(0f, s.height); close() }
private val SlabBottom = GenericShape { s, _ -> moveTo(0f, s.height * .21f); lineTo(s.width, 0f); lineTo(s.width, s.height); lineTo(0f, s.height); close() }

@Composable
private fun WideShotPortrait(t: Float, blue: Duo, red: Duo, nameL: String, nameR: String, line: String) {
    val zp = clamp01((t - 2.4f) / .45f)
    val ze = bezier(.6f, 0f, .9f, .5f, zp)
    val sp = (t - .7f) / .45f
    val shakeX = if (sp in 0f..1f) keys(sp, 0f to 0f, .15f to -7f, .3f to 6f, .45f to -5f, .6f to 4f, .8f to -2f, 1f to 0f) else 0f
    val shakeY = if (sp in 0f..1f) keys(sp, 0f to 0f, .15f to 7f, .3f to -8f, .45f to -4f, .6f to 5f, .8f to 1f, 1f to 0f) else 0f
    Box(
        Modifier.size(PW, PH).graphicsLayer {
            alpha = 1f - ze; scaleX = 1f + .7f * ze; scaleY = 1f + .7f * ze
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, .5f)
            translationX = shakeX * density; translationY = shakeY * density
        },
    ) {
        val slab = bezier(.6f, 0f, .9f, .6f, clamp01((t - .15f) / .55f))
        Box(Modifier.size(PW, 470.dp).graphicsLayer { translationY = -560f * (1 - slab) * density }.clip(SlabTop)
            .background(Brush.linearGradient(listOf(Color(0xFF1F6BFF), Color(0xFF4B35F0), Color(0xFF6A2BEF)))))
        Box(Modifier.offset(0.dp, 374.dp).size(PW, 470.dp).graphicsLayer { translationY = 560f * (1 - slab) * density }.clip(SlabBottom)
            .background(Brush.linearGradient(listOf(Color(0xFF7A0F25), Color(0xFFC3142C), Color(0xFFFF3550)))))
        val kp = (t - .72f) / .6f
        if (kp in 0f..1f) Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val u = size.width / 390f
            for (a in listOf(20f, 70f, 140f, 200f, 250f, 320f)) rotate(a, c) {
                val e = bezier(0f, 0f, .58f, 1f, kp)
                drawRoundRect(Color(0xFFFFF6C2).copy(alpha = 1 - e), Offset(c.x + 170f * u * e, c.y - 2.5f * u),
                    Size(60f * u * (.4f + .6f * e), 5f * u), CornerRadius(3f * u))
            }
        }
        val rp = (t - .7f) / .7f
        if (rp in 0f..1f) {
            val rs = .1f + 3.1f * bezier(0f, 0f, .58f, 1f, rp)
            Box(Modifier.offset(135.dp, 362.dp).size(120.dp).graphicsLayer { scaleX = rs; scaleY = rs; alpha = 1 - rp }.border(7.dp, Color(0xFFFFF6C2), CircleShape))
        }
        // Players: Blue in the top slab, Red in the bottom one (the 340 x 240 group at 0.95x).
        Team2(t, 1.15f, Team.US, blue, Modifier.offset(25.dp, 108.dp).graphicsLayer { scaleX = .95f; scaleY = .95f })
        Team2(t, 1.3f, Team.THEM, red, Modifier.offset(25.dp, 520.dp).graphicsLayer { scaleX = .95f; scaleY = .95f })
        val vp = clamp01((t - .95f) / .45f)
        val ve = bezier(.2f, 1.4f, .4f, 1f, vp)
        val vs = keys(ve, 0f to 3.4f, .55f to .88f, 1f to 1f)
        IText("VS", 110.sp, glow = Color(0xFFFFF6C2), modifier = Modifier.align(Alignment.Center).offset(y = (-6).dp)
            .graphicsLayer { alpha = clamp01(vp / .55f); scaleX = vs; scaleY = vs; rotationZ = keys(ve, 0f to -12f, .55f to 0f) })
        val rise = clamp01((t - 1.55f) / .45f)
        Column(Modifier.align(Alignment.TopCenter).padding(top = 34.dp).graphicsLayer { alpha = rise; translationY = (1 - rise) * 16f * density },
            horizontalAlignment = Alignment.CenterHorizontally) {
            IText(tr("FRIENDLY MATCH", "PARTIDO AMISTOSO"), 12.sp, color = Color(0xFFE9E3FF))
            IText(line, 20.sp, glow = E.Violet)
        }
        IText(nameL, 30.sp, glow = E.Blue, modifier = Modifier.align(Alignment.TopStart).padding(start = 22.dp, top = 330.dp).graphicsLayer { alpha = rise })
        IText(nameR, 30.sp, glow = E.Red, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 40.dp).graphicsLayer { alpha = rise })
    }
}

@Composable
private fun CloseUpPortrait(t: Float, a: Float, blue: Duo, red: Duo, nameL: String, nameR: String, format: String, line: String, pulse: Float) {
    Box(Modifier.size(PW, PH).graphicsLayer { alpha = a }) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x661F6BFF), .36f to Color.Transparent, .64f to Color.Transparent, 1f to Color(0x66FF3550))))
        val beam = if (t >= END) 1f else .75f + .25f * kotlin.math.sin(t * 2.6f)
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 390f
            val c = Offset(size.width / 2, size.height / 2)
            rotate(62f, c) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x888C5BFF).copy(alpha = .53f * beam), Color.Transparent), c.x - 45f * u, c.x + 45f * u),
                    Offset(c.x - 45f * u, -200f * u), Size(90f * u, 1300f * u))
            }
            rotate(-58f, c) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x66B07BFF).copy(alpha = .4f * beam), Color.Transparent), c.x - 30f * u, c.x + 30f * u),
                    Offset(c.x - 30f * u, -200f * u), Size(60f * u, 1300f * u))
            }
        }
        val drift = bezier(0f, 0f, .58f, 1f, clamp01((t - 3.1f) / 4f))
        // Blue at the top facing down-right, Red at the bottom facing up-left: leads in front, partners behind.
        Head(t, 2.7f, Team.US, red = false, look = blue.partnerLook, size = 250.dp, x = 150.dp, y = (-30).dp, drift = drift, dim = .18f, desc = blue.partner)
        Head(t, 2.55f, Team.US, red = false, look = blue.leadLook, size = 330.dp, x = (-70).dp, y = 20.dp, drift = drift, dim = 0f, desc = blue.lead)
        Head(t, 2.7f, Team.THEM, red = true, look = red.partnerLook, size = 250.dp, x = (-10).dp, y = 600.dp, drift = drift, dim = .18f, desc = red.partner)
        Head(t, 2.55f, Team.THEM, red = true, look = red.leadLook, size = 330.dp, x = 130.dp, y = 500.dp, drift = drift, dim = 0f, desc = red.lead)
        val nr = clamp01((t - 3.2f) / .4f)
        IText(nameL, 30.sp, glow = E.Blue, modifier = Modifier.align(Alignment.TopStart).padding(start = 22.dp, top = 300.dp).graphicsLayer { alpha = nr; translationY = (1 - nr) * 16f * density })
        val mp = clamp01((t - 3f) / .45f)
        val me = bezier(.2f, 1.4f, .4f, 1f, mp)
        val ms = keys(me, 0f to 3.4f, .55f to .88f, 1f to 1f)
        Column(Modifier.fillMaxWidth().align(Alignment.Center).graphicsLayer { alpha = clamp01(mp / .55f); scaleX = ms; scaleY = ms; rotationZ = keys(me, 0f to -12f, .55f to 0f) },
            horizontalAlignment = Alignment.CenterHorizontally) {
            IText(tr("MATCH FORMAT", "FORMATO"), 16.sp, color = E.Muted)
            IText(format, 50.sp, glow = Color(0xFF8C5BFF))
            IText(line, 14.sp, color = P.Yellow, modifier = Modifier.padding(top = 6.dp))
        }
        IText(nameR, 30.sp, glow = E.Red, modifier = Modifier.align(Alignment.TopEnd).padding(end = 22.dp, top = 500.dp).graphicsLayer { alpha = nr; translationY = (1 - nr) * 16f * density })
        val tp = clamp01((t - 3.6f) / .4f)
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp).graphicsLayer { alpha = tp * pulse; translationY = (1 - tp) * 16f * density }
            .clip(RoundedCornerShape(50)).background(Color(0xCC0B0A16)).padding(horizontal = 22.dp, vertical = 10.dp)) {
            IText(tr("TAP TO PLAY", "TOCA PARA JUGAR"), 16.sp)
        }
    }
}
