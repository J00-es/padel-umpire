package app.padelumpire.ui.v3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.ScoreEdit
import app.padelumpire.engine.ScoreTarget
import app.padelumpire.engine.SetResult
import app.padelumpire.engine.Team
import app.padelumpire.ui.tr

/** What the editor holds while you change it. Points are raw counts (3-3 = 40-40, 4-3 = advantage). */
data class EditDraft(
    val sets: List<SetResult>,
    val gamesA: Int,
    val gamesB: Int,
    val pointsA: Int,
    val pointsB: Int,
    val server: Team,
) {
    fun target() = ScoreTarget(sets, gamesA, gamesB, pointsA, pointsB, server)

    companion object {
        fun of(s: MatchState) = EditDraft(s.completedSets, s.gamesUs, s.gamesThem, s.pointsUs, s.pointsThem, s.server)
    }
}

/** The rules of the stepper buttons, kept apart from the screen so they can be tested. */
object EditRules {
    fun tiebreak(d: EditDraft, r: MatchRecord): Boolean {
        val g = r.config.gamesPerSet
        return d.gamesA == g && d.gamesB == g || inMatchTiebreak(d, r)
    }

    /** The deciding set is a 10-point match tiebreak when the rules say so and sets are level one short. */
    fun inMatchTiebreak(d: EditDraft, r: MatchRecord): Boolean {
        val c = r.config
        val a = d.sets.count { it.winner == Team.US }; val b = d.sets.size - a
        return c.finalSetMatchTiebreak && !c.open && a == c.setsToWin - 1 && b == c.setsToWin - 1
    }

    fun pointLabel(d: EditDraft, r: MatchRecord, t: Team): String {
        val p = if (t == Team.US) d.pointsA else d.pointsB
        val o = if (t == Team.US) d.pointsB else d.pointsA
        if (tiebreak(d, r)) return "$p"
        if (p >= 3 && o >= 3) return if (p > o) "AD" else "40"
        return when (p) { 0 -> "0"; 1 -> "15"; 2 -> "30"; else -> "40" }
    }

    /** One more point for [t], or null when that point would win the game (score it on the board instead). */
    fun pointUp(d: EditDraft, r: MatchRecord, t: Team): EditDraft? {
        var p = if (t == Team.US) d.pointsA else d.pointsB
        var o = if (t == Team.US) d.pointsB else d.pointsA
        if (tiebreak(d, r)) {
            val target = if (inMatchTiebreak(d, r)) r.config.matchTiebreakPoints else r.config.tiebreakPoints
            if (p + 1 >= target && p + 1 - o >= 2) return null
            p++
        } else {
            val golden = r.config.deuceRule == DeuceRule.GOLDEN_POINT
            when {
                p < 3 -> p++
                golden -> return null
                o < 3 || p > o -> return null
                o > p -> o = 3 // advantage the other way goes back to deuce
                else -> p = 4 // deuce to advantage
            }
        }
        return if (t == Team.US) d.copy(pointsA = p, pointsB = o) else d.copy(pointsA = o, pointsB = p)
    }

    fun pointDown(d: EditDraft, r: MatchRecord, t: Team): EditDraft? {
        var p = if (t == Team.US) d.pointsA else d.pointsB
        var o = if (t == Team.US) d.pointsB else d.pointsA
        if (p == 0) return null
        p--
        if (tiebreak(d, r)) {
            val target = if (inMatchTiebreak(d, r)) r.config.matchTiebreakPoints else r.config.tiebreakPoints
            if (o >= target && o - p >= 2) return null
        } else if (o == 4 && p < 3) o = 3
        return if (t == Team.US) d.copy(pointsA = p, pointsB = o) else d.copy(pointsA = o, pointsB = p)
    }

    /** Games in the set being played; points start again from 0-0 when the games change. */
    fun games(d: EditDraft, t: Team, delta: Int): EditDraft? {
        val g = (if (t == Team.US) d.gamesA else d.gamesB) + delta
        if (g !in 0..7) return null
        return (if (t == Team.US) d.copy(gamesA = g) else d.copy(gamesB = g)).copy(pointsA = 0, pointsB = 0)
    }

    fun setGames(d: EditDraft, r: MatchRecord, i: Int, t: Team, delta: Int): EditDraft? {
        val s = d.sets.getOrNull(i) ?: return null
        if (s.matchTiebreak) return null
        val us = s.us + if (t == Team.US) delta else 0
        val them = s.them + if (t == Team.THEM) delta else 0
        if (us !in 0..7 || them !in 0..7) return null
        return d.copy(sets = d.sets.toMutableList().also { it[i] = ScoreEdit.set(us, them, r.config) })
    }

    fun addSet(d: EditDraft, r: MatchRecord) = d.copy(sets = d.sets + ScoreEdit.set(r.config.gamesPerSet, 0, r.config))
    fun removeLastSet(d: EditDraft) = if (d.sets.isEmpty()) null else d.copy(sets = d.sets.dropLast(1))

