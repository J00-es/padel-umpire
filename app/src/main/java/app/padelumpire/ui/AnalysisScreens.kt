package app.padelumpire.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.engine.EntryKind
import app.padelumpire.engine.MatchAnalyzer
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.PadelScoring
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.TeamStats
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(act: MainActivity, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val matches = remember(ui.record.rallies.size) {
        val h = act.app.store.history()
        if (h.none { it.id == ui.record.id }) listOf(ui.record) + h else h
    }
    val fmt = remember { SimpleDateFormat("EEE d MMM, HH:mm", Locale.UK) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        BackBar(tr("History", "Historial")) { go(Screen.Score) }
        if (matches.isEmpty()) Text(tr("No matches yet.", "Aún no hay partidos."), color = C.Dim)
        LazyColumn {
            items(matches, key = { it.id }) { r ->
                val s = remember(r.id, r.rallies.size) { PadelScoring.replay(r.config, r.rallies) }
                Column(Modifier.fillMaxWidth().clickable { go(Screen.Analysis(r.id)) }.padding(vertical = 10.dp)) {
                    Text(
                        "${fmt.format(Date(r.startedAt))}${if (r.id == ui.record.id) tr("  · current", "  · actual") else ""}",
                        color = C.Dim, fontSize = 13.sp,
                    )
                    Text("${r.names.label(app.padelumpire.engine.Team.US, UiLang.current)} vs ${r.names.label(app.padelumpire.engine.Team.THEM, UiLang.current)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when (s.winner) {
                            null -> "${tr("In progress", "En juego")} · ${ScoreText.compact(s, UiLang.current)}"
                            else -> "${if (s.winner == app.padelumpire.engine.Team.US) tr("Team A won", "Ganó el Equipo A") else tr("Team B won", "Ganó el Equipo B")} · ${ScoreText.completedSets(s)}"
                        },
                        color = if (s.winner == app.padelumpire.engine.Team.US) C.Ok else if (s.winner != null) C.Warn else C.Text,
                    )
                    Text(tr("${r.rallies.size} points · ${r.transcript.count { it.kind == EntryKind.SPEECH }} transcript lines", "${r.rallies.size} puntos · ${r.transcript.count { it.kind == EntryKind.SPEECH }} líneas de transcripción"), color = C.Dim, fontSize = 13.sp)
                }
                HorizontalDivider(color = C.CourtLine)
            }
        }
    }
}

