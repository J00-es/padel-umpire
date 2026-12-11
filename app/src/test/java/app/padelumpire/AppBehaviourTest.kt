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
        c.onSpeech(listOf("what's the score"), 77)
        assertEquals(before, shadowOf(nm).allNotifications.size)
        assertTrue(speaker.said.last().startsWith("Fifteen, love."))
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
        assertTrue(t.contains("Game Us"))
        assertEquals("Match Us", t.last())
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
        val c = controller()
        assertEquals(MatchController.VoiceOutcome.POINT, c.onSpeech(listOf("Win"), 1))
        assertEquals(MatchController.VoiceOutcome.DUPLICATE, c.onSpeech(listOf("Win"), 1))
        now += 400
        assertEquals(MatchController.VoiceOutcome.DUPLICATE, c.onSpeech(listOf("win"), 2))
        assertEquals(MatchController.VoiceOutcome.CONVERSATION, c.onSpeech(listOf("we lost the last one, sorry"), 3))
        assertEquals("15–0", ScoreText.points(c.state))
        now += 30_000
        c.onSpeech(listOf("lose net"), 4)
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
}
