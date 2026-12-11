package app.padelumpire.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.Rotation
import app.padelumpire.engine.ServeView
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team

/**
 * A padel court seen from above, net in the middle: Team A on the left half, Team B on the right.
 * Each team's right-hand player (drive) stands on their right as they face the net, so for Team A
 * that is the bottom of the picture and for Team B the top. The server has a ball, the receiver a ring,
 * and a dashed line shows where the serve goes. Tap a player to rename them or fix who serves.
 */
@Composable
fun CourtView(
    lineup: Lineup,
    serve: ServeView?,
    teamA: String,
    teamB: String,
    modifier: Modifier = Modifier,
    onChange: ((Lineup) -> Unit)? = null,
) {
    var editing by remember { mutableStateOf<Pair<Team, Side>?>(null) }
    var pulse = 1f
    var dash = 0f
    if (CourtMotion.enabled) {
        val inf = rememberInfiniteTransition(label = "court")
        pulse = inf.animateFloat(1f, 1.14f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulse").value
        dash = inf.animateFloat(0f, 40f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "dash").value
    }

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(2.05f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B2A4A)).testTag("court")) {
        val w = maxWidth
        val h = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val pad = size.height * 0.07f
            val left = pad; val top = pad
            val cw = size.width - 2 * pad; val ch = size.height - 2 * pad
            // Playing surface and glass.
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF1C6FB8), Color(0xFF155A99))), Offset(left, top), Size(cw, ch), CornerRadius(10f))
            drawRoundRect(Color(0x55BFE6FF), Offset(left, top), Size(cw, ch), CornerRadius(10f), style = Stroke(5f))
            val line = Color(0xCCFFFFFF)
            val cx = left + cw / 2
            // Service lines are 6.95 m from the net on a 10 m half.
            val sl = cw / 2 * 0.695f
            drawLine(line, Offset(cx - sl, top), Offset(cx - sl, top + ch), 3f)
            drawLine(line, Offset(cx + sl, top), Offset(cx + sl, top + ch), 3f)
            drawLine(line, Offset(cx - sl, top + ch / 2), Offset(cx + sl, top + ch / 2), 3f)
            // Net.
            drawLine(Color.White, Offset(cx, top - pad * 0.6f), Offset(cx, top + ch + pad * 0.6f), 6f, StrokeCap.Round)
            drawLine(Color(0x88000000), Offset(cx + 4f, top), Offset(cx + 4f, top + ch), 2f)
            if (serve != null) {
                // Serve goes from the server's box to the diagonal box.
                val from = boxCenter(serve.serverTeam, serve.box, left, top, cw, ch, sl)
                val to = boxCenter(serve.serverTeam.other(), serve.box, left, top, cw, ch, sl)
                drawLine(C.Ball, from, to, 5f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(18f, 22f), -dash))
                drawCircle(C.Ball.copy(alpha = 0.3f), ch * 0.07f * pulse, to)
            }
        }
        // Players. The server walks to the half they serve from, so the serving pair is drawn swapped when needed.
        for (team in Team.entries) for (side in Side.entries) {
            val swapped = serve != null && serve.serverTeam == team && serve.serverSide != serve.box
            val p = chipPos(team, if (swapped) Lineup.other(side) else side)
            val isServer = serve != null && serve.serverTeam == team && serve.serverSide == side
            val isReceiver = serve != null && serve.serverTeam != team && serve.receiverSide == side
            val name = lineup.name(team, side)
            Box(
                Modifier.offset(w * p.first - 44.dp, h * p.second - 30.dp).widthIn(max = 88.dp)
                    .then(if (onChange != null) Modifier.clickable { editing = team to side } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                PlayerChip(name, team, side, isServer, isReceiver, if (isServer || isReceiver) pulse else 1f)
            }
        }
    }

    val e = editing
    if (e != null && onChange != null) PlayerDialog(lineup, serve, e.first, e.second, if (e.first == Team.US) teamA else teamB,
        onDone = { onChange(it); editing = null }, onDismiss = { editing = null })
}

/** The pulsing server and moving serve line. Screenshot tests turn it off to get still frames. */
object CourtMotion { var enabled = true }

