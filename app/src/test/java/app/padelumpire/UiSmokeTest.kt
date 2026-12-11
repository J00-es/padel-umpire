package app.padelumpire

import android.graphics.Bitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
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
        rule.onNodeWithText("+ TEAM A").performClick()
        rule.onNodeWithText("+ TEAM A").performClick()
        rule.onNodeWithText("+ TEAM B").performClick()
        rule.waitForIdle()
        assertEquals("30–15", ScoreText.points(rule.activity.app.controller.state))
        rule.onNodeWithText("30").assertExists()
        rule.onNodeWithText("“Thirty, fifteen.”").assertExists()
        shot("1_scoreboard")

        rule.onNodeWithText("Menu").performClick()
        rule.onNodeWithText("Settings, language & announcer").performClick()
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

    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun landscapeShowsGiantScoreboard() {
        val c = rule.activity.app.controller
        rule.runOnUiThread { c.newMatch(); repeat(4) { c.tap(app.padelumpire.engine.Team.US) }; repeat(3) { c.tap(app.padelumpire.engine.Team.THEM) }; c.tap(app.padelumpire.engine.Team.US) }
        rule.waitForIdle()
        rule.onNodeWithTag("serving", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("GAMES").assertExists()
        rule.onNodeWithText("40").assertExists()
        rule.onNodeWithText("15").assertExists()
        shot("6_landscape")
        rule.onNodeWithText("+ Team B").performClick()
        rule.waitForIdle()
        assertEquals(1, c.state.gamesThem)
    }

    @Test fun spanishScreens() {
        rule.runOnUiThread {
            rule.activity.app.settings.update { it.copy(language = app.padelumpire.engine.Lang.ES) }
            rule.activity.app.controller.newMatch()
            rule.activity.app.controller.tap(app.padelumpire.engine.Team.US)
        }
        rule.waitForIdle()
        rule.onNodeWithText("+ EQUIPO A").assertExists()
        rule.onNodeWithText("“Quince, nada.”").assertExists()
        shot("7_spanish")
        rule.onNodeWithText("Menú").performClick()
        rule.onNodeWithText("Comandos de voz y cómo se puntúa").performClick()
        rule.onNodeWithText("Dilo sin más").assertExists()
        shot("8_comandos")
    }
}
