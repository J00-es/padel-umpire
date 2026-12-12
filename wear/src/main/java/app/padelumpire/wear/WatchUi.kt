package app.padelumpire.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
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
import app.padelumpire.watch.ShotClassifier
import app.padelumpire.watch.ShotType
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watch.WatchScore
import kotlinx.coroutines.launch

object W {
    val Bg = Color(0xFF0B0A16)
    val Blue = Color(0xFF2F8BFF)
    val BlueDeep = Color(0xFF132A66)
    val Red = Color(0xFFFF3550)
    val RedDeep = Color(0xFF5A0F22)
    val Volt = Color(0xFF7BE33D)
    val VoltInk = Color(0xFF0E2A05)
    val Muted = Color(0xFFB9B2DA)
    val Chip = Color(0xFF221E3D)
}

val Barlow = FontFamily(Font(R.font.barlow_condensed_extrabold, FontWeight.ExtraBold))

@Composable
fun T(text: String, size: TextUnit, color: Color = Color.White, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) =
    Text(text, modifier, color = color, fontSize = size, fontFamily = Barlow, fontWeight = FontWeight.ExtraBold, textAlign = align,
        maxLines = 1, overflow = TextOverflow.Ellipsis)

private enum class Page { MAIN, TEACH, STATS }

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
    val status by PhoneLink.status.collectAsState()
    val motion by Motion.state.collectAsState()
    var page by remember { mutableStateOf(Page.MAIN) }
    var track by remember { mutableStateOf(tracking) }
    val es = score?.lang == "es"
    fun tr(en: String, sp: String) = if (es) sp else en

    MaterialTheme {
        Box(Modifier.fillMaxSize().background(if (ambient) Color.Black else W.Bg)) {
            if (ambient) { AmbientScore(score); return@Box }
            when (page) {
                Page.TEACH -> TeachScreen(::tr, motion, teachCounts, onTeach, onForget) { onTeach(null); page = Page.MAIN }
                Page.STATS -> StatsScreen(::tr, score?.let { stats(it.matchId) }, es) { page = Page.MAIN }
                Page.MAIN -> {
                    val pager = rememberPagerState { 2 }
                    val scope = rememberCoroutineScope()
                    VerticalPager(pager, Modifier.fillMaxSize()) { p ->
                        if (p == 0) ScoreScreen(score, status, motion, ::tr, onCommand)
                        else MenuScreen(
                            ::tr, score, track, motion,
                            onTracking = { track = it; onTracking(it) },
                            onCommand = { onCommand(it); scope.launch { pager.animateScrollToPage(0) } },
                            onTeach = { page = Page.TEACH },
                            onStats = { page = Page.STATS },
                        )
                    }
                }
            }
        }
    }
}

/** The score: Blue on top, Red below, the games and sets across the middle. Tap a half to score, hold to undo. */
@Composable
fun ScoreScreen(score: WatchScore?, status: PhoneLink.Status, motion: MotionView, tr: (String, String) -> String, onCommand: (String) -> Unit) {
    val ctx = LocalContext.current
    if (score == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            T("PADELPOP", 22.sp, W.Volt)
            Spacer(Modifier.height(8.dp))
            Text(
                if (status == PhoneLink.Status.NO_PHONE) tr("Phone not connected. Keep it near and open PadelPop.", "Móvil no conectado. Tenlo cerca y abre PadelPop.")
                else tr("Open PadelPop on your phone to start.", "Abre PadelPop en el móvil para empezar."),
                color = W.Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
        }
        return
    }
    val over = score.winner != null
    Box(
        Modifier.fillMaxSize().testTag("score").semantics {
            contentDescription = "${score.nameA} ${score.pointsA}, ${score.nameB} ${score.pointsB}"
            onClick(tr("Point Blue", "Punto azul")) { onCommand(WatchProtocol.POINT_US); true }
            onLongClick(tr("Undo", "Deshacer")) { onCommand(WatchProtocol.UNDO); true }
        }.pointerInput(over) {
            detectTapGestures(
                onTap = { o ->
                    if (!over) {
                        Buzz.tick(ctx)
                        onCommand(if (o.y < size.height / 2) WatchProtocol.POINT_US else WatchProtocol.POINT_THEM)
                    }
                },
                onLongPress = { Buzz.undo(ctx); onCommand(WatchProtocol.UNDO) },
            )
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Half(score, us = true, Modifier.weight(1f))
            Strip(score, tr)
            Half(score, us = false, Modifier.weight(1f))
        }
        if (motion.running && motion.shots > 0) {
            T("${motion.shots}", 11.sp, W.Volt, Modifier.align(Alignment.CenterEnd).padding(end = 10.dp))
        }
    }
}

@Composable
private fun Half(s: WatchScore, us: Boolean, modifier: Modifier) {
    val serving = s.server == (if (us) "us" else "them")
    val won = s.winner == (if (us) "us" else "them")
    Box(modifier.fillMaxWidth().background(if (us) W.BlueDeep else W.RedDeep), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = if (us) 18.dp else 0.dp, bottom = if (us) 0.dp else 14.dp),
        ) {
            if (!us) Points(s.pointsB, serving, won, s.box)
            T(if (us) s.nameA else s.nameB, 12.sp, if (us) W.Blue else W.Red, Modifier.width(120.dp))
            if (us) Points(s.pointsA, serving, won, s.box)
        }
    }
}