/** Chip centre as a fraction of the court box. Team A on the left, its right-hand player at the bottom. */
private fun chipPos(team: Team, side: Side): Pair<Float, Float> {
    val x = if (team == Team.US) 0.2f else 0.8f
    val bottom = (team == Team.US) == (side == Side.RIGHT)
    return x to if (bottom) 0.72f else 0.3f
}

private fun boxCenter(team: Team, side: Side, left: Float, top: Float, cw: Float, ch: Float, sl: Float): Offset {
    val cx = left + cw / 2
    val x = if (team == Team.US) cx - sl * 0.45f else cx + sl * 0.45f
    val bottom = (team == Team.US) == (side == Side.RIGHT)
    return Offset(x, if (bottom) top + ch * 0.75f else top + ch * 0.25f)
}

@Composable
private fun PlayerChip(name: String, team: Team, side: Side, server: Boolean, receiver: Boolean, scale: Float) {
    val color = if (team == Team.US) C.Ball else C.Sky
    val label = name.ifBlank { tr("+ name", "+ nombre") }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(34.dp).scale(scale).clip(CircleShape).background(if (name.isBlank()) color.copy(alpha = 0.35f) else color)
                    .border(if (server) 3.dp else if (receiver) 2.dp else 0.dp, if (server) Color.White else Color(0xFFFFE08A), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(initials(name, side), color = Color.Black, fontWeight = FontWeight.Black, fontSize = 13.sp)
            }
            if (server) Text("🎾", fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).offset(10.dp, (-6).dp))
        }
        Text(
            label, color = Color.White, fontSize = 11.sp, fontWeight = if (server) FontWeight.Black else FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 5.dp, vertical = 1.dp),
        )
        if (server || receiver) Text(
            if (server) tr("SERVES", "SACA") else tr("RECEIVES", "RESTA"),
            color = if (server) C.Ball else Color(0xFFFFE08A), fontSize = 9.sp, fontWeight = FontWeight.Black,
        )
    }
}

private fun initials(name: String, side: Side): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> if (side == Side.LEFT) "L" else "R"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

@Composable
private fun PlayerDialog(
    lineup: Lineup, serve: ServeView?, team: Team, side: Side, teamName: String,
    onDone: (Lineup) -> Unit, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(lineup.name(team, side)) }
    val where = if (side == Side.LEFT) tr("left · revés", "izquierda · revés") else tr("right · drive", "derecha · drive")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$teamName · $where") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text(tr("Player name", "Nombre del jugador")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("playerName"))
                if (serve != null && serve.serverTeam == team && serve.serverSide != side) OutlinedButton(
                    onClick = { onDone(Rotation.makeServer(serve, lineup.withName(team, side, name), side)) }, modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("This player is serving now", "Este jugador saca ahora")) }
                OutlinedButton(onClick = { onDone(lineup.withName(team, side, name).swapSides(team)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Swap sides with partner", "Cambiar de lado con su pareja"))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(lineup.withName(team, side, name)) }) { Text(tr("Save", "Guardar")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Cancelar")) } },
    )
}

/** Four name boxes laid out like the court, for the new-match screen. */
@Composable
fun LineupFields(lineup: Lineup, teamA: String, teamB: String, onChange: (Lineup) -> Unit) {
    @Composable
    fun field(t: Team, s: Side, label: String, m: Modifier) =
        OutlinedTextField(lineup.name(t, s), { onChange(lineup.withName(t, s, it)) }, label = { Text(label, fontSize = 12.sp) },
            singleLine = true, modifier = m)
    val l = tr("left · revés", "izq. · revés")
    val r = tr("right · drive", "der. · drive")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        field(Team.US, Side.LEFT, "$teamA · $l", Modifier.weight(1f))
        field(Team.THEM, Side.RIGHT, "$teamB · $r", Modifier.weight(1f))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        field(Team.US, Side.RIGHT, "$teamA · $r", Modifier.weight(1f))
        field(Team.THEM, Side.LEFT, "$teamB · $l", Modifier.weight(1f))
    }
}
