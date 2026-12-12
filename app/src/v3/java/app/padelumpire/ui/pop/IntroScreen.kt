package app.padelumpire.ui.pop

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.R
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.EsportsBackground
import app.padelumpire.ui.v3.IText
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

// ---- The Los Dos Patatas Studios card: a 422 x 195 pixel canvas shown at 2x (design: IntroPop.dc.html) ----

private const val W = 422f
private const val TY = 100f
private const val S = 2f
private const val T_TXT = .5f
private const val T_D1 = 1.1f
private const val T_D2 = 1.4f
private const val T_PRES = 1.9f
private const val T_BLINK = 3.2f
private const val T_FADE = 4.0f
private const val T_POP = 4.5f
private const val L0 = .4f
/** Everything has landed by then; only "TAP TO START" keeps pulsing. */
private const val END = 7.4f

private val BASE = listOf(
    ".OO..............OO.", "OPPO............OPPO", "OPPFO..........OFPPO", "OPPFFO........OFFPPO",
    ".OPFFFOOOOOOOOFFFPO.", ".OFFFFFFFFFFFFFFFFO.", "OFFFFFFFFFFFFFFFFFFO", "OFFFSSFFFFFFFFSSFFFO",
    "OFFFEWFFFFFFFFEWFFFO", "OFFFEEFFFFFFFFEEFFFO", "OFFFFFFSNNNNSFFFFFFO", "OFFFFFFFNNNNFFFFFFFO",
)
private val SMILE = listOf("OFFMFFFFFSSFFFFFMFFO", ".OFFMMMMTTTTMMMMFFO.", ".OFFFMMMTTTTMMMFFFO.", "..OFFFFFTTTTFFFFFO..")
private val FLAT = listOf("OFFFFFFFFSSFFFFFFFFO", "OFFFFFMMMMMMMMFFFFFO", ".OFFFFFFFFFFFFFFFFO.", "..OFFFFFFFFFFFFFFO..")
private val HARNESS = listOf(
    "..OHHHHHHHHHHHHHHO..", ".OHhHHHhHHHHhHHHhHO.", ".OHHHHLLLLLLLLHHHHO.", ".OHHhHLYYYYYYLHhHHO.",
    ".OHHHHLLLLLLLLHHHHO.", ".OFHHhHHHHHHHHhHHFO.", ".OFFOO........OOFFO.",
)

private fun pal(vararg p: Pair<Char, Long>) = p.associate { it.first to Color(it.second) }
private val RUBIA = BASE + SMILE + HARNESS to pal(
    'O' to 0xFF3A2410, 'F' to 0xFFE3AB5C, 'S' to 0xFFB9813A, 'P' to 0xFFF29A9A, 'E' to 0xFF3B2210, 'W' to 0xFFFFFFFF,
    'N' to 0xFF4A3A35, 'M' to 0xFF5A1F1F, 'T' to 0xFFEF6F8A, 'H' to 0xFF2F8A3C, 'h' to 0xFF8A5A2B, 'L' to 0xFF111111, 'Y' to 0xFFD9B23A,
)
private val NEGRA = BASE + FLAT + HARNESS to pal(
    'O' to 0xFF000000, 'F' to 0xFF2E2E38, 'S' to 0xFF1A1A20, 'P' to 0xFFD9737A, 'E' to 0xFFB8641C, 'W' to 0xFFFFFFFF,
    'N' to 0xFF0D0D10, 'M' to 0xFF0D0D10, 'T' to 0xFF0D0D10, 'H' to 0xFFF4A6B4, 'h' to 0xFF2FA36B, 'L' to 0xFF111111, 'Y' to 0xFFD9B23A,
)
private const val DW = 20 * S
private const val DH = 23 * S

private val STEP = listOf(Color.Black, Color(0xFF555555), Color(0xFFAAAAAA), Color.White)
private fun stepFade(t: Float, t0: Float, d: Float = .3f) = STEP[minOf(3, floor((t - t0) / d * 4).toInt().coerceAtLeast(0))]
private fun outBack(p: Float): Float { val c = 1.9f; return 1 + (c + 1) * (p - 1).pow(3) + c * (p - 1).pow(2) }

/**
 * The intro: the 8-bit Los Dos Patatas Studios card with the two pixel frenchies and a chiptune,
 * then the PadelPop logo slams in and the ball bounces in from the right onto the P.
 * Tap during the studio card to skip it; tap the logo to go on. With animations off it opens on the logo.
 */