@Composable
private fun Points(p: String, serving: Boolean, won: Boolean, box: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (serving) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(W.Volt))
            Spacer(Modifier.width(6.dp))
        }
        T(if (won) "WIN" else p, 44.sp)
        if (serving && box != null) {
            Spacer(Modifier.width(6.dp))
            T(box, 12.sp, W.Volt)
        }
    }
}

@Composable
private fun Strip(s: WatchScore, tr: (String, String) -> String) {
    Row(
        Modifier.fillMaxWidth().background(Color.Black).padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        val badge = s.badge.ifBlank { tr("SET", "SET") + " ${s.setNumber}" }
        T("${s.gamesA}-${s.gamesB}", 16.sp)
        T("  ·  $badge  ·  ", 11.sp, if (s.badge.isBlank()) W.Muted else W.Volt)
        T("${s.setsA}-${s.setsB}", 16.sp, W.Muted)
    }
}

/** Always-on display: the score in white on black, nothing to tap. */
@Composable
private fun AmbientScore(s: WatchScore?) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (s == null) { T("PADELPOP", 18.sp, Color.Gray); return }
        T(s.nameA, 12.sp, Color.Gray, Modifier.width(140.dp))
        T(s.pointsA + (if (s.server == "us") " •" else ""), 40.sp, Color.White)
        T("${s.gamesA}-${s.gamesB}   ${s.setsA}-${s.setsB}", 14.sp, Color.Gray)
        T(s.pointsB + (if (s.server == "them") " •" else ""), 40.sp, Color.White)
        T(s.nameB, 12.sp, Color.Gray, Modifier.width(140.dp))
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
fun MenuScreen(
    tr: (String, String) -> String,
    score: WatchScore?,
    tracking: Boolean,
    motion: MotionView,
    onTracking: (Boolean) -> Unit,
    onCommand: (String) -> Unit,
    onTeach: () -> Unit,
    onStats: () -> Unit,
) {
    val list = rememberScalingLazyListState()
    Box(Modifier.fillMaxSize()) {
        ScalingLazyColumn(Modifier.fillMaxSize().testTag("list"), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { T(tr("MENU", "MENÚ"), 16.sp, W.Volt) }
            if (score != null && score.winner == null) {
                item { MenuChip(tr("Blue serves", "Sacan azules"), color = W.BlueDeep) { onCommand(WatchProtocol.SERVE_US) } }
                item { MenuChip(tr("Red serves", "Sacan rojos"), color = W.RedDeep) { onCommand(WatchProtocol.SERVE_THEM) } }
                item { MenuChip(tr("Undo last point", "Deshacer último punto")) { onCommand(WatchProtocol.UNDO) } }
            }
            item {
                MenuChip(
                    tr("Shot counting", "Contar golpes"),
                    if (tracking) tr("On · wear the watch on your racket arm", "Activado · lleva el reloj en el brazo de la pala") else tr("Off", "Desactivado"),
                    color = if (tracking) W.Volt else W.Chip, ink = if (tracking) W.VoltInk else Color.White,
                ) { onTracking(!tracking) }
            }
            item {
                MenuChip(
                    tr("This match", "Este partido"),
                    if (motion.running) tr("${motion.shots} shots", "${motion.shots} golpes") + (if (motion.heart > 0) " · ${motion.heart} bpm" else "") else null,
                    onClick = onStats,
                )
            }
            item { MenuChip(tr("Teach me your shots", "Enséñame tus golpes"), tr("So the watch can name them", "Para que el reloj los reconozca"), onClick = onTeach) }
        }
        TimeText()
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
    val es = tr("en", "es")
    var now by remember { mutableStateOf(counts()) }
    val teaching = motion.teaching
    LaunchedEffect(motion.taught) { now = counts() }
    if (teaching != null) {
        Column(
            Modifier.fillMaxSize().padding(20.dp).pointerInput(Unit) { detectTapGestures { onTeach(null); now = counts() } },
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T(teaching.label(es).uppercase(), 22.sp, W.Volt)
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
                    t.label(es), if (n == 0) tr("Not taught yet", "Sin enseñar") else tr("$n examples", "$n ejemplos"),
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
fun StatsScreen(tr: (String, String) -> String, m: MatchMotion?, es: Boolean, onBack: () -> Unit) {
    val lang = if (es) "es" else "en"
    ScalingLazyColumn(Modifier.fillMaxSize().testTag("list").pointerInput(Unit) { detectTapGestures(onLongPress = { onBack() }) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { T(tr("THIS MATCH", "ESTE PARTIDO"), 16.sp, W.Volt) }
        if (m == null || (m.shots.isEmpty() && m.heart.isEmpty())) {
            item { Text(tr("No shots counted yet.", "Aún no hay golpes."), color = W.Muted, fontSize = 13.sp, textAlign = TextAlign.Center) }
        } else {
            val all = m.summary()
            item { T(tr("${all.shots} shots · hardest ${all.maxPower}", "${all.shots} golpes · máx ${all.maxPower}"), 15.sp) }
            if (all.maxHeart > 0) item { T("♥ ${all.avgHeart} · max ${all.maxHeart}", 13.sp, W.Red) }
            all.byType.entries.sortedByDescending { it.value }.forEach { (t, n) -> item { T("${t.label(lang)}  $n", 13.sp, W.Muted) } }
            m.setSummaries().forEach { (set, s) ->
                item {
                    T("SET $set  ·  ${s.shots}  ·  ${tr("avg", "media")} ${s.avgPower}" + (if (s.avgHeart > 0) "  ·  ♥ ${s.avgHeart}" else ""), 13.sp, W.Muted)
                }
            }
        }
        item { MenuChip(tr("Back", "Volver"), onClick = onBack) }
    }
}
