package app.padelumpire

import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.padelumpire.audio.Announcer
import app.padelumpire.engine.Lang
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.MatchConfig
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.share.ShareCard
import app.padelumpire.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ClickerCourtShareTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    init { app.padelumpire.ui.CourtMotion.enabled = false }

    private val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(times: Int, key: Int = KeyEvent.KEYCODE_VOLUME_UP) {
        val a = rule.activity
        repeat(times) {
            val t = SystemClock.uptimeMillis()
            rule.runOnUiThread {
                assertTrue(a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0)))
                assertTrue(a.dispatchKeyEvent(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, key, 0)))
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
        }
        // A real pause before the next pattern: a press within about a second would join this one (a late press).
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
    }

    @Test fun aLatePressJoinsTheClicksBeforeIt() {
        val app = rule.activity.app
        rule.runOnUiThread { app.controller.resetMatch(); app.controller.tap(Team.US) }
        app.clicker.treatAllAsExternal = true
        val a = rule.activity
        fun one() {
            val t = SystemClock.uptimeMillis()
            rule.runOnUiThread {
                a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, 0))
                a.dispatchKeyEvent(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_UP, 0))
            }
        }
        // Three presses meant as undo, but the third arrives late: "two" (point Team B) is decided first...
        one(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))
        one(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        assertEquals("15–15", ScoreText.points(app.controller.state))
        // ...then the late third press joins them: Team B's point is taken back and the undo is done.
        one(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
        assertEquals("0–0", ScoreText.points(app.controller.state))
        app.clicker.treatAllAsExternal = false
    }

    @Test fun clickerScoresUndoesAndLeavesPhoneKeysAlone() {
        val app = rule.activity.app
        rule.runOnUiThread { app.controller.resetMatch() }
        // A key from the phone itself (not a remote) is not taken.
        val t = SystemClock.uptimeMillis()
        assertFalse(app.clicker.onKey(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, 0)))

        app.clicker.treatAllAsExternal = true
        press(1)
        assertEquals("15–0", ScoreText.points(app.controller.state))
        press(2)
        assertEquals("15–15", ScoreText.points(app.controller.state))
        press(3)
        assertEquals("15–0", ScoreText.points(app.controller.state))
        // A remote that sends enter as well as volume up for one press still counts once.
        val t2 = SystemClock.uptimeMillis()
        rule.runOnUiThread {
            app.clicker.onKey(KeyEvent(t2, t2, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, 0))
            app.clicker.onKey(KeyEvent(t2, t2, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0))
            app.clicker.onKey(KeyEvent(t2, t2 + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_UP, 0))
            app.clicker.onKey(KeyEvent(t2, t2 + 55, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0))
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
        assertEquals("30–0", ScoreText.points(app.controller.state))
        app.clicker.treatAllAsExternal = false
    }

    @Test fun courtShowsPlayersAndShareCardRenders() {
        val app = rule.activity.app
        rule.runOnUiThread {
            app.settings.update { it.copy(umpireLoudness = 200) }
            app.controller.resetMatch()
            app.controller.setLineup(Lineup("Lily", "Marta", "Pablo", "Jun"))
            app.controller.tap(Team.US); app.controller.tap(Team.US); app.controller.tap(Team.THEM)
        }
        rule.onNodeWithTag("court").assertExists()
        rule.onNodeWithText("Marta").assertExists()
        rule.onAllNodesWithText("SERVES", substring = false).assertCountEquals(2) // big banner + court chip
        rule.onNodeWithText("MARTA").assertExists()
        rule.onNodeWithText("RECEIVES").assertExists()
        shot("4_court")

        // (The rename dialog has a text field, and Robolectric never idles with a text field in a dialog, so it is not opened here.)

        val live = ShareCard.render(rule.activity, app.controller.record, Lang.EN)
        assertEquals(ShareCard.W, live.width)
        File(dir, "6_share_live.png").outputStream().use { live.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // A finished match, in Spanish.
        rule.runOnUiThread {
            app.controller.setSetsToWin(2)
            repeat(4 * 6) { app.controller.tap(Team.US) }
            repeat(4 * 4) { app.controller.tap(Team.THEM) }
            repeat(4 * 6) { app.controller.tap(Team.THEM) }
            repeat(4 * 6) { app.controller.tap(Team.US) }
        }
        assertTrue(app.controller.state.isOver)
        val done = ShareCard.render(rule.activity, app.controller.record, Lang.ES)
        File(dir, "7_share_final_es.png").outputStream().use { done.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(ShareCard.caption(app.controller.record, Lang.EN).startsWith("Team A won"))

        // The share sheet carries the picture through the file provider.
        val i = ShareCard.intent(rule.activity, app.controller.record, Lang.EN)
        val send = i.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
        assertEquals("image/png", send.type)
        assertTrue(send.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java).toString().startsWith("content://app.padelumpire.share/"))
        shot("8_match_over")

        // One more set reopens it.
        rule.onNodeWithText("One more set").performClick()
        assertFalse(app.controller.state.isOver)
        assertEquals(3, app.controller.record.config.setsToWin)
    }

    @Test fun tappingTheBigScoreAddsAPoint() {
        val c = rule.activity.app.controller
        rule.runOnUiThread { c.resetMatch() }
        rule.onNodeWithTag("tapA").performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        rule.onNodeWithTag("tapB").performClick()
        assertEquals("15–15", ScoreText.points(c.state))
        // A fumbled double tap counts once.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        rule.onNodeWithTag("tapB").performClick()
        rule.onNodeWithTag("tapB").performClick()
        assertEquals("15–30", ScoreText.points(c.state))
    }

    @Test fun volumeAndClickerSettings() {
        assertEquals(0, Announcer.gainMb(100))
        assertEquals(602, Announcer.gainMb(200))
        assertEquals(1204, Announcer.gainMb(400))
        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Settings, language & announcer").performClick()
        rule.onNodeWithText("Score with a Bluetooth clicker").performScrollTo().assertExists()
        rule.onNodeWithText(if (BuildConfig.V3) "Umpire loudness: 150%  (+3 dB)" else "Umpire loudness: 200%  (+6 dB)").performScrollTo().assertExists()
        shot("9_settings_volume_clicker")
        rule.onNodeWithText("‹ Back").performClick()
        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Number of sets").performClick()
        rule.onNodeWithText("Best of 7 (first to 4 sets)").performClick()
        assertEquals(4, rule.activity.app.controller.record.config.setsToWin)
        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Number of sets").performClick()
        rule.onNodeWithText("Open play: keep playing sets until you stop").performClick()
        assertTrue(rule.activity.app.controller.record.config.open)
        rule.runOnUiThread { rule.activity.app.controller.setSetsToWin(2) }
    }

    @Test fun newMatchTakesPlayerNames() {
        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("New match").performClick()
        rule.onNodeWithText("Best of 5 (first to 3 sets)").performScrollTo().assertExists()
        rule.onNodeWithText("Players on court").performScrollTo().assertExists()
        rule.runOnUiThread { rule.activity.app.settings.update { it.copy(lineup = Lineup(usLeft = "Ana", usRight = "Bea", firstServerUs = Side.LEFT)) } }
        shot("10_new_match")
        rule.onNodeWithText("Start match").performScrollTo().performClick()
        rule.waitForIdle()
        if (rule.activity.app.controller.record.lineup.usLeft != "Ana") rule.onNodeWithText("Start new").performClick()
        val c = rule.activity.app.controller
        assertEquals("Ana", c.record.lineup.usLeft)
        assertEquals(Side.LEFT, c.serveView()!!.serverSide)
        assertEquals(MatchConfig().setsToWin, c.record.config.setsToWin)
    }
}
