package app.padelumpire

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.padelumpire.audio.Speaker
import app.padelumpire.engine.Announcement
import app.padelumpire.engine.MatchStore
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Team
import app.padelumpire.engine.Command
import app.padelumpire.engine.Lang
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.TeamNames
import app.padelumpire.ai.AiHelper
import app.padelumpire.ai.AiResult
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

class FakeSpeaker : Speaker {
    override val speaking = MutableStateFlow(false)
    val said = mutableListOf<String>()
    override fun say(a: Announcement) { said += a.text }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppBehaviourTest {
    private lateinit var ctx: Application
    private lateinit var nm: NotificationManager
    private lateinit var settings: SettingsRepo
    private lateinit var dir: File
    private var now = 1_700_000_000_000L
    private val speaker = FakeSpeaker()

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        settings = SettingsRepo(ctx)
        dir = File(ctx.filesDir, "matches-test").apply { deleteRecursively() }
    }

    private fun controller(): MatchController {
        val notifier = ScoreNotifier(ctx, settings)
        return MatchController(MatchStore(dir), settings, speaker, notifier) { now }
    }

    private fun texts() = shadowOf(nm).allNotifications.map { it.extras.getString("android.text") }
    private fun titles() = shadowOf(nm).allNotifications.map { it.extras.getString("android.title") }

