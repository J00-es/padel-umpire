package app.padelumpire.wear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.Stable
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.Moment
import app.padelumpire.watch.ShotClassifier
import app.padelumpire.watch.ShotType
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watch.WatchScore
import app.padelumpire.watch.moment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object W {
    val Bg = Color(0xFF0B0A16)
    val Blue = Color(0xFF2F8BFF)
    val BlueLight = Color(0xFF8FC0FF)
    val BlueDeep = Color(0xFF132A66)
    val Red = Color(0xFFFF3550)
    val RedLight = Color(0xFFFF8A9A)
    val RedDeep = Color(0xFF5A0F22)
    /** The ball: who serves, moments, undo. */
    val Ball = Color(0xFFE6FF1A)
    val BallInk = Color(0xFF14130A)
    val Volt = Color(0xFF7BE33D)
    val VoltInk = Color(0xFF0E2A05)
    val Muted = Color(0xFFB9B2DA)
    val Chip = Color(0xFF221E3D)
}


/** The score's colours. The same themes as the phone app, so the wrist matches the board. */
data class Pal(
    val a: Color, val b: Color, val nameA: Color, val nameB: Color, val ptsA: Color, val ptsB: Color,
    val ink: Color, val ball: Color, val ballInk: Color, val strip: Color, val muted: Color,
)

private fun c(v: Long) = Color(0xFF000000 or v)

val PALETTES: Map<String, Pal> = mapOf(
    "pop" to Pal(c(0x132A66), c(0x5A0F22), c(0x8FC0FF), c(0xFF8A9A), Color.White, Color.White, Color.White, c(0xE6FF1A), c(0x14130A), Color.Black, c(0xB9B2DA)),
    "court" to Pal(c(0x0B3D2E), c(0x0F4A39), c(0xE4F44A), c(0x8FD8FF), c(0xE4F44A), c(0x8FD8FF), c(0xF2F7F4), c(0xE4F44A), c(0x0B3D2E), c(0x072A20), c(0xB9D3C8)),
    "midnight" to Pal(c(0x111111), c(0x1C1C1C), c(0x6FA8FF), c(0xFFA04D), Color.White, Color.White, c(0xE6E6E6), c(0xD4FF00), Color.Black, Color.Black, c(0xA8A8A8)),
    "sunlight" to Pal(c(0xE6ECFF), c(0xFFEDE3), c(0x0038CC), c(0xB84300), Color.Black, Color.Black, c(0x1A1A1A), Color.Black, Color.White, c(0xE4E7EC), c(0x555555)),
    "clash" to Pal(c(0x1452E6), c(0xD9480F), Color.White, Color.White, Color.White, Color.White, Color.White, Color.White, c(0x0B0A16), c(0x0B0A16), c(0xC9CCE0)),
    "arcade" to Pal(c(0x0C0C0C), c(0x161616), c(0x00C8FF), c(0xFFB000), c(0x00C8FF), c(0xFFB000), c(0xD8D8D8), Color.White, Color.Black, c(0x050505), c(0x8A8A8A)),
)
val PALETTE_NAMES = listOf("phone" to ("Match the phone" to "Igual que el móvil"), "pop" to ("PadelPop" to "PadelPop"), "court" to ("Court" to "Pista"),
    "midnight" to ("Midnight" to "Medianoche"), "sunlight" to ("Sunlight" to "Sol"), "clash" to ("Clash" to "Duelo"), "arcade" to ("Arcade" to "Arcade"))

/** The colours in use now (set by WatchApp from the watch's choice or the phone's theme). */
object P {
    var cur by mutableStateOf(PALETTES.getValue("pop"))
    val a get() = cur.a; val b get() = cur.b; val nameA get() = cur.nameA; val nameB get() = cur.nameB
    val ptsA get() = cur.ptsA; val ptsB get() = cur.ptsB; val ink get() = cur.ink
    val ball get() = cur.ball; val ballInk get() = cur.ballInk; val strip get() = cur.strip; val muted get() = cur.muted
}

val Barlow = FontFamily(Font(R.font.barlow_condensed_extrabold, FontWeight.ExtraBold))

@Composable
fun T(text: String, size: TextUnit, color: Color = Color.White, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) =
    Text(text, modifier, color = color, fontSize = size, fontFamily = Barlow, fontWeight = FontWeight.ExtraBold, textAlign = align,
        maxLines = 1, overflow = TextOverflow.Ellipsis)

private enum class Page { MAIN, SERVER, SERVER_PLAYER, EDIT, VOICE, LANG, MATCH, STATS, TEACH, THIS_MATCH, THEME }

/** How the score looks on the watch. Chosen on the watch and kept there. */
enum class Look { SIDE, CLASSIC, PIZZA, BIG }

typealias Tr = (String, String) -> String

