package app.padelumpire.wear

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.geometry.Offset
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.Shot
import app.padelumpire.watch.ShotType
import app.padelumpire.watch.Swing
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watch.WatchScore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The watch screens on a round 1.3" display (Pixel Watch size). Saves build/screens/watch_*.png. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w192dp-h192dp-round-watch-xhdpi")
class WatchScreensTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
    private val sent = mutableListOf<String>()

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        // A round watch shows only the circle.
        val clip = android.graphics.Path().apply { addCircle(v.width / 2f, v.height / 2f, v.width / 2f, android.graphics.Path.Direction.CW) }
        c.drawColor(android.graphics.Color.DKGRAY); c.clipPath(clip); v.draw(c)
        File(dir, "watch_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val score = WatchScore("m1", "LILY · KIM", "DANI · ANA", "30", "15", 4, 3, 1, 0, 2, "us", "KIM", "R", rallies = 40)
    private fun sw(p: Float) = Swing(0, p, 1f, 0f, 0f, 0f, 0f, 1f, 20f, 300)
    private val motion = MatchMotion("m1", 0,
        shots = listOf(Shot(sw(12f), 1, ShotType.FOREHAND), Shot(sw(27f), 1, ShotType.SMASH), Shot(sw(18f), 2, ShotType.BACKHAND)),
    ).withHeart(1, 128).withHeart(2, 151)

    private fun app(ambient: Boolean = false) = rule.setContent {
        WatchApp(ambient, tracking = true, onTracking = {}, onCommand = { sent += it }, stats = { motion },
            teachCounts = { mapOf(ShotType.FOREHAND to 6, ShotType.SMASH to 2) }, onTeach = {}, onForget = {})
    }

    @Test fun scoreTapsAndUndo() {
        PhoneLink.show(score)
        app()
        shot("score")
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width / 2f, height * 0.25f)) }
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width / 2f, height * 0.8f)) }
        rule.onNodeWithTag("score").performTouchInput { longClick(Offset(width / 2f, height / 2f)) }
        rule.waitForIdle()
        assertEquals(listOf(WatchProtocol.POINT_US, WatchProtocol.POINT_THEM, WatchProtocol.UNDO), sent)
    }

    @Test fun deuceAndFinishedMatch() {
        PhoneLink.show(score.copy(pointsA = "40", pointsB = "40", badge = "DEUCE", server = "them", box = "L"))
        app()
        shot("deuce")
        PhoneLink.show(score.copy(winner = "us", setsA = 2, server = null, sets = "6-4 6-3"))
        shot("won")
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width / 2f, height * 0.25f)) }
        rule.waitForIdle()
        assertEquals("no scoring once the match is over", emptyList<String>(), sent)
    }

    private fun tap(text: String) {
        rule.onNodeWithTag("list").onChild().performScrollToNode(androidx.compose.ui.test.hasText(text))
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    @Test fun menuTeachAndStats() {
        PhoneLink.show(score)
        app()
        rule.onRoot().performTouchInput { swipeUp() }
        rule.waitForIdle()
        shot("menu")
        rule.onNodeWithText("Red serves").performClick()
        assertEquals(listOf(WatchProtocol.SERVE_THEM), sent)
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeUp() }
        tap("Teach me your shots")
        shot("teach")
        tap("Done")
        rule.onRoot().performTouchInput { swipeUp() }
        tap("This match")
        shot("stats")
        rule.onNodeWithText("3 shots · hardest 90").assertExists()
    }

    @Test fun ambientAndNoPhone() {
        PhoneLink.show(score)
        app(ambient = true)
        shot("ambient")
    }
}
