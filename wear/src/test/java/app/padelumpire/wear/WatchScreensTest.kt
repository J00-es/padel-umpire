package app.padelumpire.wear

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
        // Side by side (the default): left is Blue, right is Red.
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width * 0.25f, height / 2f)) }
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width * 0.8f, height / 2f)) }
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
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width / 2f, height * 0.12f)) }
        rule.waitForIdle()
        assertEquals("no scoring once the match is over", emptyList<String>(), sent)
    }

    private fun tap(text: String) {
        rule.onNodeWithTag("list").onChild().performScrollToNode(androidx.compose.ui.test.hasText(text))
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    @Test fun serveFirstTeamThenPlayer() {
        PhoneLink.show(score.copy(askServe = true, pointsA = "0", pointsB = "0", rallies = 0, server = null, box = null,
            playersA = listOf("LILY", "KIM"), playersB = listOf("DANI", "ANA")))
        app()
        shot("serve_first")
        rule.onNodeWithText("KIM").assertExists()
        rule.onNodeWithText("ANA").assertExists()
        rule.onNodeWithText("BLUE").performClick()
        rule.waitForIdle()
        shot("serve_player")
        rule.onNodeWithText("KIM").performClick()
        rule.waitForIdle()
        assertEquals(listOf(WatchProtocol.first("us", "RIGHT")), sent)
    }

    @Test fun countryFlagsInServeSelectionKeepThePlayerCommand() {
        PhoneLink.show(score.copy(askServe = true, pointsA = "0", pointsB = "0", rallies = 0, server = null, box = null,
            playersA = listOf("LILY", "KIM"), playersB = listOf("DANI", "ANA"),
            countriesA = listOf("KR", "PH"), countriesB = listOf("ES", "")))
        app()
        rule.onNodeWithText("🇵🇭 KIM").assertExists()
        rule.onNodeWithText("🇪🇸 DANI").assertExists()
        rule.onNodeWithText("BLUE").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("🇵🇭 KIM").performClick()
        rule.waitForIdle()
        assertEquals(listOf(WatchProtocol.first("us", "RIGHT")), sent)
    }

    @Test fun uprightBottomTapScoresTheHoldersTeam() {
        PhoneLink.show(score.copy(nearTeam = "us"))
        app()
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("LOOK").performClick(); rule.waitForIdle()
        tap("Top and bottom")
        tap("Done")
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width * 0.50f, height * 0.78f)) }
        rule.waitForIdle()
        assertEquals(listOf(WatchProtocol.POINT_US), sent)
        PhoneLink.show(score.copy(nearTeam = "them"))
        rule.waitForIdle()
        rule.onNodeWithTag("score").performTouchInput { click(Offset(width * 0.50f, height * 0.78f)) }
        rule.waitForIdle()
        assertEquals(listOf(WatchProtocol.POINT_US, WatchProtocol.POINT_THEM), sent)
    }

    @Test fun themes() {
        PhoneLink.show(score)
        app()
        for ((name, label) in listOf("pizza" to "Pizza", "big" to "Big numbers", "classic" to "Top and bottom", "side" to "Side by side")) {
            rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
            rule.onNodeWithContentDescription("LOOK").performClick(); rule.waitForIdle()
            if (name == "pizza") shot("theme_menu")
            tap(label)
            tap("Done")
            shot("theme_$name")
        }
        PhoneLink.show(score.copy(server = "them", box = "L", pointsA = "40", pointsB = "AD", badge = "AD RED"))
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("LOOK").performClick(); rule.waitForIdle()
        tap("Pizza")
        tap("Sunlight")
        tap("Done")
        shot("theme_pizza_red_left")
        PhoneLink.show(score.copy(theme = "court"))
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("LOOK").performClick(); rule.waitForIdle()
        tap("Top and bottom"); tap("Match the phone"); tap("Done")
        shot("theme_court")
    }

    @Test fun renamedTeams() {
        PhoneLink.show(score.copy(teamA = "TIGERS", teamB = "WOLVES"))
        app()
        shot("renamed")
        rule.onNodeWithContentDescription("TIGERS", substring = true).assertExists()
        rule.onNodeWithText("TIGERS").assertExists()
        rule.onNodeWithText("LILY").assertExists()
        rule.onNodeWithText("WOLVES").assertExists()
        rule.onNodeWithText("ANA").assertExists()
    }

    @Test fun servingPlayerAndTeamNameControls() {
        PhoneLink.show(score.copy(playersA = listOf("LILY", "KIM"), playersB = listOf("DANI", "ANA"), serverPlayerSide = "RIGHT"))
        app()
        rule.onNodeWithText("TEAM BLUE").assertExists()
        rule.onNodeWithText("TEAM RED").assertExists()
        rule.onNodeWithTag("server-name").performTouchInput { click() }
        rule.waitForIdle()
        tap("LILY")
        assertEquals(listOf(WatchProtocol.serverPlayer("us", "LEFT")), sent)
        rule.onNodeWithTag("serve-direction").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(listOf(WatchProtocol.serverPlayer("us", "LEFT"), WatchProtocol.SERVE_THEM), sent)
    }

    @Test fun controlsEditVoiceMatch() {
        PhoneLink.show(score)
        app()
        rule.onRoot().performTouchInput { swipeUp() }
        rule.waitForIdle()
        shot("controls")
        rule.onNodeWithContentDescription("EDIT").performClick(); rule.waitForIdle()
        shot("edit")
        rule.onNodeWithText("GAMES").performClick(); rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Less")[0].performClick()
        rule.onNodeWithText("DONE").performClick(); rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("VOICE").performClick(); rule.waitForIdle()
        shot("voice")
        tap("Language")
        shot("language")
        tap("Català")
        tap("Back")
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("SERVER").performClick(); rule.waitForIdle()
        shot("server")
        rule.onNodeWithText("RED").performClick(); rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("MATCH").performClick(); rule.waitForIdle()
        shot("match")
        tap("New match")
        assertEquals(listOf(WatchProtocol.edit("games", "us", -1), WatchProtocol.lang("CA"), WatchProtocol.SERVE_THEM, WatchProtocol.NEW_MATCH), sent)
    }

    @Test fun statsAndTeach() {
        PhoneLink.show(score)
        app()
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("STATS").performClick(); rule.waitForIdle()
        shot("stats_menu")
        tap("Teach me your shots")
        shot("teach")
        tap("Done")
        tap("This match")
        shot("stats")
        rule.onNodeWithText("3 shots · hardest 90").assertExists()
    }

    @Test fun catalan() {
        PhoneLink.show(score.copy(lang = "ca", rallies = 0))
        app()
        shot("score_ca")
        rule.onNodeWithText("DRETA").assertExists()
        rule.onNodeWithText("TOCA UNA MEITAT PER PUNTUAR").assertExists()
        assertEquals("12 cops · màx 80", Lang.translate("12 shots · hardest 80", "ca"))
        assertEquals("Punt BLAUS", Lang.translate("Point BLAUS", "ca"))
        assertEquals("Something new", Lang.translate("Something new", "ca"))
        assertEquals("12 shots · hardest 80", Lang.translate("12 shots · hardest 80", "ko"))
    }

    @Test fun starsBeforeTheMatchOnlyLikeTheWebsite() {
        // The website's drifting stars: on the waiting screen before a match, never behind the score.
        rule.mainClock.autoAdvance = false
        PhoneLink.show(null)
        app()
        rule.mainClock.advanceTimeBy(4_000)
        rule.onNodeWithTag("stars").assertExists()
        shot("waiting_stars")
        PhoneLink.show(score)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("score").assertExists()
        rule.onNodeWithTag("stars").assertDoesNotExist()
    }

    @Test fun phoneAppClosedIsSaidNotFrozen() {
        PhoneLink.show(score, PhoneLink.Status.NO_APP)
        app()
        shot("phone_app_closed")
        rule.onNodeWithText("PHONE APP CLOSED").assertExists()
        PhoneLink.show(score)
        rule.waitForIdle()
        rule.onNodeWithText("PHONE APP CLOSED").assertDoesNotExist()
    }

    @Test fun ambientAndNoPhone() {
        PhoneLink.show(score)
        app(ambient = true)
        shot("ambient")
    }

    @Test fun syncIsAlwaysSaid() {
        PhoneLink.show(score)
        app()
        rule.onNodeWithText("SYNCED").assertExists()
        shot("sync_ok")
        rule.mainClock.autoAdvance = false
        for ((sync, word) in listOf(app.padelumpire.watch.Sync.SENDING to "SENDING…", app.padelumpire.watch.Sync.LATE to "DELAYED…")) {
            PhoneLink.show(score, sync = sync)
            rule.mainClock.advanceTimeBy(300)
            rule.onNodeWithText(word).assertExists()
            shot("sync_${sync.name.lowercase()}")
        }
        rule.mainClock.autoAdvance = true
        PhoneLink.show(score, PhoneLink.Status.NO_PHONE)
        rule.waitForIdle()
        rule.onNodeWithText("NOT SYNCED").assertExists()
        shot("sync_lost")
    }

    @Test fun vibrationStrengthIsKept() {
        PhoneLink.show(score)
        app()
        assertEquals(Buzz.Strength.STRONG, Buzz.strength(rule.activity))
        rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("MATCH").performClick(); rule.waitForIdle()
        tap("Vibration")
        shot("vibration")
        assertEquals(Buzz.Strength.NORMAL, Buzz.strength(rule.activity))
        tap("Vibration")
        assertEquals(Buzz.Strength.OFF, Buzz.strength(rule.activity))
        assertEquals("only the watch changes, nothing is sent", emptyList<String>(), sent)
    }
}
