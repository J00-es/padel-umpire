package app.padelumpire.ui.v3

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.TapUndo
import app.padelumpire.UiState
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.ServeView
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.SetsDialog
import app.padelumpire.ui.UiLang
import app.padelumpire.ui.VolumeDialog
import app.padelumpire.ui.tr
import app.padelumpire.voice.ListeningService
import app.padelumpire.voice.MicState
import app.padelumpire.voice.MicStatus

/** A slanted pill, like a sports-broadcast lower third. */
val Slant: Shape = GenericShape { size, _ ->
    val k = size.height * 0.22f
    moveTo(k, 0f); lineTo(size.width, 0f); lineTo(size.width - k, size.height); lineTo(0f, size.height); close()
}

private fun teamColor(t: Team) = if (t == Team.US) E.Blue else E.Red

/** A team's title on the board: the players on court ("LILY · KIM"), else the team name. */
internal fun teamTitle(ui: UiState, team: Team, label: String): String =
    listOf(Side.LEFT, Side.RIGHT).map { ui.record.lineup.name(team, it) }.filter { it.isNotBlank() }.joinToString(" · ").uppercase()
        .ifBlank { teamWord(ui, team, label) }

/** The Court theme's title: the players on court, else the team name as typed ("TEAM A"). */
internal fun courtTitle(ui: UiState, team: Team, label: String): String =
    listOf(Side.LEFT, Side.RIGHT).map { ui.record.lineup.name(team, it) }.filter { it.isNotBlank() }.joinToString(" · ").uppercase()
        .ifBlank { label.uppercase() }

/** Default teams are Blue and Red, as the short calls say them; typed team names are shown as typed. */
internal fun teamWord(ui: UiState, team: Team, label: String): String =
    if (ui.record.names.isDefault) (if (team == Team.US) tr("BLUE", "AZULES") else tr("RED", "ROJOS")) else label.uppercase()

/** The badge in the strip: deuce, tiebreak, break point… or nothing in an ordinary rally. */
internal fun badge(s: MatchState, nameA: String, nameB: String): String = when {
    s.isOver -> tr("MATCH OVER", "FIN DEL PARTIDO")
    s.inMatchTiebreak -> tr("MATCH TIEBREAK", "SÚPER TIE-BREAK")
    s.inTiebreak -> tr("TIEBREAK", "TIE-BREAK")
    s.isGoldenPoint -> tr("GOLDEN POINT", "PUNTO DE ORO")
    s.isDeuce -> tr("DEUCE", "IGUALES")
    s.advantage != null -> "AD " + (if (s.advantage == Team.US) nameA else nameB).uppercase()
    s.isBreakPoint -> tr("BREAK POINT", "BOLA DE BREAK")
    else -> ""
}

