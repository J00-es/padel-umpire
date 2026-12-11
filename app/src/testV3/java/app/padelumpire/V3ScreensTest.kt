package app.padelumpire

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.v3.V3Motion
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
 * V3 only (runs with testV3DebugUnitTest): the esports scoreboard in portrait and landscape,
 * the hidden control bar, the player card and Your matches. Saves screenshots to build/screens/v3_*.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class V3ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    init { V3Motion.enabled = false }

    private val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val showControls = SemanticsMatcher("has the Show controls action") {
        it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "Show controls"
    }

    private fun openMenuItem(item: String) {
        rule.onNode(showControls).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("MENU").performClick()
        rule.onNodeWithText(item).performClick()
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun setUpMatch() {
        val ctrl = rule.activity.app.controller
        rule.runOnUiThread {
            ctrl.resetMatch()
            ctrl.setLineup(Lineup(usLeft = "Lily", usRight = "Marta", themLeft = "Jun", themRight = "Pablo"))
            repeat(4) { ctrl.tap(Team.US) }       // 1-0 in games
            repeat(2) { ctrl.tap(Team.THEM) }
            ctrl.tap(Team.US)                     // 15-30
        }
        rule.waitForIdle()
    }

    @Test fun scoreboardPlayerCardAndMatches() {
        assertTrue("this test must run in the v3 flavor", BuildConfig.V3)
        val ctrl = rule.activity.app.controller
        setUpMatch()
        assertEquals("15–30", ScoreText.points(ctrl.state))

        // The whole Team A panel is the point button.
        rule.onNodeWithTag("tapA").performClick()
        rule.waitForIdle()
        assertEquals("30–30", ScoreText.points(ctrl.state))
        shot("v3_1_scoreboard_portrait")

        // Controls are hidden until you swipe up from the bottom edge.
        rule.onNodeWithText("UNDO").assertDoesNotExist()
        rule.onNode(showControls).performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("UNDO").assertExists()
        shot("v3_2_controls")
        rule.onNodeWithText("UNDO").performClick()
        rule.waitForIdle()
        assertEquals("15–30", ScoreText.points(ctrl.state))

        rule.onNodeWithText("MENU").performClick()
        rule.onNodeWithText("Your player card").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("PLAYER CARD").assertExists()
        shot("v3_3_player_card")
        back()

        // Finish a one-set match so Your matches shows a WIN card next to a live one.
        rule.runOnUiThread {
            ctrl.setSetsToWin(1)
            repeat(24) { ctrl.tap(Team.US) }
        }
        rule.waitForIdle()
        assertTrue(ctrl.state.isOver)
        rule.runOnUiThread { ctrl.newMatch(); repeat(3) { ctrl.tap(Team.THEM) } }
        rule.waitForIdle()
        openMenuItem("Your matches")
        rule.onNodeWithText("YOUR MATCHES").assertExists()
        shot("v3_4_matches")
        back()
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun landscapeScoreboard() {
        setUpMatch()
        rule.onNodeWithTag("tapB").performClick()
        rule.waitForIdle()
        assertEquals("15–40", ScoreText.points(rule.activity.app.controller.state))
        shot("v3_5_scoreboard_landscape")
    }
}
