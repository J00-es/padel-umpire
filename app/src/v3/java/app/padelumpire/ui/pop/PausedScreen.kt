package app.padelumpire.ui.pop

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.VoiceChoice
import app.padelumpire.engine.Lang
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.SetsDialog
import app.padelumpire.ui.UiLang
import app.padelumpire.ui.VolumeDialog
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.EsportsBackground
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.QuitConfirm
import app.padelumpire.ui.v3.label
import app.padelumpire.ui.v3.Slant
import kotlinx.coroutines.delay

/** The announcer as the picker names it: ARENA, GEORGE, EMMA, ÁLEX, DORA, MY VOICE (or the phone's voice). */
fun announcerName(voice: VoiceChoice, lang: Lang): String = when (voice) {
    VoiceChoice.ARENA -> "ARENA"
    VoiceChoice.GEORGE -> if (lang == Lang.ES) "ÁLEX" else "GEORGE"
    VoiceChoice.EMMA -> if (lang == Lang.ES) "DORA" else "EMMA"
    VoiceChoice.MY_VOICE -> tr("MY VOICE", "MI VOZ")
    VoiceChoice.SYSTEM -> tr("PHONE VOICE", "VOZ DEL MÓVIL")
}

/**
 * In-game settings, shown while the match is paused (or from Home): Resume, a 3 x 2 grid of tiles, and the live
 * match on the right. Tapping the live card resumes too.
 */
@Composable
fun PausedScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    val live = ui.record.rallies.isNotEmpty() && !ui.state.isOver
    var askNew by remember { mutableStateOf(false) }
    var askQuit by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    val resume = { go(if (PadelPop.pausedFrom == Screen.Home && !live) Screen.Home else Screen.Score) }

    val left: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(190.dp)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(E.Bg).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    IText(tr("PAUSED", "EN PAUSA"), 13.sp, color = P.Yellow)
                }
            }
            if (live || PadelPop.pausedFrom == Screen.Score) {
                VoltButton(tr("RESUME MATCH", "SEGUIR PARTIDO"), tr("Back to the scoreboard", "Volver al marcador"), Modifier.fillMaxWidth(), height = 70.dp, onClick = resume)
                SlantTile(tr("QUIT GAME", "SALIR DEL PARTIDO"), tr("STOPS HERE · SAVED AS UNFINISHED", "SE PARA AQUÍ · SE GUARDA SIN TERMINAR"),
                    Modifier.fillMaxWidth(), subColor = E.Red, height = 50.dp) { askQuit = true }
            } else {
                VoltButton(tr("PLAY MATCH", "JUGAR PARTIDO"), tr("Add players, then go", "Añade jugadores y a jugar"), Modifier.fillMaxWidth(), height = 70.dp) { go(Screen.AddPlayers) }
            }
            val rules = setsLabel(settings.setsToWin) + " · " + ruleLabel(settings.deuceRule)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SlantTile(tr("CONTROLS", "CONTROLES"), tr("CLICKER · TAP · VOICE", "MANDO · TOQUE · VOZ"), Modifier.weight(1f)) { go(Screen.Controls) }
                SlantTile(tr("ANNOUNCER", "LOCUTOR"), announcerName(settings.voice, settings.voiceLang), Modifier.weight(1f), P.Yellow) { go(Screen.Announcer) }
                SlantTile(tr("MATCH RULES", "REGLAS"), rules, Modifier.weight(1f)) { go(Screen.Rules) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SlantTile(tr("NEW MATCH", "NUEVO PARTIDO"), if (live) tr("ENDS THIS ONE", "TERMINA ESTE") else tr("ADD PLAYERS", "AÑADE JUGADORES"), Modifier.weight(1f)) {
                    if (live) askNew = true else go(Screen.AddPlayers)
                }
                SlantTile(tr("YOUR MATCHES", "TUS PARTIDOS"), tr("HISTORY", "HISTORIAL"), Modifier.weight(1f)) { go(Screen.Matches) }
                SlantTile(tr("THEME", "TEMA"), themeName(settings), Modifier.weight(1f), subColor = P.Yellow) { go(Screen.Theme) }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        EsportsBackground()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 24.dp, top = 22.dp, bottom = 22.dp)) {
                    left(Modifier.width(450.dp).verticalScroll(rememberScrollState()))
                    Spacer(Modifier.weight(1f))
                    LiveCard(act, live, seconds, Modifier.width(300.dp).fillMaxHeight(), resume)
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    left(Modifier.fillMaxWidth())
                    LiveCard(act, live, seconds, Modifier.fillMaxWidth().height(250.dp), resume)
                }
            }
        }
    }

    if (askQuit) {
        val st = ui.state
        QuitConfirm(
            games = "${st.gamesUs}-${st.gamesThem}", set = st.setNumber,
            keep = { askQuit = false },
            quit = { askQuit = false; act.app.controller.quitMatch(); go(Screen.Home) },
        )
    }

    if (askNew) AlertDialog(
        onDismissRequest = { askNew = false },
        title = { Text(tr("Start a new match?", "¿Empezar otro partido?")) },
        text = { Text(tr("This match stops here and is saved to Your matches as unfinished.", "Este partido se para aquí y se guarda en Tus partidos como sin terminar.")) },
        confirmButton = { TextButton(onClick = { askNew = false; act.app.controller.quitMatch(); go(Screen.AddPlayers) }) { Text(tr("New match", "Nuevo partido")) } },
        dismissButton = { TextButton(onClick = { askNew = false }) { Text(tr("Keep playing", "Seguir jugando")) } },
    )
}