@Composable
fun WatchApp(
    ambient: Boolean,
    tracking: Boolean,
    onTracking: (Boolean) -> Unit,
    onCommand: (String) -> Unit,
    stats: (String) -> MatchMotion?,
    teachCounts: () -> Map<ShotType, Int>,
    onTeach: (ShotType?) -> Unit,
    onForget: (ShotType?) -> Unit,
) {
    val score by PhoneLink.score.collectAsState()
    LaunchedEffect(ambient) {
        while (!ambient) {
            delay(18000)
            PhoneLink.refreshLink()
        }
    }
    val status by PhoneLink.status.collectAsState()
    val motion by Motion.state.collectAsState()
    var page by remember { mutableStateOf(Page.MAIN) }
    var track by remember { mutableStateOf(tracking) }
    val prefs = LocalContext.current.getSharedPreferences("watch", android.content.Context.MODE_PRIVATE)
    // Side by side (like the court seen from the side) is the default; older picks are kept under "look", so "layout" starts fresh.
    var look by remember { mutableStateOf(runCatching { Look.valueOf(prefs.getString("layout", null) ?: "SIDE") }.getOrDefault(Look.SIDE)) }
    var colours by remember { mutableStateOf(prefs.getString("colours", null) ?: "phone") }
    val phoneTheme = score?.theme?.let { if (it == "aerial") "court" else it }
    P.cur = PALETTES[if (colours == "phone") phoneTheme ?: "pop" else colours] ?: PALETTES.getValue("pop")
    val lang = score?.lang ?: "en"
    Lang.cur = lang
    val tr: Tr = Lang.tr(lang)
    val home = { page = Page.MAIN }
    BackHandler(page != Page.MAIN) { page = if (page == Page.LANG) Page.VOICE else if (page == Page.TEACH || page == Page.THIS_MATCH) Page.STATS else Page.MAIN }

    MaterialTheme {
        Box(Modifier.fillMaxSize().background(if (ambient) Color.Black else W.Bg)) {
            if (ambient) {
                if (score?.stage.orEmpty() in listOf("", "score")) AmbientScore(score)
                else T("PadelPop", 14.sp, Color.Gray, Modifier.align(Alignment.Center))
                return@Box
            }
            val s = score
            when (page) {
                Page.SERVER -> if (s != null) ServerScreen(s, tr) { onCommand(it); home() } else home()
                Page.SERVER_PLAYER -> if (s != null && s.server != null && !s.askServe && s.winner == null)
                    ServerPlayerScreen(s, tr, onCommand, home) else home()
                Page.EDIT -> if (s != null) EditScreen(s, tr, onCommand, home) else home()
                Page.VOICE -> VoiceScreen(s, tr, onCommand, onLanguage = { page = Page.LANG }, onBack = home)
                Page.LANG -> LanguageScreen(s, tr) { code -> onCommand(WatchProtocol.lang(code)); page = Page.VOICE }
                Page.MATCH -> MatchScreen(s, tr, onCommand, home)
                Page.STATS -> StatsMenu(tr, track, motion,
                    onTracking = { track = it; onTracking(it) },
                    onThisMatch = { page = Page.THIS_MATCH }, onTeach = { page = Page.TEACH }, onBack = home)
                Page.TEACH -> TeachScreen(tr, motion, teachCounts, onTeach, onForget) { onTeach(null); page = Page.STATS }
                Page.THIS_MATCH -> StatsScreen(tr, s?.let { stats(it.matchId) }, lang) { page = Page.STATS }
                Page.THEME -> ThemeScreen(tr, look, colours,
                    onLook = { look = it; prefs.edit().putString("layout", it.name).apply() },
                    onColours = { colours = it; prefs.edit().putString("colours", it).apply() }, onBack = home)
                Page.MAIN -> {
                    val pager = rememberPagerState { 2 }
                    val scope = rememberCoroutineScope()
                    VerticalPager(pager, Modifier.fillMaxSize()) { p ->
                        if (p == 0) {
                            if (s != null && s.stage.isNotEmpty() && s.stage != "score")
                                CompanionPanel(s, status, tr, onCommand)
                            else if (s != null && s.askServe) ServeFirstScreen(s, tr, onCommand, side = look == Look.SIDE)
                            else ScoreScreen(s, status, motion, tr, onCommand, look, onServerPlayer = { page = Page.SERVER_PLAYER })
                        } else ControlsScreen(tr) { item ->
                            when (item) {
                                Ctl.UNDO -> { onCommand(WatchProtocol.UNDO); scope.launch { pager.animateScrollToPage(0) } }
                                Ctl.READ -> { onCommand(WatchProtocol.READ); scope.launch { pager.animateScrollToPage(0) } }
                                Ctl.SERVER -> page = Page.SERVER
                                Ctl.EDIT -> page = Page.EDIT
                                Ctl.VOICE -> page = Page.VOICE
                                Ctl.MATCH -> page = Page.MATCH
                                Ctl.STATS -> page = Page.STATS
                                Ctl.THEME -> page = Page.THEME
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Small pieces ----------

/** A line icon from an SVG path on a 24 × 24 grid. */
@Composable
fun Icon(d: String, color: Color, size: Int = 20) {
    val v = remember(d, color) {
        ImageVector.Builder(defaultWidth = size.dp, defaultHeight = size.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(PathParser().parsePathString(d).toNodes(), fill = null, stroke = SolidColor(color), strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }
    Image(rememberVectorPainter(v), contentDescription = null, modifier = Modifier.size(size.dp))
}

/** Render the explicitly chosen country next to a player; team titles and commands stay unchanged. */
private fun countryFlag(code: String): String {
    val cc = code.uppercase(java.util.Locale.ROOT)
    if (!cc.matches(Regex("[A-Z]{2}"))) return ""
    return cc.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}
private fun flaggedName(name: String, country: String): String {
    val flag = countryFlag(country)
    return if (name.isBlank() || flag.isBlank()) name else "$flag $name"
}

/** Who serves and from where: "KIM SERVES · RIGHT" on the ball colour. */
@Composable
fun ServePill(s: WatchScore, tr: Tr, prefix: String = "") {
    val side = when (s.side) { "LEFT" -> tr("LEFT", "IZQUIERDA"); "RIGHT" -> tr("RIGHT", "DERECHA"); else -> null }
    val who = flaggedName(s.serverName, s.serverCountry).ifBlank { if (s.server == "us") s.teamA else s.teamB }
    val text = prefix + who + " " + tr("SERVES", "SACA") + (side?.let { " · $it" } ?: "")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(W.Ball).padding(start = 3.dp, end = 7.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(W.BallInk))
        Spacer(Modifier.width(4.dp))
        T(text, 10.sp, W.BallInk)
    }
}

/** The serving team's half of the court seen from behind: the box the serve goes from is lit. */
@Composable
fun MiniCourt(box: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.border(1.5.dp, W.Ball, RoundedCornerShape(2.dp)).padding(1.5.dp)) {
            Box(Modifier.size(7.dp, 11.dp).background(if (box == "L") W.Ball else W.Ball.copy(alpha = 0.18f)))
            Spacer(Modifier.width(1.5.dp))
            Box(Modifier.size(7.dp, 11.dp).background(if (box == "R") W.Ball else W.Ball.copy(alpha = 0.18f)))
        }
        T(box ?: "", 8.sp, W.Ball)
    }
}

@Composable
private fun MenuChip(label: String, sub: String? = null, color: Color = W.Chip, ink: Color = Color.White, onClick: () -> Unit) =
    Chip(
        onClick = onClick, modifier = Modifier.fillMaxWidth(),
        label = { Text(label, color = ink, fontFamily = Barlow, fontSize = 15.sp, maxLines = 1) },
        secondaryLabel = sub?.let { { Text(it, color = ink.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 2) } },
        colors = ChipDefaults.chipColors(backgroundColor = color),
    )

@Composable
private fun ListScreen(title: String, content: androidx.wear.compose.foundation.lazy.ScalingLazyListScope.() -> Unit) {
    val list = rememberScalingLazyListState()
    Box(Modifier.fillMaxSize()) {
        ScalingLazyColumn(Modifier.fillMaxSize().testTag("list"), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { T(title, 16.sp, W.Ball) }
            content()
        }
        TimeText()
    }
}

// ---------- The score ----------

/** The score: Blue on top, Red below. Tap a half to score, hold anywhere to undo. The ball pill says who serves and from where. */
@Composable
fun ScoreScreen(score: WatchScore?, status: PhoneLink.Status, motion: MotionView, tr: Tr, onCommand: (String) -> Unit, look: Look = Look.SIDE, onServerPlayer: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    if (score == null) {
        // Before a match, the website's drifting stars sit behind the message (never behind the score).
        Box(Modifier.fillMaxSize()) {
            Starfield(Modifier.fillMaxSize().testTag("stars"))
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                T("PADELPOP", 22.sp, P.ball)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (status == PhoneLink.Status.NO_PHONE) tr("Phone not connected. Keep it near and open PadelPop.", "Móvil no conectado. Tenlo cerca y abre PadelPop.")
                    else tr("Open PadelPop on your phone and start a match.", "Abre PadelPop en el móvil y empieza un partido."),
                    color = P.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    var prev by remember { mutableStateOf<WatchScore?>(null) }
    var flash by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var undone by remember { mutableStateOf(false) }
    LaunchedEffect(score) {
        val before = prev
        prev = score
        val m = moment(before, score)
        if (before == null || (m != Moment.GAME && m != Moment.SET)) { flash = null; return@LaunchedEffect }
        val blueWon = if (m == Moment.SET) score.setsA > before.setsA else score.gamesA > before.gamesA || (score.gamesA == 0 && score.gamesB == 0 && score.setsA > before.setsA)
        flash = ((if (m == Moment.SET) "SET" else tr("GAME", "JUEGO")) + "|" + (if (blueWon) score.teamA else score.teamB)) to blueWon
        delay(1600)
        flash = null
    }
    LaunchedEffect(undone) { if (undone) { delay(1200); undone = false } }

    val over = score.winner != null
    val currentPlayers = if (score.server == "us") score.playersA else score.playersB
    val editPlayer = onServerPlayer?.takeIf { !over && currentPlayers.any(String::isNotBlank) }
    val switchTeam: () -> Unit = {
        if (!over && score.server != null)
            onCommand(if (score.server == "us") WatchProtocol.SERVE_THEM else WatchProtocol.SERVE_US)
    }
    Box(
        Modifier.fillMaxSize().testTag("score").semantics {
            contentDescription = "${score.teamA} ${score.nameA} ${score.pointsA}, ${score.teamB} ${score.nameB} ${score.pointsB}"
            onClick(tr("Point ${score.teamA}", "Punto ${score.teamA}")) { onCommand(WatchProtocol.POINT_US); true }
            onLongClick(tr("Undo", "Deshacer")) { onCommand(WatchProtocol.UNDO); true }
        }.pointerInput(over, look, score.nearTeam) {
            detectTapGestures(
                onTap = { o ->
                    if (!over) {
                        Buzz.tick(ctx)
                        val blue = if (look == Look.SIDE) o.x < size.width / 2 else score.uprightTeamAt(o.y >= size.height / 2) == "us"
                        onCommand(if (blue) WatchProtocol.POINT_US else WatchProtocol.POINT_THEM)
                    }
                },
                onLongPress = { Buzz.undo(ctx); undone = true; onCommand(WatchProtocol.UNDO) },
            )
        },
    ) {
        if (over) WinnerScreen(score, tr, onCommand)
        else {
            when (look) {
                Look.SIDE -> SideFace(score, tr, editPlayer, switchTeam)
                Look.PIZZA -> PizzaFace(score, tr, editPlayer, switchTeam)
                Look.BIG -> BigFace(score, tr, editPlayer, switchTeam)
                Look.CLASSIC -> Column(Modifier.fillMaxSize()) {
                    Half(score, us = !score.nearIsUs, tr, Modifier.weight(1f), editPlayer, switchTeam, top = true)
                    Strip(score, tr)
                    Half(score, us = score.nearIsUs, tr, Modifier.weight(1f), editPlayer, switchTeam, top = false)
                }
            }
            if (score.rallies == 0) {
                Box(Modifier.fillMaxSize().padding(bottom = 14.dp), contentAlignment = Alignment.BottomCenter) {
                    T(tr("TAP A HALF TO SCORE", "TOCA UNA MITAD PARA PUNTUAR"), 9.sp, P.ball,
                        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            if (motion.running && motion.shots > 0) {
                T("${motion.shots}", 11.sp, P.ball, Modifier.align(Alignment.CenterEnd).padding(end = 10.dp))
            }
        }
        flash?.let { (text, blue) ->
            val (what, who) = text.split("|")
            Column(
                Modifier.fillMaxSize().background(if (blue) P.a else P.b).testTag("flash"),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                T(what, 15.sp, if (blue) P.nameA else P.nameB)
                T(who, 38.sp, P.ink, modifier = Modifier.padding(horizontal = 16.dp))
                T(if (what == "SET") "${score.setsA}–${score.setsB}" else "${score.gamesA}–${score.gamesB}", 20.sp, P.ink)
                Spacer(Modifier.height(6.dp))
                if (score.server != null) ServePill(score, tr, tr("NEXT: ", "AHORA: "))
            }
        }
        if (status == PhoneLink.Status.NO_APP || status == PhoneLink.Status.NO_PHONE) {
            // Taps can't score now: say why, over the last score the phone sent, instead of a score that seems frozen.
            Box(Modifier.fillMaxSize().testTag("offline").background(Color.Black.copy(alpha = 0.78f)).padding(22.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(if (status == PhoneLink.Status.NO_APP) tr("PHONE APP CLOSED", "APP DEL MÓVIL CERRADA") else tr("NO PHONE", "SIN MÓVIL"), 15.sp, P.ball)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (status == PhoneLink.Status.NO_APP) tr("Open PadelPop on your phone to score from the watch.", "Abre PadelPop en el móvil para puntuar desde el reloj.")
                        else tr("Phone not connected. Keep it near and open PadelPop.", "Móvil no conectado. Tenlo cerca y abre PadelPop."),
                        color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (undone) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(W.Bg).padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    T(tr("UNDONE", "DESHECHO"), 20.sp, P.ball)
                    T("${score.pointsA}–${score.pointsB}", 15.sp)
                }
            }
        }
    }
}

@Composable
private fun Half(s: WatchScore, us: Boolean, tr: Tr, modifier: Modifier, editPlayer: (() -> Unit)?, switchTeam: () -> Unit, top: Boolean) {
    val serving = s.server == (if (us) "us" else "them")
    val names = teamLine(s, us)
    Box(modifier.fillMaxWidth().background(if (us) P.a else P.b), contentAlignment = if (top) Alignment.BottomCenter else Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = if (top) 0.dp else 2.dp, bottom = if (top) 2.dp else 0.dp)) {
            val tint = if (us) P.nameA else P.nameB
            if (top && serving) WatchServeControls(s, tr, editPlayer, switchTeam, compact = true)
            if (!top) {
                T(names, 10.sp, tint, Modifier.width(120.dp))
                if (playerLine(s, us).isNotBlank()) T(playerLine(s, us), 8.sp, tint, Modifier.width(120.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(if (us) s.pointsA else s.pointsB, 37.sp, if (us) P.ptsA else P.ptsB)
            }
            if (top) {
                T(names, 10.sp, tint, Modifier.width(120.dp))
                if (playerLine(s, us).isNotBlank()) T(playerLine(s, us), 8.sp, tint, Modifier.width(120.dp))
            }
            if (!top && serving) WatchServeControls(s, tr, editPlayer, switchTeam, compact = true)
        }
    }
}

@Composable
private fun Strip(s: WatchScore, tr: Tr) {
    Row(
        Modifier.fillMaxWidth().background(P.strip).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        T("${s.gamesA}–${s.gamesB}", 13.sp, P.ink)
        T("   " + s.badge.ifBlank { tr("SET", "SET") + " ${s.setNumber}" } + "   ", 10.sp, if (s.badge.isBlank()) P.muted else P.ball)
        T("${s.setsA}–${s.setsB}", 13.sp, P.muted)
    }
}

/** The match is over: who won, the sets, and what next. Hold still undoes the last point. */
@Composable
private fun WinnerScreen(s: WatchScore, tr: Tr, onCommand: (String) -> Unit) {
    val blue = s.winner == "us"
    Column(
        Modifier.fillMaxSize().background(if (blue) P.a else P.b).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon("M8 4h8v5a4 4 0 0 1-8 0zM8 6H5a2 2 0 0 0 3 4M16 6h3a2 2 0 0 1-3 4M12 13v4M9 20h6", P.ball, 20)
        T((if (blue) s.teamA else s.teamB) + " " + tr("WINS", "GANA"), 26.sp, P.ink)
        T(if (blue) s.nameA else s.nameB, 10.sp, if (blue) P.nameA else P.nameB)
        T(s.sets.replace(" ", " · "), 14.sp, P.ink)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PillButton(tr("NEW MATCH", "NUEVO"), W.Volt, W.VoltInk) { onCommand(WatchProtocol.NEW_MATCH) }
            PillButton(tr("+1 SET", "+1 SET"), W.Chip, Color.White) { onCommand(WatchProtocol.ONE_MORE_SET) }
        }
    }
}

@Composable
private fun PillButton(text: String, bg: Color, ink: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, 13.sp, ink) }
}

/** Always-on display: the score in white on black, nothing to tap. */
@Composable
private fun AmbientScore(s: WatchScore?) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (s == null) { T("PADELPOP", 18.sp, Color.Gray); return }
        val topUs = !s.nearIsUs
        T(teamLine(s, topUs), 10.sp, Color.Gray, Modifier.width(140.dp))
        if (playerLine(s, topUs).isNotBlank()) T(playerLine(s, topUs), 8.sp, Color.Gray, Modifier.width(140.dp))
        T((if (topUs) s.pointsA else s.pointsB) + (if (s.server == (if (topUs) "us" else "them")) " • ${s.box ?: ""}" else ""), 36.sp, Color.White)
        T("${s.gamesA}-${s.gamesB}   ${s.setsA}-${s.setsB}", 13.sp, Color.Gray)
        val bottomUs = s.nearIsUs
        T((if (bottomUs) s.pointsA else s.pointsB) + (if (s.server == (if (bottomUs) "us" else "them")) " • ${s.box ?: ""}" else ""), 36.sp, Color.White)
        T(teamLine(s, bottomUs), 10.sp, Color.Gray, Modifier.width(140.dp))
        if (playerLine(s, bottomUs).isNotBlank()) T(playerLine(s, bottomUs), 8.sp, Color.Gray, Modifier.width(140.dp))
    }
}


/** Team names and player names are always separate. Older phones sent BLUE/RED without TEAM. */
fun teamLine(s: WatchScore, us: Boolean): String {
    val raw = (if (us) s.teamA else s.teamB).trim().uppercase()
    val legacy = raw.isBlank() || raw in setOf("BLUE", "RED", "AZULES", "ROJOS", "TEAM A", "TEAM B")
    if (!legacy) return raw
    return when (s.lang.lowercase()) {
        "es" -> if (us) "EQUIPO AZUL" else "EQUIPO ROJO"
        "ca" -> if (us) "EQUIP BLAU" else "EQUIP VERMELL"
        else -> if (us) "TEAM BLUE" else "TEAM RED"
    }
}

private fun playerNames(s: WatchScore, us: Boolean): List<String> {
    val roster = (if (us) s.playersA else s.playersB).mapIndexed { i, name -> flaggedName(name, s.playerCountry(us, i)) }.filter(String::isNotBlank)
    if (roster.isNotEmpty()) return roster
    // Older phones already provided the joined names. Do not repeat a placeholder team name.
    val label = (if (us) s.nameA else s.nameB).trim()
    if (label.isBlank() || label.uppercase() in setOf(teamLine(s, us), "TEAM A", "TEAM B", "TEAM BLUE", "TEAM RED", "BLUE", "RED", "AZULES", "ROJOS", "EQUIPO A", "EQUIPO B", s.teamA.uppercase(), s.teamB.uppercase())) return emptyList()
    return label.split(" · ").filter(String::isNotBlank)
}
private fun playerLine(s: WatchScore, us: Boolean): String = playerNames(s, us).joinToString(" · ")

/** Separate name and service-box controls: child taps are consumed, never counted by the score's tap region. */
@Composable
private fun WatchServeControls(s: WatchScore, tr: Tr, editPlayer: (() -> Unit)?, switchTeam: () -> Unit, compact: Boolean = false) {
    val side = when (s.side) {
        "LEFT" -> if (Lang.cur == "ca") "ESQ." else tr("LEFT", "IZQ.")
        "RIGHT" -> tr("RIGHT", "DER.")
        else -> ""
    }
    val label = side.ifBlank { tr("SERVE", "SAQUE") }
    val name = s.serverName.trim().takeIf { it.isNotBlank() && it !in setOf(s.teamA, s.teamB, "BLUE", "RED", "TEAM BLUE", "TEAM RED") }
    val nameInk = Modifier.clip(RoundedCornerShape(50)).background(P.ball)
        .then(if (editPlayer != null) Modifier.clickable(onClick = editPlayer).testTag("server-name") else Modifier)
        .padding(horizontal = 5.dp, vertical = 2.dp)
    val direction = Modifier.clip(RoundedCornerShape(50)).border(1.dp, P.ball, RoundedCornerShape(50))
        .clickable(onClick = switchTeam).testTag("serve-direction").padding(horizontal = 5.dp, vertical = 2.dp)
    @Composable fun Direction() {
        Row(direction, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(P.ball))
            Spacer(Modifier.width(3.dp))
            T(label, 9.sp, P.ball)
        }
    }
    @Composable fun Name() {
        if (name != null || editPlayer != null) T(name?.let { flaggedName(it, s.serverCountry) } ?: tr("SELECT", "ELEGIR"), 10.sp, P.ballInk, nameInk.widthIn(max = if (compact) 78.dp else 66.dp))
    }
    if (compact) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { Direction(); Name() }
    else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Direction(); Name() }
}

// ---------- Themes ----------

/** Side by side: Blue on the left, Red on the right, as the court looks from the side. Tap a side to score.
 *  The server's side shows a ball, their name and the box they serve from. */
@Composable
private fun SideFace(s: WatchScore, tr: Tr, editPlayer: (() -> Unit)?, switchTeam: () -> Unit) {
    Box(Modifier.fillMaxSize().testTag("side")) {
        Row(Modifier.fillMaxSize()) {
            for (us in listOf(true, false)) {
                val serving = s.server == (if (us) "us" else "them")
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(if (us) P.a else P.b)
                        .padding(start = if (us) 14.dp else 2.dp, end = if (us) 2.dp else 14.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val tint = if (us) P.nameA else P.nameB
                    T(teamLine(s, us), 11.sp, tint, Modifier.widthIn(max = 80.dp))
                    val players = playerNames(s, us)
                    for (player in players.take(2)) T(player, 9.sp, tint, Modifier.widthIn(max = 80.dp))
                    T(if (us) s.pointsA else s.pointsB, 46.sp, if (us) P.ptsA else P.ptsB)
                    if (serving) {
                        WatchServeControls(s, tr, editPlayer, switchTeam)
                    } else Spacer(Modifier.height(34.dp))
                }
            }
        }
        Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(P.strip))
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 16.dp).clip(RoundedCornerShape(50)).background(P.strip).padding(horizontal = 7.dp, vertical = 1.dp),
        ) { T("${s.gamesA}–${s.gamesB}", 13.sp, P.ink) }
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).clip(RoundedCornerShape(50)).background(P.strip).padding(horizontal = 7.dp, vertical = 1.dp),
        ) { T(s.badge.ifBlank { tr("SET", "SET") + " ${s.setNumber} · ${s.setsA}–${s.setsB}" }, 10.sp, if (s.badge.isBlank()) P.muted else P.ball) }
    }
}

