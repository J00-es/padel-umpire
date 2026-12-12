package app.padelumpire

import android.content.Context
import app.padelumpire.engine.CallOrder
import app.padelumpire.engine.CallSettings
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.Lang
import app.padelumpire.engine.MatchConfig
import app.padelumpire.engine.Player
import app.padelumpire.engine.Team
import app.padelumpire.engine.TeamNames
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** PadelPop's studio clips are mastered louder, so it starts at 150%; the classic app keeps 200%. */
val DEFAULT_LOUDNESS: Int = if (BuildConfig.V3) 150 else 200

@Serializable
enum class VoiceChoice(private val en: String, private val es: String, private val folderEn: String?, private val folderEs: String?) {
    // PadelPop bundles the 48 kHz studio renders of these voices; the classic app keeps the original Kokoro ones.
    GEORGE(if (BuildConfig.V3) "George · British male (studio)" else "George · British male (Kokoro)",
        if (BuildConfig.V3) "Álex · voz masculina (estudio)" else "Álex · voz masculina (Kokoro)", "george", "alex"),
    EMMA(if (BuildConfig.V3) "Emma · British female (studio)" else "Emma · British female (Kokoro)",
        if (BuildConfig.V3) "Dora · voz femenina (estudio)" else "Dora · voz femenina (Kokoro)", "emma", "dora"),
    /** PadelPop only: a hype announcer that adds one short line on big moments. */
    ARENA("Arena · hype announcer", "Arena · locutor épico", "arena_en", "arena_es"),
    MY_VOICE("My voice (clips you record)", "Mi voz (clips que grabas)", null, null),
    SYSTEM("Phone's system voice", "Voz del sistema del teléfono", null, null);

    fun label(lang: Lang) = lang.t(en, es)
    fun folder(lang: Lang): String? = if (lang == Lang.ES) folderEs else folderEn
}

/** PadelPop: the readable scoreboard's colours (design/padelpop/HANDOVER.md section 7). */
@Serializable
enum class ScoreTheme {
    @SerialName("midnight") MIDNIGHT,
    @SerialName("sunlight") SUNLIGHT,
    @SerialName("clash") CLASH,
    @SerialName("arcade") ARCADE,
    /** The first app's scoreboard: court green, yellow and sky blue, games and sets in the middle. */
    @SerialName("court") COURT,
}

/** PadelPop: how undo works when you score by tapping the screen. */
@Serializable
enum class TapUndo { DOUBLE_TAP, LONG_PRESS, TWO_FINGERS }

