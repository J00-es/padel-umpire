package app.padelumpire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Team
import app.padelumpire.voice.ListeningService
import app.padelumpire.voice.MicState
import app.padelumpire.voice.MicStatus

@Composable
fun ScoreScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val mic by ListeningService.status.collectAsStateWithLifecycle()
    val lang = UiLang.current
    val s = ui.state
    val nameA = ui.record.names.label(Team.US, lang)
    val nameB = ui.record.names.label(Team.THEM, lang)
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var volumeDialog by remember { mutableStateOf(false) }
    var setsDialog by remember { mutableStateOf(false) }
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    val share = { act.shareScore() }

    if (act.dimmed) {
        // Battery saver while courtside: near-black screen, tap anywhere to wake.
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { act.setDim(false) }, contentAlignment = Alignment.Center) {
            Text("${ScoreText.points(s)}   ·   ${ScoreText.games(s)}\n${tr("Tap to wake", "Toca para despertar")}", color = Color(0xFF3A5A4C), fontSize = 28.sp, textAlign = TextAlign.Center)
        }
        return
    }

    val badge = when {
        s.isOver -> tr("MATCH OVER · ${if (s.winner == Team.US) nameA else nameB} won", "FIN DEL PARTIDO · ganó ${if (s.winner == Team.US) nameA else nameB}")
        s.inMatchTiebreak -> tr("MATCH TIEBREAK · first to ${s.config.matchTiebreakPoints}", "SÚPER TIE-BREAK · a ${s.config.matchTiebreakPoints}")
        s.inTiebreak -> tr("TIEBREAK · first to ${s.config.tiebreakPoints}, win by 2", "TIE-BREAK · a ${s.config.tiebreakPoints}, con 2 de diferencia")
        s.isGoldenPoint -> tr("GOLDEN POINT · next point wins the game", "PUNTO DE ORO · el siguiente punto gana el juego")
        s.isDeuce -> tr("DEUCE", "IGUALES")
        s.advantage != null -> tr("ADVANTAGE ${if (s.advantage == Team.US) nameA else nameB}", "VENTAJA ${if (s.advantage == Team.US) nameA else nameB}").uppercase()
        s.isBreakPoint -> tr("BREAK POINT", "BOLA DE BREAK")
        else -> "Set ${s.setNumber}"
    }
    val listening = mic.state != MicState.OFF
    val serveView = remember(ui.record) { act.app.controller.serveView() }
    val serverName = serveView?.let { ui.record.lineup.name(it.serverTeam, it.serverSide) }.orEmpty()
    val toggleMic = { if (listening) act.stopListening() else act.startListening() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            LandscapeBoard(act, ui, mic, nameA, nameB, badge, listening, toggleMic, maxWidth.value, maxHeight.value, serverName)
            return@BoxWithConstraints
        }
        val pointSize = (maxWidth.value / 3.6f).coerceAtMost(150f).sp

        Column(Modifier.fillMaxSize().padding(12.dp)) {
            // ---- Mic status + Start/Stop listening ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                MicChip(mic, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                BigButton(
                    if (listening) tr("Stop listening", "Parar") else tr("Start listening", "Escuchar"),
                    color = if (listening) C.Warn else C.Ok, onClick = toggleMic,
                )
            }
            MicWarning(act, mic)
            ClickerLine(act)

            // ---- Score ----
            Row(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
                TeamColumn(nameA, Team.US, s.pointLabelOrTb(Team.US), s.gamesUs, s.setsUs, s.server == Team.US && !s.isOver, C.Ball, pointSize, serverName,
                    Modifier.weight(1f).scoreTap(!s.isOver, "tapA") { act.app.controller.tap(Team.US) })
                Box(Modifier.width(2.dp).fillMaxHeight().background(C.CourtLine))
                TeamColumn(nameB, Team.THEM, s.pointLabelOrTb(Team.THEM), s.gamesThem, s.setsThem, s.server == Team.THEM && !s.isOver, C.Sky, pointSize, serverName,
                    Modifier.weight(1f).scoreTap(!s.isOver, "tapB") { act.app.controller.tap(Team.THEM) })
            }

            if (!s.isOver && s.ralliesPlayed == 0) Text(
                tr("Tip: tap a team's big number to give them the point", "Consejo: toca el número grande de un equipo para darle el punto"),
                color = C.Dim, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
            // ---- Context line ----
            Text(
                badge + if (s.completedSets.isNotEmpty()) "   ·   Sets: ${ScoreText.completedSets(s)}" else "",
                color = if (s.isOver || s.isGoldenPoint || s.inTiebreak) C.Ball else C.Dim,
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
            if (ui.lastCall.isNotBlank()) Text(
                "“${ui.lastCall}”", color = C.Text, fontSize = 20.sp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (ui.lastHeard.isNotBlank()) Text(
                (if (ui.lastHeardWasCommand) "✓ " else "") + tr("Heard: ", "Oído: ") + ui.lastHeard,
                color = if (ui.lastHeardWasCommand) C.Ok else C.Dim, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            ) else if (listening) Text(
                if (settings.needWakeWord) tr("Say “cucu, Team A scored” · “cucu, Team B scored” · “cucu, score”", "Di «cucu, punto equipo A» · «cucu, punto equipo B» · «cucu, marcador»")
                else tr("Say “Team A scored” · “Team B scored” · “undo” · “score”", "Di «punto equipo A» · «punto equipo B» · «deshacer» · «marcador»"),
                color = C.Dim, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )

            if (settings.showCourt) {
                val serve = remember(ui.record) { act.app.controller.serveView() }
                CourtView(ui.record.lineup, serve, nameA, nameB, Modifier.padding(top = 8.dp)) { act.app.controller.setLineup(it) }
            }

            if (s.isOver) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(tr("Share", "Compartir"), Modifier.weight(1f), color = C.Ball, onClick = share)
                    BigButton(tr("One more set", "Otro set"), Modifier.weight(1f), color = C.Ok) { act.app.controller.oneMoreSet() }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(tr("Why we won / lost", "Por qué ganamos / perdimos"), Modifier.weight(1f)) { go(Screen.Analysis(ui.record.id)) }
                    BigButton(tr("New match", "Nuevo partido"), Modifier.weight(1f), color = C.Sky) { go(Screen.NewMatch) }
                }
            }

            // ---- Two big team buttons ----
            Row(Modifier.fillMaxWidth().height(if (settings.showCourt) 112.dp else 150.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TeamButton("+ ${nameA.uppercase()}", C.Ball, Modifier.weight(1f), enabled = !s.isOver) { act.app.controller.tap(Team.US) }
                TeamButton("+ ${nameB.uppercase()}", C.Sky, Modifier.weight(1f), enabled = !s.isOver) { act.app.controller.tap(Team.THEM) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val fs = 15.sp
                BigButton(tr("Undo", "Deshacer"), Modifier.weight(1f), color = C.CourtLight, textColor = C.Text, fontSize = fs) { act.app.controller.undo() }
                BigButton(tr("Score", "Marcador"), Modifier.weight(1f), color = C.CourtLight, textColor = C.Text, fontSize = fs) { act.app.controller.readScore() }
                BigButton(tr("Share", "Compartir"), Modifier.weight(1f), color = C.CourtLight, textColor = C.Text, fontSize = fs, onClick = share)
                Box(Modifier.weight(1f)) {
                    BigButton(tr("Menu", "Menú"), Modifier.fillMaxWidth(), color = C.CourtLight, textColor = C.Text, fontSize = fs) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("New match", "Nuevo partido")) }, onClick = { menu = false; go(Screen.NewMatch) })
                        DropdownMenuItem(text = { Text(tr("Switch server", "Cambiar el saque")) }, onClick = { menu = false; act.app.controller.setServer(s.server.other()) })
                        DropdownMenuItem(text = { Text(tr("Umpire volume", "Volumen del árbitro")) }, onClick = { menu = false; volumeDialog = true })
                        DropdownMenuItem(text = { Text(tr("Number of sets", "Número de sets")) }, onClick = { menu = false; setsDialog = true })
                        DropdownMenuItem(text = { Text(tr("One more set", "Un set más")) }, onClick = { menu = false; act.app.controller.oneMoreSet() })
                        DropdownMenuItem(text = { Text(if (settings.showCourt) tr("Hide the court", "Ocultar la pista") else tr("Show the court with players", "Mostrar la pista con jugadores")) },
                            onClick = { menu = false; act.app.settings.update { it.copy(showCourt = !it.showCourt) } })
                        DropdownMenuItem(text = { Text(tr("Share the score picture", "Compartir imagen del marcador")) }, onClick = { menu = false; share() })
                        DropdownMenuItem(text = { Text(tr("Voice commands & how scoring works", "Comandos de voz y cómo se puntúa")) }, onClick = { menu = false; go(Screen.Help) })
                        DropdownMenuItem(text = { Text(tr("Why we won / lost (this match)", "Por qué ganamos / perdimos (este partido)")) }, onClick = { menu = false; go(Screen.Analysis(ui.record.id)) })
                        DropdownMenuItem(text = { Text(tr("History & transcripts", "Historial y transcripciones")) }, onClick = { menu = false; go(Screen.History) })
                        DropdownMenuItem(text = { Text(tr("Players & Google sign-in", "Jugadores y acceso con Google")) }, onClick = { menu = false; go(Screen.Players) })
                        DropdownMenuItem(text = { Text(tr("Fitbit alerts", "Avisos Fitbit")) }, onClick = { menu = false; go(Screen.Fitbit) })
                        DropdownMenuItem(text = { Text(tr("Settings, language & announcer", "Ajustes, idioma y voz")) }, onClick = { menu = false; go(Screen.Settings) })
                        DropdownMenuItem(text = { Text(tr("Dim screen (keeps listening)", "Atenuar pantalla (sigue escuchando)")) }, onClick = { menu = false; act.setDim(true) })
                        DropdownMenuItem(text = { Text(tr("Reset this match to love all", "Reiniciar este partido a cero")) }, onClick = { menu = false; confirmReset = true })
                    }
                }
            }
        }
    }

    if (volumeDialog) VolumeDialog(act) { volumeDialog = false }
    if (setsDialog) SetsDialog(act, ui.record.config.setsToWin) { setsDialog = false }

    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(tr("Reset to love all?", "¿Reiniciar a cero?")) },
        text = { Text(tr("Removes every point of this match (same rules and transcript). Use Undo for a single point.", "Borra todos los puntos de este partido (mismas reglas y transcripción). Usa Deshacer para un solo punto.")) },
        confirmButton = { TextButton(onClick = { confirmReset = false; act.app.controller.resetMatch() }) { Text(tr("Reset", "Reiniciar")) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(tr("Cancel", "Cancelar")) } },
    )
}