@Composable
fun IntroScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val motion = remember { popMotion(ctx) }
    var skipped by remember { mutableStateOf(!motion && PopFreeze.at == null) }
    val clock by rememberClock(END, motion)
    val t = if (skipped) END else clock

    // The chiptune, synthesised once on the phone (nothing is downloaded).
    DisposableEffect(motion) {
        val track = if (motion) runCatching { Chiptune.play() }.getOrNull() else null
        onDispose { runCatching { track?.stop(); track?.release() } }
    }
    val pulse = if (motion && t >= END) {
        val p by rememberInfiniteTransition(label = "tap").animateFloat(.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "tapPulse")
        p
    } else 1f

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
            onClickLabel = tr("Start", "Empezar"),
        ) { if (t < T_POP) { skipped = true; Chiptune.stop() } else onDone() },
    ) {
        // Held upright, each scene gets its own tall layout instead of a small letterboxed strip.
        val portrait = maxHeight > maxWidth
        if (t >= T_POP - .05f) LogoScene(t, pulse, portrait)
        if (t < T_POP) {
            // Upright, only the middle of the card is shown (frenchies and the name on two lines), so it fills the width.
            if (portrait) DesignFrame(PORTRAIT_CARD_W, PORTRAIT_CARD_H) { StudioCard(t, portrait = true) } else DesignFrame { StudioCard(t, portrait = false) }
        }
    }
}

private val PORTRAIT_CARD_W = 340.dp
private val PORTRAIT_CARD_H = 330.dp

@Composable
private fun StudioCard(t: Float, portrait: Boolean) {
    Box(Modifier.requiredSize(844.dp, 390.dp).background(Color.Black).semantics { contentDescription = "Los Dos Patatas Studios presents" }) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / W
            listOf(Triple(RUBIA, W / 2 - DW - 3, T_D1), Triple(NEGRA, W / 2 + 3, T_D2)).forEachIndexed { k, (dog, px, t0) ->
                if (t < t0) return@forEachIndexed
                val p = clamp01((t - t0) / .35f)
                var py = TY - 6 - DH * outBack(p)
                if (t > T_BLINK && t < T_BLINK + .4f) py -= max(0f, sin((t - T_BLINK - k * .15f) * PI.toFloat() / .25f)) * 6
                val blink = t > T_BLINK + .05f + k * .15f && t < T_BLINK + .17f + k * .15f
                clipRect(0f, 0f, size.width, (TY - 6) * u) {
                    val (grid, colors) = dog
                    grid.forEachIndexed { r, row ->
                        row.forEachIndexed { c, ch ->
                            if (ch == '.') return@forEachIndexed
                            val key = if (blink && (ch == 'E' || ch == 'W')) 'F' else ch
                            drawRect(colors[key] ?: Color.Magenta, Offset((px + c * S) * u, (Math.round(py) + r * S) * u), Size(S * u, S * u))
                        }
                    }
                }
            }
        }
        val style = TextStyle(fontFamily = PixelFont, fontSize = 16.sp, textAlign = TextAlign.Center, shadow = Shadow(Color(0xFF5A5A5A), Offset(4f, 4f), 0f))
        if (portrait) {
            if (t > T_TXT) {
                Text("- Los Dos Patatas -", Modifier.align(Alignment.TopCenter).offset(y = (TY * 2).dp), style = style.copy(color = stepFade(t, T_TXT)))
                Text("Studios", Modifier.align(Alignment.TopCenter).offset(y = (TY * 2 + 26).dp), style = style.copy(color = stepFade(t, T_TXT)))
            }
            if (t > T_PRES) Text("Presents", Modifier.align(Alignment.TopCenter).offset(y = (TY * 2 + 66).dp), style = style.copy(color = stepFade(t, T_PRES, .25f)))
        } else {
            if (t > T_TXT) Text("- Los Dos Patatas Studios -", Modifier.align(Alignment.TopCenter).offset(y = (TY * 2).dp), style = style.copy(color = stepFade(t, T_TXT)))
            if (t > T_PRES) Text("Presents", Modifier.align(Alignment.TopCenter).offset(y = ((TY + 14) * 2).dp), style = style.copy(color = stepFade(t, T_PRES, .25f)))
        }
        val black = when {
            t < L0 -> 1 - t / L0
            t > T_FADE -> clamp01((t - T_FADE) / (T_POP - T_FADE - .1f))
            else -> 0f
        }
        if (black > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = black)))
    }
}

