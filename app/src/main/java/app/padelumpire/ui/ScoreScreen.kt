package app.padelumpire.ui

import androidx.compose.foundation.background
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
    val s = ui.state
    val names = ui.record.names
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    if (act.dimmed) {
        // Battery saver while courtside: near-black screen, tap anywhere to wake.
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { act.setDim(false) }, contentAlignment = Alignment.Center) {
            Text("${ScoreText.points(s)}   ·   ${ScoreText.games(s)}\nTap to wake", color = Color(0xFF3A5A4C), fontSize = 28.sp, textAlign = TextAlign.Center)
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val pointSize = if (landscape) (maxHeight.value / 4.2f).sp else (maxWidth.value / 3.6f).coerceAtMost(150f).sp

        Column(Modifier.fillMaxSize().padding(12.dp)) {
            // ---- Mic status + Start/Stop listening ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                MicChip(mic, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                val listening = mic.state != MicState.OFF
                BigButton(
                    if (listening) "Stop listening" else "Start listening",
                    color = if (listening) C.Warn else C.Ok,
                ) { if (listening) act.stopListening() else act.startListening() }
            }
            if (!mic.state.ok && mic.state != MicState.OFF) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(C.Warn).padding(12.dp)) {
                    Column {
                        Text(mic.state.label.uppercase(), color = Color.Black, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        Text(mic.detail.ifBlank { "Voice scoring is not reliable right now. Use the big buttons." }, color = Color.Black, fontSize = 15.sp)
                        TextButton(onClick = { act.stopListening(); act.startListening() }) { Text("Restart mic", color = Color.Black, fontWeight = FontWeight.Bold) }
                    }
                }
            }

            // ---- Score ----
            Row(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
                TeamColumn(names.us, Team.US, s.pointLabelOrTb(Team.US), s.gamesUs, s.setsUs, s.server == Team.US && !s.isOver, C.Ball, pointSize, Modifier.weight(1f))
                Box(Modifier.width(2.dp).fillMaxHeight().background(C.CourtLine))
                TeamColumn(names.them, Team.THEM, s.pointLabelOrTb(Team.THEM), s.gamesThem, s.setsThem, s.server == Team.THEM && !s.isOver, C.Sky, pointSize, Modifier.weight(1f))
            }

            // ---- Context line ----
            val badge = when {
                s.isOver -> "MATCH OVER · ${if (s.winner == Team.US) names.us else names.them} won"
                s.inMatchTiebreak -> "MATCH TIEBREAK · first to ${s.config.matchTiebreakPoints}"
                s.inTiebreak -> "TIEBREAK · first to ${s.config.tiebreakPoints}, win by 2"
                s.isGoldenPoint -> "GOLDEN POINT · next point wins the game"
                s.isDeuce -> "DEUCE"
                s.isBreakPoint -> "BREAK POINT"
                else -> "Set ${s.setNumber}"
            }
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
                (if (ui.lastHeardWasCommand) "✓ Heard: " else "Heard: ") + ui.lastHeard,
                color = if (ui.lastHeardWasCommand) C.Ok else C.Dim, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )

            if (s.isOver) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Why we won / lost", Modifier.weight(1f)) { go(Screen.Analysis(ui.record.id)) }
                    BigButton("New match", Modifier.weight(1f), color = C.Sky) { go(Screen.NewMatch) }
                }
            }

            // ---- Two big team buttons ----
            Row(Modifier.fillMaxWidth().height(if (landscape) 110.dp else 150.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TeamButton("+ ${names.us.uppercase()}", C.Ball, Modifier.weight(1f), enabled = !s.isOver) { act.app.controller.tap(Team.US) }
                TeamButton("+ ${names.them.uppercase()}", C.Sky, Modifier.weight(1f), enabled = !s.isOver) { act.app.controller.tap(Team.THEM) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Undo", Modifier.weight(1f), color = C.CourtLight, textColor = C.Text) { act.app.controller.undo() }
                BigButton("Score", Modifier.weight(1f), color = C.CourtLight, textColor = C.Text) { act.app.controller.readScore() }
                Box(Modifier.weight(1f)) {
                    BigButton("Menu", Modifier.fillMaxWidth(), color = C.CourtLight, textColor = C.Text) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("New match") }, onClick = { menu = false; go(Screen.NewMatch) })
                        DropdownMenuItem(text = { Text("Why we won / lost (this match)") }, onClick = { menu = false; go(Screen.Analysis(ui.record.id)) })
                        DropdownMenuItem(text = { Text("History & transcripts") }, onClick = { menu = false; go(Screen.History) })
                        DropdownMenuItem(text = { Text("Players & Google sign-in") }, onClick = { menu = false; go(Screen.Players) })
                        DropdownMenuItem(text = { Text("Fitbit alerts") }, onClick = { menu = false; go(Screen.Fitbit) })
                        DropdownMenuItem(text = { Text("Settings & announcer") }, onClick = { menu = false; go(Screen.Settings) })
                        DropdownMenuItem(text = { Text("How scoring & commands work") }, onClick = { menu = false; go(Screen.Help) })
                        DropdownMenuItem(text = { Text("Dim screen (keeps listening)") }, onClick = { menu = false; act.setDim(true) })
                        DropdownMenuItem(text = { Text("Reset this match to love all") }, onClick = { menu = false; confirmReset = true })
                    }
                }
            }
        }
    }

    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset to love all?") },
        text = { Text("Removes every point of this match (same rules and transcript). Use Undo for a single point.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; act.app.controller.resetMatch() }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
    )
}

private fun app.padelumpire.engine.MatchState.pointLabelOrTb(t: Team) = pointLabel(t)

@Composable
private fun TeamColumn(
    name: String, team: Team, points: String, games: Int, sets: Int, serving: Boolean, color: Color,
    pointSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier,
) {
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (serving) Box(Modifier.size(14.dp).clip(CircleShape).background(C.Ball))
            if (serving) Spacer(Modifier.width(6.dp))
            Text(name.uppercase(), color = color, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(points, color = color, fontSize = pointSize, fontWeight = FontWeight.Black, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("GAMES", color = C.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.Black, disabledContainerColor = C.CourtLight),
    ) { Text(label, fontSize = 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
            Text(mic.state.label, color = if (mic.state == MicState.OFF) C.Text else Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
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