/**
 * The V3 scoreboard in the esports look. Everything the classic screen does is here too:
 * tap a team's half to score (undo by the gesture chosen in Controls), the mic chip, the clicker line.
 * The control bar hides off the bottom of the screen; swipe up from the bottom edge to bring it back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VersusScoreScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val mic by ListeningService.status.collectAsStateWithLifecycle()
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    val clicker by act.app.clicker.status.collectAsStateWithLifecycle()
    val ctrl = act.app.controller
    val lang = UiLang.current
    val s = ui.state
    val profile = remember { ProfileStore(act) }
    var dock by remember { mutableStateOf(false) }
    var askQuit by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    if (act.dimmed) {
        // Battery saver while courtside: near-black screen, tap anywhere to wake.
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { act.setDim(false) }, contentAlignment = Alignment.Center) {
            IText("${ScoreText.points(s)}   ·   ${ScoreText.games(s)}", 30.sp, color = Color(0xFF3A3560))
        }
        return
    }

    val nameA = ui.record.names.label(Team.US, lang)
    val nameB = ui.record.names.label(Team.THEM, lang)
    val serve = remember(ui.record) { ctrl.serveView() }
    val listening = mic.state != MicState.OFF
    val toggleMic = { if (listening) act.stopListening() else act.startListening() }
    val canTap = !s.isOver && settings.tapEnabled
    val undoBy = settings.tapUndo
    val onUndo = { ctrl.undo() }
    val theme = BoardTheme.of(rememberScoreTheme(settings.scoreTheme, settings.scoreThemeAuto))
    val motion = V3Motion.enabled && remember {
        runCatching { android.provider.Settings.Global.getFloat(act.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) != 0f
    }
    // The Court theme is the first app's board: Team A in yellow, Team B in sky blue, so default names read "TEAM A / TEAM B".
    val court = theme.id == app.padelumpire.ScoreTheme.COURT && ui.record.names.isDefault
    val titleA = if (court) courtTitle(ui, Team.US, nameA) else teamTitle(ui, Team.US, nameA)
    val titleB = if (court) courtTitle(ui, Team.THEM, nameB) else teamTitle(ui, Team.THEM, nameB)
    val wordA = if (court) nameA.uppercase() else teamWord(ui, Team.US, nameA)
    val wordB = if (court) nameB.uppercase() else teamWord(ui, Team.THEM, nameB)
    val colorA = if (court) theme.blue.stripe else E.Blue
    val colorB = if (court) theme.red.stripe else E.Red
    val board = BoardState(
        nameA = titleA, nameB = titleB,
        pointsA = s.pointLabel(Team.US), pointsB = s.pointLabel(Team.THEM),
        gamesA = s.gamesUs, gamesB = s.gamesThem, setsA = s.setsUs, setsB = s.setsThem, setNumber = s.setNumber,
        server = if (s.isOver) null else serve?.serverTeam,
        serverName = serve?.let { v ->
            serverLabel(ui.record.lineup.name(v.serverTeam, v.serverSide).ifBlank { if (v.serverTeam == Team.US) wordA else wordB })
        } ?: "",
        box = serve?.box,
        badge = badge(s, wordA, wordB),
        history = ScoreText.completedSets(s),
    )

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val portrait = maxHeight > maxWidth
            // Taps: each whole half scores for its team; undo by the gesture chosen in Controls.
            var last by remember { mutableLongStateOf(Long.MIN_VALUE / 2) }
            Column(Modifier.fillMaxSize().background(theme.bg)) {
            ReadableBoard(
                theme, board, portrait, motion = motion, modifier = Modifier.weight(1f),
                half = { team ->
                    (if (canTap) Modifier.tapToScore(undoBy, onUndo) {
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - last >= 350) { last = now; ctrl.tap(team) }
                    } else Modifier).testTag(if (team == Team.US) "tapA" else "tapB")
                },
            ) {
                // The strip also carries the microphone and, with a clicker connected, its presses.
                val broken = listening && !mic.state.ok
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (settings.clickerEnabled && clicker.connected.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(4) { i -> Box(Modifier.size(8.dp).clip(CircleShape).background(if (i < clicker.pending) theme.cInk else theme.muted.copy(alpha = .35f))) }
                        }
                    }
                    StripChip(
                        theme, if (!listening) tr("MIC", "MICRO") else if (broken) "MIC !" else tr("MIC", "MICRO"),
                        if (!listening) theme.muted.copy(alpha = .5f) else if (broken) E.Warn else Color(0xFF3DDC84),
                        Modifier.clickable(onClickLabel = when {
                            !listening -> tr("Start listening", "Empezar a escuchar")
                            broken -> mic.state.label(lang) + tr(", tap to restart", ", toca para reiniciar")
                            else -> tr("Stop listening", "Dejar de escuchar")
                        }) { if (broken) { act.stopListening(); act.startListening() } else toggleMic() },
                    )
                    // Sideways the strip carries Undo and Edit score; upright they sit in the bar under the board.
                    if (!portrait) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BoardAction(theme, "↶ " + tr("UNDO", "ATRÁS"), true, "undo") { ctrl.undo() }
                        // The 150 dp strip only fits a round pencil next to Undo; the Court strip is wider.
                        if (court || theme.id == app.padelumpire.ScoreTheme.COURT) BoardAction(theme, tr("EDIT", "EDITAR"), false, "edit") { editing = true }
                        else BoardAction(theme, "✎", false, "edit", Modifier.semantics { contentDescription = tr("Edit score", "Corregir marcador") }) { editing = true }
                    }
                }
            }
            if (portrait) Row(
                Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BoardAction(theme, "↶  " + tr("UNDO", "DESHACER"), true, "undo", Modifier.weight(1f)) { ctrl.undo() }
                // The middle stays free for the swipe-up handle.
                Spacer(Modifier.width(110.dp))
                BoardAction(theme, "✎  " + tr("EDIT", "EDITAR"), false, "edit", Modifier.weight(1f)) { editing = true }
            }
            }
            if (ui.askServe && !editing) ServeFirstPrompt(titleA, titleB, portrait, colorA, colorB) { ctrl.chooseFirstServer(it) }
        }

        if (s.isOver) MatchOverCard(act, ui, nameA, nameB, go, Modifier.align(Alignment.Center))

        // Bottom edge: swipe up to show the controls. A plain tap does nothing, so a stray touch never opens them.
        if (!dock) Box(
            Modifier.align(Alignment.BottomCenter).width(220.dp).height(34.dp)
                .pointerInput(Unit) {
                    var acc = 0f
                    detectVerticalDragGestures(onDragStart = { acc = 0f }) { _, d -> acc += d; if (acc < -28f) dock = true }
                }
                .semantics { onClick(label = tr("Show controls", "Mostrar controles")) { dock = true; true } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.padding(bottom = 6.dp).width(84.dp).height(5.dp).clip(CircleShape).background(E.Muted.copy(alpha = 0.8f)))
        }

        AnimatedVisibility(
            visible = dock, modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 10.dp, start = 8.dp, end = 8.dp)) {
                Box(
                    Modifier.width(90.dp).height(22.dp)
                        .pointerInput(Unit) {
                            var acc = 0f
                            detectVerticalDragGestures(onDragStart = { acc = 0f }) { _, d -> acc += d; if (acc > 24f) dock = false }
                        },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.width(50.dp).height(5.dp).clip(CircleShape).background(E.Muted)) }
                Row(
                    Modifier.clip(RoundedCornerShape(32.dp)).background(E.Bg).border(1.dp, Color(0xFF3A2F66), RoundedCornerShape(32.dp)).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    DockButton(tr("QUIT GAME", "SALIR"), E.Red, Color.White, height = 48.dp) { askQuit = true }
                    DockButton("⚙  " + tr("SETTINGS", "AJUSTES"), Color(0xFF241C45), Color.White, height = 48.dp) { dock = false; go(Screen.Paused) }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF241C45))
                            .clickable(onClickLabel = tr("Hide", "Ocultar")) { dock = false },
                        contentAlignment = Alignment.Center,
                    ) { IText("⌄", 22.sp) }
                }
            }
        }

        if (editing) EditScoreSheet(
            ui.record, s, wordA, wordB, colorA, colorB,
            save = { ctrl.setScore(it) }, close = { editing = false },
        )

        if (askQuit) QuitConfirm(
            games = "${s.gamesUs}-${s.gamesThem}", set = s.setNumber,
            keep = { askQuit = false },
            quit = { askQuit = false; dock = false; ctrl.quitMatch(); go(Screen.Home) },
        )
    }
}

/** "Quit game?" over the scoreboard or the pause menu: keep playing, or stop and save the match as unfinished. */
@Composable
fun QuitConfirm(games: String, set: Int, keep: () -> Unit, quit: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC0B0A16)).clickable(onClick = keep).testTag("quitConfirm"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 380.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF17142A))
                .border(2.dp, E.Red, RoundedCornerShape(20.dp)).clickable(enabled = false) {}.padding(horizontal = 24.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IText(tr("QUIT GAME?", "¿SALIR DEL PARTIDO?"), 30.sp)
            Text(
                tr("Are you sure? The match stops at $games in set $set and is saved to Your matches as unfinished.",
                    "¿Seguro? El partido se queda en $games en el set $set y se guarda en Tus partidos como sin terminar."),
                color = Color(0xFFB9B2DA), fontSize = 14.sp, lineHeight = 20.sp,
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(CircleShape).background(E.Volt).clickable(onClick = keep),
                    contentAlignment = Alignment.Center,
                ) { IText(tr("KEEP PLAYING", "SEGUIR"), 16.sp, color = E.VoltInk) }
                Box(
                    Modifier.weight(1f).height(48.dp).clip(CircleShape).border(2.dp, E.Red, CircleShape).clickable(onClick = quit),
                    contentAlignment = Alignment.Center,
                ) { IText(tr("YES, QUIT", "SÍ, SALIR"), 16.sp) }
            }
        }
    }
}

