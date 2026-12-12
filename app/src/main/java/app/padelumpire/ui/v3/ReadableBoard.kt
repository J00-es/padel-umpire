package app.padelumpire.ui.v3

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.padelumpire.R
import app.padelumpire.ScoreTheme
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.tr
import kotlinx.coroutines.delay

/** Barlow Condensed (SIL Open Font License): upright, condensed, easy to read from across the court. */
val Barlow = FontFamily(
    Font(R.font.barlow_condensed_extrabold, FontWeight.ExtraBold),
    Font(R.font.barlow_condensed_black, FontWeight.Black),
)

/** One team's colours in a theme. */
data class BoardTeam(val panel: Color, val stripe: Color, val name: Color)

/** A readable-scoreboard theme: the exact colours of design/padelpop/ScoreReadable.dc.html. */
data class BoardTheme(
    val id: ScoreTheme,
    val bg: Color,
    val blue: BoardTeam,
    val red: BoardTeam,
    /** Point numbers; null = each team's stripe colour (Arcade). */
    val ink: Color?,
    val muted: Color,
    val centerBg: Color,
    val cInk: Color,
    val cInkSoft: Color,
    val serveBg: Color,
    val serveInk: Color,
    val serveFrame: Color,
    /** The frame around the half that is not serving (the panel colour, so it does not show). */
    val idleFrame: Color,
    val boxOn: Color,
    val boxOff: Color,
) {
    fun team(t: Team) = if (t == Team.US) blue else red
    fun inkOf(t: Team) = ink ?: team(t).stripe

    companion object {
        val MIDNIGHT = BoardTheme(
            ScoreTheme.MIDNIGHT, Color(0xFF000000),
            BoardTeam(Color(0xFF111111), Color(0xFF3D8BFF), Color(0xFF6FA8FF)),
            BoardTeam(Color(0xFF111111), Color(0xFFFF8A1F), Color(0xFFFFA04D)),
            Color.White, Color(0xFF9A9A9A), Color(0xFF070707), Color(0xFFE6E6E6), Color(0xFFA8A8A8),
            Color(0xFFD4FF00), Color.Black, Color(0xFFD4FF00), Color(0xFF111111), Color(0xFFD4FF00), Color(0xFF333333),
        )
        val SUNLIGHT = BoardTheme(
            ScoreTheme.SUNLIGHT, Color.White,
            BoardTeam(Color(0xFFF1F3F6), Color(0xFF0047FF), Color(0xFF0038CC)),
            BoardTeam(Color(0xFFF1F3F6), Color(0xFFE25300), Color(0xFFB84300)),
            Color.Black, Color(0xFF555555), Color(0xFFE4E7EC), Color(0xFF1A1A1A), Color(0xFF555555),
            Color.Black, Color.White, Color.Black, Color(0xFFF1F3F6), Color.Black, Color(0xFFC9CED6),
        )
        val CLASH = BoardTheme(
            ScoreTheme.CLASH, Color(0xFF0B0A16),
            BoardTeam(Color(0xFF1452E6), Color(0xFF1452E6), Color.White),
            BoardTeam(Color(0xFFD9480F), Color(0xFFD9480F), Color.White),
            Color.White, Color(0xFFC9CCE0), Color(0xFF0E0D1C), Color.White, Color(0xFFC9CCE0),
            Color.White, Color(0xFF0B0A16), Color.White, Color.Transparent, Color.White, Color.White.copy(alpha = .28f),
        )
        val ARCADE = BoardTheme(
            ScoreTheme.ARCADE, Color(0xFF050505),
            BoardTeam(Color(0xFF0C0C0C), Color(0xFF00C8FF), Color(0xFF00C8FF)),
            BoardTeam(Color(0xFF0C0C0C), Color(0xFFFFB000), Color(0xFFFFB000)),
            null, Color(0xFF6E6E6E), Color(0xFF050505), Color(0xFFD8D8D8), Color(0xFF8A8A8A),
            Color.White, Color.Black, Color.White, Color(0xFF0C0C0C), Color.White, Color(0xFF2A2A2A),
        )

        /** Court: the first app's scoreboard colours (court green, ball yellow, sky blue). */
        val COURT = BoardTheme(
            ScoreTheme.COURT, Color(0xFF0B3D2E),
            BoardTeam(Color(0xFF0B3D2E), Color(0xFFE4F44A), Color(0xFFE4F44A)),
            BoardTeam(Color(0xFF0B3D2E), Color(0xFF8FD8FF), Color(0xFF8FD8FF)),
            null, Color(0xFFC3D3CA), Color(0xFF0B3D2E), Color.White, Color(0xFFC3D3CA),
            Color(0xFFE4F44A), Color(0xFF0B3D2E), Color(0xFFE4F44A), Color(0xFF0B3D2E), Color(0xFFE4F44A), Color(0xFF2C5C4B),
        )

        fun of(t: ScoreTheme) = when (t) {
            ScoreTheme.MIDNIGHT -> MIDNIGHT
            ScoreTheme.SUNLIGHT -> SUNLIGHT
            ScoreTheme.CLASH -> CLASH
            ScoreTheme.ARCADE -> ARCADE
            ScoreTheme.COURT -> COURT
        }
    }
}