/** Pizza: the round screen in four slices. Blue on top, Red below; left and right are the two service boxes.
 *  The slice the serve comes from is lit in ball yellow. */
@Composable
private fun PizzaFace(s: WatchScore, tr: Tr, editPlayer: (() -> Unit)?, switchTeam: () -> Unit) {
    val lit = if (s.server == null || s.box == null) -1 else {
        val servingNear = (s.server == "us") == s.nearIsUs
        if (servingNear) 2 + (if (s.box == "L") 0 else 1) else (if (s.box == "L") 1 else 0)
    }
    val pulse by rememberInfiniteTransition(label = "lit").animateFloat(0.82f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(Modifier.fillMaxSize().testTag("pizza")) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width / 2
            val h = size.height / 2
            val topColor = if (s.nearIsUs) P.b else P.a
            val bottomColor = if (s.nearIsUs) P.a else P.b
            val base = listOf(topColor, topColor, bottomColor, bottomColor)
            for (i in 0..3) {
                val o = Offset(if (i % 2 == 0) 0f else w, if (i < 2) 0f else h)
                drawRect(if (i == lit) P.ball.copy(alpha = pulse) else base[i], o, Size(w, h))
            }
            val gap = 2.dp.toPx()
            drawRect(Color.Black, Offset(w - gap / 2, 0f), Size(gap, size.height))
            drawRect(Color.Black, Offset(0f, h - gap / 2), Size(size.width, gap))
        }
        // Points in the middle of each team's half, the side letters in the slices.
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                PizzaPoints(s, tr, lit, 0, us = !s.nearIsUs, editPlayer, switchTeam)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                PizzaPoints(s, tr, lit, 2, us = s.nearIsUs, editPlayer, switchTeam)
            }
        }
        Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).background(P.strip).padding(horizontal = 7.dp)) {
            T("${s.gamesA}–${s.gamesB} · " + s.badge.ifBlank { "${s.setsA}–${s.setsB}" }, 11.sp, if (s.badge.isBlank()) P.ink else P.ball)
        }
    }
}