@Composable
private fun MatchOverCard(act: MainActivity, ui: UiState, nameA: String, nameB: String, go: (Screen) -> Unit, modifier: Modifier) {
    val s = ui.state
    val winner = if (s.winner == Team.US) nameA else nameB
    Column(
        modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(22.dp)).background(E.Bg).border(3.dp, E.Volt, RoundedCornerShape(22.dp)).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IText(tr("GAME, SET & MATCH", "JUEGO, SET Y PARTIDO"), 15.sp, color = E.Muted)
        IText(winner.uppercase() + tr(" WIN", " GANAN"), 34.sp, glow = teamColor(s.winner ?: Team.US))
        if (s.completedSets.isNotEmpty()) IText(ScoreText.completedSets(s), 20.sp, color = E.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockButton(tr("SHARE", "COMPARTIR"), E.Volt, E.VoltInk) { act.shareScore() }
            DockButton(tr("ONE MORE SET", "OTRO SET")) { act.app.controller.oneMoreSet() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockButton(tr("WHY WE WON / LOST", "POR QUÉ")) { go(Screen.Analysis(ui.record.id)) }
            DockButton(tr("NEW MATCH", "NUEVO PARTIDO")) { go(Screen.NewMatch) }
        }
    }
}

/** Undo and Edit score on the board: always there, in the board's own colours, big enough to hit courtside. */
@Composable
fun BoardAction(theme: BoardTheme, label: String, strong: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(46.dp).clip(CircleShape).background(if (strong) theme.serveBg else theme.bg)
            .border(2.dp, if (strong) theme.serveBg else theme.muted.copy(alpha = .6f), CircleShape)
            .clickable(onClick = onClick).then(if (label.length <= 2) Modifier.width(46.dp) else Modifier.padding(horizontal = 12.dp)).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { IText(label, if (label.length <= 2) 20.sp else 16.sp, color = if (strong) theme.serveInk else theme.cInk, weight = androidx.compose.ui.text.font.FontWeight.Black) }
}