/** What the board shows. Names are already upper case. */
data class BoardState(
    val nameA: String,
    val nameB: String,
    val pointsA: String,
    val pointsB: String,
    val gamesA: Int,
    val gamesB: Int,
    val setsA: Int,
    val setsB: Int,
    val setNumber: Int,
    /** The serving team, or null once the match is over. */
    val server: Team?,
    /** Who serves, already cut to about 8 characters. */
    val serverName: String,
    /** The half the serve goes from. */
    val box: Side?,
    /** DEUCE, TIEBREAK… or empty. */
    val badge: String = "",
    /** Finished sets, e.g. "6–2 4–6" (the Court theme shows them). */
    val history: String = "",
) {
    companion object {
        /** The picker's sample match. */
        fun sample(server: Team, box: Side) = BoardState(
            "LILY · KIM", "DANI · ANA", "30", "15", 4, 3, 1, 0, 2, server, if (server == Team.US) "KIM" else "ANA", box, history = "6–2",
        )
    }
}

/** Cuts a server's name so the serve row never overflows. */
fun serverLabel(name: String) = name.trim().uppercase().let { if (it.length > 8) it.take(8).trimEnd() else it }

/**
 * The readable scoreboard (design/padelpop/ScoreReadable*.dc.html): two big halves with upright numbers and a slim
 * centre strip for set, games and sets. Landscape puts the strip between the halves, portrait stacks
 * Blue on top, the strip, then Red. [half] adds each half's tap handling; [extra] sits in the strip (mic, clicker).
 */
@Composable
fun ReadableBoard(
    theme: BoardTheme,
    st: BoardState,
    portrait: Boolean,
    modifier: Modifier = Modifier,
    motion: Boolean = true,
    half: (Team) -> Modifier = { Modifier },
    extra: @Composable () -> Unit = {},
) {
    val pulse = if (motion) {
        val p by rememberInfiniteTransition(label = "serve").animateFloat(1f, .75f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "servePulse")
        p
    } else 1f
    if (theme.id == ScoreTheme.COURT) { CourtBoard(theme, st, portrait, modifier, half, extra); return }
    Box(modifier.fillMaxSize().background(theme.bg)) {
        if (portrait) {
            Column(Modifier.fillMaxSize()) {
                Panel(theme, st, Team.US, portrait = true, pulse, half(Team.US).fillMaxWidth().weight(1f))
                StripTall(theme, st, extra)
                Panel(theme, st, Team.THEM, portrait = true, pulse, half(Team.THEM).fillMaxWidth().weight(1f))
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                Panel(theme, st, Team.US, portrait = false, pulse, half(Team.US).weight(1f).fillMaxHeight())
                StripWide(theme, st, extra)
                Panel(theme, st, Team.THEM, portrait = false, pulse, half(Team.THEM).weight(1f).fillMaxHeight())
            }
        }
    }
}

