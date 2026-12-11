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
        BackBar("History") { go(Screen.Score) }
        if (matches.isEmpty()) Text("No matches yet.", color = C.Dim)
        LazyColumn {
            items(matches, key = { it.id }) { r ->
                val s = remember(r.id, r.rallies.size) { PadelScoring.replay(r.config, r.rallies) }
                Column(Modifier.fillMaxWidth().clickable { go(Screen.Analysis(r.id)) }.padding(vertical = 10.dp)) {
                    Text(
                        "${fmt.format(Date(r.startedAt))}${if (r.id == ui.record.id) "  · current" else ""}",
                        color = C.Dim, fontSize = 13.sp,
                    )
                    Text("${r.names.us} vs ${r.names.them}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when (s.winner) {
                            null -> "In progress · ${ScoreText.compact(s)}"
                            else -> "${if (s.winner == app.padelumpire.engine.Team.US) "Won" else "Lost"} · ${ScoreText.completedSets(s)}"
                        },
                        color = if (s.winner == app.padelumpire.engine.Team.US) C.Ok else if (s.winner != null) C.Warn else C.Text,
                    )
                    Text("${r.rallies.size} points · ${r.transcript.count { it.kind == EntryKind.SPEECH }} transcript lines", color = C.Dim, fontSize = 13.sp)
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
        Column(Modifier.padding(12.dp)) { BackBar("Analysis") { go(Screen.History) }; Text("Match not found.") }
        return
    }
    val a = remember(record) { MatchAnalyzer.analyze(record) }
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
        item { BackBar("Why we won / lost") { go(Screen.History) } }
        item {
            Section("The story") {
                a.insights.forEachIndexed { i, s ->
                    Text((if (i == 0) "" else "• ") + s, fontSize = if (i == 0) 20.sp else 16.sp, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        if (a.momentum.size > 1) item {
            Section("Momentum (up = you on top)") {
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
                a.sets.forEach { Text("Set ${it.set}: points ${it.pointsUs}–${it.pointsThem}${it.result?.let { r -> " · games ${r.label()}" } ?: ""}", color = C.Dim) }
            }
        }
        item {
            Section("Numbers (${record.names.us} · ${record.names.them})") {
                StatRow("Points won", "${a.us.pointsWon}", "${a.them.pointsWon}")
                StatRow("Service points won", pct(a.us.servicePointsWon, a.us.servicePointsPlayed), pct(a.them.servicePointsWon, a.them.servicePointsPlayed))
                StatRow("Service games held", frac(a.us.serviceGamesWon, a.us.serviceGamesPlayed), frac(a.them.serviceGamesWon, a.them.serviceGamesPlayed))
                StatRow("Break points converted", frac(a.us.breakPointsConverted, a.us.breakPointChances), frac(a.them.breakPointsConverted, a.them.breakPointChances))
                StatRow("Break points saved", frac(a.us.breakPointsSaved, a.us.breakPointsFaced), frac(a.them.breakPointsSaved, a.them.breakPointsFaced))
                StatRow("Pressure points won", "${a.us.pressurePointsWon}", "${a.them.pressurePointsWon}")
                if (a.deuceGames > 0) StatRow("Deuce games won", "${a.us.deuceGamesWon}", "${a.them.deuceGamesWon}")
                if (a.goldenPoints > 0) StatRow("Golden points won", "${a.us.goldenPointsWon}", "${a.them.goldenPointsWon}")
                if (a.tiebreaks > 0) StatRow("Tiebreaks won", "${a.us.tiebreaksWon}", "${a.them.tiebreaksWon}")
                StatRow("Longest point run", "${a.us.longestPointRun}", "${a.them.longestPointRun}")
                StatRow("Longest game run", "${a.us.longestGameRun}", "${a.them.longestGameRun}")
                reasons(a.us, a.them)?.let { Text(it, color = C.Dim, fontSize = 14.sp) }
                a.durationMinutes?.let { Text("Duration ≈ $it min", color = C.Dim) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                BigButton("Share report + transcript", Modifier.weight(1f)) {
                    val text = MatchAnalyzer.report(record, a)
                    act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Padel match report").putExtra(Intent.EXTRA_TEXT, text), "Share match report"))
                }
                if (record.id != ui.record.id) BigButton("Delete", color = C.Warn) { confirmDelete = true }
            }
            Text("Tip: share to any assistant and ask for coaching on the transcript.", color = C.Dim, fontSize = 13.sp)
        }
        item {
            Text("Transcript (${record.transcript.size} lines)", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All", "Talk", "Commands", "Umpire").forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f) }) }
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
        title = { Text("Delete this match?") },
        text = { Text("Score, analysis and transcript will be removed from this phone.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; act.app.store.delete(record.id); go(Screen.History) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

private fun pct(n: Int, d: Int) = if (d == 0) "–" else "${n * 100 / d}%"
private fun frac(n: Int, d: Int) = if (d == 0) "–" else "$n/$d"

private fun reasons(us: TeamStats, them: TeamStats): String? {
    if (us.reasons.isEmpty() && them.reasons.isEmpty()) return null
    return "Called reasons · won: ${us.reasons.entries.joinToString { "${it.key} ${it.value}" }.ifBlank { "–" }} · lost: ${them.reasons.entries.joinToString { "${it.key} ${it.value}" }.ifBlank { "–" }}"
}

@Composable
private fun StatRow(label: String, us: String, them: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = C.Dim)
        Text(us, Modifier.weight(0.4f), color = C.Ball, fontWeight = FontWeight.Bold)
        Text(them, Modifier.weight(0.4f), color = C.Sky, fontWeight = FontWeight.Bold)
    }
}