@Composable
fun DockButton(label: String, bg: Color = E.Chip, ink: Color = E.Text, height: Dp = 46.dp, onClick: () -> Unit) {
    Box(
        Modifier.height(height).clip(RoundedCornerShape(height / 2)).background(bg).clickable(onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { IText(label, 15.sp, color = ink) }
}

/**
 * Tap a half to score. Undo is the gesture chosen in Controls: a double tap (single taps then wait about 0.3 s
 * to be sure), a long press, or a tap with two fingers (both instant). Screen readers and tests get a plain click.
 */
private fun Modifier.tapToScore(undoBy: TapUndo, onUndo: () -> Unit, onPoint: () -> Unit): Modifier =
    semantics { onClick(label = tr("Add a point", "Sumar un punto")) { onPoint(); true } }.then(
        when (undoBy) {
            TapUndo.DOUBLE_TAP -> Modifier.pointerInput(undoBy) { detectTapGestures(onDoubleTap = { onUndo() }, onTap = { onPoint() }) }
            TapUndo.LONG_PRESS -> Modifier.pointerInput(undoBy) { detectTapGestures(onLongPress = { onUndo() }, onTap = { onPoint() }) }
            TapUndo.TWO_FINGERS -> Modifier.pointerInput(undoBy) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var most = 1
                    while (true) {
                        val e = awaitPointerEvent()
                        most = maxOf(most, e.changes.count { it.pressed })
                        if (e.changes.none { it.pressed }) break
                    }
                    if (most >= 2) onUndo() else onPoint()
                }
            }
        },
    )
