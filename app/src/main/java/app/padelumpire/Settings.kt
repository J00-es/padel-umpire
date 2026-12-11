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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class VoiceChoice(private val en: String, private val es: String, private val folderEn: String?, private val folderEs: String?) {
    GEORGE("George · British male (Kokoro)", "Álex · voz masculina (Kokoro)", "george", "alex"),
    EMMA("Emma · British female (Kokoro)", "Dora · voz femenina (Kokoro)", "emma", "dora"),
    MY_VOICE("My voice (clips you record)", "Mi voz (clips que grabas)", null, null),
    SYSTEM("Phone's system voice", "Voz del sistema del teléfono", null, null);

    fun label(lang: Lang) = lang.t(en, es)
    fun folder(lang: Lang): String? = if (lang == Lang.ES) folderEs else folderEn
}

@Serializable
data class AppSettings(
    val language: Lang = Lang.EN,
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
    val transcribeConversation: Boolean = true,
    val duplicateWindowMs: Long = 2500,
    val recognitionLanguage: String = "",
    /** Commands must start with "cucu". */
    val requireWakeWord: Boolean = true,
    /** Extra spellings of the wake word, comma separated. */
    val extraWakeWords: String = "",
    val liveScoreboard: Boolean = false,
    val googleWebClientId: String = "",
    val players: List<Player> = emptyList(),
) {
    val names get() = TeamNames(usName.ifBlank { "Team A" }, themName.ifBlank { "Team B" })
    val calls get() = CallSettings(names, scoreOrder, announceChangeEnds, announceServer, language)
    val wakeWords get() = extraWakeWords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    fun matchConfig() = MatchConfig(
        setsToWin = setsToWin, deuceRule = deuceRule, finalSetMatchTiebreak = finalSetMatchTiebreak, firstServer = firstServer,
    )

    /** Speech recognizer language tag: the explicit setting, else the app language. */
    fun recognizerTag(deviceTag: String): String = recognitionLanguage.ifBlank {
        val want = language.code
        if (deviceTag.lowercase().startsWith(want)) deviceTag else if (language == Lang.ES) "es-ES" else "en-US"
    }
}

class SettingsRepo(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("umpire_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val value: AppSettings get() = _flow.value

    private fun load(): AppSettings = prefs.getString("settings", null)
        ?.let { runCatching { json.decodeFromString(AppSettings.serializer(), it) }.getOrNull() }
        ?: AppSettings()

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_flow.value)
        prefs.edit().putString("settings", json.encodeToString(AppSettings.serializer(), n)).apply()
        _flow.value = n
    }

    /** Monotonic notification id so every score alert is a brand-new notification. */
    fun nextNotificationId(): Int {
        val id = prefs.getInt("next_alert_id", 1000) + 1
        prefs.edit().putInt("next_alert_id", if (id > 900_000) 1000 else id).apply()
        return id
    }
}