private fun style(size: TextUnit, color: Color, weight: FontWeight = FontWeight.ExtraBold, spacing: TextUnit = 0.sp, lineHeight: Float = 1f) = TextStyle(
    fontFamily = Barlow, fontWeight = weight, fontSize = size, color = color, letterSpacing = spacing,
    fontFeatureSettings = "tnum", lineHeight = size * lineHeight,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
private fun B(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.ExtraBold, spacing: TextUnit = 0.sp, lineHeight: Float = 1f, align: TextAlign? = null) =
    Text(
        text, modifier, style = style(size, color, weight, spacing, lineHeight).copy(textAlign = align ?: TextAlign.Unspecified),
        maxLines = 1, softWrap = false,
        // The big numbers sit on a tight line height (0.76): let the glyphs draw past the line box, as in the design.
        overflow = if (lineHeight < 1f) TextOverflow.Visible else TextOverflow.Clip,
    )

/** One team's half: stripe, name, the big point number and (when serving) who serves and from where. */
@Composable
private fun Panel(theme: BoardTheme, st: BoardState, team: Team, portrait: Boolean, pulse: Float, modifier: Modifier) {
    val tc = theme.team(team)
    val serving = st.server == team
    val ink = theme.inkOf(team)
    val points = if (team == Team.US) st.pointsA else st.pointsB
    val name = if (team == Team.US) st.nameA else st.nameB
    Column(
        modifier.background(tc.panel).border(6.dp, if (serving) theme.serveFrame else theme.idleFrame).padding(6.dp)
            .semantics { contentDescription = "$name, $points" + if (serving) tr(", serving", ", al saque") else "" },
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(tc.stripe))
        Box(
            Modifier.fillMaxWidth().height(44.dp).padding(start = 18.dp, end = 18.dp, top = 8.dp),
            contentAlignment = if (portrait || team == Team.US) Alignment.CenterStart else Alignment.CenterEnd,
        ) { B(name, 30.sp, tc.name, spacing = 1.sp) }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            // About 72% of the half's height (280 on the 390 design), never wider than the half: "AD" must not touch the edges.
            val density = LocalDensity.current
            val byHeight = (maxHeight.value + 132f + 12f) * .72f
            val px = minOf(byHeight, maxHeight.value / .8f, (maxWidth.value - 16f) / 1.08f)
            // Digits and "AD" have no descenders, so centring the line box leaves them low: lift by about a fifth of an em.
            B(points, with(density) { px.dp.toSp() }, ink, Modifier.offset(y = (-0.19f * px).dp), weight = FontWeight.Black, spacing = (-0.014).em, lineHeight = .76f)
        }
        Row(
            Modifier.fillMaxWidth().height(82.dp).padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (serving) {
                ServePill(theme, st.serverName, Modifier.graphicsLayer { alpha = pulse })
                st.box?.let { FromBox(theme, ink, it) }
            }
        }
    }
}

@Composable
private fun ServePill(theme: BoardTheme, who: String, modifier: Modifier) {
    val text = tr("$who SERVES", "SACA $who")
    Row(
        modifier.height(42.dp).clip(CircleShape).background(theme.serveBg).padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Ball(Modifier.size(28.dp))
        B(text, 25.sp, theme.serveInk)
    }
}

/** The padel ball from the design: volt with two seams. */
@Composable
fun Ball(modifier: Modifier) = Canvas(modifier) {
    val u = size.width / 32f
    drawCircle(Color(0xFFE6FF1A), 14f * u)
    drawCircle(Color(0xFF0B0A16), 14f * u, style = Stroke(2.5f * u))
    val seam = Path().apply {
        moveTo(6f * u, 8f * u); cubicTo(14f * u, 12f * u, 14f * u, 20f * u, 6f * u, 24f * u)
        moveTo(26f * u, 8f * u); cubicTo(18f * u, 12f * u, 18f * u, 20f * u, 26f * u, 24f * u)
    }
    drawPath(seam, Color(0xFF0B0A16), style = Stroke(2.2f * u))
}