/** The logo scene's frame: landscape as designed, or a tall frame where the logo spans the width. */
private val PORTRAIT_W = 720.dp
private val PORTRAIT_H = 1480.dp

@Composable
private fun LogoScene(t: Float, pulse: Float, portrait: Boolean) {
    Box(Modifier.fillMaxSize()) {
        EsportsBackground(animate = false)
        val (fw, fh) = if (portrait) PORTRAIT_W to PORTRAIT_H else 844.dp to 390.dp
        DesignFrame(fw, fh) {
            Box(Modifier.size(fw, fh)) {
                val logoAt = if (portrait) Modifier.align(Alignment.Center).offset(y = (-60).dp) else Modifier.offset(83.dp, 120.dp)
                Box(logoAt.size(678.dp, 127.dp).semantics { contentDescription = "PadelPop" }) {
                    // Tile: pops in, then bumps when the ball lands on the P.
                    val pt = clamp01((t - 4.65f) / .45f)
                    val pe = bezier(.3f, 1.4f, .5f, 1f, pt)
                    var ts = keys(pe, 0f to .3f, .6f to 1.1f, 1f to 1f)
                    val rot = keys(pe, 0f to -14f, .6f to 3f, 1f to 0f)
                    var sy = ts
                    var dy = 0f
                    val bp = (t - 6.25f) / .35f
                    if (bp in 0f..1f) { ts *= keys(bp, 0f to 1f, .4f to 1.08f, .7f to .97f, 1f to 1f); sy *= keys(bp, 0f to 1f, .4f to .9f, .7f to 1.03f, 1f to 1f); dy = keys(bp, 0f to 0f, .4f to 4f, 1f to 0f) }
                    Image(
                        painterResource(R.drawable.padelpop_icon_noball), null,
                        Modifier.size(128.dp, 127.dp).graphicsLayer {
                            alpha = clamp01(pt / .6f); scaleX = ts; scaleY = sy; rotationZ = rot; translationY = dy * density
                        },
                    )
                    // Wordmark: slams down from 2.4x.
                    val sp = clamp01((t - 4.5f) / .5f)
                    val se = bezier(.2f, 1.4f, .4f, 1f, sp)
                    val ss = keys(se, 0f to 2.4f, .6f to .94f, 1f to 1f)
                    Image(
                        painterResource(R.drawable.padelpop_wordmark), null,
                        Modifier.offset(134.dp, 15.dp).size(544.dp, 91.dp).graphicsLayer {
                            alpha = clamp01(sp / .6f); scaleX = ss; scaleY = ss; rotationZ = keys(se, 0f to -6f, .6f to 0f)
                        },
                    )
                    // Ring flash where the ball lands.
                    val rp = (t - 6.25f) / .6f
                    if (rp in 0f..1f) {
                        val rs = .2f + 2.2f * bezier(0f, 0f, .58f, 1f, rp)
                        Box(
                            Modifier.offset(53.dp, (-6).dp).size(80.dp).graphicsLayer { scaleX = rs; scaleY = rs; alpha = .9f * (1 - rp) }
                                .border(5.dp, P.Yellow, CircleShape),
                        )
                    }
                    // The ball: in from the right, bouncing, spinning, onto the P.
                    if (t >= 4.95f) {
                        val bpr = clamp01((t - 4.95f) / 1.3f)
                        val bx = 720f * (1 - bezier(.25f, .55f, .4f, 1f, bpr))
                        val by = ballY(bpr)
                        val spin = -900f * bezier(.2f, .6f, .4f, 1f, bpr)
                        Image(
                            painterResource(R.drawable.padelpop_ball), null,
                            Modifier.offset(71.dp, 12.dp).size(44.dp).graphicsLayer {
                                translationX = bx * density; translationY = by * density; rotationZ = spin
                            },
                        )
                    }
                }
                // TAP TO START
                val rise = clamp01((t - 6.9f) / .4f)
                // Upright the frame is drawn at about half size, so the button text is doubled to stay readable.
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (portrait) 260.dp else 30.dp)
                        .graphicsLayer { alpha = rise * pulse; translationY = (1 - rise) * 16f * density }
                        .background(Color(0xB30B0A16), RoundedCornerShape(50))
                        .padding(horizontal = if (portrait) 52.dp else 28.dp, vertical = if (portrait) 20.dp else 10.dp),
                ) { IText(tr("TAP TO START", "TOCA PARA EMPEZAR"), if (portrait) 34.sp else 17.sp, modifier = Modifier.graphicsLayer { }) }
            }
        }
        // White flash as the logo lands, over the whole screen.
        val fp = (t - 4.55f) / .6f
        if (fp in 0f..1f) Box(Modifier.fillMaxSize().alpha(keys(fp, 0f to 0f, .1f to .7f, 1f to 0f)).background(Color.White))
    }
}