@Composable
private fun PizzaPoints(s: WatchScore, tr: Tr, lit: Int, first: Int, us: Boolean, editPlayer: (() -> Unit)?, switchTeam: () -> Unit) {
    val mine = lit == first || lit == first + 1
    val tint = if (us) P.nameA else P.nameB
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.fillMaxSize()) {
        if (first == 2 && mine) WatchServeControls(s, tr, editPlayer, switchTeam, compact = true)
        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(if (mine) Color.Black.copy(alpha = 0.55f) else Color.Transparent).padding(horizontal = 8.dp)) {
            T(if (us) s.pointsA else s.pointsB, 33.sp, if (mine) Color.White else if (us) P.ptsA else P.ptsB)
        }
        T(teamLine(s, us), 10.sp, tint, Modifier.width(115.dp).clip(RoundedCornerShape(50)).background(if (mine) Color.Black.copy(alpha = 0.55f) else Color.Transparent))
        if (playerLine(s, us).isNotBlank()) T(playerLine(s, us), 8.sp, tint, Modifier.width(110.dp))
        if (first == 0 && mine) WatchServeControls(s, tr, editPlayer, switchTeam, compact = true)
    }
}

/** Big numbers: the points as large as the screen allows, a ball dot and the side on the server's half. */
@Composable
private fun BigFace(s: WatchScore, tr: Tr, editPlayer: (() -> Unit)?, switchTeam: () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("big")) {
        for ((index, us) in listOf(!s.nearIsUs, s.nearIsUs).withIndex()) {
            val serving = s.server == (if (us) "us" else "them")
            Box(Modifier.weight(1f).fillMaxWidth().background(if (us) P.a else P.b), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(teamLine(s, us), 10.sp, if (us) P.nameA else P.nameB, Modifier.width(115.dp))
                    if (playerLine(s, us).isNotBlank()) T(playerLine(s, us), 8.sp, if (us) P.nameA else P.nameB, Modifier.width(115.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(if (us) s.pointsA else s.pointsB, 48.sp, if (us) P.ptsA else P.ptsB)
                        if (serving) {
                            Spacer(Modifier.width(4.dp))
                            WatchServeControls(s, tr, editPlayer, switchTeam)
                        }
                    }
                }
            }
            if (index == 0) Box(Modifier.fillMaxWidth().background(P.strip), contentAlignment = Alignment.Center) {
                T("${s.gamesA}–${s.gamesB}   " + s.badge.ifBlank { "${s.setsA}–${s.setsB}" }, 12.sp, if (s.badge.isBlank()) P.muted else P.ball)
            }
        }
    }
}

