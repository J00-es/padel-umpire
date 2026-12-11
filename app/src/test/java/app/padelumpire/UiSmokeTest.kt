package app.padelumpire

import android.graphics.Bitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.graphics.asAndroidBitmap
import app.padelumpire.engine.ScoreText
import app.padelumpire.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class UiSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun launchScoreAndNavigate() {
        rule.onNodeWithText("Start listening").assertExists()
        rule.onNodeWithText("+ US").performClick()
        rule.onNodeWithText("+ US").performClick()
        rule.onNodeWithText("+ THEM").performClick()
        rule.waitForIdle()
        assertEquals("30–15", ScoreText.points(rule.activity.app.controller.state))
        rule.onNodeWithText("30").assertExists()
        rule.onNodeWithText("“Thirty, fifteen.”").assertExists()
        shot("1_scoreboard")

        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Settings & announcer").performClick()
        rule.onNodeWithText("Hear announcer").assertExists()
        shot("2_settings")
        rule.onNodeWithText("‹ Back").performClick()

        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Fitbit alerts").performClick()
        rule.onNodeWithText("Test Fitbit alert").performScrollTo()
        shot("3_fitbit")
        rule.onNodeWithText("‹ Back").performClick()

        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Why we won / lost (this match)").performClick()
        rule.onNodeWithText("The story").assertExists()
        shot("4_analysis")
        rule.onNodeWithText("‹ Back").performClick()

        rule.onNodeWithText("‹ Back").performClick()
        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("New match").performClick()
        rule.onNodeWithText("Classic advantage (default)").assertExists()
        shot("5_new_match")
        rule.onNodeWithText("‹ Back").performClick()

        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals("30–0", ScoreText.points(rule.activity.app.controller.state))
    }
}