/** The ball's bounces: CSS keyframes -190 / 0 / -95 / 0 / -38 / 0 / -9 / 0, falling fast and rising slow. */
private fun ballY(p: Float): Float {
    val stops = listOf(0f to -190f, .28f to 0f, .46f to -95f, .64f to 0f, .77f to -38f, .88f to 0f, .94f to -9f, 1f to 0f)
    for (i in 1 until stops.size) {
        val (t0, v0) = stops[i - 1]; val (t1, v1) = stops[i]
        if (p <= t1) {
            val q = (p - t0) / (t1 - t0)
            val e = if (v1 == 0f) bezier(.5f, 0f, 1f, .6f, q) else bezier(0f, .5f, .5f, 1f, q)
            return v0 + (v1 - v0) * e
        }
    }
    return 0f
}

/** The studio jingle, made from square and triangle waves like the design's Web Audio schedule. */
object Chiptune {
    private const val RATE = 22050
    private var track: AudioTrack? = null

    private fun n(note: Int) = 440.0 * 2.0.pow((note - 69) / 12.0)

    fun stop() { runCatching { track?.stop() } }

    fun play(): AudioTrack {
        val len = ((T_POP + 2.3f) * RATE).toInt()
        val mix = FloatArray(len)
        fun tone(f: Double, at: Float, dur: Float, square: Boolean, vol: Float, f2: Double? = null) {
            val s0 = (at * RATE).toInt(); val ns = (dur * RATE).toInt()
            var phase = 0.0
            for (i in 0 until ns) {
                val idx = s0 + i; if (idx >= len) break
                val x = i.toDouble() / ns
                val freq = if (f2 != null) f * (f2 / f).pow(x) else f
                phase += freq / RATE
                val frac = phase - floor(phase)
                val wave = if (square) (if (frac < .5) 1.0 else -1.0) else (4 * kotlin.math.abs(frac - .5) - 1)
                val gain = vol * (0.0001 / vol).pow(x)
                mix[idx] += (wave * gain).toFloat()
            }
        }
        fun noise(at: Float, dur: Float, vol: Float) {
            val s0 = (at * RATE).toInt(); val ns = (dur * RATE).toInt(); val r = java.util.Random(3)
            for (i in 0 until ns) { val idx = s0 + i; if (idx < len) mix[idx] += ((r.nextFloat() * 2 - 1) * (1 - i.toFloat() / ns) * vol) }
        }
        tone(n(76), T_D1, .12f, true, .05f, n(88)); tone(n(79), T_D2, .12f, true, .05f, n(91))
        for ((note, d) in listOf(72 to 0f, 76 to .12f, 79 to .24f, 84 to .36f)) {
            tone(n(note), T_PRES + d, .2f, true, .04f); tone(n(note - 12), T_PRES + d, .2f, false, .06f)
        }
        tone(n(88), T_PRES + .5f, .6f, true, .035f); tone(n(76), T_PRES + .5f, .6f, false, .05f)
        tone(n(84), T_BLINK, .06f, true, .03f); tone(n(84), T_BLINK + .25f, .06f, true, .03f)
        noise(T_POP + .05f, .3f, .18f); tone(n(43), T_POP + .05f, .35f, true, .07f, n(31))
        listOf(.45f to .36f, .82f to .23f, 1.05f to .13f, 1.18f to .05f).forEach { (d, k) -> tone(n(84), T_POP + d, .05f, true, .05f * k / .36f + .01f) }
        listOf(988.0 to 1.75f, 1319.0 to 1.84f, 1976.0 to 1.93f).forEach { (f, d) -> tone(f, T_POP + d, .12f, true, .05f) }
        // Web Audio levels are quiet on a phone speaker: lift them, never past full scale.
        val pcm = ShortArray(len) { (mix[it] * 4.5f).coerceIn(-1f, 1f).times(32767).toInt().toShort() }
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(len * 2).build()
        t.write(pcm, 0, len)
        t.play()
        track = t
        return t
    }
}