@Composable
fun ThemeScreen(tr: Tr, now: Look, colours: String, onLook: (Look) -> Unit, onColours: (String) -> Unit, onBack: () -> Unit) {
    ListScreen(tr("LOOK", "ESTILO")) {
        item { T(tr("LAYOUT", "DISEÑO"), 11.sp, W.Muted) }
        listOf(
            Look.SIDE to (tr("Side by side", "Lado a lado") to tr("Blue left, Red right, like the court", "Azul a la izquierda, rojo a la derecha, como la pista")),
            Look.CLASSIC to (tr("Top and bottom", "Arriba y abajo") to tr("Halves, serve pill and mini court", "Mitades, saque y minipista")),
            Look.PIZZA to (tr("Pizza", "Pizza") to tr("Four slices: the serve's box lights up", "Cuatro porciones: se ilumina la del saque")),
            Look.BIG to (tr("Big numbers", "Números grandes") to tr("Just the points, huge", "Solo los puntos, enormes")),
        ).forEach { (l, t) ->
            item { MenuChip(t.first, t.second, color = if (l == now) W.Ball else W.Chip, ink = if (l == now) W.BallInk else Color.White) { onLook(l) } }
        }
        item { T(tr("COLOURS", "COLORES"), 11.sp, W.Muted) }
        PALETTE_NAMES.forEach { (key, name) ->
            item {
                val pal = PALETTES[key]
                Chip(
                    onClick = { onColours(key) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(name.first, name.second), color = if (key == colours) W.BallInk else Color.White, fontFamily = Barlow, fontSize = 15.sp, maxLines = 1) },
                    icon = pal?.let { p -> { Row { Box(Modifier.size(10.dp, 18.dp).background(p.a)); Box(Modifier.size(10.dp, 18.dp).background(p.b)); Box(Modifier.size(6.dp, 18.dp).background(p.ball)) } } },
                    colors = ChipDefaults.chipColors(backgroundColor = if (key == colours) W.Ball else W.Chip),
                )
            }
        }
        item { MenuChip(tr("Done", "Listo"), color = Color(0xFF2C5A17), onClick = onBack) }
    }
}

// ---------- Avatars ----------

@Composable
private fun rememberAvatars(list: List<String>): List<ImageBitmap?> = remember(list) {
    list.map { b64 ->
        runCatching {
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
}

@Composable
private fun Face(img: ImageBitmap?, name: String, size: Int, ring: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp).clip(CircleShape).background(W.Bg).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else T(name.take(1), (size / 2).sp)
    }
}

// ---------- Before the first point ----------

/** Who serves first, one tap per step: tap the team (its two players slide in), then the player. */
@Composable
fun ServeFirstScreen(s: WatchScore, tr: Tr, onCommand: (String) -> Unit, side: Boolean = true) {
    val ctx = LocalContext.current
    val avatars = rememberAvatars(s.avatars)
    var team by remember(s.matchId) { mutableStateOf<String?>(null) }
    val anim = rememberInfiniteTransition(label = "serve")
    val bob by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob")
    // Each step slides in when it opens.
    var shown by remember(team) { mutableStateOf(false) }
    LaunchedEffect(team) { shown = true }
    val enter by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, tween(320), label = "in")
    val t = team
    if (t != null) {
        val players = if (t == "us") s.playersA else s.playersB
        val off = if (t == "us") 0 else 2
        Column(
            Modifier.fillMaxSize().background(if (t == "us") P.a else P.b).testTag("players"),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T((if (t == "us") s.teamA else s.teamB) + " · " + tr("WHO SERVES?", "¿QUIÉN SACA?"), 11.sp, if (t == "us") P.nameA else P.nameB, Modifier.width(150.dp))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // Left player on the left, right player on the right, as they stand on court. The right one usually serves first.
                listOf(0 to "LEFT", 1 to "RIGHT").forEach { (idx, side) ->
                    val first = side == "RIGHT"
                    Column(
                        Modifier.graphicsLayer {
                            val k = enter
                            translationX = (if (idx == 0) -60f else 60f) * (1 - k); alpha = k
                            val sc = if (first) 1f + 0.06f * bob else 1f; scaleX = sc; scaleY = sc
                        }.clip(RoundedCornerShape(16.dp)).clickable { Buzz.tick(ctx); onCommand(WatchProtocol.first(t, side)) }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Face(avatars.getOrNull(off + idx), players.getOrElse(idx) { "" }, 54, if (first) P.ball else Color.White.copy(alpha = 0.4f))
                        T(flaggedName(players.getOrElse(idx) { "" }, s.playerCountry(t == "us", idx)), 15.sp, P.ink, modifier = Modifier.width(66.dp))
                        T(if (side == "RIGHT") tr("RIGHT", "DERECHA") else tr("LEFT", "IZQUIERDA"), 8.sp, if (first) P.ball else P.muted)
                    }
                }
            }
            T(tr("BACK", "ATRÁS"), 10.sp, P.muted, Modifier.padding(top = 2.dp).clickable { team = null }.padding(6.dp))
        }
        return
    }
    fun pick(x: String) {
        Buzz.tick(ctx)
        val p = if (x == "us") s.playersA else s.playersB
        if (p.size == 2 && p.all { it.isNotBlank() }) team = x
        else onCommand(if (x == "us") WatchProtocol.SERVE_US else WatchProtocol.SERVE_THEM)
    }
    @Composable fun Pair(us: Boolean) {
        val off = if (us) 0 else 2
        val p = if (us) s.playersA else s.playersB
        if (p.none { it.isNotBlank() }) return
        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp), modifier = Modifier.graphicsLayer {
            translationY = (if (us) -20f else 20f) * (1 - enter); alpha = enter
        }) {
            for (index in 0..1) {
                val name = p.getOrElse(index) { "" }
                if (name.isNotBlank()) Face(avatars.getOrNull(off + index), name, if (side) 30 else 24, if (us) W.Blue else P.nameB)
            }
        }
    }
    @Composable fun TeamLabels(us: Boolean) {
        val title = if (us) s.teamA else s.teamB
        T(title, if (side) 15.sp else 16.sp, P.ink, modifier = Modifier.width(if (side) 80.dp else 148.dp))
        val names = playerNames(s, us).take(2)
        if (side) names.forEach { T(it, 10.sp, if (us) P.nameA else P.nameB, Modifier.width(80.dp)) }
        else if (names.isNotEmpty()) T(names.joinToString(" · "), 10.sp, if (us) P.nameA else P.nameB, Modifier.width(150.dp))
    }
    Box(Modifier.fillMaxSize().testTag("serveFirst")) {
        if (side) Row(Modifier.fillMaxSize()) {
            for (us in listOf(true, false)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(if (us) P.a else P.b)
                        .clickable { pick(if (us) "us" else "them") }.padding(start = if (us) 12.dp else 2.dp, end = if (us) 2.dp else 12.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) { Pair(us); TeamLabels(us) }
            }
        } else Column(Modifier.fillMaxSize()) {
            for ((index, us) in listOf(!s.nearIsUs, s.nearIsUs).withIndex()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().background(if (us) P.a else P.b)
                        .clickable { pick(if (us) "us" else "them") }.padding(top = if (index == 0) 0.dp else 13.dp, bottom = if (index == 0) 13.dp else 0.dp),
                    verticalArrangement = if (index == 0) Arrangement.Bottom else Arrangement.Top, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (index == 0) { Pair(us); TeamLabels(us) } else { TeamLabels(us); Pair(us) }
                }
            }
        }
        Row(
            Modifier.align(if (side) Alignment.TopCenter else Alignment.Center).padding(top = if (side) 22.dp else 0.dp)
                .graphicsLayer { val sc = 1f + 0.05f * bob; scaleX = sc; scaleY = sc }
                .clip(RoundedCornerShape(50)).background(P.ball).padding(start = 4.dp, end = 9.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(P.ballInk))
            Spacer(Modifier.width(4.dp))
            T(tr("WHO SERVES FIRST?", "¿QUIÉN SACA PRIMERO?"), 11.sp, P.ballInk)
        }
    }
}

