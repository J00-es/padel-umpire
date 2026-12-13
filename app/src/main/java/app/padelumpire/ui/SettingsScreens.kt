package app.padelumpire.ui

import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.ScoreNotifier
import app.padelumpire.VoiceChoice
import app.padelumpire.account.GoogleAccounts
import app.padelumpire.engine.Announcement
import app.padelumpire.engine.CallOrder
import app.padelumpire.engine.Calls
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.Player
import app.padelumpire.engine.Seg
import app.padelumpire.engine.Team
import app.padelumpire.voice.ListeningService
import app.padelumpire.voice.MicState
import app.padelumpire.voice.WakeWordTeacher
import app.padelumpire.ai.AiResult
import app.padelumpire.engine.AiProtocol
import app.padelumpire.engine.Lang
import app.padelumpire.engine.MatchConfig
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import java.io.File

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        RadioButton(selected = selected, onClick = onClick)
        TextButton(onClick = onClick) { Text(label, fontSize = 16.sp, color = C.Text) }
    }
}

@Composable
private fun Scroll(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) { content() }
}

// ---------------------------------------------------------------- New match

@Composable
fun NewMatchScreen(act: MainActivity, go: (Screen) -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val cur by act.app.controller.ui.collectAsStateWithLifecycle()
    var us by remember { mutableStateOf(st.names.label(Team.US, st.language)) }
    var them by remember { mutableStateOf(st.names.label(Team.THEM, st.language)) }
    var confirm by remember { mutableStateOf(false) }

    fun start() {
        act.app.settings.update { it.copy(usName = us.trim().ifBlank { "Team A" }, themName = them.trim().ifBlank { "Team B" }) }
        act.app.controller.newMatch()
        go(Screen.Score)
    }

    Scroll {
        BackBar(tr("New match", "Nuevo partido")) { go(Screen.Score) }
        Section(tr("Teams", "Equipos")) {
            OutlinedTextField(us, { us = it }, label = { Text(tr("Team A (your side of the phone)", "Equipo A (tu lado del teléfono)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(them, { them = it }, label = { Text(tr("Team B", "Equipo B")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(tr("Keep Team A and Team B for the recorded umpire voice. You can always say “our point”, “we scored”, “they got it” and so on: “we” is Team A. Custom names like Blue/Red also become voice commands (“cucu, point Blue”) and are spoken by the system voice.",
                "Deja Equipo A y Equipo B para usar la voz grabada del árbitro. Siempre puedes decir «punto nuestro», «ganamos», «punto suyo»: «nosotros» es el Equipo A. Los nombres propios como Azul/Rojo también sirven como comando («cucu, punto Azul») y los dice la voz del sistema."), color = C.Dim, fontSize = 13.sp)
        }
        Section(tr("Deuce at 40–40", "Iguales a 40–40")) {
            Choice(tr("Classic advantage (default)", "Ventajas clásicas (por defecto)"), st.deuceRule == DeuceRule.ADVANTAGE) { act.app.settings.update { it.copy(deuceRule = DeuceRule.ADVANTAGE) } }
            Choice(tr("Golden point (next point wins)", "Punto de oro (gana el siguiente punto)"), st.deuceRule == DeuceRule.GOLDEN_POINT) { act.app.settings.update { it.copy(deuceRule = DeuceRule.GOLDEN_POINT) } }
        }
        Section(tr("Format", "Formato")) {
            SetFormatChoices(st.setsToWin) { n -> act.app.settings.update { it.copy(setsToWin = n) } }
            Text(tr("Every set: first to 6 games, 2 clear. At 6–6 a 7-point tiebreak, win by two.", "Cada set: a 6 juegos con 2 de diferencia. Con 6–6, tie-break a 7 puntos con dos de diferencia."), color = C.Dim, fontSize = 13.sp)
            if (st.setsToWin in 2..MatchConfig.MAX_SETS_TO_WIN) ToggleRow(tr("Deciding set is a 10-point match tiebreak", "El set decisivo es un súper tie-break a 10"), st.finalSetMatchTiebreak, tr("Common in club padel; off = full final set", "Habitual en pádel de club; desactivado = set final completo")) {
                v -> act.app.settings.update { it.copy(finalSetMatchTiebreak = v) }
            }
        }
        Section(tr("Who serves first", "Quién saca primero")) {
            Choice(us.ifBlank { "Team A" }, st.firstServer == Team.US) { act.app.settings.update { it.copy(firstServer = Team.US) } }
            Choice(them.ifBlank { "Team B" }, st.firstServer == Team.THEM) { act.app.settings.update { it.copy(firstServer = Team.THEM) } }
            Text(tr("The umpire says who serves before every game and calls the server's score first. Got it wrong? Say “cucu, we serve” or “cucu, they serve” at any time.",
                "El árbitro dice quién saca antes de cada juego y canta primero los puntos del que saca. ¿Te has equivocado? Di «cucu, sacamos nosotros» o «cucu, sacan ellos» cuando quieras."), color = C.Dim, fontSize = 13.sp)
        }
        Section(tr("Players on court", "Jugadores en pista")) {
            LineupFields(st.lineup, us.ifBlank { "Team A" }, them.ifBlank { "Team B" }) { l -> act.app.settings.update { it.copy(lineup = l) } }
            CourtView(st.lineup, app.padelumpire.engine.Rotation.serve(st.matchConfig(), emptyList(), st.lineup), us.ifBlank { "A" }, them.ifBlank { "B" }) { l ->
                act.app.settings.update { it.copy(lineup = l) }
            }
            Text(tr("Optional. Left = revés, right = drive, as each team faces the net. Tap a player on the court to set who serves first for that team; the app then rotates the servers for you.",
                "Opcional. Izquierda = revés, derecha = drive, mirando a la red. Toca un jugador en la pista para elegir quién saca primero en su equipo; la app rota los saques por ti."), color = C.Dim, fontSize = 13.sp)
        }
        Section(tr("Players", "Jugadores")) {
            if (st.players.isEmpty()) Text(tr("No players yet (optional).", "Aún no hay jugadores (opcional)."), color = C.Dim)
            st.players.forEach { p -> Text("${p.name} · ${p.team?.let { if (it == Team.US) us else them } ?: tr("no team", "sin equipo")}") }
            OutlinedButton(onClick = { go(Screen.Players) }) { Text(tr("Manage players / Google sign-in", "Gestionar jugadores / acceso con Google")) }
        }
        BigButton(tr("Start match", "Empezar partido"), Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            if (cur.record.rallies.isNotEmpty() && !cur.state.isOver) confirm = true else start()
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr("Start a new match?", "¿Empezar un partido nuevo?")) },
        text = { Text(tr("The current match (and its transcript) is saved in History.", "El partido actual (y su transcripción) se guarda en el Historial.")) },
        confirmButton = { TextButton(onClick = { confirm = false; start() }) { Text(tr("Start new", "Empezar")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Cancel", "Cancelar")) } },
    )
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(act: MainActivity, go: (Screen) -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val set = act.app.settings
    var wipe by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val teacher = remember { WakeWordTeacher(act) }
    DisposableEffect(Unit) { onDispose { teacher.cancel() } }
    var teachMsg by remember { mutableStateOf("") }
    var aiMsg by remember { mutableStateOf("") }
    var keyText by remember { mutableStateOf(act.app.settings.aiKey) }
    fun teach() = act.withMic {
        val wasOn = ListeningService.status.value.state.ok
        if (wasOn) act.stopListening()
        teachMsg = tr("Say your wake word now, on its own…", "Di ahora tu palabra de activación, sola…")
        scope.launch {
            kotlinx.coroutines.delay(if (wasOn) 900 else 100) // let the listening service release the mic
            teacher.listen(set.value.recognizerTag(java.util.Locale.getDefault().toLanguageTag())) { spellings, err ->
                teachMsg = when {
                    spellings.isNotEmpty() -> {
                        set.update { it.copy(extraWakeWords = WakeWordTeacher.merge(it.extraWakeWords, spellings)) }
                        act.app.controller.settingsChanged()
                        tr("Saved: ", "Guardado: ") + spellings.joinToString(", ")
                    }
                    err == null -> tr("Your phone already writes it a way the umpire knows.", "Tu teléfono ya lo escribe de una forma que el árbitro conoce.")
                    else -> tr("Didn't catch it ($err). Try again closer to the phone.", "No lo he oído ($err). Prueba otra vez más cerca del teléfono.")
                }
                if (wasOn) act.startListening()
            }
        }
    }
    @Composable fun LangPick(title: String, current: Lang?, pick: (Lang?) -> Unit) {
        Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Choice(tr("Same as the screen", "Igual que la pantalla"), current == null) { pick(null) }
        Lang.entries.filter { !it.webOnly }.forEach { l -> Choice(l.label, current == l) { pick(l) } }
    }
    Scroll {
        BackBar(tr("Settings", "Ajustes")) { go(Screen.Score) }
        Section(tr("Umpire volume", "Volumen del árbitro")) { VolumeControls(act) }
        Section(tr("Bluetooth clicker", "Mando Bluetooth")) { ClickerSettings(act) }
        Section("Language · Idioma") {
            app.padelumpire.engine.Lang.entries.filter { !it.webOnly }.forEach { l ->
                Choice(l.label, st.language == l) {
                    set.update { it.copy(language = l) }
                    act.app.controller.settingsChanged()
                    act.app.notifier.createChannels()
                }
            }
            Text(tr("The screens. The umpire's voice and the microphone follow it unless you pick them below.",
                "Las pantallas. La voz del árbitro y el micrófono lo siguen salvo que los elijas abajo."), color = C.Dim, fontSize = 13.sp)
            LangPick(tr("The umpire speaks", "El árbitro habla"), st.voiceLanguage) { l ->
                set.update { it.copy(voiceLanguage = l) }; act.app.controller.settingsChanged()
            }
            LangPick(tr("We speak commands in", "Damos los comandos en"), st.listenLanguage) { l ->
                set.update { it.copy(listenLanguage = l, recognitionLanguage = "") }; act.app.controller.settingsChanged()
            }
            Text(tr("Also by voice: “Cucu, I'll speak English but say the scores in Spanish”. Commands in both languages are always understood when the recognizer hears them.",
                "También por voz: «Cucu, te hablo en inglés pero canta el marcador en español». Los comandos en los dos idiomas se entienden siempre que el reconocedor los oiga."), color = C.Dim, fontSize = 13.sp)
        }
        Section(tr("Announcer voice", "Voz del árbitro")) {
            VoiceChoice.entries.filter { it != VoiceChoice.ARENA || app.padelumpire.BuildConfig.V3 }.forEach { v -> Choice(v.label(st.voiceLang), st.voice == v) { set.update { it.copy(voice = v) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(tr("Hear announcer", "Oír al árbitro"), Modifier.weight(1f)) {
                    act.app.announcer.say(Calls.preview(st.voiceLang))
                }
                BigButton(tr("Hear a game", "Oír un juego"), Modifier.weight(1f), color = C.Sky) {
                    act.app.announcer.say(Calls.sampleGame(st.voiceLang))
                }
            }
            if (st.voice == VoiceChoice.SYSTEM || st.voice == VoiceChoice.MY_VOICE) {
                Text(tr("System voice speed ${"%.2f".format(st.systemSpeechRate)}", "Velocidad de la voz del sistema ${"%.2f".format(st.systemSpeechRate)}"), color = C.Dim)
                Slider(st.systemSpeechRate, { v -> set.update { it.copy(systemSpeechRate = v) } }, valueRange = 0.7f..1.2f)
            }
            if (!act.app.announcer.ttsAvailable()) Text(tr("No system text-to-speech found: custom team names and rare calls will be silent. Install “Speech Services by Google”.", "No hay síntesis de voz del sistema: los nombres propios y los avisos poco comunes no sonarán. Instala «Servicios de voz de Google»."), color = C.Warn, fontSize = 13.sp)
            OutlinedButton(onClick = { go(Screen.MyVoice) }) { Text(tr("Record my own voice…", "Grabar mi propia voz…")) }
        }
        Section(tr("What the umpire says", "Lo que dice el árbitro")) {
            Choice(tr("Server's score first (umpire style, default)", "Primero los puntos del que saca (estilo árbitro, por defecto)"), st.scoreOrder == CallOrder.SERVER_FIRST) { set.update { it.copy(scoreOrder = CallOrder.SERVER_FIRST) } }
            Choice(tr("Always Team A's score first", "Siempre primero los puntos del Equipo A"), st.scoreOrder == CallOrder.OURS_FIRST) { set.update { it.copy(scoreOrder = CallOrder.OURS_FIRST) } }
            ToggleRow(tr("Say who serves before each game", "Decir quién saca antes de cada juego"), st.announceServer) { v -> set.update { it.copy(announceServer = v) } }
            ToggleRow(tr("Call every point", "Cantar todos los puntos"), st.announceEveryPoint, tr("Off = only games, sets and the match", "Desactivado = solo juegos, sets y partido")) { v -> set.update { it.copy(announceEveryPoint = v) } }
            ToggleRow(tr("Call “Change ends”", "Decir «Cambio de lado»"), st.announceChangeEnds) { v -> set.update { it.copy(announceChangeEnds = v) } }
        }
        Section(tr("Voice commands & microphone", "Comandos de voz y micrófono")) {
            ToggleRow(tr("Commands must start with cucu, gamja or guma", "Los comandos deben empezar con cucu, gamja o guma"), st.needWakeWord,
                tr("Off (default): just say “Team A scored”. A point needs a team name or “point / scored”, and score words like “thirty fifteen” only count after cucu. Turn on if chatter on court ever scores.",
                    "Desactivado (por defecto): di solo «punto equipo A». Un punto necesita el nombre del equipo o «punto», y palabras como «treinta quince» solo cuentan tras cucu. Actívalo si alguna charla llega a puntuar.")) { v ->
                set.update { it.copy(needWakeWord = v) }; act.app.controller.settingsChanged()
            }
            OutlinedTextField(st.extraWakeWords, { v -> set.update { it.copy(extraWakeWords = v) }; act.app.controller.settingsChanged() },
                label = { Text(tr("Extra spellings of the wake word (comma separated)", "Otras formas de escribir la palabra clave (separadas por comas)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(tr("Also understood: 쿠쿠, 꾸꾸, 감자, 구마 and near misses like “coco” or “gooma”. If it still doesn't wake, tap below and say your wake word once: the app saves however your phone writes it.",
                "También entiende 쿠쿠, 꾸꾸, 감자, 구마 y formas parecidas como «coco» o «gooma». Si aun así no reacciona, toca abajo y di tu palabra una vez: la app guarda cómo la escribe tu teléfono."), color = C.Dim, fontSize = 13.sp)
            BigButton(tr("Teach my wake word", "Enseñar mi palabra"), Modifier.fillMaxWidth(), color = C.Sky) { teach() }
            if (teachMsg.isNotEmpty()) Text(teachMsg, color = C.Text, fontSize = 14.sp)
            ToggleRow(tr("Prefer on-device recognition", "Preferir reconocimiento en el dispositivo"), st.preferOnDevice, tr("Private and works offline when your phone has the language pack", "Privado y funciona sin conexión si tu teléfono tiene el paquete de idioma")) { v -> set.update { it.copy(preferOnDevice = v) } }
            val extMic = remember(st.useExternalMic) {
                act.getSystemService(android.media.AudioManager::class.java)?.let { app.padelumpire.audio.ExternalMic.find(it) }
            }
            ToggleRow(tr("Use a plugged-in mic (DJI Mic receiver, USB-C or wired)", "Usar un micro conectado (receptor DJI Mic, USB-C o cable)"), st.useExternalMic,
                tr("Plug the receiver into the phone and clip the transmitter on. " + (extMic?.let { "Found now: ${app.padelumpire.audio.ExternalMic.label(it)}." } ?: "None plugged in right now.") + " The mic line on the score screen shows which mic is in use.",
                    "Conecta el receptor al teléfono y ponte el transmisor. " + (extMic?.let { "Detectado: ${app.padelumpire.audio.ExternalMic.label(it)}." } ?: "Ahora no hay ninguno conectado.") + " La línea del micro en el marcador muestra cuál se usa.")) { v ->
                set.update { it.copy(useExternalMic = v) }
            }
            ToggleRow(tr("Keep the umpire on the phone speaker", "Mantener al árbitro en el altavoz del teléfono"), st.umpireOnPhoneSpeaker,
                tr("A plugged-in receiver can take the sound away from the speaker. Turn off to hear the umpire in headphones plugged into the receiver.",
                    "Un receptor conectado puede quitarle el sonido al altavoz. Desactívalo para oír al árbitro en auriculares conectados al receptor.")) { v ->
                set.update { it.copy(umpireOnPhoneSpeaker = v) }
            }
            ToggleRow(tr("Use Bluetooth headset mic", "Usar el micro de los auriculares Bluetooth"), st.useBluetoothMic, tr("Experimental: routes the mic to a paired earbud/clip-on. Some phones then also play the umpire through the earbud.", "Experimental: usa el micro de un auricular o pinza emparejados. Algunos teléfonos también reproducen al árbitro por el auricular.")) { v -> set.update { it.copy(useBluetoothMic = v) } }
            ToggleRow(tr("Save transcript of everything said", "Guardar la transcripción de todo lo que se dice"), st.transcribeConversation, tr("Text only, stored on this phone. Raw audio is never saved.", "Solo texto, guardado en este teléfono. Nunca se guarda el audio.")) { v -> set.update { it.copy(transcribeConversation = v) } }
            Text(tr("Ignore repeated commands within ${"%.1f".format(st.duplicateWindowMs / 1000f)} s", "Ignorar comandos repetidos en ${"%.1f".format(st.duplicateWindowMs / 1000f)} s"), color = C.Dim)
            Slider(st.duplicateWindowMs.toFloat(), { v -> set.update { it.copy(duplicateWindowMs = v.toLong()) } }, valueRange = 1500f..5000f)
            OutlinedTextField(st.recognitionLanguage, { v -> set.update { it.copy(recognitionLanguage = v.trim()) } },
                label = { Text(tr("Exact recognition locale (blank = from the language above, e.g. en-GB, es-ES)", "Variante exacta del reconocimiento (vacío = según el idioma de arriba, p. ej. es-ES, en-GB)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(tr("Changes apply the next time you tap Start listening.", "Los cambios se aplican la próxima vez que toques Empezar a escuchar."), color = C.Dim, fontSize = 13.sp)
        }
        Section(tr("AI helper (optional, uses your own API key)", "Ayudante IA (opcional, con tu propia clave)")) {
            Text(tr(
                "When the umpire hears the wake word but not a command it knows, it can ask Claude what you meant, for example “cucu, change serve to start with team B”. " +
                    "Only those words and the current score are sent, never audio. It costs a small fraction of a cent per use on your Anthropic account (the Haiku model is the cheapest). " +
                    "Get a key at console.anthropic.com. It stays on this phone.",
                "Cuando el árbitro oye la palabra pero no un comando que conoce, puede preguntarle a Claude qué querías decir, por ejemplo «cucu, cambia el saque para empezar con el equipo B». " +
                    "Solo se envían esas palabras y el marcador, nunca el audio. Cuesta una pequeña fracción de céntimo por uso en tu cuenta de Anthropic (el modelo Haiku es el más barato). " +
                    "Consigue una clave en console.anthropic.com. Se queda en este teléfono.",
            ), color = C.Dim, fontSize = 13.sp)
            ToggleRow(tr("Use the AI helper", "Usar el ayudante IA"), st.aiEnabled) { v -> set.update { it.copy(aiEnabled = v) } }
            OutlinedTextField(keyText, { v -> keyText = v.trim(); act.app.settings.aiKey = v.trim() },
                label = { Text(tr("Anthropic API key", "Clave de la API de Anthropic")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(st.aiModel, { v -> set.update { it.copy(aiModel = v.trim()) } },
                label = { Text(tr("Model (default ${AiProtocol.DEFAULT_MODEL})", "Modelo (por defecto ${AiProtocol.DEFAULT_MODEL})")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            BigButton(tr("Test the AI helper", "Probar el ayudante IA"), Modifier.fillMaxWidth(), color = C.Sky) {
                aiMsg = tr("Asking…", "Preguntando…")
                val s = set.value
                act.app.aiHelper.interpret("start with team b and say the scores in spanish", act.app.controller.state, s.names, s.voiceLang, s.listenLang) { r ->
                    aiMsg = when (r) {
                        is AiResult.Ok -> tr("Works. “start with team b and say the scores in spanish” → ", "Funciona. «start with team b and say the scores in spanish» → ") +
                            r.commands.joinToString { it.toString() } + tr(" (test only, nothing changed)", " (solo prueba, no cambia nada)")
                        is AiResult.Failed -> tr("Didn't work: ", "No ha funcionado: ") + r.why
                    }
                }
            }
            if (aiMsg.isNotEmpty()) Text(aiMsg, color = C.Text, fontSize = 14.sp)
        }
        Section(tr("Courtside", "En pista")) {
            ToggleRow(tr("Courtside mode", "Modo pista"), st.courtsideMode, tr("While listening: keep the screen awake and show over the lock screen. Most reliable for voice scoring. Use Menu › Dim screen to save battery.", "Mientras escucha: mantiene la pantalla encendida y visible sobre el bloqueo. Lo más fiable para la voz. Usa Menú › Atenuar pantalla para ahorrar batería.")) { v -> set.update { it.copy(courtsideMode = v) } }
        }
        Section(tr("Fitbit / watch alerts", "Avisos en Fitbit / reloj")) {
            ToggleRow(tr("Score alerts", "Avisos de marcador"), st.alertsEnabled, tr("A new notification after every score change", "Una notificación nueva tras cada cambio de marcador")) { v ->
                if (v) act.ensureNotifications { ok -> set.update { it.copy(alertsEnabled = ok) }; if (!ok) act.toast(tr("Notifications are blocked for this app.", "Las notificaciones están bloqueadas para esta app.")) }
                else set.update { it.copy(alertsEnabled = false) }
            }
            OutlinedButton(onClick = { go(Screen.Fitbit) }) { Text(tr("Fitbit setup & Test alert", "Configurar Fitbit y aviso de prueba")) }
        }
        Section(tr("Live scoreboard for other phones (same Wi-Fi/hotspot)", "Marcador en directo para otros móviles (misma Wi-Fi/punto de acceso)")) {
            ToggleRow(tr("Share score on local network", "Compartir marcador en la red local"), st.liveScoreboard, tr("Other players open the address below in a browser. Score only, no transcript, no internet.", "Los demás abren la dirección de abajo en un navegador. Solo marcador, sin transcripción y sin internet.")) { v ->
                set.update { it.copy(liveScoreboard = v) }
                if (v) act.app.liveServer.start() else act.app.liveServer.stop()
            }
            if (st.liveScoreboard) act.app.liveServer.addresses().ifEmpty { listOf(tr("Connect to Wi-Fi or turn on hotspot", "Conéctate a una Wi-Fi o activa el punto de acceso")) }.forEach { Text(it, color = C.Ball, fontSize = 18.sp) }
        }
        Section(tr("Players", "Jugadores")) { OutlinedButton(onClick = { go(Screen.Players) }) { Text(tr("Players & Google sign-in", "Jugadores y acceso con Google")) } }
        Section(tr("Data", "Datos")) {
            Text(tr("Everything stays on this phone: scores, transcripts, players. No accounts server, no analytics, no cloud.", "Todo se queda en este teléfono: marcadores, transcripciones y jugadores. Sin servidor de cuentas, sin analíticas, sin nube."), color = C.Dim, fontSize = 13.sp)
            OutlinedButton(onClick = { wipe = true }) { Text(tr("Delete all match history", "Borrar todo el historial"), color = C.Warn) }
        }
    }
    if (wipe) AlertDialog(
        onDismissRequest = { wipe = false },
        title = { Text(tr("Delete all history?", "¿Borrar todo el historial?")) },
        text = { Text(tr("Removes all saved matches and transcripts except the current match.", "Elimina todos los partidos y transcripciones guardados excepto el actual.")) },
        confirmButton = { TextButton(onClick = {
            wipe = false
            val cur = act.app.controller.record.id
            act.app.store.history().filter { it.id != cur }.forEach { act.app.store.delete(it.id) }
        }) { Text(tr("Delete", "Borrar")) } },
        dismissButton = { TextButton(onClick = { wipe = false }) { Text(tr("Cancel", "Cancelar")) } },
    )
}

// ---------------------------------------------------------------- Players

@Composable
fun PlayersScreen(act: MainActivity, go: (Screen) -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var addName by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Player?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun save(players: List<Player>) {
        act.app.settings.update { it.copy(players = players) }
        act.app.controller.updateTeamNamesForCurrentMatch()
    }

    Scroll {
        BackBar(tr("Players", "Jugadores")) { go(Screen.Score) }
        Section(tr("Who's playing", "Quién juega")) {
            Text(tr("Each player can sign in with their Google account on this phone, then set their own name and team. Players are saved with each match and its report.", "Cada jugador puede entrar con su cuenta de Google en este teléfono y poner su nombre y equipo. Los jugadores se guardan con cada partido y su informe."), color = C.Dim, fontSize = 13.sp)
            if (st.players.isEmpty()) Text(tr("No players yet.", "Aún no hay jugadores."), color = C.Dim)
            st.players.forEach { p ->
                HorizontalDivider(color = C.CourtLine)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(listOfNotNull(p.email, if (p.googleId != null) "Google" else "local").joinToString(" · "), color = C.Dim, fontSize = 13.sp)
                    }
                    val teamLabel = when (p.team) { Team.US -> st.names.label(Team.US, st.language); Team.THEM -> st.names.label(Team.THEM, st.language); null -> tr("No team", "Sin equipo") }
                    TextButton(onClick = {
                        val next = when (p.team) { null -> Team.US; Team.US -> Team.THEM; Team.THEM -> null }
                        save(st.players.map { if (it.id == p.id) it.copy(team = next) else it })
                    }) { Text(teamLabel, color = if (p.team == Team.THEM) C.Sky else C.Ball) }
                    TextButton(onClick = { editing = p }) { Text(tr("Edit", "Editar")) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(if (busy) tr("Signing in…", "Entrando…") else tr("Sign in with Google", "Entrar con Google"), Modifier.weight(1f)) {
                    if (busy) return@BigButton
                    busy = true
                    scope.launch {
                        when (val r = GoogleAccounts.signIn(act, st.googleWebClientId)) {
                            is GoogleAccounts.Result.Ok -> {
                                val existing = st.players.firstOrNull { it.googleId != null && it.googleId == r.player.googleId }
                                save(if (existing != null) st.players.map { if (it.id == existing.id) it.copy(name = r.player.name, photoUrl = r.player.photoUrl) else it }
                                else st.players + r.player)
                                act.toast(tr("Signed in: ${r.player.name}", "Sesión iniciada: ${r.player.name}"))
                            }
                            is GoogleAccounts.Result.Failed -> act.toast(tr("Google sign-in failed: ${r.message}", "Falló el acceso con Google: ${r.message}"))
                            GoogleAccounts.Result.Cancelled -> {}
                        }
                        busy = false
                    }
                }
                BigButton(tr("Add by name", "Añadir por nombre"), Modifier.weight(1f), color = C.Sky) { addName = "" }
            }
        }
        Section(tr("Google sign-in setup (one time, free)", "Configurar el acceso con Google (una vez, gratis)")) {
            Text(tr("Google requires an OAuth client ID for sign-in. See README › Google sign-in. Paste the Web client ID here:", "Google exige un ID de cliente OAuth. Mira README › Google sign-in. Pega aquí el ID de cliente web:"), color = C.Dim, fontSize = 13.sp)
            OutlinedTextField(st.googleWebClientId, { v -> act.app.settings.update { it.copy(googleWebClientId = v.trim()) } },
                label = { Text("Web client ID (…apps.googleusercontent.com)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("This app's signing SHA-1 for the Android client:\nA8:6D:0F:90:6C:56:9D:3B:BD:F6:4B:E5:9D:32:3D:BB:B5:57:B0:CE\nPackage: app.padelumpire", fontSize = 12.sp, color = C.Dim)
            OutlinedButton(onClick = { scope.launch { GoogleAccounts.signOutAll(act); act.toast(tr("Google sign-in state cleared on this phone", "Acceso con Google olvidado en este teléfono")) } }) { Text(tr("Forget Google sign-in on this phone", "Olvidar el acceso con Google en este teléfono")) }
        }
    }

    addName?.let { name ->
        AlertDialog(
            onDismissRequest = { addName = null },
            title = { Text(tr("Add player", "Añadir jugador")) },
            text = { OutlinedTextField(name, { addName = it }, label = { Text(tr("Name", "Nombre")) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) save(st.players + Player(name = name.trim())); addName = null }) { Text(tr("Add", "Añadir")) } },
            dismissButton = { TextButton(onClick = { addName = null }) { Text(tr("Cancel", "Cancelar")) } },
        )
    }
    editing?.let { p ->
        var n by remember(p.id) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(tr("Edit ${p.name}", "Editar ${p.name}")) },
            text = { OutlinedTextField(n, { n = it }, label = { Text(tr("Display name", "Nombre visible")) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { save(st.players.map { if (it.id == p.id) it.copy(name = n.trim().ifBlank { p.name }) else it }); editing = null }) { Text(tr("Save", "Guardar")) } },
            dismissButton = { TextButton(onClick = { save(st.players.filter { it.id != p.id }); editing = null }) { Text(tr("Remove player", "Quitar jugador"), color = C.Warn) } },
        )
    }
}

// ---------------------------------------------------------------- Fitbit

@Composable
fun FitbitScreen(act: MainActivity, go: (Screen) -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    var sent by remember { mutableIntStateOf(0) }
    Scroll {
        BackBar(tr("Fitbit alerts", "Avisos Fitbit")) { go(Screen.Score) }
        Section(tr("1 · Turn on score alerts", "1 · Activa los avisos de marcador")) {
            ToggleRow(tr("Score alerts", "Avisos de marcador"), st.alertsEnabled, tr("Posts a new Android notification after every point, game, set, match, undo or reset. Asking “what’s the score?” never posts one.", "Publica una notificación nueva tras cada punto, juego, set, partido, deshacer o reinicio. Preguntar el marcador nunca publica ninguna.")) { v ->
                if (v) act.ensureNotifications { ok -> act.app.settings.update { it.copy(alertsEnabled = ok) }; if (!ok) act.toast(tr("Notifications are blocked. Allow them in Android settings.", "Las notificaciones están bloqueadas. Permítelas en los ajustes de Android.")) }
                else act.app.settings.update { it.copy(alertsEnabled = false) }
            }
            ToggleRow(tr("Keep only the latest alert in the shade", "Dejar solo el último aviso en el panel"), st.keepOnlyLatestAlert, tr("Each alert is still a brand-new notification, so the watch buzzes every time", "Cada aviso sigue siendo una notificación nueva, así que el reloj vibra siempre")) { v -> act.app.settings.update { it.copy(keepOnlyLatestAlert = v) } }
        }
        Section(tr("2 · Let your Fitbit mirror this app", "2 · Deja que tu Fitbit refleje esta app")) {
            Text(
                tr("• On this phone open the Fitbit app › tap your device › Notifications › App notifications (or “Apps”).\n" +
                    "• Turn on Padel Umpire.\n" +
                    "• Android must allow the Fitbit app notification access (Android Settings › Notifications › Device & app notifications).\n" +
                    "• Keep the “Score alerts (Fitbit)” channel switched on and not silent (button below).\n" +
                    "• Phone and watch within Bluetooth range; the watch's Do Not Disturb / Sleep mode off.",
                    "• En este teléfono abre la app de Fitbit › toca tu dispositivo › Notificaciones › Notificaciones de apps.\n" +
                    "• Activa Padel Umpire.\n" +
                    "• Android debe permitir a Fitbit el acceso a notificaciones (Ajustes › Notificaciones › Notificaciones de dispositivos y apps).\n" +
                    "• Mantén el canal «Avisos de marcador (Fitbit)» activado y con sonido/vibración (botón de abajo).\n" +
                    "• Teléfono y reloj dentro del alcance Bluetooth; No molestar / Modo sueño del reloj desactivados."),
                fontSize = 15.sp,
            )
            OutlinedButton(onClick = {
                val i = if (Build.VERSION.SDK_INT >= 26) Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, act.packageName).putExtra(AndroidSettings.EXTRA_CHANNEL_ID, ScoreNotifier.CH_SCORE)
                else Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                runCatching { act.startActivity(i) }
            }) { Text(tr("Open “Score alerts” channel settings", "Abrir ajustes del canal «Avisos de marcador»")) }
        }
        Section(tr("3 · Test it", "3 · Pruébalo")) {
            BigButton(tr("Test Fitbit alert", "Probar aviso Fitbit"), Modifier.fillMaxWidth()) {
                act.ensureNotifications { ok ->
                    if (!ok) act.toast(tr("Notifications are blocked for this app.", "Las notificaciones están bloqueadas para esta app."))
                    else if (act.app.notifier.postTest() != null) { sent++; act.toast(tr("Test alert posted. Did your watch buzz?", "Aviso de prueba publicado. ¿Vibró tu reloj?")) }
                }
            }
            if (sent > 0) Text(tr("Test alerts posted: $sent", "Avisos de prueba publicados: $sent"), color = C.Ok)
            Text(tr("Phone side is verified by the app; whether the Fitbit shows it depends on the Fitbit app and watch.", "La parte del teléfono la verifica la app; que el Fitbit lo muestre depende de la app de Fitbit y del reloj."), color = C.Dim, fontSize = 13.sp)
        }
    }
}

// ---------------------------------------------------------------- My voice

@Composable
fun MyVoiceScreen(act: MainActivity, go: (Screen) -> Unit) {
    val dir = act.app.announcer.myVoiceDir
    val clips = remember(UiLang.current) { orderForRecording(Calls.clipCatalog(UiLang.current)) }
    var recordingId by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val mic by ListeningService.status.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { if (mic.state != MicState.OFF) { act.stopListening(); act.toast(tr("Listening paused while you record", "Escucha en pausa mientras grabas")) } }
    DisposableEffect(Unit) { onDispose { runCatching { recorder?.stop() }; recorder?.release() } }

    fun stopRec() {
        runCatching { recorder?.stop() }
        recorder?.release(); recorder = null; recordingId = null; refresh++
    }
    fun startRec(id: String) {
        stopRec()
        val f = File(dir, "$id.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(act) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(96000)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recorder = r; recordingId = id
        } catch (e: Exception) { r.release(); f.delete(); act.toast(tr("Could not record: ${e.message}", "No se pudo grabar: ${e.message}")) }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        BackBar(tr("My voice", "Mi voz")) { stopRec(); go(Screen.Settings) }
        val done = remember(refresh) { clips.count { File(dir, "${it.first}.m4a").exists() } }
        Text(
            tr("Record the umpire calls in your own voice. Tap Record, say the line, tap Stop. Any line you skip uses the bundled voice. " +
                "Choose “My voice” in Settings to use them. Recorded: $done / ${clips.size}. (This records your clips; it is not AI voice cloning.)",
                "Graba las frases del árbitro con tu propia voz. Toca Grabar, di la frase y toca Parar. Las que no grabes usan la voz incluida. " +
                "Elige «Mi voz» en Ajustes para usarlas. Grabadas: $done / ${clips.size}. (Esto graba tus clips; no es clonación de voz con IA.)"),
            color = C.Dim, fontSize = 13.sp,
        )
        Spacer(Modifier.padding(4.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(clips, key = { it.first }) { (id, text) ->
                val has = remember(refresh) { File(dir, "$id.m4a").exists() }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((if (has) "✓ " else "") + text, Modifier.weight(1f), color = if (has) C.Ok else C.Text, fontSize = 15.sp)
                    if (recordingId == id) TextButton(onClick = { stopRec() }) { Text(tr("Stop", "Parar"), color = C.Warn, fontWeight = FontWeight.Bold) }
                    else TextButton(onClick = { act.withMic { startRec(id) } }) { Text(tr("Record", "Grabar")) }
                    if (has) {
                        TextButton(onClick = { MediaPlayer().apply { setDataSource(File(dir, "$id.m4a").absolutePath); setOnCompletionListener { it.release() }; prepare(); start() } }) { Text(tr("Play", "Oír")) }
                        TextButton(onClick = { File(dir, "$id.m4a").delete(); refresh++ }) { Text("✕", color = C.Warn) }
                    }
                }
            }
        }
    }
}

/** Most-used calls first so a few minutes of recording covers most of a match. */
private fun orderForRecording(all: Map<String, String>): List<Pair<String, String>> {
    val prio = listOf("pts_", "deuce", "golden", "adv_", "game_", "games_all", "games_lead_us_1", "games_lead_them_1", "games_lead", "tiebreak",
        "set_", "sets_", "match_", "change_ends", "correction", "new_match", "tb_all", "tb_")
    return all.entries.sortedBy { e -> prio.indexOfFirst { e.key.startsWith(it) }.let { if (it < 0) 99 else it } }.map { it.key to it.value }
}

// ---------------------------------------------------------------- Help

@Composable
fun HelpScreen(go: (Screen) -> Unit) {
    val es = UiLang.current == app.padelumpire.engine.Lang.ES
    Scroll {
        BackBar(tr("How it works", "Cómo funciona")) { go(Screen.Score) }
        Section(tr("The score in one minute", "El marcador en un minuto")) {
            Text(tr(
                "Watch the BIG number. That's the current game: 0 → 15 → 30 → 40 → game.\n\n" +
                    "• Points win a game. At 40–40: with advantage you need two in a row; with golden point the next point wins.\n" +
                    "• Games win a set: first to 6, two clear. At 6–6 there's a tiebreak (first to 7, two clear).\n" +
                    "• Sets win the match: best of three = first to two sets. Best of 5 or 7, or open play, are in Number of sets; “cucu, one more set” adds one.\n\n" +
                    "You don't need to track games and sets yourself: the umpire calls them when they change and shows them next to the big number. Turn the phone sideways for a giant scoreboard.",
                "Mira el número GRANDE. Es el juego actual: 0 → 15 → 30 → 40 → juego.\n\n" +
                    "• Los puntos ganan un juego. Con 40–40: con ventajas hacen falta dos seguidos; con punto de oro gana el siguiente punto.\n" +
                    "• Los juegos ganan un set: el primero en llegar a 6 con dos de diferencia. Con 6–6 hay tie-break (a 7, con dos de diferencia).\n" +
                    "• Los sets ganan el partido: al mejor de tres = el primero con dos sets. Al mejor de 5 o 7, o juego libre, en Número de sets; «cucu, otro set» añade uno.\n\n" +
                    "No hace falta que lleves la cuenta de juegos y sets: el árbitro los canta cuando cambian y los muestra junto al número grande. Gira el teléfono para ver un marcador gigante.",
            ), fontSize = 16.sp)
        }
        Section(tr("Just say it", "Dilo sin más")) {
            Text(tr(
                "No wake word needed: “Team A scored”, “point Team B”, “our point”, “their point”, “undo”, “score”.\n\n" +
                    "To stay safe from chatter, a point needs a team name or the word point / scored: “we won” or “nice one” never score, and score words like “thirty fifteen” or “deuce” only count after cucu (that's how the umpire itself talks).\n\n" +
                    "“Cucu” (or “gamja”, “guma”, 쿠쿠, 감자, 구마) still works in front of anything and unlocks free wording: “cucu, we got that one”. You can make it required in Settings.",
                "Sin palabra de activación: «punto equipo A», «punto equipo B», «punto nuestro», «punto suyo», «deshacer», «marcador».\n\n" +
                    "Para evitar charlas, un punto necesita el nombre del equipo o la palabra punto: «ganamos» o «qué bueno» nunca puntúan, y palabras como «treinta quince» o «iguales» solo cuentan tras cucu (así habla el propio árbitro).\n\n" +
                    "«Cucu» (o «gamja», «guma», 쿠쿠, 감자, 구마) sigue funcionando delante de cualquier cosa y permite hablar libre: «cucu, ese lo ganamos». Puedes hacerla obligatoria en Ajustes.",
            ), fontSize = 16.sp)
        }
        Section(tr("Bluetooth clicker (no voice needed)", "Mando Bluetooth (sin voz)")) {
            Text(tr(
                "Pair a selfie / camera remote with the phone, open the app and score with presses:\n" +
                    "• 1 press = point Team A\n• 2 presses = point Team B\n• 3 presses = undo\n• 4 presses or hold = read the score\n\n" +
                    "The umpire calls the score after every press as usual. Keep the app on screen; the screen stays on while the clicker is connected.",
                "Empareja un mando de selfie / cámara con el teléfono, abre la app y puntúa con pulsaciones:\n" +
                    "• 1 pulsación = punto Equipo A\n• 2 pulsaciones = punto Equipo B\n• 3 pulsaciones = deshacer\n• 4 pulsaciones o mantener = marcador\n\n" +
                    "El árbitro canta el marcador después de cada pulsación. Deja la app en pantalla; con el mando conectado la pantalla no se apaga.",
            ), fontSize = 16.sp)
        }
        app.padelumpire.engine.CommandGuide.sections(es).forEach { (title, lines) ->
            Section(title) { Text(lines.joinToString("\n"), fontSize = 15.sp) }
        }
        Section(tr("If the mic stops", "Si el micro se para")) {
            Text(tr(
                "The status chip turns red, the phone vibrates, the umpire says “Microphone needs attention” and an alert is posted. " +
                    "Keep scoring with the big buttons and tap Restart mic. Courtside mode keeps the screen awake, which is the most reliable setup.",
                "El indicador se pone rojo, el teléfono vibra, el árbitro dice «El micrófono necesita atención» y se publica un aviso. " +
                    "Sigue apuntando con los botones grandes y toca Reiniciar micro. El modo pista mantiene la pantalla encendida: es lo más fiable.",
            ), fontSize = 16.sp)
        }
    }
}

/** Settings for a Bluetooth camera remote, with a live test line: press the clicker and see what the app got. */
@Composable
fun ClickerSettings(act: MainActivity) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val ck by act.app.clicker.status.collectAsStateWithLifecycle()
    ToggleRow(tr("Score with a Bluetooth clicker", "Puntuar con un mando Bluetooth"), st.clickerEnabled,
        tr("A selfie / camera remote already paired with the phone", "Un mando de selfie / cámara ya emparejado con el teléfono")) { v ->
        act.app.settings.update { it.copy(clickerEnabled = v) }
    }
    if (!st.clickerEnabled) return
    val (one, two) = if (st.clickerSwap) tr("Team B", "Equipo B") to tr("Team A", "Equipo A") else tr("Team A", "Equipo A") to tr("Team B", "Equipo B")
    Text(tr("1 press = point $one\n2 presses = point $two\n3 presses = undo\n4 presses or hold 1 second = read the score",
        "1 pulsación = punto $one\n2 pulsaciones = punto $two\n3 pulsaciones = deshacer\n4 pulsaciones o mantener 1 segundo = marcador"), fontWeight = FontWeight.SemiBold)
    Text(
        if (ck.connected.isEmpty()) tr("No clicker connected right now. Pair it in Android Bluetooth settings, then come back.",
            "Ahora no hay ningún mando conectado. Empareja el mando en los ajustes Bluetooth de Android y vuelve.")
        else tr("Connected: ", "Conectado: ") + ck.connected.joinToString(", "),
        color = if (ck.connected.isEmpty()) C.Amber else C.Ok, fontSize = 14.sp,
    )
    Text(
        tr("Test: press the clicker. ", "Prueba: pulsa el mando. ") +
            (if (ck.lastKey.isNotBlank()) tr("Key: ${ck.lastKey}. ", "Tecla: ${ck.lastKey}. ") else "") +
            (ck.lastAction?.let { tr("Last action: ", "Última acción: ") + when (it) {
                app.padelumpire.engine.ClickAction.POINT_A -> tr("point Team A", "punto Equipo A")
                app.padelumpire.engine.ClickAction.POINT_B -> tr("point Team B", "punto Equipo B")
                app.padelumpire.engine.ClickAction.UNDO -> tr("undo", "deshacer")
                app.padelumpire.engine.ClickAction.SCORE -> tr("read the score", "marcador")
            } } ?: ""),
        color = C.Dim, fontSize = 13.sp,
    )
    ToggleRow(tr("Swap: 1 press = Team B", "Invertir: 1 pulsación = Equipo B"), st.clickerSwap) { v -> act.app.settings.update { it.copy(clickerSwap = v) } }
    ToggleRow(tr("Tick on every press", "Pitido en cada pulsación"), st.clickerTick, tr("So you can count presses without looking", "Para contar sin mirar")) { v ->
        act.app.settings.update { it.copy(clickerTick = v) }
    }
    Text(tr("Time between presses: ${st.clickerGapMs} ms", "Tiempo entre pulsaciones: ${st.clickerGapMs} ms"), fontSize = 14.sp)
    androidx.compose.material3.Slider(
        value = st.clickerGapMs.toFloat(), valueRange = 350f..1000f,
        onValueChange = { v -> act.app.settings.update { it.copy(clickerGapMs = (v / 50f).toLong() * 50) } },
    )
    Text(tr("Shorter = faster scoring, longer = easier double presses. The app must be on screen: while the clicker is connected the screen stays on and shows over the lock screen. The phone's own volume buttons keep working as normal.",
        "Más corto = más rápido, más largo = más fácil hacer dobles. La app tiene que estar en pantalla: con el mando conectado la pantalla se queda encendida y se ve sobre la pantalla de bloqueo. Los botones de volumen del teléfono siguen funcionando normal."),
        color = C.Dim, fontSize = 13.sp)
}
