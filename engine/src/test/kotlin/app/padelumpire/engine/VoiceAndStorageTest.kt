package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VoiceAndStorageTest {
    private val parser = CommandParser()

    @Test fun easyPointWords() {
        assertEquals(Command.Point(US), parser.parse("Win"))
        assertEquals(Command.Point(US), parser.parse("win."))
        assertEquals(Command.Point(THEM), parser.parse("Lose"))
        assertEquals(Command.Point(THEM), parser.parse("lost"))
        assertEquals(Command.Point(US), parser.parse("Our point"))
        assertEquals(Command.Point(THEM), parser.parse("their point"))
        assertEquals(Command.Point(US), parser.parse("point us"))
        assertEquals(Command.Point(THEM), parser.parse("Point them!"))
    }

    @Test fun reasonsAreAttached() {
        assertEquals(Command.Point(US, "smash"), parser.parse("win smash"))
        assertEquals(Command.Point(THEM, "net"), parser.parse("Lose, net"))
        assertEquals(Command.Point(THEM, "double fault"), parser.parse("lose double fault"))
        assertNull(parser.parse("win banana"))
    }

    @Test fun scoreAndUndo() {
        assertEquals(Command.Score, parser.parse("What's the score?"))
        assertEquals(Command.Score, parser.parse("current score"))
        assertEquals(Command.Score, parser.parse("Score"))
        assertEquals(Command.Undo, parser.parse("Undo"))
        assertEquals(Command.Undo, parser.parse("undo that"))
    }

    @Test fun ordinaryConversationNeverScores() {
        val chatter = listOf(
            "we lost the last one", "I think we win this", "nice shot", "sorry my fault", "come on",
            "they always win the long rallies", "thirty fifteen", "deuce", "advantage us", "our game",
            "we lead four games to three", "change ends", "what a point", "point", "it was out", "net",
            "can you undo the thing later", "",
        )
        for (c in chatter) assertNull("should ignore: $c", parser.parse(c))
    }

    @Test fun announcerOwnPhrasesNeverScore() {
        for ((_, text) in Calls.clipCatalog()) assertNull("announcer phrase parsed: $text", parser.parse(text))
    }

    @Test fun alternativesOnlyTrustedForShortTopResult() {
        assertEquals(Command.Point(US), parser.parseAlternatives(listOf("when", "win")))
        assertNull(parser.parseAlternatives(listOf("I was going to say", "win")))
    }

    @Test fun customTeamNamesBecomeCommands() {
        val p = CommandParser(TeamNames("Blue", "Red"))
        assertEquals(Command.Point(US), p.parse("blue"))
        assertEquals(Command.Point(THEM), p.parse("point red"))
        assertEquals(Command.Point(THEM), p.parse("Red point"))
    }

    @Test fun duplicateVoiceResultsCountOnce() {
        val gate = CommandGate(windowMs = 2500)
        val m = MatchSession(MatchRecord(startedAt = 0))
        fun hear(text: String, at: Long, session: Long) {
            val c = parser.parse(text) ?: return
            if (gate.check(c, at, session) == CommandGate.Verdict.Accept && c is Command.Point) {
                m.award(c.team, RallySource.VOICE, at)
            }
        }
        hear("win", 10_000, 1)
        hear("win", 10_050, 1)   // same final result delivered twice
        hear("win", 10_400, 2)   // echo / second recognizer pass
        hear("Win.", 11_900, 3)  // person repeated themselves
        assertEquals(1, m.state.pointsUs)
        hear("win", 30_000, 4)   // next real rally
        assertEquals(2, m.state.pointsUs)
        hear("lose", 30_500, 5)  // contradictory call straight after: rejected, use undo instead
        assertEquals(0, m.state.pointsThem)
        hear("lose", 50_000, 6)
        assertEquals(1, m.state.pointsThem)
    }

    @Test fun manualTapResetsVoiceWindow() {
        val gate = CommandGate(2500)
        assertEquals(CommandGate.Verdict.Accept, gate.check(Command.Undo, 1000, 1))
        gate.noteManualAction(1200)
        assertEquals(CommandGate.Verdict.Accept, gate.check(Command.Undo, 1300, 2))
    }

    @Test fun consecutiveAlertPayloadsAreDistinct() {
        val m = MatchSession(MatchRecord(startedAt = 0))
        val names = TeamNames()
        val payloads = mutableListOf<AlertPayload>()
        var t = 0L
        for (w in listOf(US, US, THEM, US, US)) payloads += AlertText.of(m.award(w, RallySource.VOICE, t++)!!, names)
        payloads += AlertText.of(m.undo()!!, names)
        assertEquals("15–0 points · 0–0 games · 0–0 sets", payloads[0].text)
        assertEquals("30–0 points · 0–0 games · 0–0 sets", payloads[1].text)
        assertEquals("30–15 points · 0–0 games · 0–0 sets", payloads[2].text)
        assertEquals("40–15 points · 0–0 games · 0–0 sets", payloads[3].text)
        assertEquals("Game Us", payloads[4].title)
        assertEquals("0–0 points · 1–0 games · 0–0 sets", payloads[4].text)
        assertEquals("Undo", payloads[5].title)
        assertEquals("40–15 points · 0–0 games · 0–0 sets", payloads[5].text)
        for (i in 1 until payloads.size) assertNotEquals(payloads[i - 1], payloads[i])
    }

    @Test fun specExampleAlertText() {
        val m = MatchSession(MatchRecord(startedAt = 0))
        repeat(24) { m.award(US, RallySource.TAP, 0) } // 6-0
        repeat(24) { m.award(THEM, RallySource.TAP, 0) } // 0-6
        repeat(3) { repeat(4) { m.award(US, RallySource.TAP, 0) }; repeat(4) { m.award(THEM, RallySource.TAP, 0) } }
        repeat(4) { m.award(US, RallySource.TAP, 0) }
        m.award(US, RallySource.TAP, 0); m.award(US, RallySource.TAP, 0)
        val p = AlertText.of(m.award(THEM, RallySource.TAP, 0)!!, TeamNames())
        assertEquals("30–15 points · 4–3 games · 1–1 sets", p.text)
        assertEquals("Sets: 6–0 0–6", p.subText)
    }

    @Test fun scoreSurvivesRestart() {
        val dir = Files.createTempDirectory("umpire").toFile()
        val m = MatchSession(MatchRecord(startedAt = 5, config = MatchConfig(deuceRule = DeuceRule.GOLDEN_POINT)))
        repeat(9) { m.award(if (it % 3 == 0) THEM else US, RallySource.VOICE, it.toLong(), if (it == 2) "smash" else null) }
        m.log(EntryKind.SPEECH, "nice one", 99)
        MatchStore(dir).saveActive(m.record)

        // "Restart": brand new store and session objects reading the same folder.
        val loaded = MatchStore(dir).loadActive()
        assertNotNull(loaded)
        val again = MatchSession(loaded!!)
        assertEquals(m.state, again.state)
        assertEquals(m.record, again.record)
        // Undo history survives too: undo after restart removes the same last rally.
        val expected = PadelScoring.replay(m.record.config, m.record.rallies.dropLast(1))
        again.undo()
        assertEquals(expected, again.state)
    }

    @Test fun damagedFileFallsBackToPreviousCopy() {
        val dir = Files.createTempDirectory("umpire").toFile()
        val store = MatchStore(dir)
        val m = MatchSession(MatchRecord(startedAt = 1))
        m.award(US, RallySource.TAP, 1); store.saveActive(m.record)
        m.award(US, RallySource.TAP, 2); store.saveActive(m.record)
        File(dir, "active_match.json").writeText("{ broken")
        val r = MatchStore(dir).loadActive()
        assertNotNull(r)
        assertEquals(1, r!!.rallies.size)
    }

    @Test fun historyAndAnalysis() {
        val dir = Files.createTempDirectory("umpire").toFile()
        val store = MatchStore(dir)
        val m = MatchSession(MatchRecord(startedAt = 1))
        val rnd = java.util.Random(3)
        var t = 0L
        while (!m.state.isOver) {
            m.log(EntryKind.SPEECH, if (rnd.nextBoolean()) "sorry my net" else "great lob", t)
            val w = if (rnd.nextInt(100) < 55) US else THEM
            m.award(w, RallySource.VOICE, t, if (w == THEM && rnd.nextBoolean()) "net" else null)
            t += 30_000
        }
        store.archive(m.record)
        val h = store.history()
        assertEquals(1, h.size)
        val a = MatchAnalyzer.analyze(h[0])
        assertEquals(h[0].rallies.size, a.totalPoints)
        assertEquals(a.us.pointsWon + a.them.pointsWon, a.totalPoints)
        assertTrue(a.insights.first().startsWith("You "))
        assertTrue(a.insights.any { it.contains("Break points") })
        assertTrue(a.insights.any { it.contains("net") })
        val report = MatchAnalyzer.report(h[0], a)
        assertTrue(report.contains("TRANSCRIPT"))
        assertTrue(report.contains("great lob"))
    }
}
