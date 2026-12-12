package app.padelumpire

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.ScoreTarget
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.SetResult
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.pop.PopFreeze
import app.padelumpire.ui.v3.V3Motion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Courtside fixes: "Who serves first?", the Undo and Edit score buttons, the edit screen and the Court theme.
 * Saves build/screens/fix_*.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class ScoreFixScreensTest {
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
        File(dir, "fix_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(label: String) {
        rule.onNode(SemanticsMatcher("has the $label action") {
            it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == label
        }).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun click(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    private fun start(theme: ScoreTheme = ScoreTheme.MIDNIGHT) {
        rule.activity.app.settings.update {
            it.copy(voiceEnabled = false, scoreTheme = theme, scoreThemeAuto = false, lineup = Lineup())
        }
        press("Start"); press("Start")
        PopFreeze.at = null
        rule.onAllNodesWithText("QUICK MATCH").onFirst().performClick()
        rule.waitForIdle()
    }

    private fun walk(tag: String) {
        val ctrl = rule.activity.app.controller
        start()
        // Before the first point: who serves first?
        assertTrue(ctrl.ui.value.askServe)
        rule.onNodeWithTag("serveFirst").assertExists()
        shot("${tag}_1_who_serves")
        tap("firstB")
        assertEquals(Team.THEM, ctrl.state.server)
        assertFalse(ctrl.ui.value.askServe)
        rule.onNodeWithTag("serveFirst").assertDoesNotExist()

        // The Undo button.
        rule.runOnUiThread { ctrl.tap(Team.US); ctrl.tap(Team.US) }
        rule.waitForIdle()
        shot("${tag}_2_board")
        tap("undo")
        assertEquals("15–0", ScoreText.points(ctrl.state))

        // Edit score: the user's own example, set 1 6-2, set 2 at 5-0, 40-15, Blue serving.
        tap("edit")
        rule.onNodeWithTag("editScore").assertExists()
        shot("${tag}_3_edit_open")
        click("points-A-plus"); click("points-A-plus")
        click("points-B-plus")
        click("addSet")
        click("set0-B-plus"); click("set0-B-plus")
        repeat(5) { click("games-A-plus") }
        // Games changed, so points went back to 0-0: set them again.
        repeat(3) { click("points-A-plus") }; click("points-B-plus")
        click("serveA")
        shot("${tag}_4_edit_filled")
        click("save")
        val s = ctrl.state
        assertEquals(listOf(SetResult(6, 2)), s.completedSets)
        assertEquals(5 to 0, s.gamesUs to s.gamesThem)
        assertEquals("40–15", ScoreText.points(s))
        assertEquals(Team.US, s.server)
        rule.onNodeWithTag("editScore").assertDoesNotExist()
        shot("${tag}_5_after_edit")

        // Undo right after takes the whole edit back.
        tap("undo")
        assertEquals("15–0", ScoreText.points(ctrl.state))
        assertTrue(ctrl.state.completedSets.isEmpty())

        // An unfinished set cannot be saved.
        tap("edit")
        click("addSet"); click("set0-B-plus"); click("set0-B-plus"); click("set0-B-plus"); click("set0-B-plus"); click("set0-B-plus")
        rule.onNodeWithTag("editProblem", useUnmergedTree = true).assertExists()
        shot("${tag}_6_edit_problem")
        click("save")
        rule.onNodeWithTag("editScore").assertExists()
        click("cancel")
        assertEquals("15–0", ScoreText.points(ctrl.state))
    }

    @Test fun portrait() = walk("portrait")

    @Test @Config(qualifiers = "w844dp-h390dp-xhdpi")
    fun landscape() = walk("landscape")

    private fun court(tag: String) {
        val ctrl = rule.activity.app.controller
        start(ScoreTheme.COURT)
        rule.runOnUiThread { assertTrue(ctrl.setScore(ScoreTarget(listOf(SetResult(6, 2)), 5, 0, 3, 1, Team.US))) }
        rule.waitForIdle()
        shot("${tag}_court")
        rule.runOnUiThread { ctrl.undo(); ctrl.chooseFirstServer(Team.US) }
    }

    @Test fun courtPortrait() = court("portrait")

    @Test @Config(qualifiers = "w844dp-h390dp-xhdpi")
    fun courtLandscape() = court("landscape")
}