/** A dark slanted tile: title and a small line under it. */
@Composable
fun SlantTile(title: String, sub: String, modifier: Modifier = Modifier, subColor: Color = Color(0xFF8E8AA8), height: Dp = 58.dp, onClick: () -> Unit) {
    Column(
        modifier.height(height).clip(Slant).background(P.Tile).clickable(role = Role.Button, onClick = onClick).padding(start = 14.dp, end = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        IText(title, 14.sp, maxLines = 1)
        IText(sub, 10.sp, color = subColor, maxLines = 1)
    }
}

/** The match on the right: both teams, games and points, who serves and from where, how long it has been paused. */
@Composable
private fun LiveCard(act: MainActivity, live: Boolean, seconds: Int, modifier: Modifier, onResume: () -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val s = ui.state
    val lang = UiLang.current
    val serve = remember(ui.record) { act.app.controller.serveView() }
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(P.Panel).border(3.dp, P.Purple, shape).clickable(role = Role.Button, onClick = onResume).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            IText(if (s.isOver) tr("LAST MATCH", "ÚLTIMO PARTIDO") else tr("LIVE MATCH", "PARTIDO EN JUEGO"), 12.sp, color = E.Muted, modifier = Modifier.weight(1f))
            if (live) IText("● SET ${s.setNumber}", 12.sp, color = Color(0xFF3DDC84))
        }
        if (ui.record.rallies.isEmpty() && !live) {
            Spacer(Modifier.weight(1f))
            IText(tr("NO MATCH ON", "SIN PARTIDO"), 24.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            IText(tr("Start one with Play match", "Empieza con Jugar partido"), 12.sp, color = E.Muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.weight(1f))
            return@Column
        }
        listOf(Team.US, Team.THEM).forEach { t ->
            val names = listOf(Side.LEFT, Side.RIGHT).map { ui.record.lineup.name(t, it) }.filter { it.isNotBlank() }
                .joinToString(" · ").ifBlank { ui.record.names.label(t, lang) }.uppercase()
            val games = (s.completedSets.map { if (t == Team.US) it.us else it.them } + (if (s.isOver) emptyList() else listOf(if (t == Team.US) s.gamesUs else s.gamesThem)))
                .joinToString(" · ")
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(6.dp).fillMaxHeight().clip(CircleShape).background(teamColor(t)))
                Spacer(Modifier.width(10.dp))
                IText(names, 20.sp, maxLines = 1, modifier = Modifier.weight(1f))
                IText(games, 16.sp, color = E.Muted)
                IText(if (s.isOver) "" else s.pointLabel(t), 34.sp, glow = teamColor(t), align = TextAlign.End, modifier = Modifier.width(56.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        if (serve != null && !s.isOver) {
            val who = ui.record.lineup.name(serve.serverTeam, serve.serverSide).ifBlank { ui.record.names.label(serve.serverTeam, lang) }.uppercase()
            val from = if (serve.box == Side.RIGHT) tr("FROM THE RIGHT", "DESDE LA DERECHA") else tr("FROM THE LEFT", "DESDE LA IZQUIERDA")
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(E.Chip).padding(horizontal = 12.dp, vertical = 8.dp)) {
                IText(who + tr(" SERVES · ", " SACA · ") + from, 13.sp, color = Color(0xFFE9E3FF))
            }
        }
        val clock = "%d:%02d".format(seconds / 60, seconds % 60)
        IText(tr("Paused $clock · tap to resume", "En pausa $clock · toca para seguir"), 12.sp, color = Color(0xFF8E8AA8),
            align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * Match rules and everything from the old in-game menu that has no tile of its own: sets, switch server, one more set,
 * reset, share, volume, dim, analysis, history, help, players, Fitbit, recording your voice and every setting.
 */
@Composable
fun RulesScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    val ctrl = act.app.controller
    var sets by remember { mutableStateOf(false) }
    var volume by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    val s = ui.state
    Box(Modifier.fillMaxSize()) {
        EsportsBackground()
        Column(Modifier.fillMaxSize()) {
            PopHeader(tr("MATCH RULES", "REGLAS"), { go(PadelPop.hub) }) {
                IText(setsLabel(s.config.setsToWin) + " · " + ruleLabel(s.config.deuceRule), 13.sp, color = E.Muted)
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Section(tr("THIS MATCH", "ESTE PARTIDO"))
                TileRow(
                    Triple(tr("NUMBER OF SETS", "NÚMERO DE SETS"), setsLabel(s.config.setsToWin)) { sets = true },
                    Triple(tr("SWITCH SERVER", "CAMBIAR SAQUE"), tr("WHO SERVES NOW", "QUIÉN SACA AHORA")) { ctrl.setServer(s.server.other()) },
                    Triple(tr("ONE MORE SET", "UN SET MÁS"), tr("KEEP PLAYING", "SEGUIR JUGANDO")) { ctrl.oneMoreSet() },
                )
                TileRow(
                    Triple(tr("RESET TO LOVE ALL", "REINICIAR A CERO"), tr("SAME PLAYERS", "MISMOS JUGADORES")) { reset = true },
                    Triple(tr("SHARE SCORE", "COMPARTIR"), tr("SEND THE RESULT", "ENVIAR RESULTADO")) { act.shareScore() },
                    Triple(tr("WHY WE WON / LOST", "POR QUÉ"), tr("THIS MATCH", "ESTE PARTIDO")) { go(Screen.Analysis(ui.record.id)) },
                )
                Section(tr("NEXT MATCH", "PRÓXIMO PARTIDO"))
                TileRow(
                    Triple(tr("SCORING", "PUNTUACIÓN"), ruleLabel(settings.deuceRule)) { go(Screen.AddPlayers) },
                    Triple(tr("PLAYERS", "JUGADORES"), tr("NAMES & FORMAT", "NOMBRES Y FORMATO")) { go(Screen.AddPlayers) },
                    Triple(tr("GOOGLE SIGN-IN", "ACCESO GOOGLE"), tr("SAVED PLAYERS", "JUGADORES GUARDADOS")) { go(Screen.Players) },
                )
                Section(tr("SOUND & SCREEN", "SONIDO Y PANTALLA"))
                TileRow(
                    Triple(tr("UMPIRE VOLUME", "VOLUMEN"), "${settings.umpireLoudness}%") { volume = true },
                    Triple(tr("DIM SCREEN", "ATENUAR"), tr("KEEPS LISTENING", "SIGUE ESCUCHANDO")) { act.setDim(true); go(Screen.Score) },
                    Triple(tr("RECORD MY VOICE", "GRABAR MI VOZ"), tr("YOUR OWN CLIPS", "TUS CLIPS")) { go(Screen.MyVoice) },
                )
                Section(tr("MORE", "MÁS"))
                TileRow(
                    Triple(tr("HISTORY", "HISTORIAL"), tr("TRANSCRIPTS", "TRANSCRIPCIONES")) { go(Screen.History) },
                    Triple(tr("HELP", "AYUDA"), tr("COMMANDS & SCORING", "COMANDOS Y PUNTOS")) { go(Screen.Help) },
                    Triple(tr("FITBIT", "FITBIT"), tr("WRIST ALERTS", "AVISOS EN LA MUÑECA")) { go(Screen.Fitbit) },
                )
                SlantTile(tr("ALL SETTINGS", "TODOS LOS AJUSTES"), tr("LANGUAGE, MIC, WAKE WORD, EVERYTHING", "IDIOMA, MICRO, PALABRA CLAVE, TODO"), Modifier.fillMaxWidth()) {
                    go(Screen.Settings)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
    if (sets) SetsDialog(act, s.config.setsToWin) { sets = false }
    if (volume) VolumeDialog(act) { volume = false }
    if (reset) AlertDialog(
        onDismissRequest = { reset = false },
        title = { Text(tr("Reset to love all?", "¿Reiniciar a cero?")) },
        text = { Text(tr("Removes every point of this match (same rules and transcript). Use Undo for a single point.", "Borra todos los puntos de este partido (mismas reglas y transcripción). Usa Deshacer para un solo punto.")) },
        confirmButton = { TextButton(onClick = { reset = false; ctrl.resetMatch() }) { Text(tr("Reset", "Reiniciar")) } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text(tr("Cancel", "Cancelar")) } },
    )
}

@Composable
private fun Section(title: String) = IText(title, 12.sp, color = P.Yellow, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun TileRow(vararg tiles: Triple<String, String, () -> Unit>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.forEach { (t, sub, on) -> SlantTile(t, sub, Modifier.weight(1f), onClick = on) }
    }
}

/** The pause menu's THEME tile label: the chosen theme, or AUTO when the light sensor picks it. */
private fun themeName(s: app.padelumpire.AppSettings): String =
    if (s.scoreThemeAuto) "AUTO" else s.scoreTheme.label().uppercase()
