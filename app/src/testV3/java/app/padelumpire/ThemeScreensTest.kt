package app.padelumpire

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.pop.PopFreeze
import app.padelumpire.ui.v3.LightAuto
import app.padelumpire.ui.v3.V3Motion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The readable scoreboard in all four themes, landscape and portrait: each team serving from each side, and an AD
 * score. Saves build/screens/theme_<theme>_<orientation>_<case>.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w844dp-h390dp-xhdpi")
class ThemeScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    init {
        V3Motion.enabled = false
        PopFreeze.at = 2.6f
    }

    @After fun clear() { PopFreeze.at = null }

    private val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(label: String) {
        rule.onNode(SemanticsMatcher("has the $label action") {
            it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == label
        }).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun serveFrom(side: Side) =
        rule.onNodeWithContentDescription("Serve from the " + side.name.lowercase(), useUnmergedTree = true).assertExists()

    private fun walk(orientation: String) {
        val act = rule.activity
        val ctrl = act.app.controller
        act.app.settings.update {
            it.copy(voiceEnabled = false, lineup = Lineup(usLeft = "Lily", usRight = "Kim", themLeft = "Dani", themRight = "Ana"))
        }
        press("Start"); press("Start")
        PopFreeze.at = null
        rule.onAllNodesWithText("QUICK MATCH").onFirst().performClick()
        rule.waitForIdle()

        for (theme in ScoreTheme.entries) {
            rule.runOnUiThread {
                act.app.settings.update { it.copy(scoreTheme = theme, scoreThemeAuto = false) }
                ctrl.setDeuceRule(DeuceRule.ADVANTAGE)
                ctrl.setFirstServer(Team.US)
                ctrl.resetMatch()
            }
            val t = theme.name.lowercase()
            fun at(case: String) = shot("theme_${t}_${orientation}_$case")
            fun play(vararg ts: Team) { rule.runOnUiThread { ts.forEach { ctrl.tap(it) } }; rule.waitForIdle() }

            play(Team.US, Team.THEM)
            assertEquals("15–15", ScoreText.points(ctrl.state))
            serveFrom(Side.RIGHT); at("1_blue_serves_right")

            play(Team.THEM)
            serveFrom(Side.LEFT); at("2_blue_serves_left")

            play(Team.US, Team.US, Team.THEM, Team.US)
            assertEquals("AD–40", ScoreText.points(ctrl.state))
            rule.onNodeWithContentDescription(", AD", substring = true, useUnmergedTree = true).assertExists()
            serveFrom(Side.LEFT); at("3_ad_blue")

            play(Team.US) // Blue holds; Red serves game 2
            play(Team.US, Team.THEM)
            assertEquals(Team.THEM, ctrl.state.server)
            serveFrom(Side.RIGHT); at("4_red_serves_right")

            play(Team.THEM)
            serveFrom(Side.LEFT); at("5_red_serves_left")
        }
        rule.runOnUiThread { act.app.settings.update { it.copy(scoreTheme = ScoreTheme.MIDNIGHT) } }
    }

    @Test fun everyThemeLandscape() = walk("landscape")

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun everyThemePortrait() = walk("portrait")

    @Test fun autoFollowsTheLight() {
        assertEquals(ScoreTheme.SUNLIGHT, LightAuto.want(ScoreTheme.MIDNIGHT, 20_000f))
        assertEquals(ScoreTheme.MIDNIGHT, LightAuto.want(ScoreTheme.SUNLIGHT, 300f))
        // Between the two levels the current theme stays (no flicker at dusk).
        assertEquals(ScoreTheme.SUNLIGHT, LightAuto.want(ScoreTheme.SUNLIGHT, 7_000f))
        assertEquals(ScoreTheme.MIDNIGHT, LightAuto.want(ScoreTheme.MIDNIGHT, 7_000f))
        // No sensor: keep what is saved.
        assertEquals(ScoreTheme.CLASH, LightAuto.want(ScoreTheme.CLASH, null))
    }
}