// ---------- Controls ----------

enum class Ctl { UNDO, SERVER, EDIT, READ, VOICE, MATCH, STATS, THEME }

private val CTL_ICON = mapOf(
    Ctl.UNDO to "M9 14 4 9l5-5M4 9h11a5 5 0 0 1 0 10h-3",
    Ctl.SERVER to "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16M5 8c4 1 6 4 6 8M19 16c-4-1-6-4-6-8",
    Ctl.EDIT to "M4 20h4L19 9l-4-4L4 16zM13 7l4 4",
    Ctl.READ to "M4 9h4l5-4v14l-5-4H4zM17 9a4 4 0 0 1 0 6",
    Ctl.VOICE to "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16M4 12h16M12 4c3 3 3 13 0 16M12 4c-3 3-3 13 0 16",
    Ctl.MATCH to "M5 21V4h11l-2 4 2 4H5",
    Ctl.STATS to "M5 20V11M12 20V4M19 20v-6",
    Ctl.THEME to "M12 3a9 9 0 1 0 0 18V3zM12 3v18",
)

/** Swipe up from the score: seven big buttons. */
@Composable
fun ControlsScreen(tr: Tr, onPick: (Ctl) -> Unit) {
    val ctx = LocalContext.current
    val label = mapOf(
        Ctl.UNDO to tr("UNDO", "DESHACER"), Ctl.SERVER to tr("SERVER", "SAQUE"), Ctl.EDIT to tr("EDIT", "EDITAR"),
        Ctl.READ to tr("READ", "LEER"), Ctl.VOICE to tr("VOICE", "VOZ"), Ctl.MATCH to tr("MATCH", "PARTIDO"), Ctl.STATS to tr("STATS", "DATOS"), Ctl.THEME to tr("LOOK", "ESTILO"),
    )
    @Composable fun Cell(c: Ctl) {
        val first = c == Ctl.UNDO
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(48.dp)) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(if (first) W.Ball else W.Chip)
                    .clickable { Buzz.tick(ctx); onPick(c) }.semantics { contentDescription = label.getValue(c) },
                contentAlignment = Alignment.Center,
            ) { Icon(CTL_ICON.getValue(c), if (first) W.BallInk else Color.White, 18) }
            T(label.getValue(c), 8.sp, Color(0xFFD8D3F0))
        }
    }
    Column(Modifier.fillMaxSize().testTag("controls"), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Cell(Ctl.UNDO); Cell(Ctl.SERVER) }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { Cell(Ctl.EDIT); Cell(Ctl.READ); Cell(Ctl.VOICE) }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { Cell(Ctl.MATCH); Cell(Ctl.STATS); Cell(Ctl.THEME) }
    }
}

/** Who serves now: tap the other team to give it the serve. */
@Composable
fun ServerScreen(s: WatchScore, tr: Tr, onCommand: (String) -> Unit) {
    @Composable fun Side(us: Boolean, top: Boolean, modifier: Modifier) {
        val serving = s.server == (if (us) "us" else "them")
        Column(
            modifier.fillMaxWidth().background(if (us) W.BlueDeep else W.RedDeep)
                .clickable { onCommand(if (us) WatchProtocol.SERVE_US else WatchProtocol.SERVE_THEM) }
                .padding(top = if (top) 0.dp else 14.dp, bottom = if (top) 14.dp else 0.dp),
            verticalArrangement = if (top) Arrangement.Bottom else Arrangement.Top, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (serving) T(tr("SERVING NOW", "SACA AHORA"), 9.sp, W.Ball,
                Modifier.border(1.5.dp, W.Ball, RoundedCornerShape(50)).padding(horizontal = 7.dp))
            T(if (us) s.teamA else s.teamB, 18.sp, modifier = Modifier.width(140.dp))
            if (playerLine(s, us).isNotBlank()) T(playerLine(s, us), 10.sp, if (us) W.BlueLight else W.RedLight, Modifier.width(150.dp))
            if (serving) ServePill(s, tr)
            else T(tr("TAP TO GIVE THE SERVE", "TOCA PARA DAR EL SAQUE"), 9.sp, if (us) W.BlueLight else W.RedLight)
        }
    }
    Box(Modifier.fillMaxSize().testTag("server")) {
        Column(Modifier.fillMaxSize()) { Side(!s.nearIsUs, true, Modifier.weight(1f)); Side(s.nearIsUs, false, Modifier.weight(1f)) }
        T(tr("WHO SERVES?", "¿QUIÉN SACA?"), 11.sp, W.Ball,
            Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).background(W.Bg).padding(horizontal = 9.dp, vertical = 1.dp))
    }
}

/** Pick a teammate by lineup position (not the service box); the phone remains the scoring authority. */
@Composable
fun ServerPlayerScreen(s: WatchScore, tr: Tr, onCommand: (String) -> Unit, onDone: () -> Unit) {
    val us = s.server == "us"
    val team = if (us) "us" else "them"
    val players = if (us) s.playersA else s.playersB
    ListScreen(tr("WHO SERVES?", "¿QUIÉN SACA?")) {
        item { T(teamLine(s, us), 13.sp, if (us) W.BlueLight else W.RedLight) }
        players.take(2).forEachIndexed { index, player ->
            if (player.isNotBlank()) {
                val side = if (index == 0) "LEFT" else "RIGHT"
                val selected = s.serverPlayerSide == side || (s.serverPlayerSide == null && s.serverName.equals(player, ignoreCase = true))
                item { MenuChip(flaggedName(player, s.playerCountry(us, index)), if (selected) tr("SERVING NOW", "SACA AHORA") else null,
                    color = if (selected) W.Ball else W.Chip, ink = if (selected) W.BallInk else Color.White) {
                    onCommand(WatchProtocol.serverPlayer(team, side)); onDone()
                } }
            }
        }
        item { MenuChip(tr("Cancel", "Cancelar"), onClick = onDone) }
    }
}