/** "FROM / RIGHT" and the two service boxes with the active one filled. */
@Composable
internal fun FromBox(theme: BoardTheme, ink: Color, box: Side) {
    val word = if (box == Side.RIGHT) tr("RIGHT", "DERECHA") else tr("LEFT", "IZQUIERDA")
    Row(
        Modifier.clearAndSetSemantics { contentDescription = tr("Serve from the ", "Saque desde la ") + word.lowercase() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(horizontalAlignment = Alignment.End) {
            B(tr("FROM", "DESDE"), 15.sp, ink.copy(alpha = .75f), spacing = 2.sp)
            B(word, if (word.length > 5) 27.sp else 34.sp, ink, lineHeight = .95f)
        }
        Row(
            Modifier.clip(RoundedCornerShape(6.dp)).border(3.dp, ink, RoundedCornerShape(6.dp)).padding(7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(Side.LEFT, Side.RIGHT).forEach { s ->
                Box(Modifier.size(24.dp, 44.dp).clip(RoundedCornerShape(3.dp)).background(if (s == box) theme.boxOn else theme.boxOff))
            }
        }
    }
}

@Composable
private fun Games(theme: BoardTheme, n: Int, line: Color, size: TextUnit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        B("$n", size, theme.cInk, Modifier.padding(horizontal = 4.dp), lineHeight = .9f)
        Box(Modifier.width(size.value.dp * .62f).height(4.dp).background(line))
    }
}

@Composable
private fun Label(text: String, theme: BoardTheme, size: TextUnit = 13.sp, modifier: Modifier = Modifier) =
    B(text, size, theme.muted, modifier, spacing = 3.sp)

/** Landscape: the 150 dp strip between the halves. */
@Composable
private fun StripWide(theme: BoardTheme, st: BoardState, extra: @Composable () -> Unit) {
    Column(
        Modifier.width(150.dp).fillMaxHeight().background(theme.centerBg).padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 12.dp)
            .semantics { contentDescription = "Set ${st.setNumber}. Games ${st.gamesA} to ${st.gamesB}. Sets ${st.setsA} to ${st.setsB}" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Label("SET ${st.setNumber}", theme, 15.sp)
        Label(tr("GAMES", "JUEGOS"), theme, modifier = Modifier.padding(top = 14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.Bottom) {
            Games(theme, st.gamesA, theme.blue.stripe, 92.sp)
            Games(theme, st.gamesB, theme.red.stripe, 92.sp)
        }
        Label("SETS", theme, modifier = Modifier.padding(top = 14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            B("${st.setsA}", 48.sp, theme.cInkSoft)
            B("${st.setsB}", 48.sp, theme.cInkSoft)
        }
        Spacer(Modifier.weight(1f))
        if (st.badge.isNotEmpty()) Badge(theme, st.badge)
        Spacer(Modifier.height(8.dp))
        extra()
    }
}

/** Portrait: the 96 dp strip between the stacked halves. */
@Composable
private fun StripTall(theme: BoardTheme, st: BoardState, extra: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().height(96.dp).background(theme.centerBg)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 16.dp)
                .semantics { contentDescription = "Set ${st.setNumber}. Games ${st.gamesA} to ${st.gamesB}. Sets ${st.setsA} to ${st.setsB}" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Label("SET ${st.setNumber}", theme, 15.sp, Modifier.vertical())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(tr("GAMES", "JUEGOS"), theme)
                Games(theme, st.gamesA, theme.blue.stripe, 72.sp)
                Games(theme, st.gamesB, theme.red.stripe, 72.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("SETS", theme)
                B("${st.setsA}", 42.sp, theme.cInkSoft)
                B("${st.setsB}", 42.sp, theme.cInkSoft)
            }
            extra()
        }
        if (st.badge.isNotEmpty()) Badge(theme, st.badge, Modifier.align(Alignment.TopCenter).offset(y = (-15).dp))
    }
}

/** Deuce, tiebreak, break point… in the serve colour, so it stands out from the numbers. */
@Composable
private fun Badge(theme: BoardTheme, text: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(theme.serveBg).padding(horizontal = 10.dp, vertical = 4.dp)) {
        // Long badges ("MATCH TIEBREAK", "BOLA DE BREAK", custom team names) shrink to fit the 150dp strip.
        B(text, if (text.length > 11) 12.sp else 16.sp, theme.serveInk, spacing = if (text.length > 11) 0.sp else 1.sp)
    }
}

/** Text turned to read bottom to top, like the design's vertical "SET n". */
private fun Modifier.vertical() = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, minHeight = 0, maxWidth = c.maxHeight, maxHeight = c.maxWidth))
    layout(p.height, p.width) { p.placeWithLayer(-(p.width - p.height) / 2, (p.width - p.height) / 2) { rotationZ = -90f } }
}

/** A small round button for the strip, e.g. the microphone. */
@Composable
fun StripChip(theme: BoardTheme, text: String, dot: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.height(34.dp).clip(CircleShape).background(theme.bg).border(1.dp, theme.muted.copy(alpha = .5f), CircleShape).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        B(text, 15.sp, theme.cInk, spacing = 1.sp)
    }
}

