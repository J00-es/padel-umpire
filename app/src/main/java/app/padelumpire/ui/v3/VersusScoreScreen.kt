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

/** The notched dark bar at the top of the scoreboard. */
private val Notch: Shape = GenericShape { size, _ ->
    val k = size.height * 0.55f
    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width - k, size.height); lineTo(k, size.height); close()
}

/** One player shown under a team: name, character, and whether they serve now. */
private data class Who(val name: String, val look: AvatarLook, val serving: Boolean)

private fun teamColor(t: Team) = if (t == Team.US) E.Blue else E.Red

private fun players(ui: UiState, team: Team, label: String, serve: ServeView?, profile: ProfileStore): List<Who> {
    val lineup = ui.record.lineup
    val kit = teamColor(team)
    val names = listOf(Side.LEFT, Side.RIGHT).map { lineup.name(team, it) to it }.filter { it.first.isNotBlank() }
    if (names.isEmpty()) return listOf(Who(label, AvatarLook.forName(label, kit), serve?.serverTeam == team))
    return names.map { (n, side) ->
        val mine = profile.name.isNotBlank() && profile.name.equals(n.trim(), ignoreCase = true)
        Who(n, if (mine) profile.look(kit) else AvatarLook.forName(n, kit), serve?.serverTeam == team && serve?.serverSide == side)
    }
}

/** The line in the middle: deuce, tiebreak, break point… or nothing in an ordinary rally. */
private fun badge(s: MatchState, nameA: String, nameB: String): String = when {
    s.isOver -> tr("MATCH OVER", "FIN DEL PARTIDO")
    s.inMatchTiebreak -> tr("MATCH TIEBREAK", "SÚPER TIE-BREAK")
    s.inTiebreak -> tr("TIEBREAK", "TIE-BREAK")
    s.isGoldenPoint -> tr("GOLDEN POINT", "PUNTO DE ORO")
    s.isDeuce -> tr("DEUCE", "IGUALES")
    s.advantage != null -> tr("ADVANTAGE ", "VENTAJA ") + (if (s.advantage == Team.US) nameA else nameB).uppercase()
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
    val whoA = players(ui, Team.US, nameA, serve, profile)
    val whoB = players(ui, Team.THEM, nameB, serve, profile)
    val tag = badge(s, nameA, nameB)
    val serverName = (whoA + whoB).firstOrNull { it.serving }?.name ?: (if (serve?.serverTeam == Team.US) nameA else nameB)
    val clickerLine = if (settings.clickerEnabled && clicker.connected.isNotEmpty()) {
        val dots = "●".repeat(clicker.pending) + "○".repeat((4 - clicker.pending).coerceAtLeast(0))
        val (one, two) = if (settings.clickerSwap) "B" to "A" else "A" to "B"
        "$dots  1×$one · 2×$two · 3× " + tr("UNDO", "DESHACER")
    } else ""

    Box(Modifier.fillMaxSize()) {
        EsportsBackground()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight
            val bottomGap = if (dock) 84.dp else 14.dp
            if (landscape) {
                Column(Modifier.fillMaxSize()) {
                    TopBar(s)
                    Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TeamPanel(Team.US, s.pointLabel(Team.US), serve, serverName, s, canTap, undoBy, onUndo, Modifier.weight(1f).fillMaxHeight()) { ctrl.tap(Team.US) }
                        TeamPanel(Team.THEM, s.pointLabel(Team.THEM), serve, serverName, s, canTap, undoBy, onUndo, Modifier.weight(1f).fillMaxHeight()) { ctrl.tap(Team.THEM) }
                    }
                    Row(Modifier.fillMaxWidth().height(96.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TeamStrip(Team.US, nameA, whoA, serve, s, Modifier.weight(1f))
                        CenterInfo(tag, ui.lastCall, clickerLine, mic, listening, toggleMic, act, Modifier.width(210.dp))
                        TeamStrip(Team.THEM, nameB, whoB, serve, s, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(if (dock) 76.dp else 4.dp))
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    TopBar(s, compact = true)
                    TeamStrip(Team.US, nameA, whoA, serve, s, Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 12.dp))
                    TeamPanel(Team.US, s.pointLabel(Team.US), serve, serverName, s, canTap, undoBy, onUndo, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp)) { ctrl.tap(Team.US) }
                    CenterInfo(tag, ui.lastCall, clickerLine, mic, listening, toggleMic, act, Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    TeamPanel(Team.THEM, s.pointLabel(Team.THEM), serve, serverName, s, canTap, undoBy, onUndo, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp)) { ctrl.tap(Team.THEM) }
                    TeamStrip(Team.THEM, nameB, whoB, serve, s, Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 12.dp))
                    Spacer(Modifier.height(bottomGap))
                }
            }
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

        if (askQuit) QuitConfirm(
            games = "${s.gamesUs}-${s.gamesThem}", set = s.setNumber,
            keep = { askQuit = false },
            quit = { askQuit = false; dock = false; ctrl.quitMatch(); go(Screen.Home) },
        )
    }
}