@Serializable
data class AppSettings(
    /** Screen language; also the voice and listening language unless those are set on their own. */
    val language: Lang = Lang.EN,
    /** The umpire's spoken language. Null = same as the screen. */
    val voiceLanguage: Lang? = null,
    /** The language the players speak commands in. Null = same as the screen. */
    val listenLanguage: Lang? = null,
    val usName: String = "Team A",
    val themName: String = "Team B",
    val deuceRule: DeuceRule = DeuceRule.ADVANTAGE,
    val setsToWin: Int = 2,
    val finalSetMatchTiebreak: Boolean = false,
    val firstServer: Team = Team.US,
    /** v2 key: the default changed to the server's score first. */
    val scoreOrder: CallOrder = CallOrder.SERVER_FIRST,
    val announceChangeEnds: Boolean = true,
    val announceServer: Boolean = true,
    val announceEveryPoint: Boolean = true,
    val voice: VoiceChoice = VoiceChoice.GEORGE,
    val systemSpeechRate: Float = 0.92f,
    val alertsEnabled: Boolean = false,
    val keepOnlyLatestAlert: Boolean = true,
    val courtsideMode: Boolean = true,
    val preferOnDevice: Boolean = true,
    val useBluetoothMic: Boolean = false,
    /** Use a plugged-in mic (DJI Mic receiver, USB or wired) whenever one is connected. */
    val useExternalMic: Boolean = true,
    /** Keep the umpire on the phone speaker even when a plugged-in device could take the sound. */
    val umpireOnPhoneSpeaker: Boolean = true,
    val transcribeConversation: Boolean = true,
    val duplicateWindowMs: Long = 2500,
    val recognitionLanguage: String = "",
    /**
     * Commands must start with "cucu". Off by default: "Team A scored" scores on its own.
     * (New key: the old "requireWakeWord" defaulted to on and is ignored.)
     */
    val needWakeWord: Boolean = false,
    /** Extra spellings of the wake word, comma separated. */
    val extraWakeWords: String = "",
    val liveScoreboard: Boolean = false,
    /** Optional AI helper for free wording after the wake word (needs the player's own Anthropic API key). */
    val aiEnabled: Boolean = false,
    val aiModel: String = app.padelumpire.engine.AiProtocol.DEFAULT_MODEL,
    /** Bluetooth camera remote / clicker: 1 press = Team A, 2 = Team B, 3 = undo, 4 or hold = score. */
    val clickerEnabled: Boolean = true,
    /** How long to wait after the last press before acting on the count. */
    val clickerGapMs: Long = 550,
    /** 1 press = Team B, 2 presses = Team A. */
    val clickerSwap: Boolean = false,
    /** A short tick for every press, so you can count without looking. */
    val clickerTick: Boolean = true,
    /** Umpire loudness in percent of the clip level. Above 100 the sound is boosted (with a limiter). */
    val umpireLoudness: Int = DEFAULT_LOUDNESS,
    /** Set once the 48 kHz studio voices are in (PadelPop): they are mastered louder and cleaner, so the old 200% default came down to 150%. */
    val hdVoice: Boolean = true,
    /** Show the court with the players on the score screen. */
    val showCourt: Boolean = true,
    /** Player names for the next match (left / right for each team). */
    val lineup: app.padelumpire.engine.Lineup = app.padelumpire.engine.Lineup(),
    val googleWebClientId: String = "",
    val players: List<Player> = emptyList(),
    /** PadelPop: the short script (bare scores, Blue and Red). The classic app keeps the full calls. */
    val shortCalls: Boolean = BuildConfig.V3,
    /** PadelPop: say who serves after each game in the short script. Off: the scoreboard shows it. */
    val shortServeCall: Boolean = false,
    /** PadelPop: tap a half of the scoreboard to give that team the point. */
    val tapEnabled: Boolean = true,
    val tapUndo: TapUndo = TapUndo.DOUBLE_TAP,
    /** PadelPop: listen for voice commands while a match is on. */
    val voiceEnabled: Boolean = true,
    /** PadelPop: the scoreboard theme. Applies straight away, also mid-match. */
    val scoreTheme: ScoreTheme = ScoreTheme.MIDNIGHT,
    /** PadelPop: switch between Sunlight and Midnight with the light sensor. */
    val scoreThemeAuto: Boolean = false,
) {
    val names get() = TeamNames(usName.ifBlank { "Team A" }, themName.ifBlank { "Team B" })
    val voiceLang: Lang get() = voiceLanguage ?: language
    val listenLang: Lang get() = listenLanguage ?: language
    val calls get() = CallSettings(
        names, scoreOrder, announceChangeEnds, if (shortCalls) shortServeCall else announceServer, voiceLang, short = shortCalls,
    )
    val wakeWords get() = extraWakeWords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    fun matchConfig() = MatchConfig(
        setsToWin = setsToWin, deuceRule = deuceRule, finalSetMatchTiebreak = finalSetMatchTiebreak, firstServer = firstServer,
    )

    /** Speech recognizer language tag: the explicit setting, else the listening language. */
    fun recognizerTag(deviceTag: String): String = recognitionLanguage.ifBlank {
        val want = listenLang.code
        if (deviceTag.lowercase().startsWith(want)) deviceTag else if (listenLang == Lang.ES) "es-ES" else "en-US"
    }
}

class SettingsRepo(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("umpire_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val value: AppSettings get() = _flow.value

    private fun load(): AppSettings = prefs.getString("settings", null)
        ?.let { raw ->
            runCatching { json.decodeFromString(AppSettings.serializer(), raw) }.getOrNull()?.let { s ->
                // Settings saved before the studio voices: an untouched 200% default would push the new,
                // already loud clips into the limiter, so it moves to the new default once.
                if (BuildConfig.V3 && "\"hdVoice\"" !in raw && s.umpireLoudness == 200) s.copy(umpireLoudness = 150) else s
            }
        }
        ?: AppSettings()

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_flow.value)
        prefs.edit().putString("settings", json.encodeToString(AppSettings.serializer(), n)).apply()
        _flow.value = n
    }

    /** The player's own Anthropic API key. Kept apart from the other settings and never written anywhere else. */
    var aiKey: String
        get() = secret.getString("ai_key", "").orEmpty()
        set(v) { secret.edit().putString("ai_key", v.trim()).apply() }
    private val secret = ctx.getSharedPreferences("umpire_secret", Context.MODE_PRIVATE)

    /** Monotonic notification id so every score alert is a brand-new notification. */
    fun nextNotificationId(): Int {
        val id = prefs.getInt("next_alert_id", 1000) + 1
        prefs.edit().putInt("next_alert_id", if (id > 900_000) 1000 else id).apply()
        return id
    }
}
