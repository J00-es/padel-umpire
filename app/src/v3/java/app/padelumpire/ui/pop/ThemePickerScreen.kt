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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.ScoreTheme
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.BoardState
import app.padelumpire.ui.v3.BoardTheme
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.EsportsBackground
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.ReadableBoard
import app.padelumpire.ui.v3.Rubik
import app.padelumpire.ui.v3.Scaled
import app.padelumpire.ui.v3.label
import app.padelumpire.ui.v3.why

/**
 * Scoreboard theme (design/padelpop/ThemePicker.dc.html): four live thumbnails, a large live preview with what each
 * theme is best for, "try" buttons that flip the server and the side, and Auto (light sensor).
 * The choice is saved straight away and applies to the match in progress too.
 */
@Composable
fun ThemePickerScreen(act: MainActivity, onBack: () -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val set = act.app.settings
    var server by remember { mutableStateOf(Team.US) }
    var from by remember { mutableStateOf(Side.RIGHT) }
    val sel = st.scoreTheme

    val thumbs = @Composable { cols: Int ->
        val rows = ScoreTheme.entries.chunked(cols)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t -> Thumb(t, t == sel, Modifier.weight(1f)) { set.update { it.copy(scoreTheme = t) } } }
                }
            }
        }
    }
    val preview = @Composable { m: Modifier ->
        Box(m.aspectRatio(844f / 390f).clip(RoundedCornerShape(12.dp)).border(2.dp, E.Edge, RoundedCornerShape(12.dp))
            .semantics { contentDescription = tr("Preview: ", "Vista previa: ") + sel.label() }) {
            Scaled(844.dp, 390.dp, Modifier.fillMaxSize()) {
                ReadableBoard(BoardTheme.of(sel), BoardState.sample(server, from), portrait = false, motion = false)
            }
        }
    }
    val about = @Composable { m: Modifier ->
        Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IText(sel.label(), 22.sp)
            Text(sel.why(), color = Color(0xFFE9E3FF), fontFamily = Rubik, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val other = if (server == Team.US) tr("RED", "ROJO") else tr("BLUE", "AZUL")
                PopChip(tr("TRY: $other SERVES", "PRUEBA: SACA $other"), false, onColor = E.Chip) { server = server.other() }
                val side = if (from == Side.RIGHT) tr("LEFT", "IZQUIERDA") else tr("RIGHT", "DERECHA")
                PopChip(tr("TRY: FROM $side", "PRUEBA: DESDE $side"), false, onColor = E.Chip) { from = if (from == Side.RIGHT) Side.LEFT else Side.RIGHT }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PopToggle(st.scoreThemeAuto, tr("Auto theme", "Tema automático")) { v -> set.update { it.copy(scoreThemeAuto = v) } }
                Text(
                    tr("Auto: Sunlight in bright light, Midnight otherwise", "Auto: Sunlight con mucha luz, Midnight si no"),
                    color = Color(0xFFE9E3FF), fontFamily = Rubik, fontWeight = FontWeight.Medium, fontSize = 13.sp,
                )
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        EsportsBackground(animate = false)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight
            Column(Modifier.fillMaxSize()) {
                PopHeader(tr("SCOREBOARD THEME", "TEMA DEL MARCADOR"), onBack) {
                    if (wide) Text(tr("You can also switch mid-match from Settings", "También puedes cambiarlo en pleno partido desde Ajustes"),
                        color = Color(0xFFE9E3FF), fontFamily = Rubik, fontSize = 12.sp)
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (wide) {
                        thumbs(4)
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            preview(Modifier.width(400.dp))
                            about(Modifier.weight(1f))
                        }
                    } else {
                        thumbs(2)
                        preview(Modifier.fillMaxWidth())
                        about(Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

/** A live thumbnail of one theme; the chosen one has a volt-yellow border and "ON". */
@Composable
private fun Thumb(t: ScoreTheme, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.clip(shape).background(E.Bg).border(3.dp, if (on) P.Yellow else E.Edge, shape)
            .clickable(role = Role.RadioButton, onClickLabel = t.label()) { onClick() }
            .semantics { selected = on; contentDescription = t.label() },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(844f / 390f)) {
            Scaled(844.dp, 390.dp, Modifier.fillMaxSize()) {
                ReadableBoard(BoardTheme.of(t), BoardState.sample(Team.US, Side.RIGHT), portrait = false, motion = false)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp)) {
            IText(t.label(), 13.sp, modifier = Modifier.weight(1f))
            if (on) IText("ON", 13.sp, color = P.Yellow)
        }
    }
}