/** "Quit game?" over the scoreboard: keep playing, or stop and save the match as unfinished. */
@Composable
private fun QuitConfirm(games: String, set: Int, keep: () -> Unit, quit: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC0B0A16)).clickable(onClick = keep).testTag("quitConfirm"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(380.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF17142A))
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
private fun TopBar(s: MatchState, compact: Boolean = false) {
    Box(Modifier.fillMaxWidth().height(72.dp)) {
        Column(Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 6.dp)) {
            IText("SETS", 13.sp, color = Color(0xFFA9B4FF))
            IText("${s.setsUs}", 40.sp, color = E.BlueText, glow = E.Blue)
        }
        Column(Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 6.dp), horizontalAlignment = Alignment.End) {
            IText("SETS", 13.sp, color = Color(0xFFFFB3BD))
            IText("${s.setsThem}", 40.sp, color = E.Red, glow = E.Red)
        }
        Row(
            Modifier.align(Alignment.TopCenter).then(if (compact) Modifier else Modifier.widthIn(min = 320.dp)).height(66.dp).clip(Notch).background(E.Bg)
                .padding(horizontal = if (compact) 34.dp else 44.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
        ) {
            Stat("SET", "${s.setNumber}")
            // On a phone held upright the notch must leave the corners free for the sets, so the game counter goes.
            if (!compact) Stat(tr("GAME", "JUEGO"), "${s.gamesUs + s.gamesThem + 1}")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IText("${s.gamesUs}", 40.sp, glow = E.Violet)
                Box(Modifier.width(40.dp).height(3.dp).clip(CircleShape).background(E.Blue))
            }
            IText(tr("GAMES", "JUEGOS"), 12.sp, color = E.Dim)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IText("${s.gamesThem}", 40.sp, glow = E.Violet)
                Box(Modifier.width(40.dp).height(3.dp).clip(CircleShape).background(E.Red))
            }
            Stat(tr("RULE", "REGLA"), if (s.config.deuceRule == DeuceRule.GOLDEN_POINT) tr("GOLDEN", "ORO") else tr("ADV", "VENTAJA"), small = true)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, small: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IText(label, 11.sp, color = E.Dim)
        IText(value, if (small) 16.sp else 24.sp)
    }
}

