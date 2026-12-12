package app.padelumpire.ui

import android.media.AudioManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.audio.Announcer
import app.padelumpire.engine.MatchConfig
import kotlin.math.roundToInt

/** Both volume knobs in one place: the umpire's own loudness (with a boost) and the phone's media volume. */
@Composable
fun VolumeControls(act: MainActivity) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val am = remember { act.getSystemService(AudioManager::class.java) }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var media by remember { mutableIntStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    val pct = st.umpireLoudness
    val db = Announcer.gainMb(pct) / 100
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Umpire loudness: $pct%", "Volumen del árbitro: $pct%") + if (db > 0) "  (+$db dB)" else "", fontWeight = FontWeight.Bold)
        Slider(
            value = pct.toFloat(), onValueChange = { v -> act.app.settings.update { it.copy(umpireLoudness = (v / 25f).roundToInt() * 25) } },
            valueRange = Announcer.MIN_LOUDNESS.toFloat()..Announcer.MAX_LOUDNESS.toFloat(), modifier = Modifier.testTag("loudness"),
        )
        Text(if (app.padelumpire.BuildConfig.V3) tr("Above 100% the voice is boosted with a limiter, so it gets louder without crackling. 150% is the default; try 250–400% outdoors.",
            "Por encima del 100% la voz se refuerza con un limitador: suena más fuerte sin distorsión. 150% por defecto; prueba 250–400% al aire libre.")
            else tr("Above 100% the voice is boosted with a limiter, so it gets louder without crackling. 200% is the default; try 300–400% outdoors.",
            "Por encima del 100% la voz se refuerza con un limitador: suena más fuerte sin distorsión. 200% por defecto; prueba 300–400% al aire libre."), color = C.Dim, fontSize = 13.sp)
        Text(tr("Phone media volume: $media / $max", "Volumen multimedia del teléfono: $media / $max"), fontWeight = FontWeight.Bold)
        Slider(value = media.toFloat(), onValueChange = { v ->
            media = v.roundToInt()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, media, 0)
        }, valueRange = 0f..max.toFloat(), steps = (max - 1).coerceAtLeast(0))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                media = max; am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
                act.app.settings.update { it.copy(umpireLoudness = maxOf(it.umpireLoudness, 300)) }
                act.app.controller.readScore()
            }) { Text(tr("Max it out", "Al máximo")) }
            OutlinedButton(onClick = { act.app.controller.readScore() }) { Text(tr("Test: read score", "Probar")) }
        }
    }
}

@Composable
fun VolumeDialog(act: MainActivity, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(tr("Umpire volume", "Volumen del árbitro")) },
    text = { VolumeControls(act) },
    confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "Listo")) } },
)

/** The set formats on offer: best of 1, 3, 5, 7, or open play. */
val SET_FORMATS: List<Pair<Int, Pair<String, String>>> = listOf(
    1 to ("One set" to "Un set"),
    2 to ("Best of 3 (first to 2 sets)" to "Al mejor de 3 (gana quien llegue a 2)"),
    3 to ("Best of 5 (first to 3 sets)" to "Al mejor de 5 (gana quien llegue a 3)"),
    4 to ("Best of 7 (first to 4 sets)" to "Al mejor de 7 (gana quien llegue a 4)"),
    MatchConfig.OPEN to ("Open play: keep playing sets until you stop" to "Juego libre: seguid jugando sets hasta que paréis"),
)

@Composable
fun SetFormatChoices(selected: Int, onPick: (Int) -> Unit) {
    Column {
        SET_FORMATS.forEach { (n, label) ->
            val on = selected == n || (n == MatchConfig.OPEN && selected >= MatchConfig.OPEN)
            Row(Modifier.fillMaxWidth().selectable(on) { onPick(n) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = on, onClick = null)
                Text(tr(label.first, label.second), fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun SetsDialog(act: MainActivity, current: Int, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(tr("Number of sets", "Número de sets")) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SetFormatChoices(current) { act.app.controller.setSetsToWin(it); onDismiss() }
            Text(tr("Changes this match straight away; every point is kept. You can also say “cucu, one more set”.",
                "Cambia este partido al momento; se guardan todos los puntos. También puedes decir «cucu, otro set»."), color = C.Dim, fontSize = 13.sp)
        }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close", "Cerrar")) } },
)