    @Test fun scoreChannelIsHighImportance() {
        ScoreNotifier(ctx, settings)
        val ch = nm.getNotificationChannel(ScoreNotifier.CH_SCORE)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, ch.importance)
    }

    @Test fun consecutivePointsPostDistinctNotifications() {
        settings.update { it.copy(alertsEnabled = true, keepOnlyLatestAlert = false) }
        val c = controller()
        val ids = mutableListOf<Int?>()
        for (t in listOf(Team.US, Team.US, Team.THEM)) { c.tap(t); now += 20_000; ids += c.lastAlertId }
        assertEquals(3, ids.toSet().size) // three different notification ids
        val shown = texts()
        assertTrue(shown.containsAll(listOf(
            "15–0 points · 0–0 games · 0–0 sets",
            "30–0 points · 0–0 games · 0–0 sets",
            "30–15 points · 0–0 games · 0–0 sets",
        )))
        assertEquals(3, shown.size)
    }

    @Test fun keepOnlyLatestStillUsesNewIdEachTime() {
        settings.update { it.copy(alertsEnabled = true, keepOnlyLatestAlert = true) }
        val c = controller()
        c.tap(Team.US); val a = c.lastAlertId
        c.tap(Team.US); val b = c.lastAlertId
        assertNotEquals(a, b)
        assertEquals(listOf("30–0 points · 0–0 games · 0–0 sets"), texts())
    }

    @Test fun readingScoreDoesNotAlert() {
        settings.update { it.copy(alertsEnabled = true, keepOnlyLatestAlert = false) }
        val c = controller()
        c.tap(Team.US)
        val before = shadowOf(nm).allNotifications.size
        c.readScore()
        c.onSpeech(listOf("cucu what's the score"), 77)
        now += 10_000
        c.onSpeech(listOf("cucu who serves"), 78)
        now += 10_000
        c.onSpeech(listOf("cucu what set is it"), 79)
        assertEquals(before, shadowOf(nm).allNotifications.size)
        assertEquals(listOf("Fifteen, love. New set. First set.", "Team A to serve.", "First set."), speaker.said.takeLast(3))
    }

    @Test fun undoResetNewMatchAndMatchEndAllAlert() {
        settings.update { it.copy(alertsEnabled = true, keepOnlyLatestAlert = false, setsToWin = 1) }
        val c = controller()
        c.newMatch()
        repeat(23) { c.tap(Team.US) }
        c.undo()
        c.tap(Team.US); c.tap(Team.US)
        val t = titles()
        assertEquals("New match", t.first())
        assertTrue(t.contains("Undo"))
        assertTrue(t.contains("Game Team A"))
        assertEquals("Match Team A", t.last())
        assertEquals("Final · 6–0 · 1–0 sets", texts().last())
        c.resetMatch()
        assertEquals("Match reset", titles().last())
    }

    @Test fun alertsOffPostsNothing() {
        settings.update { it.copy(alertsEnabled = false) }
        val c = controller()
        c.tap(Team.US); c.undo()
        assertEquals(0, shadowOf(nm).allNotifications.size)
    }

    @Test fun duplicateVoiceResultsCountOnceAndChatterNeverScores() {
        settings.update { it.copy(needWakeWord = true) }
        val c = controller()
        assertEquals(MatchController.VoiceOutcome.POINT, c.onSpeech(listOf("Cucu, our point"), 1))
        assertEquals(MatchController.VoiceOutcome.DUPLICATE, c.onSpeech(listOf("Cucu, our point"), 1))
        now += 400
        assertEquals(MatchController.VoiceOutcome.DUPLICATE, c.onSpeech(listOf("cuckoo our point"), 2))
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("we lost the last one, sorry"), 3))
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("our point"), 31))
        assertEquals("15–0", ScoreText.points(c.state))
        now += 30_000
        c.onSpeech(listOf("cucu their point net"), 4)
        assertEquals("15–15", ScoreText.points(c.state))
        assertEquals("net", c.record.rallies.last().reason)
        val kinds = c.record.transcript.map { it.kind.name }
        assertTrue(kinds.contains("SPEECH"))
        assertTrue(kinds.contains("IGNORED"))
    }

    @Test fun scoreAndUndoHistorySurviveRestartAcrossSetBoundary() {
        val c1 = controller()
        c1.newMatch()
        repeat(6 * 4) { c1.tap(Team.US) } // wins set 1, 6-0
        c1.tap(Team.THEM)
        val saved = c1.state
        // Simulated app restart: brand-new controller reading the same folder.
        val c2 = controller()
        assertEquals(saved, c2.state)
        c2.undo(); c2.undo() // removes THEM point, then the set-winning point
        assertEquals(0, c2.state.setsUs)
        assertEquals(5, c2.state.gamesUs)
        assertEquals("40–0", ScoreText.points(c2.state))
        val c3 = controller()
        assertEquals(c2.state, c3.state)
    }

    @Test fun plainTeamCommandsScoreWithoutCucuByDefault() {
        val c = controller()
        assertEquals(MatchController.VoiceOutcome.POINT, c.onSpeech(listOf("Team A scored"), 1))
        now += 5_000
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("we lost the last one, sorry"), 2))
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("thirty fifteen"), 3))
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("we won"), 4))
        assertEquals(MatchController.VoiceOutcome.POINT, c.onSpeech(listOf("point team B"), 5))
        assertEquals("15–15", ScoreText.points(c.state))
    }

    @Test fun wakeWordAloneThenCommand() {
        settings.update { it.copy(needWakeWord = true) }
        val c = controller()
        assertEquals(MatchController.VoiceOutcome.WAKE, c.onSpeech(listOf("Cucu"), 1))
        assertEquals("Listening.", speaker.said.last())
        now += 3_000
        assertEquals(MatchController.VoiceOutcome.POINT, c.onSpeech(listOf("we scored"), 2))
        assertEquals("15–0", ScoreText.points(c.state))
        now += 30_000 // the armed window has passed: plain talk again
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("we scored"), 3))
        assertEquals("15–0", ScoreText.points(c.state))
    }

    @Test fun spokenScoresMoveExactlyOnePointOrNone() {
        settings.update { it.copy(alertsEnabled = true, keepOnlyLatestAlert = false) }
        val c = controller()
        var sid = 0L
        fun say(t: String): MatchController.VoiceOutcome { now += 20_000; return c.onSpeech(listOf(t), ++sid) }
        assertEquals(MatchController.VoiceOutcome.POINT, say("cucu fifteen love"))
        assertEquals(MatchController.VoiceOutcome.POINT, say("cucu 30"))
        assertEquals(MatchController.VoiceOutcome.POINT, say("cucu thirty fifteen"))
        assertEquals("30–15", ScoreText.points(c.state))
        assertEquals(MatchController.VoiceOutcome.NOT_UNDERSTOOD, say("cucu 50"))
        assertTrue(speaker.said.last().startsWith("That doesn't match the score. Thirty, fifteen."))
        assertEquals(MatchController.VoiceOutcome.NOT_UNDERSTOOD, say("cucu game"))
        assertEquals(MatchController.VoiceOutcome.ANSWER, say("cucu thirty fifteen")) // already the score: just read back
        assertEquals("30–15", ScoreText.points(c.state))
        assertEquals(3, shadowOf(nm).allNotifications.size) // only the three real points alerted
        say("cucu forty fifteen"); say("cucu game")
        assertEquals("0–0", ScoreText.points(c.state)); assertEquals(1, c.state.gamesUs)
        assertEquals("Game, Team A. Team A leads one game to love. Change ends. Team B to serve.", speaker.said.last())
        say("cucu love fifteen") // Team B serves now, so its score comes first: Team A won the point
        assertEquals("15–0", ScoreText.points(c.state))
        assertEquals("Love, fifteen.", speaker.said.last())
        say("cucu deuce") // not reachable in one rally
        assertEquals("15–0", ScoreText.points(c.state))
        say("cucu undo")
        assertEquals("0–0", ScoreText.points(c.state))
    }

    @Test fun serverRulesQuietAndNewMatchByVoice() {
        val c = controller()
        var sid = 100L
        var stopped = 0
        c.onStopListening = { stopped++ }
        fun say(t: String): MatchController.VoiceOutcome { now += 20_000; return c.onSpeech(listOf(t), ++sid) }
        say("cucu team B serves")
        assertEquals(Team.THEM, c.state.server); assertEquals("Team B to serve.", speaker.said.last())
        say("cucu our point")
        assertEquals("Love, fifteen.", speaker.said.last())
        say("cucu switch server")
        assertEquals(Team.US, c.state.server); assertEquals("15–0", ScoreText.points(c.state))
        say("cucu ace"); say("cucu double fault")
        assertEquals("30–15", ScoreText.points(c.state)); assertEquals("double fault", c.record.rallies.last().reason)
        say("cucu quiet")
        val n = speaker.said.size
        say("cucu our point")
        assertEquals(n, speaker.said.size); assertEquals("40–15", ScoreText.points(c.state))
        say("cucu call every point")
        say("cucu their point"); say("cucu their point")
        assertEquals("Deuce.", speaker.said.last())
        say("cucu golden point rules")
        assertTrue(c.state.isGoldenPoint); assertEquals("Golden point scoring. Deuce. Golden point. New set. First set.", speaker.said.last())
        say("cucu new match")
        assertEquals("Start a new match? Say cucu, confirm.", speaker.said.last())
        assertEquals(6, c.record.rallies.size)
        say("cucu confirm")
        assertEquals(0, c.record.rallies.size)
        assertEquals("New match. Love all. Golden point scoring. Team A to serve.", speaker.said.last())
        say("cucu let"); assertEquals("Let. Replay the point.", speaker.said.last())
        say("cucu stats"); assertEquals("Points won. Team A, 0. Team B, 0.", speaker.said.last())
        say("cucu stop listening")
        assertEquals(1, stopped)
        assertEquals(MatchController.VoiceOutcome.NOT_UNDERSTOOD, say("cucu purple monkey"))
        assertEquals("Sorry, say that again.", speaker.said.last())
    }

    @Test fun spanishMatchByVoice() {
        settings.update { it.copy(language = app.padelumpire.engine.Lang.ES, alertsEnabled = true, keepOnlyLatestAlert = false) }
        val c = controller()
        c.settingsChanged()
        var sid = 200L
        fun say(t: String): MatchController.VoiceOutcome { now += 20_000; return c.onSpeech(listOf(t), ++sid) }
        say("Cucu, punto nuestro")
        assertEquals("Quince, nada.", speaker.said.last())
        say("cucu punto suyo"); say("cucu treinta quince"); say("cucu ganamos")
        assertEquals("Cuarenta, quince.", speaker.said.last())
        say("cucu juego")
        assertEquals("Juego para el Equipo A. Gana el Equipo A un juego a cero. Cambio de lado. Saca el Equipo B.", speaker.said.last())
        say("cucu ¿quién saca?"); assertEquals("Saca el Equipo B.", speaker.said.last())
        say("cucu marcador"); assertEquals("Cero iguales. Gana el Equipo A un juego a cero. Primer set.", speaker.said.last())
        say("cucu deshacer"); assertTrue(speaker.said.last().startsWith("Corrección. Cuarenta, quince."))
        assertEquals("Deshacer", titles().last())
        assertEquals("40–15 puntos · 0–0 juegos · 0–0 sets", texts().last())
    }

    private class FakeAi(var answer: AiResult) : AiHelper {
        val asked = mutableListOf<String>()
        override fun interpret(words: String, state: MatchState, names: TeamNames, voice: Lang, listen: Lang, done: (AiResult) -> Unit) {
            asked += words; done(answer)
        }
    }

    @Test fun startWithTeamBAndSeparateLanguagesByVoice() {
        val c = controller()
        var sid = 300L
        fun say(t: String): MatchController.VoiceOutcome { now += 20_000; return c.onSpeech(listOf(t), ++sid) }
        say("cucu change serve to start with team B")
        assertEquals(Team.THEM, c.state.server)
        assertEquals(Team.THEM, settings.value.firstServer)
        assertEquals("Team B to serve.", speaker.said.last())
        say("gamja I'll speak English but say the scores in Spanish")
        assertEquals(Lang.ES, settings.value.voiceLang)
        assertEquals(Lang.EN, settings.value.listenLang)
        assertEquals(Lang.EN, settings.value.language) // the screens stay as they were
        assertEquals("en-US", settings.value.recognizerTag("en-US"))
        // English commands, Spanish calls.
        say("guma our point")
        assertTrue(speaker.said.last(), speaker.said.last().contains("quince", ignoreCase = true))
        say("쿠쿠 their point"); assertTrue(speaker.said.last(), speaker.said.last().contains("iguales"))
    }

    @Test fun aiHelperReadsFreeWordingOnlyWhenTurnedOn() {
        val fake = FakeAi(AiResult.Ok(listOf(Command.SetFirstServer(Team.THEM), Command.SetLanguage(Lang.ES, null))))
        val c = MatchController(MatchStore(dir), settings, speaker, ScoreNotifier(ctx, settings), ai = fake, clock = { now })
        var sid = 400L
        fun say(t: String): MatchController.VoiceOutcome { now += 20_000; return c.onSpeech(listOf(t), ++sid) }
        // Off by default: no call, the umpire asks again.
        assertEquals(MatchController.VoiceOutcome.NOT_UNDERSTOOD, say("cucu let team bee open the match and talk in castilian"))
        assertTrue(fake.asked.isEmpty())
        settings.update { it.copy(aiEnabled = true) }; settings.aiKey = "test-key"
        assertEquals(MatchController.VoiceOutcome.ASKING_AI, say("cucu let team bee open the match and talk in castilian"))
        assertEquals(listOf("let team bee open the match and talk in castilian"), fake.asked)
        assertEquals(Team.THEM, c.state.server)
        assertEquals(Lang.ES, settings.value.voiceLang)
        assertEquals("Saca el Equipo B.", speaker.said.last())
        // Ordinary talk never reaches the AI, and a "none" answer changes nothing.
        say("what a great rally that was")
        assertEquals(1, fake.asked.size)
        fake.answer = AiResult.Ok(emptyList())
        val rallies = c.record.rallies.size
        say("cucu the weather is lovely")
        assertEquals(rallies, c.record.rallies.size)
        assertEquals("Perdón, repite.", speaker.said.last())
        // A failure is logged and the umpire asks again; the score is untouched.
        fake.answer = AiResult.Failed("no connection"); now += 10_000
        say("cucu something odd")
        assertEquals(rallies, c.record.rallies.size)
        assertTrue(c.record.transcript.any { it.note == "AI helper: no connection" })
    }

    @Test fun claudeRequestIsSmallAndStructured() {
        val helper = app.padelumpire.ai.ClaudeAiHelper({ "" }, { "" })
        val p = helper.params("start with team b", app.padelumpire.engine.AiProtocol.DEFAULT_MODEL)
        assertEquals("claude-haiku-5-5", p.model().asString())
        val dump = p.toString()
        assertTrue(dump, dump.contains("set_first_server") && dump.contains("start with team b"))
        var got: AiResult? = null
        helper.interpret("x", app.padelumpire.engine.MatchState(app.padelumpire.engine.MatchConfig()), TeamNames(), Lang.EN, Lang.EN) { got = it }
        assertEquals(AiResult.Failed("no API key"), got)
    }

    @Test fun djiReceiverIsFoundAsTheMic() {
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        @Suppress("UNUSED_PARAMETER")
        fun dev(type: Int, name: String) = org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder().setType(type).build()
        val shadow = shadowOf(am)
        shadow.setInputDevices(listOf(dev(android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC, "phone")))
        assertEquals(null, app.padelumpire.audio.ExternalMic.find(am))
        shadow.setInputDevices(listOf(
            dev(android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC, "phone"),
            dev(android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, "headset"),
            dev(android.media.AudioDeviceInfo.TYPE_USB_DEVICE, "DJI MIC"),
        ))
        val found = app.padelumpire.audio.ExternalMic.find(am)!!
        assertEquals(android.media.AudioDeviceInfo.TYPE_USB_DEVICE, found.type)
        assertTrue(app.padelumpire.audio.ExternalMic.label(found).endsWith("(USB)"))
        assertTrue(settings.value.useExternalMic)
    }
}
