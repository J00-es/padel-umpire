package app.padelumpire

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.pop.PopFreeze
import app.padelumpire.ui.v3.V3Motion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * PadelPop (runs with testV3DebugUnitTest): walks every screen on an 844 x 390 landscape phone, as in the design,
 * and the scoreboard, panel and controls held upright. Saves screenshots to build/screens/pop_*.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w844dp-h390dp-xhdpi")
class V3ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    init {
        V3Motion.enabled = false
        PopFreeze.at = 2.6f // the studio card, frenchies mid-hop
    }

    @After fun unfreeze() { PopFreeze.at = null }

    private val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun action(label: String) = SemanticsMatcher("has the $label action") {
        it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == label
    }

    private fun press(label: String) {
        rule.onNode(action(label)).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun click(text: String, substring: Boolean = false) {
        rule.onAllNodesWithText(text, substring = substring).onFirst().performClick()
        rule.waitForIdle()
    }

    /** A real touch on a half. In double-tap mode a single tap lands once the double-tap window has passed. */
    private fun tapPad(tag: String) {
        // Robolectric's clock stands still unless moved, and the halves ignore a second tap within 350 ms.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600))
        rule.onNodeWithTag(tag).performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun setUp() {
        rule.activity.app.settings.update {
            it.copy(voiceEnabled = false, lineup = Lineup(usLeft = "Lily", usRight = "Kim", themLeft = "Dani", themRight = "Ana"))
        }
    }

    @Test fun everyScreenLandscape() {
        assertTrue("this test must run in the v3 flavor", BuildConfig.V3)
        val act = rule.activity
        val ctrl = act.app.controller
        setUp()

        // 1. Intro: the studio card, then (a tap skips it) the logo with the ball on the P.
        rule.onNodeWithContentDescription("Los Dos Patatas Studios presents", substring = true, useUnmergedTree = true).assertExists()
        shot("pop_01_intro_studio")
        press("Start")
        shot("pop_02_intro_logo")
        press("Start")

        // 2. Home.
        rule.onNodeWithText("PLAY MATCH").assertExists()
        shot("pop_03_home")

        // 3. Add players.
        click("PLAY MATCH")
        rule.onNodeWithText("START").assertExists()
        shot("pop_04_add_players")

        // 4. VS: the wide shot (held at 2 s), then the head-to-head close-up.
        PopFreeze.at = 2.0f
        click("START")
        shot("pop_05_vs_wide")
        back()
        PopFreeze.at = null
        click("START")
        shot("pop_06_vs_closeup")

        // 5. Scoreboard: tap to score; a double tap (the default) undoes.
        press("Play")
        assertEquals("Lily", ctrl.record.lineup.usLeft)
        rule.runOnUiThread { repeat(4) { ctrl.tap(Team.US) }; repeat(2) { ctrl.tap(Team.THEM) } }
        tapPad("tapA")
        assertEquals("15–30", ScoreText.points(ctrl.state))
        rule.onNodeWithTag("tapB").performTouchInput { doubleClick() }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        assertEquals("a double tap undoes the last point", "0–30", ScoreText.points(ctrl.state))
        tapPad("tapA")
        assertEquals("15–30", ScoreText.points(ctrl.state))
        rule.onNodeWithText("SERVING · ", substring = true).assertExists()
        shot("pop_07_scoreboard")

        // The panel: only Quit game, Settings and hide.
        rule.onNodeWithText("QUIT GAME").assertDoesNotExist()
        press("Show controls")
        rule.onNodeWithText("QUIT GAME").assertExists()
        rule.onNodeWithText("UNDO").assertDoesNotExist()
        rule.onNodeWithText("MENU").assertDoesNotExist()
        shot("pop_08_panel")
        click("QUIT GAME")
        rule.onNodeWithText("QUIT GAME?").assertExists()
        shot("pop_09_quit_confirm")
        click("KEEP PLAYING")
        rule.onNodeWithText("QUIT GAME?").assertDoesNotExist()

        // 6. In-game settings.
        click("SETTINGS", substring = true)
        rule.onNodeWithText("RESUME MATCH").assertExists()
        shot("pop_10_settings")

        // 7. Announcer picker.
        click("ANNOUNCER")
        click("ARENA")
        assertEquals(VoiceChoice.ARENA, act.app.settings.value.voice)
        shot("pop_11_announcer")
        back()

        // 8. Controls.
        click("CONTROLS")
        rule.onNodeWithText("TAP SCREEN").assertExists()
        click("Long press")
        assertEquals(TapUndo.LONG_PRESS, act.app.settings.value.tapUndo)
        shot("pop_12_controls")
        click("Double tap")
        back()

        // Match rules: the old menu items live here now.
        click("MATCH RULES")
        rule.onNodeWithText("SWITCH SERVER").assertExists()
        shot("pop_13_match_rules")
        back()

        // Resume, then quit for real: saved as unfinished, back to Home.
        click("RESUME MATCH")
        press("Show controls")
        click("QUIT GAME")
        click("YES, QUIT")
        rule.onNodeWithText("PLAY MATCH").assertExists()
        val saved = act.app.store.history().first { it.rallies.isNotEmpty() }
        assertTrue("the quit match is saved as unfinished", saved.quit)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun portraitScoreboardAndControls() {
        PopFreeze.at = null
        val ctrl = rule.activity.app.controller
        setUp()
        press("Start") // skips the studio card
        press("Start")
        shot("pop_14_home_portrait")
        click("QUICK MATCH")
        rule.runOnUiThread {
            ctrl.setLineup(Lineup(usLeft = "Lily", usRight = "Kim", themLeft = "Dani", themRight = "Ana"))
            repeat(5) { ctrl.tap(Team.US) }; ctrl.tap(Team.THEM)
        }
        rule.waitForIdle()
        shot("pop_15_scoreboard_portrait")
        press("Show controls")
        shot("pop_16_panel_portrait")
        click("SETTINGS", substring = true)
        click("CONTROLS")
        shot("pop_17_controls_portrait")
    }
}
