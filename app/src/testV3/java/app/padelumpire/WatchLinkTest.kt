package app.padelumpire

import androidx.test.core.app.ApplicationProvider
import app.padelumpire.engine.Team
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.Shot
import app.padelumpire.watch.Swing
import app.padelumpire.watch.WatchProtocol
import app.padelumpire.watchlink.WatchLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

/** The watch's taps score exactly like taps on the phone, and the score sent to the watch matches the scoreboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchLinkTest {
    private val app = ApplicationProvider.getApplicationContext<UmpireApp>()

    @Test fun watchCommandsScoreAndUndo() {
        val c = app.controller
        c.newMatch()
        WatchLink.command(app, WatchProtocol.POINT_US)
        WatchLink.command(app, WatchProtocol.POINT_US)
        WatchLink.command(app, WatchProtocol.POINT_THEM)
        assertEquals("30", c.state.pointLabel(Team.US))
        assertEquals("15", c.state.pointLabel(Team.THEM))
        WatchLink.command(app, WatchProtocol.UNDO)
        assertEquals("0", c.state.pointLabel(Team.THEM))
        WatchLink.command(app, WatchProtocol.SERVE_THEM)
        val w = watchScore(c.ui.value, c.serveView())
        assertEquals("them", w.server)
        assertEquals("30", w.pointsA)
        assertEquals(c.record.id, w.matchId)
        assertEquals(2, w.rallies)
    }

    @Test fun messagesFromTheWatchAreHandled() {
        val c = app.controller
        c.newMatch()
        WatchLink.handle(app, WatchProtocol.COMMAND_PATH, WatchProtocol.POINT_THEM.toByteArray())
        val m = MatchMotion(c.record.id, 0, listOf(Shot(Swing(0, 20f, 1f, 0f, 0f, 0f, 0f, 1f, 30f, 250), 1)))
        WatchLink.handle(app, WatchProtocol.STATS_PATH, m.encode().toByteArray())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("15", c.state.pointLabel(Team.THEM))
        assertNotNull(WatchStatsStore(app).load(c.record.id))
        assertEquals(1, WatchStatsStore(app).load(c.record.id)!!.shots.size)
    }
}