/** Edit the score: points, games or sets, ▲ and ▼ for each team. Every press changes the phone's score at once. */
@Composable
fun EditScreen(s: WatchScore, tr: Tr, onCommand: (String) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf("points") }
    val kinds = listOf("points" to tr("POINTS", "PUNTOS"), "games" to tr("GAMES", "JUEGOS"), "sets" to tr("SETS", "SETS"))
    @Composable fun Col(us: Boolean, modifier: Modifier) {
        val team = if (us) "us" else "them"
        val value = when (kind) { "games" -> (if (us) s.gamesA else s.gamesB).toString(); "sets" -> (if (us) s.setsA else s.setsB).toString(); else -> if (us) s.pointsA else s.pointsB }
        Column(
            modifier.fillMaxHeight().background(if (us) W.BlueDeep else W.RedDeep).padding(top = 34.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T(if (us) s.teamA else s.teamB, 9.sp, if (us) W.BlueLight else W.RedLight, Modifier.width(70.dp))
            Stepper("▲", tr("More", "Más")) { Buzz.tick(ctx); onCommand(WatchProtocol.edit(kind, team, 1)) }
            T(value, 30.sp)
            Stepper("▼", tr("Less", "Menos")) { Buzz.tick(ctx); onCommand(WatchProtocol.edit(kind, team, -1)) }
        }
    }
    Box(Modifier.fillMaxSize().testTag("edit")) {
        Row(Modifier.fillMaxSize()) { Col(true, Modifier.weight(1f)); Col(false, Modifier.weight(1f)) }
        Row(Modifier.align(Alignment.TopCenter).padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            kinds.forEach { (k, l) ->
                T(l, 10.sp, if (k == kind) W.BallInk else Color(0xFFB9B2DA),
                    Modifier.clip(RoundedCornerShape(50)).background(if (k == kind) W.Ball else Color.Black.copy(alpha = 0.35f))
                        .clickable { kind = k }.padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
        PillButton(tr("DONE", "LISTO"), W.Volt, W.VoltInk, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).height(26.dp), onDone)
    }
}

@Composable
private fun Stepper(text: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp, 28.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { T(text, 14.sp) }
}

/** The umpire's voice on the phone: on or off, language, louder or softer, read the score now. */
@Composable
fun VoiceScreen(s: WatchScore?, tr: Tr, onCommand: (String) -> Unit, onLanguage: () -> Unit, onBack: () -> Unit) {
    val on = s?.voiceOn ?: true
    val langName = WatchProtocol.LANGUAGES.firstOrNull { it.first == (s?.voiceLang ?: "EN") }?.second ?: "English"
    ListScreen(tr("VOICE", "VOZ")) {
        item {
            MenuChip(tr("Umpire voice", "Voz del árbitro"), if (on) tr("On", "Activada") + (s?.voiceName?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") else tr("Off", "Apagada"),
                color = if (on) W.Ball else W.Chip, ink = if (on) W.BallInk else Color.White) { onCommand(if (on) WatchProtocol.VOICE_OFF else WatchProtocol.VOICE_ON) }
        }
        item { MenuChip(tr("Language", "Idioma"), langName, onClick = onLanguage) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton(tr("SOFTER", "MÁS BAJO"), W.Chip, Color.White) { onCommand(WatchProtocol.SOFTER) }
                PillButton(tr("LOUDER", "MÁS ALTO"), W.Chip, Color.White) { onCommand(WatchProtocol.LOUDER) }
            }
        }
        item { MenuChip(tr("Read the score", "Leer el marcador"), tr("The phone says it now", "El móvil lo dice ahora")) { onCommand(WatchProtocol.READ) } }
        item { MenuChip(tr("Back", "Volver"), onClick = onBack) }
    }
}

@Composable
fun LanguageScreen(s: WatchScore?, tr: Tr, onPick: (String) -> Unit) {
    val now = s?.voiceLang ?: "EN"
    ListScreen(tr("LANGUAGE", "IDIOMA")) {
        WatchProtocol.LANGUAGES.forEach { (code, name) ->
            item {
                MenuChip(name, if (code == "CA" || code == "KO") tr("Short calls", "Frases cortas") else null,
                    color = if (code == now) W.Ball else W.Chip, ink = if (code == now) W.BallInk else Color.White) { onPick(code) }
            }
        }
    }
}

/** New match, one more set, end the match (tap twice to end). */
@Composable
fun MatchScreen(s: WatchScore?, tr: Tr, onCommand: (String) -> Unit, onBack: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(3000); sure = false } }
    ListScreen(tr("MATCH", "PARTIDO")) {
        item { MenuChip(tr("New match", "Nuevo partido"), tr("Same players · who serves?", "Mismos jugadores · ¿quién saca?"), color = Color(0xFF2C5A17)) { onCommand(WatchProtocol.NEW_MATCH); onBack() } }
        if (s?.askServe == true) item { MenuChip(tr("Start now", "Empezar ya"), tr("Without choosing who serves", "Sin elegir quién saca")) { onCommand(WatchProtocol.SKIP_SERVE); onBack() } }
        if (s?.winner != null) item { MenuChip(tr("One more set", "Un set más")) { onCommand(WatchProtocol.ONE_MORE_SET); onBack() } }
        if (s != null && s.winner == null) item {
            MenuChip(if (sure) tr("Tap again to end", "Toca otra vez para terminar") else tr("End match", "Terminar partido"),
                if (sure) null else tr("Tap twice", "Toca dos veces"), color = W.RedDeep) {
                if (sure) { onCommand(WatchProtocol.END_MATCH); onBack() } else sure = true
            }
        }
        item { MenuChip(tr("Back", "Volver"), onClick = onBack) }
    }
}

@Composable
fun StatsMenu(tr: Tr, tracking: Boolean, motion: MotionView, onTracking: (Boolean) -> Unit, onThisMatch: () -> Unit, onTeach: () -> Unit, onBack: () -> Unit) {
    ListScreen(tr("STATS", "DATOS")) {
        item {
            MenuChip(tr("This match", "Este partido"),
                if (motion.running) tr("${motion.shots} shots", "${motion.shots} golpes") + (if (motion.heart > 0) " · ♥ ${motion.heart}" else "") else null,
                onClick = onThisMatch)
        }
        item {
            MenuChip(tr("Shot counting", "Contar golpes"),
                if (tracking) tr("On · racket arm", "Activado · brazo de la pala") else tr("Off", "Desactivado"),
                color = if (tracking) W.Ball else W.Chip, ink = if (tracking) W.BallInk else Color.White) { onTracking(!tracking) }
        }
        item { MenuChip(tr("Teach me your shots", "Enséñame tus golpes"), tr("So the watch can name them", "Para que el reloj los reconozca"), onClick = onTeach) }
        item { MenuChip(tr("Back", "Volver"), onClick = onBack) }
    }
}

