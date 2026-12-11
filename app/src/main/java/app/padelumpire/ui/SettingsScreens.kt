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
    var us by remember { mutableStateOf(st.usName) }
    var them by remember { mutableStateOf(st.themName) }
    var confirm by remember { mutableStateOf(false) }

    fun start() {
        act.app.settings.update { it.copy(usName = us.trim().ifBlank { "Us" }, themName = them.trim().ifBlank { "Them" }) }
        act.app.controller.newMatch()
        go(Screen.Score)
    }

    Scroll {
        BackBar("New match") { go(Screen.Score) }
        Section("Teams") {
            OutlinedTextField(us, { us = it }, label = { Text("Your team") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(them, { them = it }, label = { Text("Opponents") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Keep “Us” and “Them” for the natural umpire voice (“Our game”, “We lead…”). Custom names like Blue/Red also become voice commands (“Blue”, “Point red”) and are spoken by the system voice.", color = C.Dim, fontSize = 13.sp)
        }
        Section("Deuce at 40–40") {
            Choice("Classic advantage (default)", st.deuceRule == DeuceRule.ADVANTAGE) { act.app.settings.update { it.copy(deuceRule = DeuceRule.ADVANTAGE) } }
            Choice("Golden point (next point wins)", st.deuceRule == DeuceRule.GOLDEN_POINT) { act.app.settings.update { it.copy(deuceRule = DeuceRule.GOLDEN_POINT) } }
        }
        Section("Format") {
            Choice("Best of three sets (default)", st.setsToWin == 2) { act.app.settings.update { it.copy(setsToWin = 2) } }
            Choice("One set", st.setsToWin == 1) { act.app.settings.update { it.copy(setsToWin = 1) } }
            Choice("Best of five sets", st.setsToWin == 3) { act.app.settings.update { it.copy(setsToWin = 3) } }
            Text("Every set: first to 6 games, 2 clear. At 6–6 a 7-point tiebreak, win by two.", color = C.Dim, fontSize = 13.sp)
            if (st.setsToWin > 1) ToggleRow("Deciding set is a 10-point match tiebreak", st.finalSetMatchTiebreak, "Common in club padel; off = full final set") {
                v -> act.app.settings.update { it.copy(finalSetMatchTiebreak = v) }
            }
        }
        Section("First serve") {
            Choice("Us", st.firstServer == Team.US) { act.app.settings.update { it.copy(firstServer = Team.US) } }
            Choice("Them", st.firstServer == Team.THEM) { act.app.settings.update { it.copy(firstServer = Team.THEM) } }
            Text("Used for the serve dot, break-point and hold/break analysis.", color = C.Dim, fontSize = 13.sp)
        }
        Section("Players") {
            if (st.players.isEmpty()) Text("No players yet (optional).", color = C.Dim)
            st.players.forEach { p -> Text("${p.name} · ${p.team?.let { if (it == Team.US) us else them } ?: "no team"}") }
            OutlinedButton(onClick = { go(Screen.Players) }) { Text("Manage players / Google sign-in") }
        }
        BigButton("Start match", Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            if (cur.record.rallies.isNotEmpty() && !cur.state.isOver) confirm = true else start()
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Start a new match?") },
        text = { Text("The current match (and its transcript) is saved in History.") },
        confirmButton = { TextButton(onClick = { confirm = false; start() }) { Text("Start new") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(act: MainActivity, go: (Screen) -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    val set = act.app.settings
    var wipe by remember { mutableStateOf(false) }
    Scroll {
        BackBar("Settings") { go(Screen.Score) }
        Section("Announcer voice") {
            VoiceChoice.entries.forEach { v -> Choice(v.label, st.voice == v) { set.update { it.copy(voice = v) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Hear announcer", Modifier.weight(1f)) {
                    act.app.announcer.say(Announcement(listOf(Seg("preview", Calls.clipCatalog()["preview"]!!))))
                }
                BigButton("Hear a game", Modifier.weight(1f), color = C.Sky) {
                    act.app.announcer.say(Announcement(listOf(
                        Seg("deuce", "Deuce."), Seg("adv_us", "Advantage us."), Seg("game_us", "Our game."),
                        Seg("games_lead_us_4_3", "We lead four games to three."), Seg("change_ends", "Change ends."),
                    )))
                }
            }
            if (st.voice == VoiceChoice.SYSTEM || st.voice == VoiceChoice.MY_VOICE) {
                Text("System voice speed ${"%.2f".format(st.systemSpeechRate)}", color = C.Dim)
                Slider(st.systemSpeechRate, { v -> set.update { it.copy(systemSpeechRate = v) } }, valueRange = 0.7f..1.2f)
            }
            if (!act.app.announcer.ttsAvailable()) Text("No system text-to-speech found: custom team names and rare calls will be silent. Install “Speech Services by Google”.", color = C.Warn, fontSize = 13.sp)
            OutlinedButton(onClick = { go(Screen.MyVoice) }) { Text("Record my own voice…") }
        }
        Section("What the umpire says") {
            Choice("Your team's score first (“Thirty, fifteen” = you have 30)", st.callOrder == CallOrder.OURS_FIRST) { set.update { it.copy(callOrder = CallOrder.OURS_FIRST) } }
            Choice("Server's score first (official umpire style)", st.callOrder == CallOrder.SERVER_FIRST) { set.update { it.copy(callOrder = CallOrder.SERVER_FIRST) } }
            ToggleRow("Call every point", st.announceEveryPoint, "Off = only games, sets and the match") { v -> set.update { it.copy(announceEveryPoint = v) } }
            ToggleRow("Call “Change ends”", st.announceChangeEnds) { v -> set.update { it.copy(announceChangeEnds = v) } }
        }
        Section("Voice commands & microphone") {
            ToggleRow("Prefer on-device recognition", st.preferOnDevice, "Private and works offline when your phone has the language pack") { v -> set.update { it.copy(preferOnDevice = v) } }
            ToggleRow("Use Bluetooth headset mic", st.useBluetoothMic, "Experimental: routes the mic to a paired earbud/clip-on. Some phones then also play the umpire through the earbud.") { v -> set.update { it.copy(useBluetoothMic = v) } }
            ToggleRow("Save transcript of everything said", st.transcribeConversation, "Text only, stored on this phone. Raw audio is never saved.") { v -> set.update { it.copy(transcribeConversation = v) } }
            Text("Ignore repeated commands within ${"%.1f".format(st.duplicateWindowMs / 1000f)} s", color = C.Dim)
            Slider(st.duplicateWindowMs.toFloat(), { v -> set.update { it.copy(duplicateWindowMs = v.toLong()) } }, valueRange = 1500f..5000f)
            OutlinedTextField(st.recognitionLanguage, { v -> set.update { it.copy(recognitionLanguage = v.trim()) } },
                label = { Text("Recognition language (blank = phone default, e.g. en-GB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Changes apply the next time you tap Start listening.", color = C.Dim, fontSize = 13.sp)
        }
        Section("Courtside") {
            ToggleRow("Courtside mode", st.courtsideMode, "While listening: keep the screen awake and show over the lock screen. Most reliable for voice scoring. Use Menu › Dim screen to save battery.") { v -> set.update { it.copy(courtsideMode = v) } }
        }
        Section("Fitbit / watch alerts") {
            ToggleRow("Score alerts", st.alertsEnabled, "A new notification after every score change") { v ->
                if (v) act.ensureNotifications { ok -> set.update { it.copy(alertsEnabled = ok) }; if (!ok) act.toast("Notifications are blocked for this app.") }
                else set.update { it.copy(alertsEnabled = false) }
            }
            OutlinedButton(onClick = { go(Screen.Fitbit) }) { Text("Fitbit setup & Test alert") }
        }
        Section("Live scoreboard for other phones (same Wi-Fi/hotspot)") {
            ToggleRow("Share score on local network", st.liveScoreboard, "Other players open the address below in a browser. Score only, no transcript, no internet.") { v ->
                set.update { it.copy(liveScoreboard = v) }
                if (v) act.app.liveServer.start() else act.app.liveServer.stop()
            }
            if (st.liveScoreboard) act.app.liveServer.addresses().ifEmpty { listOf("Connect to Wi-Fi or turn on hotspot") }.forEach { Text(it, color = C.Ball, fontSize = 18.sp) }
        }
        Section("Players") { OutlinedButton(onClick = { go(Screen.Players) }) { Text("Players & Google sign-in") } }
        Section("Data") {
            Text("Everything stays on this phone: scores, transcripts, players. No accounts server, no analytics, no cloud.", color = C.Dim, fontSize = 13.sp)
            OutlinedButton(onClick = { wipe = true }) { Text("Delete all match history", color = C.Warn) }
        }
    }
    if (wipe) AlertDialog(
        onDismissRequest = { wipe = false },
        title = { Text("Delete all history?") },
        text = { Text("Removes all saved matches and transcripts except the current match.") },
        confirmButton = { TextButton(onClick = {
            wipe = false
            val cur = act.app.controller.record.id
            act.app.store.history().filter { it.id != cur }.forEach { act.app.store.delete(it.id) }
        }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { wipe = false }) { Text("Cancel") } },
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
        BackBar("Players") { go(Screen.Score) }
        Section("Who's playing") {
            Text("Each player can sign in with their Google account on this phone, then set their own name and team. Players are saved with each match and its report.", color = C.Dim, fontSize = 13.sp)
            if (st.players.isEmpty()) Text("No players yet.", color = C.Dim)
            st.players.forEach { p ->
                HorizontalDivider(color = C.CourtLine)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(listOfNotNull(p.email, if (p.googleId != null) "Google" else "local").joinToString(" · "), color = C.Dim, fontSize = 13.sp)
                    }
                    val teamLabel = when (p.team) { Team.US -> st.names.us; Team.THEM -> st.names.them; null -> "No team" }
                    TextButton(onClick = {
                        val next = when (p.team) { null -> Team.US; Team.US -> Team.THEM; Team.THEM -> null }
                        save(st.players.map { if (it.id == p.id) it.copy(team = next) else it })
                    }) { Text(teamLabel, color = if (p.team == Team.THEM) C.Sky else C.Ball) }
                    TextButton(onClick = { editing = p }) { Text("Edit") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(if (busy) "Signing in…" else "Sign in with Google", Modifier.weight(1f)) {
                    if (busy) return@BigButton
                    busy = true
                    scope.launch {
                        when (val r = GoogleAccounts.signIn(act, st.googleWebClientId)) {
                            is GoogleAccounts.Result.Ok -> {
                                val existing = st.players.firstOrNull { it.googleId != null && it.googleId == r.player.googleId }
                                save(if (existing != null) st.players.map { if (it.id == existing.id) it.copy(name = r.player.name, photoUrl = r.player.photoUrl) else it }
                                else st.players + r.player)
                                act.toast("Signed in: ${r.player.name}")
                            }
                            is GoogleAccounts.Result.Failed -> act.toast("Google sign-in failed: ${r.message}")
                            GoogleAccounts.Result.Cancelled -> {}
                        }
                        busy = false
                    }
                }
                BigButton("Add by name", Modifier.weight(1f), color = C.Sky) { addName = "" }
            }
        }
        Section("Google sign-in setup (one time, free)") {
            Text("Google requires an OAuth client ID for sign-in. See README › Google sign-in. Paste the Web client ID here:", color = C.Dim, fontSize = 13.sp)
            OutlinedTextField(st.googleWebClientId, { v -> act.app.settings.update { it.copy(googleWebClientId = v.trim()) } },
                label = { Text("Web client ID (…apps.googleusercontent.com)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("This app's signing SHA-1 for the Android client:\nA8:6D:0F:90:6C:56:9D:3B:BD:F6:4B:E5:9D:32:3D:BB:B5:57:B0:CE\nPackage: app.padelumpire", fontSize = 12.sp, color = C.Dim)
            OutlinedButton(onClick = { scope.launch { GoogleAccounts.signOutAll(act); act.toast("Google sign-in state cleared on this phone") } }) { Text("Forget Google sign-in on this phone") }
        }
    }

    addName?.let { name ->
        AlertDialog(
            onDismissRequest = { addName = null },
            title = { Text("Add player") },
            text = { OutlinedTextField(name, { addName = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) save(st.players + Player(name = name.trim())); addName = null }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { addName = null }) { Text("Cancel") } },
        )
    }
    editing?.let { p ->
        var n by remember(p.id) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit ${p.name}") },
            text = { OutlinedTextField(n, { n = it }, label = { Text("Display name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { save(st.players.map { if (it.id == p.id) it.copy(name = n.trim().ifBlank { p.name }) else it }); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { save(st.players.filter { it.id != p.id }); editing = null }) { Text("Remove player", color = C.Warn) } },
        )
    }
}

// ---------------------------------------------------------------- Fitbit

@Composable
fun FitbitScreen(act: MainActivity, go: (Screen) -> Unit) {
    val st by act.app.settings.flow.collectAsStateWithLifecycle()
    var sent by remember { mutableIntStateOf(0) }
    Scroll {
        BackBar("Fitbit alerts") { go(Screen.Score) }
        Section("1 · Turn on score alerts") {
            ToggleRow("Score alerts", st.alertsEnabled, "Posts a new Android notification after every point, game, set, match, undo or reset. Asking “what’s the score?” never posts one.") { v ->
                if (v) act.ensureNotifications { ok -> act.app.settings.update { it.copy(alertsEnabled = ok) }; if (!ok) act.toast("Notifications are blocked. Allow them in Android settings.") }
                else act.app.settings.update { it.copy(alertsEnabled = false) }
            }
            ToggleRow("Keep only the latest alert in the shade", st.keepOnlyLatestAlert, "Each alert is still a brand-new notification, so the watch buzzes every time") { v -> act.app.settings.update { it.copy(keepOnlyLatestAlert = v) } }
        }
        Section("2 · Let your Fitbit mirror this app") {
            Text(
                "• On this phone open the Fitbit app › tap your device › Notifications › App notifications (or “Apps”).\n" +
                    "• Turn on Padel Umpire.\n" +
                    "• Android must allow the Fitbit app notification access (Android Settings › Notifications › Device & app notifications).\n" +
                    "• Keep the “Score alerts (Fitbit)” channel switched on and not silent (button below).\n" +
                    "• Phone and watch within Bluetooth range; the watch's Do Not Disturb / Sleep mode off.",
                fontSize = 15.sp,
            )
            OutlinedButton(onClick = {
                val i = if (Build.VERSION.SDK_INT >= 26) Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, act.packageName).putExtra(AndroidSettings.EXTRA_CHANNEL_ID, ScoreNotifier.CH_SCORE)
                else Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS)
                runCatching { act.startActivity(i) }
            }) { Text("Open “Score alerts” channel settings") }
        }
        Section("3 · Test it") {
            BigButton("Test Fitbit alert", Modifier.fillMaxWidth()) {
                act.ensureNotifications { ok ->
                    if (!ok) act.toast("Notifications are blocked for this app.")
                    else if (act.app.notifier.postTest() != null) { sent++; act.toast("Test alert posted. Did your watch buzz?") }
                }
            }
            if (sent > 0) Text("Test alerts posted: $sent", color = C.Ok)
            Text("Phone side is verified by the app; whether the Fitbit shows it depends on the Fitbit app and watch.", color = C.Dim, fontSize = 13.sp)
        }
    }
}

// ---------------------------------------------------------------- My voice

@Composable
fun MyVoiceScreen(act: MainActivity, go: (Screen) -> Unit) {
    val dir = act.app.announcer.myVoiceDir
    val clips = remember { orderForRecording(Calls.clipCatalog()) }
    var recordingId by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val mic by ListeningService.status.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { if (mic.state != MicState.OFF) { act.stopListening(); act.toast("Listening paused while you record") } }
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
        } catch (e: Exception) { r.release(); f.delete(); act.toast("Could not record: ${e.message}") }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        BackBar("My voice") { stopRec(); go(Screen.Settings) }
        val done = remember(refresh) { clips.count { File(dir, "${it.first}.m4a").exists() } }
        Text(
            "Record the umpire calls in your own voice. Tap Record, say the line, tap Stop. Any line you skip uses George. " +
                "Choose “My voice” in Settings to use them. Recorded: $done / ${clips.size}. (This records your clips; it is not AI voice cloning.)",
            color = C.Dim, fontSize = 13.sp,
        )
        Spacer(Modifier.padding(4.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(clips, key = { it.first }) { (id, text) ->
                val has = remember(refresh) { File(dir, "$id.m4a").exists() }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((if (has) "✓ " else "") + text, Modifier.weight(1f), color = if (has) C.Ok else C.Text, fontSize = 15.sp)
                    if (recordingId == id) TextButton(onClick = { stopRec() }) { Text("Stop", color = C.Warn, fontWeight = FontWeight.Bold) }
                    else TextButton(onClick = { act.withMic { startRec(id) } }) { Text("Record") }
                    if (has) {
                        TextButton(onClick = { MediaPlayer().apply { setDataSource(File(dir, "$id.m4a").absolutePath); setOnCompletionListener { it.release() }; prepare(); start() } }) { Text("Play") }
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
    Scroll {
        BackBar("How it works") { go(Screen.Score) }
        Section("The score in one minute") {
            Text(
                "Watch the BIG number. That's the current game: 0 → 15 → 30 → 40 → game.\n\n" +
                    "• Points win a game. At 40–40: with advantage you need two in a row; with golden point the next point wins.\n" +
                    "• Games win a set: first to 6, two clear. At 6–6 there's a tiebreak (first to 7, two clear).\n" +
                    "• Sets win the match: best of three = first to two sets.\n\n" +
                    "You don't need to track games and sets yourself: the umpire calls them when they change and shows them under the big number.",
                fontSize = 16.sp,
            )
        }
        Section("Voice commands (say just the command)") {
            Text(
                "We won the rally:  “Win”   (also “Our point”, “Point us”)\n" +
                    "They won the rally:  “Lose”   (also “Their point”, “Point them”)\n" +
                    "Hear the score:  “Score”   (“What's the score?”, “Current score”)\n" +
                    "Fix a mistake:  “Undo”\n\n" +
                    "Optional reason, for the analysis: “Win smash”, “Lose net”, “Lose out”, “Win volley”, “Lose double fault”…\n\n" +
                    "Only a short command on its own counts. Sentences like “we lost that one” are saved to the transcript but never score. " +
                    "The mic pauses while the umpire speaks, and a repeated command within 2.5 s counts once.",
                fontSize = 16.sp,
            )
        }
        Section("If the mic stops") {
            Text(
                "The status chip turns red, the phone vibrates, the umpire says “Microphone needs attention” and an alert is posted. " +
                    "Keep scoring with the big buttons and tap Restart mic. Courtside mode keeps the screen awake, which is the most reliable setup.",
                fontSize = 16.sp,
            )
        }
    }
}
