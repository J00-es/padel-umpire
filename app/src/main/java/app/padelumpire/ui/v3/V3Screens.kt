package app.padelumpire.ui.v3

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.PadelScoring
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.UiLang
import app.padelumpire.ui.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Wins and losses from this phone's matches. The phone owner plays for Team A ("we"). */
private data class MyRecord(val played: Int, val wins: Int, val streak: Int, val last5: List<Boolean>)

private fun record(all: List<MatchRecord>): MyRecord {
    val finished = all.map { it to PadelScoring.replay(it.config, it.rallies) }
        .filter { it.second.winner != null }
        .sortedByDescending { it.first.startedAt }
        .map { it.second.winner == Team.US }
    val wins = finished.count { it }
    var streak = 0
    for (w in finished) { if (w) streak++ else break }
    return MyRecord(finished.size, wins, streak, finished.take(5).reversed())
}

private fun allMatches(act: MainActivity): List<MatchRecord> {
    val current = act.app.controller.record
    val h = act.app.store.history()
    return if (h.none { it.id == current.id }) listOf(current) + h else h
}

@Composable
private fun Header(title: String, sub: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(64.dp)) {
        Box(
            Modifier.align(Alignment.CenterStart).padding(start = 12.dp).size(46.dp).clip(RoundedCornerShape(12.dp)).background(E.Panel)
                .clickable(onClickLabel = tr("Back", "Atrás"), onClick = onBack)
                .semantics { contentDescription = tr("Back", "Atrás") },
            contentAlignment = Alignment.Center,
        ) { IText("‹", 30.sp) }
        Column(
            Modifier.align(Alignment.TopCenter).width(230.dp).height(56.dp).clip(NotchShape).background(E.Bg),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            IText(sub, 10.sp, color = E.Dim)
            IText(title, 19.sp)
        }
    }
}

private val NotchShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val k = size.width * 0.10f
    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width - k, size.height); lineTo(k, size.height); close()
}