@Composable
fun AnalysisScreen(act: MainActivity, id: String, go: (Screen) -> Unit) {
    val ui by act.app.controller.ui.collectAsStateWithLifecycle()
    val record: MatchRecord? = remember(id, ui.record.rallies.size, ui.record.transcript.size) {
        if (ui.record.id == id) ui.record else act.app.store.load(id)
    }
    var filter by remember { mutableStateOf("All") }
    var confirmDelete by remember { mutableStateOf(false) }
    if (record == null) {
        Column(Modifier.padding(12.dp)) { BackBar(tr("Analysis", "Análisis")) { go(Screen.History) }; Text(tr("Match not found.", "Partido no encontrado.")) }
        return
    }
    val lang = UiLang.current
    val a = remember(record, lang) { MatchAnalyzer.analyze(record, lang) }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.UK) }
    val entries = record.transcript.filter {
        when (filter) {
            "Talk" -> it.kind == EntryKind.SPEECH
            "Commands" -> it.kind == EntryKind.COMMAND || it.kind == EntryKind.IGNORED
            "Umpire" -> it.kind == EntryKind.ANNOUNCER
            else -> true
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(12.dp)) {
        item { BackBar(tr("Why we won / lost", "Por qué ganamos / perdimos")) { go(Screen.History) } }
        item {
            Section(tr("The story", "La historia")) {
                a.insights.forEachIndexed { i, s ->
                    Text((if (i == 0) "" else "• ") + s, fontSize = if (i == 0) 20.sp else 16.sp, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        if (app.padelumpire.BuildConfig.V3) item { WatchSection(act, record.id) }
        if (a.momentum.size > 1) item {
            Section(tr("Momentum (up = you on top)", "Dinámica (arriba = Equipo A por delante)")) {
                val pts = listOf(0) + a.momentum
                val max = maxOf(1, pts.maxOf { kotlin.math.abs(it) })
                Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                    val mid = size.height / 2
                    drawLine(C.CourtLine, Offset(0f, mid), Offset(size.width, mid), 2f)
                    val path = Path()
                    pts.forEachIndexed { i, v ->
                        val x = size.width * i / (pts.size - 1)
                        val y = mid - (v.toFloat() / max) * (mid - 6)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, C.Ball, style = Stroke(width = 5f))
                }
                a.sets.forEach { Text("Set ${it.set}: ${tr("points", "puntos")} ${it.pointsUs}–${it.pointsThem}${it.result?.let { r -> " · ${tr("games", "juegos")} ${r.label()}" } ?: ""}", color = C.Dim) }
            }
        }
        item {
            Section("${tr("Numbers", "Números")} (${record.names.label(app.padelumpire.engine.Team.US, lang)} · ${record.names.label(app.padelumpire.engine.Team.THEM, lang)})") {
                StatRow(tr("Points won", "Puntos ganados"), "${a.us.pointsWon}", "${a.them.pointsWon}")
                StatRow(tr("Service points won", "Puntos ganados al saque"), pct(a.us.servicePointsWon, a.us.servicePointsPlayed), pct(a.them.servicePointsWon, a.them.servicePointsPlayed))
                StatRow(tr("Service games held", "Juegos de saque ganados"), frac(a.us.serviceGamesWon, a.us.serviceGamesPlayed), frac(a.them.serviceGamesWon, a.them.serviceGamesPlayed))
                StatRow(tr("Break points converted", "Bolas de break convertidas"), frac(a.us.breakPointsConverted, a.us.breakPointChances), frac(a.them.breakPointsConverted, a.them.breakPointChances))
                StatRow(tr("Break points saved", "Bolas de break salvadas"), frac(a.us.breakPointsSaved, a.us.breakPointsFaced), frac(a.them.breakPointsSaved, a.them.breakPointsFaced))
                StatRow(tr("Pressure points won", "Puntos de presión ganados"), "${a.us.pressurePointsWon}", "${a.them.pressurePointsWon}")
                if (a.deuceGames > 0) StatRow(tr("Deuce games won", "Juegos con iguales ganados"), "${a.us.deuceGamesWon}", "${a.them.deuceGamesWon}")
                if (a.goldenPoints > 0) StatRow(tr("Golden points won", "Puntos de oro ganados"), "${a.us.goldenPointsWon}", "${a.them.goldenPointsWon}")
                if (a.tiebreaks > 0) StatRow(tr("Tiebreaks won", "Tie-breaks ganados"), "${a.us.tiebreaksWon}", "${a.them.tiebreaksWon}")
                StatRow(tr("Longest point run", "Mejor racha de puntos"), "${a.us.longestPointRun}", "${a.them.longestPointRun}")
                StatRow(tr("Longest game run", "Mejor racha de juegos"), "${a.us.longestGameRun}", "${a.them.longestGameRun}")
                reasons(a.us, a.them)?.let { Text(it, color = C.Dim, fontSize = 14.sp) }
                a.durationMinutes?.let { Text(tr("Duration ≈ $it min", "Duración ≈ $it min"), color = C.Dim) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                BigButton(tr("Share report + transcript", "Compartir informe + transcripción"), Modifier.weight(1f)) {
                    val text = MatchAnalyzer.report(record, a, lang)
                    act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, tr("Padel match report", "Informe del partido de pádel")).putExtra(Intent.EXTRA_TEXT, text), tr("Share match report", "Compartir informe")))
                }
                if (record.id != ui.record.id) BigButton(tr("Delete", "Borrar"), color = C.Warn) { confirmDelete = true }
            }
            Text(tr("Tip: share to any assistant and ask for coaching on the transcript.", "Consejo: compártelo con cualquier asistente y pídele consejos sobre la transcripción."), color = C.Dim, fontSize = 13.sp)
        }
        item {
            Text(tr("Transcript (${record.transcript.size} lines)", "Transcripción (${record.transcript.size} líneas)"), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All" to "Todo", "Talk" to "Charla", "Commands" to "Comandos", "Umpire" to "Árbitro").forEach { (f, fe) -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(tr(f, fe)) }) }
            }
        }
        items(entries) { e ->
            val color = when (e.kind) {
                EntryKind.SPEECH -> C.Text; EntryKind.COMMAND -> C.Ok; EntryKind.IGNORED -> C.Amber
                EntryKind.ANNOUNCER -> C.Sky; EntryKind.SYSTEM -> C.Dim
            }
            Column(Modifier.padding(vertical = 3.dp)) {
                Text("${fmt.format(Date(e.atMillis))} · ${e.kind.name.lowercase()} · ${e.score}", color = C.Dim, fontSize = 11.sp)
                Text(e.text + (e.note?.let { "  ($it)" } ?: ""), color = color, fontSize = 15.sp)
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Delete this match?", "¿Borrar este partido?")) },
        text = { Text(tr("Score, analysis and transcript will be removed from this phone.", "El marcador, el análisis y la transcripción se borrarán de este teléfono.")) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; act.app.store.delete(record.id); go(Screen.History) }) { Text(tr("Delete", "Borrar")) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel", "Cancelar")) } },
    )
}

private fun pct(n: Int, d: Int) = if (d == 0) "–" else "${n * 100 / d}%"
private fun frac(n: Int, d: Int) = if (d == 0) "–" else "$n/$d"

private fun reasons(us: TeamStats, them: TeamStats): String? {
    if (us.reasons.isEmpty() && them.reasons.isEmpty()) return null
    return "${tr("Called reasons · Team A won", "Motivos cantados · ganó el Equipo A")}: ${us.reasons.entries.joinToString { "${it.key} ${it.value}" }.ifBlank { "–" }} · ${tr("Team B won", "ganó el Equipo B")}: ${them.reasons.entries.joinToString { "${it.key} ${it.value}" }.ifBlank { "–" }}"
}

@Composable
private fun StatRow(label: String, us: String, them: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = C.Dim)
        Text(us, Modifier.weight(0.4f), color = C.Ball, fontWeight = FontWeight.Bold)
        Text(them, Modifier.weight(0.4f), color = C.Sky, fontWeight = FontWeight.Bold)
    }
}


/** PadelPop only: the shots and heart rate the watch measured in this match, if it was worn. */
@Composable
private fun WatchSection(act: MainActivity, id: String) {
    val store = remember { app.padelumpire.WatchStatsStore(act) }
    val m = remember(id) { store.load(id) } ?: return
    val all = m.summary()
    val lang = UiLang.current
    Section(tr("From your watch", "Desde tu reloj")) {
        Text(tr("${all.shots} shots · average power ${all.avgPower} · hardest ${all.maxPower}", "${all.shots} golpes · potencia media ${all.avgPower} · máxima ${all.maxPower}"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (all.maxHeart > 0) Text(tr("Heart rate: average ${all.avgHeart}, highest ${all.maxHeart} bpm", "Pulso: media ${all.avgHeart}, máximo ${all.maxHeart} ppm"), fontSize = 16.sp)
        if (all.shots >= 12 && all.latePower < all.earlyPower * 0.9)
            Text(tr("Your hardest shots got softer later in the match (${all.earlyPower} to ${all.latePower}).", "Tus golpes más fuertes perdieron potencia al final (${all.earlyPower} a ${all.latePower})."), fontSize = 16.sp)
        if (all.byType.isNotEmpty()) Text(all.byType.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key.label(lang.code)} ${it.value}" }, fontSize = 16.sp)
        m.setSummaries().forEach { (set, x) ->
            Text("Set $set: " + tr("${x.shots} shots, power ${x.avgPower}", "${x.shots} golpes, potencia ${x.avgPower}") + (if (x.avgHeart > 0) ", ♥ ${x.avgHeart}" else ""), fontSize = 15.sp)
        }
        TextButton(onClick = {
            // The numbers per swing (no raw sensor stream), as a file the player can choose to send, for example to tune shot detection.
            val f = store.file(id) ?: return@TextButton
            val dir = java.io.File(act.cacheDir, "shared").apply { mkdirs() }
            val out = java.io.File(dir, "padelpop-watch-$id.json").also { f.copyTo(it, overwrite = true) }
            val uri = androidx.core.content.FileProvider.getUriForFile(act, "${act.packageName}.share", out)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(android.content.Intent.createChooser(send, tr("Share watch data", "Compartir datos del reloj")))
        }) { Text(tr("Share watch data", "Compartir datos del reloj")) }
    }
}
