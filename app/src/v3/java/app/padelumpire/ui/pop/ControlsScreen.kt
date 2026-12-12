package app.padelumpire.ui.pop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.TapUndo
import app.padelumpire.engine.Lang
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.Rubik
import app.padelumpire.ui.v3.label
import app.padelumpire.voice.ListeningService
import app.padelumpire.voice.MicState

private val Muted = Color(0xFF9C95C4)

@Composable
private fun Note(text: String, color: Color = Muted) =
    Text(text, color = color, fontFamily = Rubik, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp)

/** Controls: clicker, tap screen and voice, each with its own switch. They all work at the same time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(act: MainActivity, onTheme: () -> Unit = {}, onBack: () -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val mic by ListeningService.status.collectAsStateWithLifecycle()
    val set = act.app.settings
    val listening = mic.state != MicState.OFF
    val en = st.listenLang != Lang.ES
    Box(Modifier.fillMaxSize().background(E.Bg), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
            PopHeader(tr("CONTROLS", "CONTROLES"), onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Note(tr("Turn on any mix. They all work at the same time.", "Activa los que quieras. Funcionan todos a la vez."))

                PopCard(Modifier.clickable(role = Role.Button, onClick = onTheme)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IText(tr("SCOREBOARD THEME", "TEMA DEL MARCADOR"), 20.sp, modifier = Modifier.weight(1f))
                        IText((if (st.scoreThemeAuto) "AUTO" else st.scoreTheme.label().uppercase()) + "  ›", 16.sp, color = P.Yellow)
                    }
                }

                PopCard {
                    Header(tr("CLICKER", "MANDO"), st.clickerEnabled) { v -> set.update { it.copy(clickerEnabled = v) } }
                    if (st.clickerEnabled) {
                        val (one, two) = if (st.clickerSwap) tr("Red point", "Punto rojo") to tr("Blue point", "Punto azul")
                        else tr("Blue point", "Punto azul") to tr("Red point", "Punto rojo")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Key("1×", one); Key("2×", two); Key("3×", tr("Undo", "Deshacer")); Key(tr("Hold", "Mantener"), tr("Read score", "Leer marcador"))
                        }
                        Note(tr(
                            "Any Bluetooth clicker or media remote. Clicks within %.2f s count as one press.".format(st.clickerGapMs / 1000f),
                            "Cualquier mando Bluetooth o control multimedia. Los clics en menos de %.2f s cuentan como una pulsación.".format(st.clickerGapMs / 1000f),
                        ))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PopChip(tr("1× = BLUE", "1× = AZUL"), !st.clickerSwap) { set.update { it.copy(clickerSwap = false) } }
                            PopChip(tr("1× = RED", "1× = ROJO"), st.clickerSwap) { set.update { it.copy(clickerSwap = true) } }
                        }
                    }
                }

                PopCard {
                    Header(tr("TAP SCREEN", "TOCAR PANTALLA"), st.tapEnabled) { v -> set.update { it.copy(tapEnabled = v) } }
                    if (st.tapEnabled) {
                        Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Half(tr("TAP · BLUE", "TOCA · AZUL"), E.Blue, Modifier.weight(1f))
                            Half(tr("TAP · RED", "TOCA · ROJO"), E.Red, Modifier.weight(1f))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Note(tr("Undo with", "Deshacer con"))
                            PopChip(tr("Double tap", "Doble toque"), st.tapUndo == TapUndo.DOUBLE_TAP) { set.update { it.copy(tapUndo = TapUndo.DOUBLE_TAP) } }
                            PopChip(tr("Long press", "Mantener"), st.tapUndo == TapUndo.LONG_PRESS) { set.update { it.copy(tapUndo = TapUndo.LONG_PRESS) } }
                            PopChip(tr("Two fingers", "Dos dedos"), st.tapUndo == TapUndo.TWO_FINGERS) { set.update { it.copy(tapUndo = TapUndo.TWO_FINGERS) } }
                        }
                        Note(when (st.tapUndo) {
                            TapUndo.DOUBLE_TAP -> tr("Taps wait 0.3 s to check for a second tap, so points land a beat later.", "Cada toque espera 0,3 s por si hay otro, así que el punto llega un poco después.")
                            TapUndo.LONG_PRESS -> tr("Hold anywhere for half a second. Points land instantly.", "Mantén pulsado medio segundo. Los puntos entran al instante.")
                            TapUndo.TWO_FINGERS -> tr("Tap with two fingers anywhere. Points land instantly.", "Toca con dos dedos en cualquier sitio. Los puntos entran al instante.")
                        })
                    }
                }

                PopCard {
                    Header(tr("VOICE", "VOZ"), st.voiceEnabled) { v ->
                        set.update { it.copy(voiceEnabled = v) }
                        if (v) act.startListening() else act.stopListening()
                    }
                    if (st.voiceEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LangChip(act, "English", Lang.EN, en)
                            LangChip(act, "Español", Lang.ES, !en)
                            Spacer(Modifier.weight(1f))
                            Note(if (listening) tr("● LISTENING", "● ESCUCHANDO") else tr("MIC OFF", "MICRO APAGADO"), if (listening) Color(0xFF3DDC84) else Muted)
                        }
                        Note(tr("Give a point", "Dar un punto"))
                        Says(if (en) listOf("Score A", "Score B", "Point blue", "Point red") else listOf("Punto A", "Punto B", "Punto azul", "Punto rojo"))
                        Note(tr("Or say the score", "O di el marcador"))
                        Says(
                            if (en) listOf("Fifteen, love", "Thirty all", "Forty, fifteen", "Deuce", "Advantage A", "Game blue")
                            else listOf("Quince, cero", "Treinta iguales", "Cuarenta, quince", "Iguales", "Ventaja A", "Juego azul"),
                        )
                        Note(tr("Fix it", "Corregir"))
                        Says(if (en) listOf("Undo", "What’s the score?") else listOf("Deshacer", "¿Cómo vamos?"))
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(E.Bg).padding(10.dp)) {
                            // The reply follows the call style: the short script says "Not possible", the full one the longer line.
                            val reply = if (st.shortCalls) (if (en) "Not possible" else "No es posible") else (if (en) "That doesn’t match the score" else "No cuadra con el marcador")
                            Note(
                                if (en) "Checked every time: at 15-0, saying “Thirty, love” gives the point to Blue. Saying “Forty, thirty” is two points away, so the app replies “$reply” and changes nothing."
                                else "Siempre se comprueba: con 15-0, decir “Treinta, cero” da el punto a azul. “Cuarenta, treinta” queda a dos puntos, así que responde “$reply” y no cambia nada.",
                                Color.White,
                            )
                        }
                    }
                }

                PopCard {
                    IText(tr("ANNOUNCER", "LOCUTOR"), 20.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PopVoice.all.forEach { v ->
                            PopChip(if (v.name == "MY VOICE") tr("My voice", "Mi voz") else v.name.lowercase().replaceFirstChar { it.uppercase() }, v.selected(st)) {
                                set.update { v.pick(it) }
                            }
                        }
                    }
                    val sel = PopVoice.all.firstOrNull { it.selected(st) }
                    Note(when (sel?.name) {
                        "ARENA" -> tr("Hype announcer. Short calls plus one big line on streaks, breaks and match point.", "Locutor épico. Frases cortas y una frase grande en rachas, roturas y bola de partido.")
                        "GEORGE", "EMMA" -> tr("Calm English umpire, short calls.", "Árbitro tranquilo en inglés, frases cortas.")
                        "ÁLEX" -> tr("Calm Spanish umpire, short calls.", "Árbitro en español, frases cortas.")
                        "DORA" -> tr("Calm Spanish umpire, short calls.", "Árbitra en español, frases cortas.")
                        "MY VOICE" -> tr("Record your own clips once, the app plays them back.", "Graba tus clips una vez y la app los reproduce.")
                        else -> tr("The phone's own voice.", "La voz del propio teléfono.")
                    })
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Header(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IText(title, 20.sp, modifier = Modifier.weight(1f))
        PopToggle(on, title, onChange)
    }
}

@Composable
private fun Key(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(P.CardEdge).padding(horizontal = 6.dp, vertical = 2.dp)) { IText(key, 12.sp) }
        Note(label)
    }
}

@Composable
private fun Half(label: String, color: Color, modifier: Modifier) {
    Box(
        modifier.fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.18f)).border(2.dp, color, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) { IText(label, 14.sp) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Says(lines: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach {
            Box(Modifier.clip(RoundedCornerShape(6.dp)).background(E.Bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Note("“$it”", Color(0xFFE9E3FF))
            }
        }
    }
}

@Composable
private fun LangChip(act: MainActivity, label: String, lang: Lang, on: Boolean) {
    PopChip(label, on) {
        if (on) return@PopChip
        act.app.settings.update { it.copy(listenLanguage = lang, recognitionLanguage = "") }
        act.app.controller.settingsChanged()
        // The recognizer picks its language when it starts, so restart it if it is running.
        if (ListeningService.status.value.state != MicState.OFF) { act.stopListening(); act.startListening() }
    }
}