private val LEVELS = listOf("", "1.0", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0", "5.5", "6.0", "6.5", "7.0")

/**
 * Your player card: your character (skin, hair, style, kit colour), name, level and side,
 * plus your record from the matches on this phone. Kept on this phone only.
 */
@Composable
fun PlayerCardScreen(act: MainActivity, go: (Screen) -> Unit) {
    val profile = remember { ProfileStore(act) }
    var name by remember { mutableStateOf(profile.name) }
    var skin by remember { mutableIntStateOf(profile.skin.coerceIn(0, 3)) }
    var hair by remember { mutableIntStateOf(profile.hair.coerceIn(0, 3)) }
    var kit by remember { mutableIntStateOf(profile.kit.coerceIn(0, 3)) }
    var style by remember { mutableIntStateOf(profile.style.coerceIn(0, 3)) }
    var side by remember { mutableStateOf(profile.side) }
    var level by remember { mutableStateOf(profile.level) }
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val rec = remember(ui.record.rallies.size) { record(allMatches(act)) }
    val kitColor = AvatarLook.KITS[kit]
    val look = AvatarLook(AvatarLook.SKINS[skin], AvatarLook.HAIRS[hair], kitColor, HairStyle.entries[style])
    val shown = name.ifBlank { tr("PLAYER", "JUGADOR") }.uppercase()

    Box(Modifier.fillMaxSize()) {
        EsportsBackground(solo = kitColor)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
            Header(tr("PLAYER CARD", "TARJETA"), tr("YOUR PROFILE", "TU PERFIL")) { go(Screen.Score) }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // ---- Hero card ----
                Box(
                    Modifier.fillMaxWidth().height(290.dp).border(5.dp, kitColor.copy(alpha = 0.3f), RoundedCornerShape(24.dp)).padding(4.dp)
                        .clip(RoundedCornerShape(20.dp)).background(E.Panel).border(3.dp, kitColor, RoundedCornerShape(20.dp)),
                ) {
                    IText(level.ifBlank { "" }, 140.sp, color = Color.White.copy(alpha = 0.06f), modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp))
                    Column(Modifier.align(Alignment.TopStart).padding(14.dp)) {
                        Box(
                            Modifier.clip(Slant).background(E.Volt).clickable(onClickLabel = tr("Change level", "Cambiar nivel")) {
                                level = LEVELS[(LEVELS.indexOf(level).coerceAtLeast(0) + 1) % LEVELS.size]; profile.level = level
                            }.padding(horizontal = 14.dp, vertical = 5.dp),
                        ) { IText(if (level.isBlank()) tr("SET LEVEL", "NIVEL") else "LVL $level", 15.sp, color = E.VoltInk) }
                        Spacer(Modifier.height(4.dp))
                        IText(tr("TAP TO CHANGE", "TOCA PARA CAMBIAR"), 10.sp, color = E.Dim)
                    }
                    FlatAvatar(look, 150.dp, Modifier.align(Alignment.TopCenter).padding(top = 22.dp), bg = Color(0xFF1A1440), ring = kitColor, description = shown)
                    BasicTextField(
                        value = name, onValueChange = { v -> name = v.take(16); profile.name = name },
                        singleLine = true, cursorBrush = SolidColor(E.Volt),
                        textStyle = TextStyle(
                            fontFamily = Rubik, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, fontSize = 44.sp,
                            color = E.Text, textAlign = TextAlign.Center,
                            shadow = androidx.compose.ui.graphics.Shadow(kitColor, blurRadius = 28f),
                        ),
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 34.dp, start = 16.dp, end = 16.dp)
                            .semantics { contentDescription = tr("Your name", "Tu nombre") },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (name.isEmpty()) IText(tr("YOUR NAME", "TU NOMBRE"), 44.sp, color = Color.White.copy(alpha = 0.35f))
                                inner()
                            }
                        },
                    )
                    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("LEFT" to tr("LEFT · REVÉS", "IZQUIERDA · REVÉS"), "RIGHT" to tr("RIGHT · DRIVE", "DERECHA · DRIVE")).forEach { (key, label) ->
                            Box(
                                Modifier.clip(RoundedCornerShape(6.dp)).background(if (side == key) kitColor else E.Bg)
                                    .clickable { side = key; profile.side = key }.padding(horizontal = 10.dp, vertical = 4.dp),
                            ) { IText(label, 12.sp) }
                        }
                    }
                }
                IText(tr("Use this exact name in Players on court to see your character on the scoreboard.",
                    "Usa este mismo nombre en Jugadores en pista para ver tu personaje en el marcador."), 12.sp, color = E.Muted, maxLines = 3,
                    weight = FontWeight.ExtraBold)

                // ---- Record ----
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(tr("MATCHES", "PARTIDOS"), "${rec.played}", E.Text, Modifier.weight(1f))
                    StatTile(tr("WIN RATE", "VICTORIAS"), if (rec.played == 0) "–" else "${rec.wins * 100 / rec.played}%", E.Volt, Modifier.weight(1f))
                    StatTile(tr("STREAK", "RACHA"), "x${rec.streak}", E.Warn, Modifier.weight(1f))
                }
                if (rec.last5.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IText(tr("LAST ${rec.last5.size}", "ÚLTIMOS ${rec.last5.size}"), 14.sp, color = E.Muted, modifier = Modifier.weight(1f))
                    rec.last5.forEach { w ->
                        Box(Modifier.padding(start = 6.dp).size(width = 36.dp, height = 30.dp).clip(Slant).background(if (w) E.Volt else E.Red), contentAlignment = Alignment.Center) {
                            IText(if (w) tr("W", "G") else tr("L", "P"), 15.sp, color = if (w) E.VoltInk else E.Text)
                        }
                    }
                }

                // ---- Customise ----
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(E.Bg.copy(alpha = 0.85f)).border(1.dp, E.Edge, RoundedCornerShape(16.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IText(tr("CUSTOMISE", "PERSONALIZA"), 16.sp)
                    SwatchRow(tr("SKIN", "PIEL"), AvatarLook.SKINS, skin) { skin = it; profile.skin = it }
                    SwatchRow(tr("HAIR", "PELO"), AvatarLook.HAIRS, hair) { hair = it; profile.hair = it }
                    SwatchRow(tr("KIT", "EQUIPACIÓN"), AvatarLook.KITS, kit) { kit = it; profile.kit = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IText(tr("STYLE", "ESTILO"), 12.sp, color = E.Dim, modifier = Modifier.width(78.dp))
                        listOf(tr("SHORT", "CORTO"), tr("BUN", "MOÑO"), tr("CURLY", "RIZOS"), tr("CAP", "GORRA")).forEachIndexed { i, label ->
                            Box(
                                Modifier.padding(end = 6.dp).height(40.dp).clip(Slant).background(if (style == i) E.Volt else E.Chip)
                                    .clickable { style = i; profile.style = i }.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) { IText(label, 13.sp, color = if (style == i) E.VoltInk else E.Text) }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.weight(1f).height(54.dp).clip(Slant).background(E.Volt).clickable {
                            val text = buildString {
                                append(shown)
                                if (level.isNotBlank()) append(" · LVL $level")
                                append(" · ${rec.played} ").append(tr("matches", "partidos"))
                                if (rec.played > 0) append(" · ${rec.wins * 100 / rec.played}% ").append(tr("won", "ganados"))
                                if (rec.streak > 1) append(" · ").append(tr("streak", "racha")).append(" x${rec.streak}")
                                append(" · Padel Umpire")
                            }
                            runCatching {
                                act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { IText(tr("SHARE PLAYER CARD", "COMPARTIR TARJETA"), 18.sp, color = E.VoltInk) }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(Slant).background(E.Panel).border(1.dp, E.Edge, Slant).padding(horizontal = 14.dp, vertical = 8.dp)) {
        IText(label, 11.sp, color = E.Dim)
        IText(value, 32.sp, color = color)
    }
}

@Composable
private fun SwatchRow(label: String, colors: List<Color>, selected: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IText(label, 12.sp, color = E.Dim, modifier = Modifier.width(78.dp))
        colors.forEachIndexed { i, c ->
            Box(
                Modifier.padding(end = 8.dp).size(width = 46.dp, height = 40.dp).clip(Slant).background(c)
                    .border(3.dp, if (i == selected) Color.White else E.Edge, Slant)
                    .clickable { onPick(i) }
                    .semantics { contentDescription = "$label ${i + 1}" + if (i == selected) tr(", selected", ", elegido") else "" },
            )
        }
    }
}

/** Every match on this phone as esports cards: who played, the result, the sets. Tap one for the full analysis. */
@Composable
fun MatchesScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val matches = remember(ui.record.rallies.size) { allMatches(act) }
    val fmt = remember { SimpleDateFormat("EEE d MMM · HH:mm", Locale.UK) }
    val lang = UiLang.current
    Box(Modifier.fillMaxSize()) {
        EsportsBackground(solo = E.Blue)
        Column(Modifier.fillMaxSize()) {
            Header(tr("YOUR MATCHES", "TUS PARTIDOS"), tr("ON THIS PHONE", "EN ESTE MÓVIL")) { go(Screen.Score) }
            Box(
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(52.dp).clip(Slant).background(E.Volt).clickable { go(Screen.NewMatch) },
                contentAlignment = Alignment.Center,
            ) { IText(tr("+ NEW MATCH", "+ NUEVO PARTIDO"), 18.sp, color = E.VoltInk) }
            if (matches.isEmpty()) IText(tr("No matches yet.", "Aún no hay partidos."), 16.sp, color = E.Muted, modifier = Modifier.padding(16.dp))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(matches, key = { it.id }) { r ->
                    val s = remember(r.id, r.rallies.size) { PadelScoring.replay(r.config, r.rallies) }
                    val live = r.id == ui.record.id && s.winner == null
                    val won = s.winner == Team.US
                    val edge = when { live -> E.Volt; s.winner == null -> E.Edge; won -> E.Blue; else -> E.Red }
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(E.Bg.copy(alpha = 0.88f))
                            .border(2.dp, edge, RoundedCornerShape(18.dp)).clickable { go(Screen.Analysis(r.id)) }.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IText(fmt.format(Date(r.startedAt)).uppercase(), 13.sp, color = E.Muted, modifier = Modifier.weight(1f))
                            val chip = when { live -> tr("LIVE", "EN JUEGO"); s.winner == null -> tr("UNFINISHED", "SIN TERMINAR"); won -> tr("WIN", "VICTORIA"); else -> tr("LOSS", "DERROTA") }
                            Box(Modifier.clip(Slant).background(if (live || won) E.Volt else if (s.winner == null) E.Chip else E.Red).padding(horizontal = 12.dp, vertical = 3.dp)) {
                                IText(chip, 13.sp, color = if (live || won) E.VoltInk else E.Text)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TeamSide(r, Team.US, lang, Modifier.weight(1f))
                            IText("VS", 20.sp, color = E.Muted, glow = E.Violet, modifier = Modifier.padding(horizontal = 6.dp))
                            TeamSide(r, Team.THEM, lang, Modifier.weight(1f))
                        }
                        val watch = remember(r.id) { app.padelumpire.WatchStatsStore(act).load(r.id)?.summary() }
                        if (watch != null && watch.shots > 0) IText(
                            tr("WATCH: ${watch.shots} SHOTS · HARDEST ${watch.maxPower}", "RELOJ: ${watch.shots} GOLPES · MÁX ${watch.maxPower}") +
                                if (watch.maxHeart > 0) " · ♥ ${watch.avgHeart}" else "",
                            13.sp, color = E.Volt, align = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                        )
                        IText(
                            if (s.completedSets.isEmpty()) ScoreText.compact(s, lang) else ScoreText.completedSets(s) +
                                if (s.winner == null) "  ·  " + ScoreText.compact(s, lang) else "",
                            18.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun TeamSide(r: MatchRecord, team: Team, lang: app.padelumpire.engine.Lang, modifier: Modifier) {
    val kit = if (team == Team.US) E.Blue else E.Red
    val names = listOf(Side.LEFT, Side.RIGHT).map { r.lineup.name(team, it) }.filter { it.isNotBlank() }
        .ifEmpty { listOf(r.names.label(team, lang)) }
    Column(modifier, horizontalAlignment = if (team == Team.US) Alignment.Start else Alignment.End) {
        Row {
            names.forEach { n ->
                FlatAvatar(AvatarLook.forName(n, kit), 42.dp, Modifier.padding(end = 4.dp), bg = if (team == Team.US) E.BlueDeep else E.RedDeep, animate = false, description = n)
            }
        }
        IText(names.joinToString(" · ").uppercase(), 15.sp, glow = kit, modifier = Modifier.padding(top = 4.dp))
    }
}
