package app.padelumpire

import android.content.Context
import app.padelumpire.engine.CallOrder
import app.padelumpire.engine.CallSettings
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.MatchConfig
import app.padelumpire.engine.Player
import app.padelumpire.engine.Team
import app.padelumpire.engine.TeamNames
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class VoiceChoice(val label: String, val folder: String?) {
    GEORGE("George · British male (Kokoro)", "george"),
    EMMA("Emma · British female (Kokoro)", "emma"),
    MY_VOICE("My voice (clips you record)", null),
    SYSTEM("Phone's system voice", null),
}

@Serializable
data class AppSettings(
    val usName: String = "Us",
    val themName: String = "Them",
    val deuceRule: DeuceRule = DeuceRule.ADVANTAGE,
    val setsToWin: Int = 2,
    val finalSetMatchTiebreak: Boolean = false,
    val firstServer: Team = Team.US,
    val callOrder: CallOrder = CallOrder.OURS_FIRST,
    val announceChangeEnds: Boolean = true,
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
    val liveScoreboard: Boolean = false,
    val googleWebClientId: String = "",
    val players: List<Player> = emptyList(),
) {
    val names get() = TeamNames(usName.ifBlank { "Us" }, themName.ifBlank { "Them" })
    val calls get() = CallSettings(names, callOrder, announceChangeEnds)
    fun matchConfig() = MatchConfig(
        setsToWin = setsToWin, deuceRule = deuceRule, finalSetMatchTiebreak = finalSetMatchTiebreak, firstServer = firstServer,
    )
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