    /** Why this score cannot be saved, or null when it can. */
    fun problem(d: EditDraft, r: MatchRecord): String? {
        d.sets.forEachIndexed { i, s ->
            if (!ScoreEdit.isFinished(s, r.config)) return tr(
                "Set ${i + 1} at ${s.us}-${s.them} isn't finished. A set ends 6-4 or better, 7-5 or 7-6.",
                "El set ${i + 1} con ${s.us}-${s.them} no está terminado. Un set acaba 6-4 o más, 7-5 o 7-6.",
            )
        }
        val c = r.config
        val a = d.sets.count { it.winner == Team.US }; val b = d.sets.size - a
        if (!c.open && maxOf(a, b) > c.setsToWin) return tr("Too many sets for this match.", "Demasiados sets para este partido.")
        if (!c.open && maxOf(a, b) == c.setsToWin && (d.gamesA + d.gamesB + d.pointsA + d.pointsB > 0 || a == b))
            return tr("Those sets already finish the match.", "Con esos sets el partido ya ha terminado.")
        val g = c.gamesPerSet
        val hi = maxOf(d.gamesA, d.gamesB); val lo = minOf(d.gamesA, d.gamesB)
        if (hi > g || (hi == g && lo < g - 1)) return tr(
            "${d.gamesA}-${d.gamesB} would finish the set. Add it as a finished set instead.",
            "${d.gamesA}-${d.gamesB} terminaría el set. Añádelo como set terminado.",
        )
        if (ScoreEdit.build(c, emptyList(), d.target(), 0) == null) return tr("That score can't happen.", "Ese marcador no es posible.")
        return null
    }
}

/**
 * "Edit score": the whole score on one screen. Plus and minus for points, games and each finished set, who serves,
 * and a reset to 0-0. Save puts the match straight there; Undo on the board takes the edit back.
 */
@Composable
fun EditScoreSheet(record: MatchRecord, state: MatchState, nameA: String, nameB: String, colorA: Color, colorB: Color, save: (ScoreTarget) -> Boolean, close: () -> Unit) {
    var d by remember { mutableStateOf(EditDraft.of(state)) }
    var failed by remember { mutableStateOf(false) }
    val problem = remember(d) { EditRules.problem(d, record) }
    Box(Modifier.fillMaxSize().background(E.Bg).clickable(enabled = false) {}.testTag("editScore"), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IText(tr("EDIT SCORE", "CORREGIR MARCADOR"), 30.sp)
            Text(
                tr("Set the score as it really is. Undo on the scoreboard takes this change back.",
                    "Pon el marcador tal como va. Deshacer en el marcador quita este cambio."),
                color = E.Muted, fontSize = 14.sp, lineHeight = 19.sp,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(92.dp))
                IText(nameA, 18.sp, color = colorA, modifier = Modifier.weight(1f), align = TextAlign.Center)
                IText(nameB, 18.sp, color = colorB, modifier = Modifier.weight(1f), align = TextAlign.Center)
            }
            val tb = EditRules.tiebreak(d, record)
            EditRow(if (tb) tr("TIEBREAK", "TIE-BREAK") else tr("POINTS", "PUNTOS"), "points",
                EditRules.pointLabel(d, record, Team.US), EditRules.pointLabel(d, record, Team.THEM),
                { t -> EditRules.pointDown(d, record, t)?.let { d = it } }, { t -> EditRules.pointUp(d, record, t)?.let { d = it } })
            if (!EditRules.inMatchTiebreak(d, record)) EditRow(tr("GAMES", "JUEGOS") + "\nSET ${d.sets.size + 1}", "games", "${d.gamesA}", "${d.gamesB}",
                { t -> EditRules.games(d, t, -1)?.let { d = it } }, { t -> EditRules.games(d, t, +1)?.let { d = it } })
            d.sets.forEachIndexed { i, s ->
                if (s.matchTiebreak) EditRow("SET ${i + 1}", "set$i", "${s.tiebreakUs}", "${s.tiebreakThem}", {}, {})
                else EditRow("SET ${i + 1}", "set$i", "${s.us}", "${s.them}",
                    { t -> EditRules.setGames(d, record, i, t, -1)?.let { d = it } }, { t -> EditRules.setGames(d, record, i, t, +1)?.let { d = it } },
                    bad = !ScoreEdit.isFinished(s, record.config))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallPill(tr("+ FINISHED SET", "+ SET TERMINADO"), "addSet") { d = EditRules.addSet(d, record) }
                if (d.sets.isNotEmpty()) SmallPill(tr("REMOVE LAST SET", "QUITAR ÚLTIMO SET"), "removeSet") { EditRules.removeLastSet(d)?.let { d = it } }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IText(tr("SERVING", "SACA"), 15.sp, color = E.Muted, modifier = Modifier.width(92.dp))
                listOf(Team.US, Team.THEM).forEach { t ->
                    val on = d.server == t
                    val c = if (t == Team.US) colorA else colorB
                    Box(
                        Modifier.weight(1f).padding(horizontal = 6.dp).height(46.dp).clip(CircleShape)
                            .background(if (on) c else E.Chip).border(2.dp, c, CircleShape)
                            .clickable { d = d.copy(server = t) }.testTag(if (t == Team.US) "serveA" else "serveB"),
                        contentAlignment = Alignment.Center,
                    ) { IText(if (on) "● " + tr("SERVES", "SACA") else tr("SERVES", "SACA"), 15.sp, color = if (on && c.luminance() > .5f) E.Bg else E.Text) }
                }
            }
            val msg = problem ?: if (failed) tr("That score can't happen.", "Ese marcador no es posible.") else null
            if (msg != null) Text(msg, color = E.Warn, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.testTag("editProblem"))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr("RESET 0-0", "TODO A 0"), E.Chip, E.Text, Modifier.weight(1f), "reset") {
                    d = EditDraft(emptyList(), 0, 0, 0, 0, record.config.firstServer)
                }
                Pill(tr("CANCEL", "CANCELAR"), E.Chip, E.Text, Modifier.weight(1f), "cancel", close)
                Pill(tr("SAVE", "GUARDAR"), if (problem == null) E.Volt else E.Chip, if (problem == null) E.VoltInk else E.Dim, Modifier.weight(1f), "save") {
                    if (problem == null) { if (save(d.target())) close() else failed = true }
                }
            }
        }
    }
}

