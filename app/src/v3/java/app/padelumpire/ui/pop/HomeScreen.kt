package app.padelumpire.ui.pop

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.PadelScoring
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.EsportsBackground
import app.padelumpire.ui.v3.FlatAvatar
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.ProfileStore
import app.padelumpire.ui.v3.Slant
import app.padelumpire.voice.ListeningService
import app.padelumpire.voice.MicState
import java.util.Calendar

/** The phone owner's record from this phone's finished matches (they play for Blue). Quit matches don't count. */
data class PopRecord(val played: Int, val wins: Int, val last5: List<Boolean>)

fun allMatches(act: MainActivity): List<MatchRecord> {
    val current = act.app.controller.record
    val h = act.app.store.history()
    return if (h.none { it.id == current.id } && current.rallies.isNotEmpty()) listOf(current) + h else h
}

fun popRecord(all: List<MatchRecord>): PopRecord {
    val finished = all.map { PadelScoring.replay(it.config, it.rallies) to it.startedAt }
        .filter { it.first.winner != null }.sortedByDescending { it.second }.map { it.first.winner == Team.US }
    return PopRecord(finished.size, finished.count { it }, finished.take(5).reversed())
}

/** A match is under way: points played and nobody has won yet. */
fun liveMatch(act: MainActivity): Boolean = act.app.controller.record.rallies.isNotEmpty() && !act.app.controller.state.isOver

/** Starts the match set up in Settings (lineup, rules) and turns the microphone on if voice is on. */
fun startMatch(act: MainActivity) {
    act.app.controller.newMatch()
    if (act.app.settings.value.voiceEnabled) act.startListening()
}

/** Home: play, quick match, matches, your card, settings; and your player card on the right. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val mic by ListeningService.status.collectAsStateWithLifecycle()
    val clicker by act.app.clicker.status.collectAsStateWithLifecycle()
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    val profile = remember { ProfileStore(act) }
    val rec = remember(ui.record.rallies.size) { popRecord(allMatches(act)) }
    val live = ui.record.rallies.isNotEmpty() && !ui.state.isOver
    val micGranted = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val micLine = when {
        mic.state != MicState.OFF -> tr("LISTENING", "ESCUCHANDO")
        !settings.voiceEnabled -> tr("VOICE OFF", "VOZ APAGADA")
        micGranted -> tr("MIC READY", "MICRO LISTO")
        else -> tr("MIC NEEDS PERMISSION", "MICRO SIN PERMISO")
    } + if (settings.needWakeWord && settings.voiceEnabled) tr(" · SAY “CUCU”", " · DI “CUCU”") else ""
    val micOk = settings.voiceEnabled && (micGranted || mic.state != MicState.OFF)
    val clickerOn = settings.clickerEnabled && clicker.connected.isNotEmpty()

    val left: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(300.dp)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(P.Yellow).padding(horizontal = 8.dp, vertical = 2.dp)) { IText("V3", 14.sp, color = E.VoltInk) }
            }
            VoltButton(tr("PLAY MATCH", "JUGAR PARTIDO"), tr("Add players, then go", "Añade jugadores y a jugar"), Modifier.fillMaxWidth()) { go(Screen.AddPlayers) }
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(Slant).background(E.Chip).clickable(role = Role.Button) {
                    if (live) go(Screen.Score) else {
                        act.app.settings.update { it.copy(lineup = Lineup()) }
                        act.app.controller.setLineup(Lineup())
                        startMatch(act); go(Screen.Score)
                    }
                }.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IText(if (live) tr("RESUME MATCH", "SEGUIR PARTIDO") else tr("QUICK MATCH", "PARTIDO RÁPIDO"), 20.sp, modifier = Modifier.weight(1f))
                IText(if (live) tr("BACK TO THE SCOREBOARD", "AL MARCADOR") else tr("TEAM A VS TEAM B", "EQUIPO A VS EQUIPO B"), 12.sp, color = E.Muted)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PopTile(tr("MATCHES", "PARTIDOS"), tr("HISTORY", "HISTORIAL"), Modifier.weight(1f)) { go(Screen.Matches) }
                PopTile(tr("PLAYER CARD", "TU TARJETA"), tr("YOUR LOOK", "TU LOOK"), Modifier.weight(1f)) { go(Screen.PlayerCard) }
                PopTile(tr("SETTINGS", "AJUSTES"), tr("CONTROLS · VOICE", "CONTROLES · VOZ"), Modifier.weight(1f)) { go(Screen.Paused) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusChip(micLine, if (micOk) Color(0xFF3DDC84) else E.Dim) { go(Screen.Controls) }
                StatusChip(if (clickerOn) tr("CLICKER CONNECTED", "MANDO CONECTADO") else tr("NO CLICKER", "SIN MANDO"), if (clickerOn) Color(0xFF3DDC84) else E.Dim) { go(Screen.Controls) }
            }
        }
    }
    val card: @Composable (Modifier, Dp) -> Unit = { m, avatar ->
        val kit = profile.look(E.Blue)
        Column(
            m.clip(RoundedCornerShape(22.dp)).background(Color(0xC70B0A16)).border(3.dp, E.Blue, RoundedCornerShape(22.dp))
                .clickable(role = Role.Button) { go(Screen.PlayerCard) }.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                IText(tr("YOUR CARD", "TU TARJETA"), 12.sp, color = E.Muted, modifier = Modifier.weight(1f))
                IText(tr("SEASON ", "TEMPORADA ") + (Calendar.getInstance().get(Calendar.YEAR) % 100), 12.sp, color = E.Muted)
            }
            FlatAvatar(kit, avatar, bg = Color(0xFF1A1440), ring = E.Blue, description = profile.name)
            IText(profile.name.ifBlank { tr("PLAYER", "JUGADOR") }.uppercase(), 38.sp, glow = E.Blue)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (profile.level.isNotBlank()) Box(Modifier.clip(Slant).background(E.Volt).padding(horizontal = 12.dp, vertical = 3.dp)) {
                    IText("LVL ${profile.level}", 14.sp, color = E.VoltInk)
                }
                IText(
                    "${rec.played} " + tr("MATCHES", "PARTIDOS") + if (rec.played > 0) " · ${rec.wins * 100 / rec.played}% " + tr("WON", "GANADOS") else "",
                    13.sp, color = E.Muted,
                )
            }
            if (rec.last5.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rec.last5.forEach { w ->
                    Box(Modifier.size(28.dp, 22.dp).clip(Slant).background(if (w) E.Volt else E.Red), contentAlignment = Alignment.Center) {
                        IText(if (w) tr("W", "G") else tr("L", "P"), 13.sp, color = if (w) E.VoltInk else E.Text)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        EsportsBackground()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 24.dp, top = 22.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    left(Modifier.width(430.dp).verticalScroll(rememberScrollState()))
                    Spacer(Modifier.weight(1f))
                    card(Modifier.width(318.dp).fillMaxHeight(), 150.dp)
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    left(Modifier.fillMaxWidth())
                    card(Modifier.fillMaxWidth(), 130.dp)
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, dot: Color, onClick: () -> Unit) {
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(P.Tile).border(1.dp, E.Edge, RoundedCornerShape(15.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        IText(label, 12.sp)
    }
}