/** One line while a Bluetooth clicker is connected: what the presses do, and the presses counted so far. */
@Composable
private fun ClickerLine(act: MainActivity) {
    val st by act.app.clicker.status.collectAsStateWithLifecycle()
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    if (!settings.clickerEnabled || st.connected.isEmpty()) return
    val (one, two) = if (settings.clickerSwap) "B" to "A" else "A" to "B"
    val dots = "●".repeat(st.pending) + "○".repeat((4 - st.pending).coerceAtLeast(0))
    Text(
        tr("🎮 Clicker  $dots   1× $one · 2× $two · 3× undo · hold = score", "🎮 Mando  $dots   1× $one · 2× $two · 3× deshacer · mantener = marcador"),
        color = if (st.pending > 0) C.Ball else C.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = TextAlign.Center,
    )
}

@Composable
private fun MicWarning(act: MainActivity, mic: MicStatus) {
    if (mic.state.ok || mic.state == MicState.OFF) return
    Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(C.Warn).padding(12.dp)) {
        Column {
            Text(mic.state.label(UiLang.current).uppercase(), color = Color.Black, fontWeight = FontWeight.Black, fontSize = 18.sp)
            Text(mic.detail.ifBlank { tr("Voice scoring is not reliable right now. Use the big buttons.", "La voz no es fiable ahora mismo. Usa los botones grandes.") }, color = Color.Black, fontSize = 15.sp)
            TextButton(onClick = { act.stopListening(); act.startListening() }) { Text(tr("Restart mic", "Reiniciar micro"), color = Color.Black, fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * Sideways phone = scoreboard you can read from the back of the court:
 * giant points on each side, games and sets in the middle, a slim control bar underneath.
 */
@Composable
private fun LandscapeBoard(
    act: MainActivity, ui: app.padelumpire.UiState, mic: MicStatus, nameA: String, nameB: String, badge: String,
    listening: Boolean, toggleMic: () -> Unit, w: Float, h: Float, serverName: String,
) {
    val s = ui.state
    val density = androidx.compose.ui.platform.LocalDensity.current
    fun size(dp: Float) = with(density) { dp.dp.toSp() }
    val barH = 58f
    val boardH = h - barH - 16f
    val midW = (w * 0.24f).coerceIn(150f, 300f)
    val sideW = (w - midW - 24f) / 2f
    // Two heavy digits are about 1.2 x the font size wide; keep them inside the half.
    val pointDp = minOf(boardH * 0.74f, sideW / 1.28f)
    val gamesDp = minOf(boardH * 0.30f, midW / 2.5f)

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (!mic.state.ok && mic.state != MicState.OFF) Text(
            "⚠ ${mic.state.label(UiLang.current).uppercase()} · ${tr("use the buttons", "usa los botones")}",
            color = Color.Black, fontWeight = FontWeight.Black, fontSize = 16.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.Warn).clickable { act.stopListening(); act.startListening() }.padding(4.dp),
        )
        Row(Modifier.fillMaxWidth().weight(1f)) {
            BoardSide(nameA, s.pointLabelOrTb(Team.US), s.server == Team.US && !s.isOver, C.Ball, size(pointDp), serverName,
                Modifier.weight(1f).scoreTap(!s.isOver, "tapA") { act.app.controller.tap(Team.US) })
            Column(Modifier.width(midW.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                Text(badge, color = if (s.isOver || s.isGoldenPoint || s.inTiebreak) C.Ball else C.Dim, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("GAMES", "JUEGOS"), color = C.Dim, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${s.gamesUs}", color = C.Ball, fontSize = size(gamesDp), fontWeight = FontWeight.Black)
                        Text(" – ", color = C.Dim, fontSize = size(gamesDp * 0.6f), fontWeight = FontWeight.Black)
                        Text("${s.gamesThem}", color = C.Sky, fontSize = size(gamesDp), fontWeight = FontWeight.Black)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SETS", color = C.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${s.setsUs}", color = C.Ball, fontSize = size(gamesDp * 0.55f), fontWeight = FontWeight.Black)
                        Text(" – ", color = C.Dim, fontSize = size(gamesDp * 0.4f), fontWeight = FontWeight.Black)
                        Text("${s.setsThem}", color = C.Sky, fontSize = size(gamesDp * 0.55f), fontWeight = FontWeight.Black)
                    }
                    if (s.completedSets.isNotEmpty()) Text(ScoreText.completedSets(s), color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            BoardSide(nameB, s.pointLabelOrTb(Team.THEM), s.server == Team.THEM && !s.isOver, C.Sky, size(pointDp), serverName,
                Modifier.weight(1f).scoreTap(!s.isOver, "tapB") { act.app.controller.tap(Team.THEM) })
        }
        Row(Modifier.fillMaxWidth().height(barH.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton("+ $nameA", C.Ball, Color.Black, Modifier.weight(1.4f), !s.isOver) { act.app.controller.tap(Team.US) }
            BarButton(tr("Undo", "Deshacer"), C.CourtLight, C.Text, Modifier.weight(1f)) { act.app.controller.undo() }
            BarButton(
                if (listening) "● ${mic.state.label(UiLang.current)}" else tr("Start listening", "Escuchar"),
                if (!listening) C.Ok else if (mic.state.ok) C.CourtLine else C.Warn, if (listening && mic.state.ok) C.Text else Color.Black,
                Modifier.weight(1.5f), onClick = toggleMic,
            )
            BarButton(tr("Score", "Marcador"), C.CourtLight, C.Text, Modifier.weight(1f)) { act.app.controller.readScore() }
            BarButton("+ $nameB", C.Sky, Color.Black, Modifier.weight(1.4f), !s.isOver) { act.app.controller.tap(Team.THEM) }
        }
    }
}

@Composable
private fun BoardSide(name: String, points: String, serving: Boolean, color: Color, pointSize: androidx.compose.ui.unit.TextUnit, server: String, modifier: Modifier) {
    Column(modifier.fillMaxHeight().serveFrame(serving, color), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (serving) ServingBanner(server.ifBlank { name }, color, 26.sp) else Text(name.uppercase(), color = color, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(points, color = color, fontSize = pointSize, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false,
            style = androidx.compose.ui.text.TextStyle(lineHeight = pointSize, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)))
    }
}

/** The serving team's half: tinted panel and a thick border in the team's colour, visible from the back of the court. */
private fun Modifier.serveFrame(serving: Boolean, color: Color): Modifier =
    if (serving) this.background(color.copy(alpha = 0.16f), RoundedCornerShape(20.dp)).border(5.dp, color, RoundedCornerShape(20.dp)).padding(4.dp)
    else this.padding(9.dp)

/** A big pill: "🎾 SERVING", with the server's name above it when the players are entered. */
@Composable
private fun ServingBanner(who: String, color: Color, size: androidx.compose.ui.unit.TextUnit) {
    Row(
        Modifier.clip(RoundedCornerShape(22.dp)).background(color).padding(horizontal = 14.dp, vertical = 4.dp).testTag("serving"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🎾", fontSize = size * 1.3f)
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (who.isNotBlank()) Text(who.uppercase(), color = Color.Black, fontSize = size, fontWeight = FontWeight.Black, maxLines = 1,
                overflow = TextOverflow.Ellipsis, lineHeight = size)
            Text(if (who.isBlank()) tr("SERVING", "SACA") else tr("SERVES", "SACA"), color = Color.Black,
                fontSize = if (who.isBlank()) size else size * 0.7f, fontWeight = FontWeight.Black, maxLines = 1, lineHeight = size)
        }
    }
}

@Composable
private fun BarButton(label: String, color: Color, textColor: Color, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxHeight().padding(vertical = 4.dp), shape = RoundedCornerShape(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor, disabledContainerColor = C.CourtLight),
    ) { Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

private fun app.padelumpire.engine.MatchState.pointLabelOrTb(t: Team) = pointLabel(t)

/**
 * The whole half of the scoreboard is a button for that team: tap the big number to add a point.
 * Two taps closer than 350 ms count once, so a fumbled double tap does not give two points.
 */
@Composable
private fun Modifier.scoreTap(enabled: Boolean, tag: String, onTap: () -> Unit): Modifier {
    var last by remember { mutableStateOf(Long.MIN_VALUE / 2) }
    return this.clip(RoundedCornerShape(20.dp))
        .clickable(enabled = enabled, onClickLabel = tr("Add a point", "Sumar un punto")) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - last >= 350) { last = now; onTap() }
        }
        .then(androidx.compose.ui.Modifier.testTag(tag))
}

@Composable
private fun TeamColumn(
    name: String, team: Team, points: String, games: Int, sets: Int, serving: Boolean, color: Color,
    pointSize: androidx.compose.ui.unit.TextUnit, server: String, modifier: Modifier,
) {
    Column(modifier.fillMaxHeight().serveFrame(serving, color), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        Text(name.uppercase(), color = color, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (serving) ServingBanner(server, color, 20.sp) else Spacer(Modifier.height(30.dp))
        Text(points, color = color, fontSize = pointSize, fontWeight = FontWeight.Black, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("GAMES", "JUEGOS"), color = C.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("$games", color = C.Text, fontSize = 52.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(22.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SETS", color = C.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("$sets", color = C.Text, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TeamButton(label: String, color: Color, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxHeight(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black, disabledContainerColor = C.CourtLight),
    ) { Text(label, fontSize = if (label.length > 9) 24.sp else 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun MicChip(mic: MicStatus, modifier: Modifier = Modifier) {
    val color = when {
        mic.state == MicState.OFF -> C.CourtLight
        mic.state.ok -> C.Ok
        else -> C.Warn
    }
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(color).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(if (mic.state == MicState.OFF) C.Dim else Color.Black))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(mic.state.label(UiLang.current), color = if (mic.state == MicState.OFF) C.Text else Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            if (mic.state != MicState.OFF && mic.engine.isNotBlank()) Text(
                listOf(mic.engine, mic.route).filter { it.isNotBlank() }.joinToString(" · "),
                color = Color.Black, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (mic.state == MicState.LISTENING || mic.state == MicState.HEARING) {
            Box(Modifier.width(36.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x55000000))) {
                Box(Modifier.fillMaxHeight().width((36 * mic.level).dp).background(Color.Black))
            }
        }
    }
}