@Composable
private fun EditRow(label: String, tag: String, a: String, b: String, minus: (Team) -> Unit, plus: (Team) -> Unit, bad: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(E.Chip.copy(alpha = .6f))
            .border(if (bad) 2.dp else 0.dp, if (bad) E.Warn else Color.Transparent, RoundedCornerShape(14.dp)).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IText(label, 15.sp, color = E.Muted, modifier = Modifier.width(92.dp).padding(start = 10.dp), maxLines = 2)
        listOf(Team.US to a, Team.THEM to b).forEach { (t, v) ->
            val side = if (t == Team.US) "A" else "B"
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Step("−", "$tag-$side-minus") { minus(t) }
                IText(v, 34.sp, modifier = Modifier.widthIn(min = 56.dp).semantics { contentDescription = "$tag $side $v" }, align = TextAlign.Center)
                Step("+", "$tag-$side-plus") { plus(t) }
            }
        }
    }
}

@Composable
private fun Step(text: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(E.Bg).border(1.dp, E.Edge, CircleShape).clickable(onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { IText(text, 24.sp) }
}

@Composable
private fun SmallPill(text: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.height(38.dp).clip(CircleShape).border(1.dp, E.Edge, CircleShape).clickable(onClick = onClick).padding(horizontal = 14.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { IText(text, 13.sp, color = E.Muted) }
}

@Composable
private fun Pill(text: String, bg: Color, ink: Color, modifier: Modifier, tag: String, onClick: () -> Unit) {
    Box(
        modifier.height(50.dp).clip(CircleShape).background(bg).clickable(onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { IText(text, 16.sp, color = ink) }
}

/**
 * "Who serves first?" before the first point: the screen splits into the two teams, tap one.
 * A clicker answers too (1 press Team A, 2 presses Team B).
 */
@Composable
fun ServeFirstPrompt(nameA: String, nameB: String, portrait: Boolean, colorA: Color = E.Blue, colorB: Color = E.Red, choose: (Team) -> Unit) {
    Box(Modifier.fillMaxSize().background(E.Bg).testTag("serveFirst")) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val half = @Composable { t: Team, m: Modifier ->
                val c = if (t == Team.US) colorA else colorB
                Box(
                    m.padding(10.dp).clip(RoundedCornerShape(24.dp)).background(c.copy(alpha = .22f)).border(4.dp, c, RoundedCornerShape(24.dp))
                        .clickable(onClickLabel = tr("Serves first", "Saca primero")) { choose(t) }.testTag(if (t == Team.US) "firstA" else "firstB"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        IText(if (t == Team.US) nameA else nameB, 40.sp, glow = c, align = TextAlign.Center)
                        IText(tr("SERVES", "SACA"), 22.sp, color = E.Muted)
                        IText(if (t == Team.US) tr("clicker: 1 press", "mando: 1 pulsación") else tr("clicker: 2 presses", "mando: 2 pulsaciones"), 14.sp, color = E.Dim)
                    }
                }
            }
            Column(Modifier.fillMaxSize()) {
                IText(tr("WHO SERVES FIRST?", "¿QUIÉN SACA PRIMERO?"), 30.sp, modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp), align = TextAlign.Center)
                if (portrait) Column(Modifier.fillMaxWidth().weight(1f)) {
                    half(Team.US, Modifier.fillMaxWidth().weight(1f)); half(Team.THEM, Modifier.fillMaxWidth().weight(1f))
                } else Row(Modifier.fillMaxWidth().weight(1f)) {
                    half(Team.US, Modifier.weight(1f).fillMaxSize()); half(Team.THEM, Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}