/** "Teach me": pick a shot, play several of them, and the watch learns what that shot feels like on your wrist. */
@Composable
fun TeachScreen(
    tr: (String, String) -> String,
    motion: MotionView,
    counts: () -> Map<ShotType, Int>,
    onTeach: (ShotType?) -> Unit,
    onForget: (ShotType?) -> Unit,
    onDone: () -> Unit,
) {
    val lang = Lang.cur
    var now by remember { mutableStateOf(counts()) }
    val teaching = motion.teaching
    LaunchedEffect(motion.taught) { now = counts() }
    if (teaching != null) {
        Column(
            Modifier.fillMaxSize().padding(20.dp).pointerInput(Unit) { detectTapGestures { onTeach(null); now = counts() } },
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T(teaching.label(lang).uppercase(), 22.sp, W.Volt)
            T("${motion.taught}", 48.sp)
            Text(
                tr("Play this shot, at least ${ShotClassifier.MIN_PER_TYPE} times. Tap when done.", "Haz este golpe, al menos ${ShotClassifier.MIN_PER_TYPE} veces. Toca al terminar."),
                color = W.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            )
        }
        return
    }
    val ready = now.count { it.value >= ShotClassifier.MIN_PER_TYPE } >= 2
    ScalingLazyColumn(Modifier.fillMaxSize().testTag("list"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { T(tr("TEACH ME", "ENSÉÑAME"), 16.sp, W.Volt) }
        item {
            Text(
                if (ready) tr("The watch names your shots. Teach more to make it better.", "El reloj ya reconoce tus golpes. Enséñale más para mejorar.")
                else tr("Teach at least two shots to start naming them.", "Enseña al menos dos golpes para empezar."),
                color = W.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
            )
        }
        ShotType.entries.forEach { t ->
            val n = now[t] ?: 0
            item {
                MenuChip(
                    t.label(lang), if (n == 0) tr("Not taught yet", "Sin enseñar") else tr("$n examples", "$n ejemplos"),
                    color = if (n >= ShotClassifier.MIN_PER_TYPE) W.Volt else W.Chip, ink = if (n >= ShotClassifier.MIN_PER_TYPE) W.VoltInk else Color.White,
                ) { onTeach(t) }
            }
        }
        item { MenuChip(tr("Start again", "Empezar de cero"), tr("Forget every example", "Borrar todos los ejemplos")) { onForget(null); now = counts() } }
        item { MenuChip(tr("Done", "Listo"), color = W.Chip, onClick = onDone) }
    }
}

/** This match's shots and heart rate, per set. */
@Composable
fun StatsScreen(tr: (String, String) -> String, m: MatchMotion?, lang: String, onBack: () -> Unit) {
    ScalingLazyColumn(Modifier.fillMaxSize().testTag("list").pointerInput(Unit) { detectTapGestures(onLongPress = { onBack() }) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { T(tr("THIS MATCH", "ESTE PARTIDO"), 16.sp, W.Volt) }
        if (m == null || (m.shots.isEmpty() && m.heart.isEmpty())) {
            item { Text(tr("No shots counted yet.", "Aún no hay golpes."), color = W.Muted, fontSize = 13.sp, textAlign = TextAlign.Center) }
        } else {
            val all = m.summary()
            item { T(tr("${all.shots} shots · hardest ${all.maxPower}", "${all.shots} golpes · máx ${all.maxPower}"), 15.sp) }
            if (all.maxHeart > 0) item { T("♥ ${all.avgHeart} · ${tr("max", "máx")} ${all.maxHeart}", 13.sp, W.Red) }
            all.byType.entries.sortedByDescending { it.value }.forEach { (t, n) -> item { T("${t.label(lang)}  $n", 13.sp, W.Muted) } }
            m.setSummaries().forEach { (set, s) ->
                item {
                    T("${tr("SET", "SET")} $set  ·  ${s.shots}  ·  ${tr("avg", "media")} ${s.avgPower}" + (if (s.avgHeart > 0) "  ·  ♥ ${s.avgHeart}" else ""), 13.sp, W.Muted)
                }
            }
        }
        item { MenuChip(tr("Back", "Volver"), onClick = onBack) }
    }
}

// The phone confirms each pick. A delayed tap cannot start another match or a changed order.
@Composable
private fun CompanionPanel(s: WatchScore, status: PhoneLink.Status, tr: Tr, send: (String) -> Unit) {
    val ctx = LocalContext.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val width = maxWidth * .76f
        val h = (maxHeight * .215f).coerceIn(34.dp, 52.dp)
        val font = (maxWidth.value * .081f).coerceIn(13f, 19f).sp
        @Composable fun label(text: String, color: Color = Color.White) {
            T(text, font, color, Modifier.width(width))
        }
        @Composable fun action(text: String, cmd: String, tint: Color = P.ball) {
            Box(Modifier.width(width * .86f).height(h).clip(RoundedCornerShape(50)).background(tint)
                .clickable { Buzz.tick(ctx); send(cmd) }, contentAlignment = Alignment.Center) {
                T(text, font, Color.Black, Modifier.fillMaxWidth(.90f))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (status != PhoneLink.Status.CONNECTED) {
                label(if (status == PhoneLink.Status.NO_APP) tr("Open phone app","Abre la app") else tr("Check phone","Ver móvil"))
                action(tr("Retry","Reintentar"), WatchProtocol.HELLO)
            } else when (s.stage) {
                "serve" -> {
                    val fields = s.draft.split(',')
                    val first = fields.firstOrNull().orEmpty()
                    fun players(us: Boolean) = if (us) s.playersA else s.playersB
                    fun team(us: Boolean) = if (us) s.teamA else s.teamB
                    fun name(us: Boolean, idx: Int) = players(us).getOrNull(idx).orEmpty().ifBlank { team(us) }
                    fun selection(us: Boolean) = fields.getOrNull(if (us) 1 else 2).orEmpty()
                    fun cmd(value: String) = "pick:"+value+":"+s.matchId+"|"+s.draft
                    val nextUs = first == "THEM"
                    val tintA = Color(0xFF9BDBFF)
                    val tintB = Color(0xFFFF929E)
                    when {
                        first.isEmpty() -> {
                            T(tr("FIRST SERVER","PRIMER SAQUE"), 12.sp, P.ball)
                            for (us in listOf(false,true)) {
                                Row(Modifier.width(width), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val slots = (0..1).filter { !players(us).getOrNull(it).isNullOrBlank() }.ifEmpty { listOf(0) }
                                    for (idx in slots) {
                                        Box(Modifier.weight(1f).height(h).clip(RoundedCornerShape(13.dp))
                                            .background(if (us) tintA else tintB)
                                            .clickable { Buzz.tick(ctx); send(cmd(((if (us) 0 else 2)+idx).toString())) },
                                            contentAlignment = Alignment.Center) {
                                            T(name(us,idx),font,Color.Black,Modifier.fillMaxWidth(.93f))
                                        }
                                    }
                                }
                            }
                        }
                        selection(nextUs).isEmpty() && players(nextUs).any { it.isNotBlank() } -> {
                            T(tr("SECOND SERVER","SEGUNDO SAQUE"),12.sp,P.ball)
                            for (idx in 0..1) if (!players(nextUs).getOrNull(idx).isNullOrBlank())
                                action(name(nextUs,idx),cmd(((if (nextUs) 0 else 2)+idx).toString()),if(nextUs) tintA else tintB)
                            T(tr("Change","Cambiar"),13.sp,Color.White,Modifier.clickable { send(cmd("reset")) }.padding(5.dp))
                        }
                        else -> {
                            for (us in listOf(!nextUs,nextUs)) {
                                val idx = if (selection(us) == "RIGHT") 1 else 0
                                label((if(us==nextUs) "2  " else "1  ")+name(us,idx), if(us) tintA else tintB)
                            }
                            action(tr("Start match","Empezar"),cmd("start"))
                            T(tr("Change","Cambiar"),13.sp,Color.White,Modifier.clickable { send(cmd("reset")) }.padding(6.dp))
                        }
                    }
                }
                "paused" -> {
                    label(tr("Paused","En pausa"),P.ball)
                    label(s.pointsA+"  –  "+s.pointsB)
                    action(tr("Resume","Continuar"),"resume")
                }
                "train" -> {
                    val d = s.drill.split('|')
                    if (d.size == 4) {
                        val paused = d[0]=="paused"
                        label(d[1])
                        T(d[2],24.sp,P.ball,Modifier.width(width))
                        T(if(d[0]=="work") d[3] else d[0].uppercase(),12.sp,Color.White,Modifier.width(width))
                        action(if(paused) tr("Resume","Seguir") else tr("Pause","Pausa"),if(paused) "drill:resume" else "drill:pause")
                    } else label(tr("Training","Entreno"))
                }
                "setup","add","vs" -> {
                    label(tr("Setting up","Preparando"), P.ball)
                    if(s.stage=="vs") { label(s.nameB);label(s.nameA) }
                    else label(s.formatLabel.ifBlank { tr("On phone","En el móvil") })
                }
                else -> {
                    label("PadelPop")
                    label(tr("Phone linked","Conectado"),P.ball)
                    T(tr("Ready","Listo"),13.sp)
                }
            }
        }
    }
}
