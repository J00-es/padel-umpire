package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Català, 한국어 and Bisaya: commands, and every line the short script can say. */
class LanguagesTest {
    private val parser = CommandParser()
    private fun cmd(text: String): Command? = (parser.parse(text) as? Heard.Cmd)?.command
    private val newLangs = Lang.entries.filter { it.webOnly }

    @Test fun pointsInEveryNewLanguage() {
        for (p in listOf("cucu, punt nostre", "cucu punt blau", "cucu, hem guanyat", "쿠쿠 우리 포인트", "쿠쿠 블루 포인트", "꾸꾸 우리 득점",
            "cucu among puntos", "cucu, nidaog mi", "cucu puntos sa asul")) assertEquals(p, Command.Point(US), cmd(p))
        for (p in listOf("cucu, punt seu", "cucu punt vermell", "cucu, hem perdut", "쿠쿠 상대 포인트", "쿠쿠 레드 포인트",
            "cucu ilang puntos", "cucu, nidaog sila", "cucu puntos sa pula")) assertEquals(p, Command.Point(THEM), cmd(p))
    }

    @Test fun questionsAndActions() {
        assertEquals(Command.Undo, cmd("cucu desfer"))
        assertEquals(Command.Undo, cmd("쿠쿠 취소"))
        assertEquals(Command.Undo, cmd("cucu sayop"))
        assertEquals(Command.Ask(Question.SCORE), cmd("쿠쿠 스코어"))
        assertEquals(Command.Ask(Question.SCORE), cmd("cucu, com anem?"))
        assertEquals(Command.Ask(Question.SCORE), cmd("cucu unsa ang iskor"))
        assertEquals(Command.Ask(Question.SERVER), cmd("쿠쿠 누가 서브"))
        assertEquals(Command.Do(Action.NEW_MATCH), cmd("쿠쿠 새 경기"))
        assertEquals(Command.Do(Action.CONFIRM), cmd("cucu sige"))
        assertEquals(Command.SetLanguage(Lang.KO, null), cmd("cucu speak korean"))
        assertEquals(Command.SetLanguage(Lang.CA, null), cmd("cucu parla en català"))
        assertEquals(Command.SetLanguage(Lang.CEB, null), cmd("cucu bisaya na"))
    }

    @Test fun spokenScores() {
        assertEquals(Command.ScoreCall(listOf("15", "0")), cmd("쿠쿠 피프틴 러브"))
        assertEquals(Command.ScoreCall(listOf("30", "deuce")), cmd("cucu trenta iguals"))
        assertEquals(Command.ScoreCall(listOf("30", "deuce")), cmd("cucu thirty tabla"))
        assertEquals(Command.ScoreCall(listOf("4", "3")), cmd("쿠쿠 4대3"))
        assertEquals(Command.ScoreCall(listOf("deuce")), cmd("쿠쿠 듀스"))
    }

    @Test fun noChatterScores() {
        for (p in listOf("우리 포인트", "punt nostre", "among puntos", "게임", "취소")) assertTrue(p, parser.parse(p) !is Heard.Cmd || cmd(p) !is Command.Point)
        assertEquals(Heard.Chatter, parser.parse("우리 점심 뭐 먹지"))
    }

    @Test fun everyLineIsInItsOwnLanguage() {
        val en = ShortCalls.voiceCatalog(Lang.EN)
        for (lang in newLangs) {
            val m = ShortCalls.voiceCatalog(lang)
            // The compact languages share one smaller set of lines (no per-score tiebreak or readout lines).
            assertEquals(ShortCalls.voiceCatalog(Lang.CA).keys, m.keys)
            assertTrue(m.keys.none { it.startsWith("tb_") || it.startsWith("s_rd_games_") || it.startsWith("s_rd_sets_") })
            // Lines that are the same word in both languages (tennis English used in Bisaya, "ACE!").
            val same = m.filter { (k, v) -> v == en[k] }.keys
            val allowed = Regex("^(hype_(ace|match_point|set_point|bagel|comeback|break|hat_trick)|tiebreak|pts_|deuce|s_super_tb|s_golden|s_set_|s_adv_|s_game_)")
            assertTrue("$lang: ${same.filterNot { allowed.containsMatchIn(it) }}", same.all { allowed.containsMatchIn(it) })
            if (lang != Lang.CEB) assertTrue(same.filter { it.startsWith("pts_") }.isEmpty())
        }
    }

    @Test fun shortScriptOnlyUsesRecordedLines() {
        val rnd = kotlin.random.Random(7)
        for (lang in newLangs) {
            val clips = ShortCalls.voiceCatalog(lang).keys
            for (cfg in listOf(MatchConfig(), MatchConfig(deuceRule = DeuceRule.GOLDEN_POINT, finalSetMatchTiebreak = true))) {
                val s = CallSettings(lang = lang, short = true, announceServer = true)
                val rallies = ArrayList<Rally>()
                repeat(400) {
                    rallies += Rally(if (rnd.nextBoolean()) US else THEM, 0)
                    val ts = PadelScoring.transitions(cfg, rallies)
                    val st = ts.last().after
                    val said = Calls.afterRally(ts.last(), s).segs + Calls.fullScore(st, s).segs + Calls.whatSet(st, s).segs +
                        Calls.whatGames(st, s).segs + Calls.whoServes(st, s).segs + Calls.undo(st, s).segs
                    for (seg in said) assertTrue("$lang: ${seg.text}", seg.clip == null || seg.clip in clips)
                    Hype.detect(cfg, rallies)?.let { k -> assertTrue(Hype.seg(k, ts.last().matchWinner, s).clip in clips) }
                    if (st.isOver) rallies.clear()
                }
            }
            assertNotEquals(Calls.book(lang), English)
        }
    }
}