// ---- Auto: Sunlight in bright light, Midnight otherwise ----

/** The light-sensor rule: above about 10,000 lux Sunlight, below about 5,000 Midnight, and in between no change. */
object LightAuto {
    const val BRIGHT_LUX = 10_000f
    const val DIM_LUX = 5_000f
    const val HOLD_MS = 3_000L

    fun want(current: ScoreTheme, lux: Float?): ScoreTheme = when {
        lux == null -> current
        lux > BRIGHT_LUX -> ScoreTheme.SUNLIGHT
        lux < DIM_LUX -> ScoreTheme.MIDNIGHT
        else -> current
    }

    /** The theme Auto last chose; kept while the app runs so screens agree. */
    var current by mutableStateOf(ScoreTheme.MIDNIGHT)
}

/**
 * The theme to draw: the saved one, or with Auto on the light sensor's pick (switching only after the light has
 * stayed past a level for about 3 seconds). Phones without a light sensor keep the saved theme.
 */
@Composable
fun rememberScoreTheme(saved: ScoreTheme, auto: Boolean): ScoreTheme {
    if (!auto) return saved
    val ctx = LocalContext.current
    val sm = remember { ctx.getSystemService(android.hardware.SensorManager::class.java) }
    val sensor = remember { sm?.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT) }
    if (sensor == null) return saved
    var lux by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(sensor) {
        val l = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) { lux = e.values.firstOrNull() }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        sm!!.registerListener(l, sensor, android.hardware.SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { sm.unregisterListener(l) }
    }
    val want = LightAuto.want(LightAuto.current, lux)
    LaunchedEffect(want) {
        if (want != LightAuto.current) { delay(LightAuto.HOLD_MS); LightAuto.current = want }
    }
    return LightAuto.current
}

/** The picker's names and "best for" lines. */
fun ScoreTheme.label() = when (this) {
    ScoreTheme.MIDNIGHT -> "MIDNIGHT"
    ScoreTheme.SUNLIGHT -> "SUNLIGHT"
    ScoreTheme.CLASH -> "CLASH"
    ScoreTheme.ARCADE -> "ARCADE"
    ScoreTheme.COURT -> "COURT"
}

fun ScoreTheme.why() = when (this) {
    ScoreTheme.MIDNIGHT -> tr(
        "White on black, the serving team boxed in volt yellow. The most readable from far away, indoors or under lights. Recommended default.",
        "Blanco sobre negro, el equipo al saque enmarcado en amarillo. Lo más legible de lejos, en interior o con focos. Recomendado.",
    )
    ScoreTheme.SUNLIGHT -> tr(
        "Black on white. Dark screens wash out in direct sun, so this is the one for outdoor courts at midday.",
        "Negro sobre blanco. Las pantallas oscuras no se ven a pleno sol: este es para pistas al aire libre a mediodía.",
    )
    ScoreTheme.CLASH -> tr(
        "Solid blue and orange halves with white numbers. Instantly tells you which side is which. Blue and orange also work for colour blindness.",
        "Mitades azul y naranja con números blancos. Se ve al instante qué lado es cuál. El azul y el naranja también sirven con daltonismo.",
    )
    ScoreTheme.COURT -> tr(
        "The first app's scoreboard: court green, yellow and sky blue, with games, sets and past sets in the middle.",
        "El marcador de la primera app: verde pista, amarillo y azul cielo, con juegos, sets y sets anteriores en el centro.",
    )
    ScoreTheme.ARCADE -> tr(
        "Classic stadium LED look: digits in team colour on black. Fun and still high contrast.",
        "Estilo marcador LED de estadio: números del color de cada equipo sobre negro. Divertido y con mucho contraste.",
    )
}

/** Draws [content] designed at [w] x [h] scaled to fit the space it is given (for thumbnails and previews). */
@Composable
fun Scaled(w: Dp, h: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.TopStart) {
        val k = minOf(maxWidth / w, maxHeight / h)
        Box(Modifier.layout { m, c ->
            val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w.roundToPx(), h.roundToPx()))
            layout((p.width * k).toInt(), (p.height * k).toInt()) {
                p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
            }
        }) { content() }
    }
}