/** One team's half: a framed panel with the giant point score. The whole panel is the "point for this team" button. */
@Composable
private fun TeamPanel(
    team: Team, label: String, serve: ServeView?, serverName: String, s: MatchState, enabled: Boolean,
    undoBy: TapUndo, onUndo: () -> Unit, modifier: Modifier, onTap: () -> Unit,
) {
    val color = teamColor(team)
    val serving = !s.isOver && serve?.serverTeam == team
    val scale = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(label) }
    LaunchedEffect(label) {
        if (label != seen) { seen = label; scale.snapTo(1.14f); scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
    }
    var last by remember { mutableLongStateOf(Long.MIN_VALUE / 2) }
    val shape = RoundedCornerShape(22.dp)
    val halo = if (serving) Modifier.border(6.dp, color.copy(alpha = 0.28f), RoundedCornerShape(26.dp)).padding(4.dp) else Modifier.padding(4.dp)
    BoxWithConstraints(
        modifier.then(halo).clip(shape).background(E.Panel)
            .border(if (serving) 4.dp else 2.dp, if (serving) color else color.copy(alpha = 0.5f), shape)
            .then(if (enabled) Modifier.tapToScore(undoBy, onUndo) {
                val now = android.os.SystemClock.uptimeMillis()
                if (now - last >= 350) { last = now; onTap() }
            } else Modifier)
            .testTag(if (team == Team.US) "tapA" else "tapB"),
    ) {
        val density = LocalDensity.current
        // Two heavy italic digits are about 1.3 x the font size wide; "AD" a little more.
        val pts = minOf(maxHeight.value * 0.78f, maxWidth.value / (if (label.length > 2) 1.9f else 1.32f))
        val ptsSp = with(density) { pts.dp.toSp() }
        IText(
            label, ptsSp, glow = color,
            modifier = Modifier.align(Alignment.Center).offset(y = 6.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        )
        val status = when {
            s.isOver -> ""
            serving -> tr("SERVING · ", "SACA · ") + serverName.uppercase()
            else -> tr("RECEIVING", "RESTA")
        }
        if (status.isNotEmpty()) Row(
            Modifier.align(if (team == Team.US) Alignment.TopStart else Alignment.TopEnd).padding(10.dp)
                .clip(RoundedCornerShape(8.dp)).background(if (serving) color else E.Bg).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (serving) { Box(Modifier.size(9.dp).clip(CircleShape).background(E.Ball)); Spacer(Modifier.width(6.dp)) }
            IText(status, 13.sp)
        }
    }
}

/** Under each panel: the team's characters, their names, and where the serve goes from. */
@Composable
private fun TeamStrip(team: Team, teamName: String, who: List<Who>, serve: ServeView?, s: MatchState, modifier: Modifier) {
    val color = teamColor(team)
    val serving = !s.isOver && serve?.serverTeam == team
    val box = serve?.box
    val sideWord = when (box) { Side.LEFT -> tr("LEFT", "IZQUIERDA"); Side.RIGHT -> tr("RIGHT", "DERECHA"); null -> "" }
    val pill = when {
        s.isOver || serve == null -> ""
        serving -> tr("SERVE ", "SAQUE ") + sideWord
        else -> tr("RETURN ", "RESTO ") + sideWord
    }
    val names = who.joinToString(" · ") { it.name.uppercase() }.ifBlank { teamName.uppercase() }
    val avatars = @Composable {
        Row(verticalAlignment = Alignment.Bottom) {
            who.forEachIndexed { i, w ->
                FlatAvatar(
                    w.look, if (w.serving) 66.dp else 50.dp,
                    Modifier.padding(start = if (i == 0) 0.dp else 2.dp),
                    bg = if (team == Team.US) E.BlueDeep else E.RedDeep,
                    ring = if (w.serving) E.Ball else Color.White.copy(alpha = 0.2f),
                    description = w.name + if (w.serving) tr(", serving", ", al saque") else "",
                )
            }
        }
    }
    val text = @Composable {
        Column(horizontalAlignment = if (team == Team.US) Alignment.Start else Alignment.End) {
            IText(names, 24.sp, glow = color)
            if (pill.isNotEmpty()) Box(
                Modifier.padding(top = 4.dp).clip(Slant).background(if (serving) E.Volt else E.Chip)
                    .padding(horizontal = 18.dp, vertical = 5.dp),
            ) { IText(pill, 17.sp, color = if (serving) E.VoltInk else E.Text) }
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (team == Team.US) Arrangement.Start else Arrangement.End) {
        if (team == Team.US) { avatars(); Spacer(Modifier.width(12.dp)); text() } else { text(); Spacer(Modifier.width(12.dp)); avatars() }
    }
}

/** Middle: the special state (deuce, tiebreak…), the microphone, the last call and the clicker presses. */
@Composable
private fun CenterInfo(
    tag: String, lastCall: String, clickerLine: String, mic: MicStatus, listening: Boolean, toggleMic: () -> Unit,
    act: MainActivity, modifier: Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (tag.isNotEmpty()) Box(Modifier.clip(RoundedCornerShape(6.dp)).background(E.Ball).padding(horizontal = 10.dp, vertical = 2.dp)) {
            IText(tag, 13.sp, color = E.VoltInk)
        }
        val broken = listening && !mic.state.ok
        val micText = when {
            !listening -> tr("MIC OFF · TAP TO LISTEN", "MICRO APAGADO · TOCA")
            broken -> mic.state.label(UiLang.current).uppercase() + tr(" · TAP TO RESTART", " · TOCA PARA REINICIAR")
            else -> tr("LISTENING", "ESCUCHANDO")
        }
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(if (broken) E.Warn else E.Bg)
                .clickable { if (broken) { act.stopListening(); act.startListening() } else toggleMic() }
                .padding(horizontal = 12.dp, vertical = 6.dp).heightIn(min = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(if (!listening) E.Dim else if (broken) Color.Black else Color(0xFF3DDC84)))
            Spacer(Modifier.width(6.dp))
            IText(micText, 12.sp, color = if (broken) Color.Black else E.Text)
        }
        if (clickerLine.isNotEmpty()) IText(clickerLine, 11.sp, color = E.Muted)
        if (lastCall.isNotBlank()) IText("“$lastCall”", 13.sp, color = E.Muted, maxLines = 2, align = TextAlign.Center, weight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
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
