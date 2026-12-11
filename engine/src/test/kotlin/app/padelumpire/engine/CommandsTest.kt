package app.padelumpire.engine

import app.padelumpire.engine.Team.THEM
import app.padelumpire.engine.Team.US
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsTest {
    private val parser = CommandParser()
    private fun cmd(text: String, armed: Boolean = false): Command? = (parser.parse(text, armed) as? Heard.Cmd)?.command
    private fun point(team: Team, vararg phrases: String) {
        for (p in phrases) assertEquals("\"$p\"", Command.Point(team), cmd(p))
    }

    @Test fun wakeWordIsRequired() {
        assertEquals(Heard.Chatter, parser.parse("our point"))
        assertEquals(Heard.Chatter, parser.parse("undo"))
        assertEquals(Heard.Chatter, parser.parse("what's the score"))
        assertEquals(Command.Point(US), cmd("Cucu, our point."))
        assertEquals(Command.Point(THEM), cmd("cucu their point"))
    }

    @Test fun wakeWordSpellingsFromRecognizers() {
        for (w in listOf("cucu", "Cuckoo", "cu cu", "coo coo", "Cucú", "kuku", "hey cucu", "oye cuco", "coucou", "Ku Ku")) {
            assertEquals(w, Command.Point(US), cmd("$w, our point"))
        }
        val custom = CommandParser(extraWakeWords = listOf("Umpire"))
        assertEquals(Heard.Cmd(Command.Undo), custom.parse("umpire undo"))
    }

    @Test fun wakeWordAloneArmsTheNextUtterance() {
        assertEquals(Heard.WakeOnly, parser.parse("Cucu"))
        assertEquals(Command.Point(US), cmd("our point", armed = true))
        assertEquals(Heard.NotUnderstood("nice weather today"), parser.parse("nice weather today", armed = true))
    }

    @Test fun wakeWordWithUnknownRestIsNotUnderstood() {
        assertEquals(Heard.NotUnderstood("banana sandwich"), parser.parse("cucu banana sandwich"))
        assertEquals(Heard.NotUnderstood("our point was not really in i think so maybe"), parser.parse("cucu our point was not really in i think so maybe"))
    }

    @Test fun manyWaysToGiveUsThePoint() = point(US,
        "cucu our point", "cucu point us", "cucu we scored", "cucu our score", "cucu we win", "cucu we won", "cucu we got it",
        "cucu we got the point", "cucu we got the score", "cucu point for us", "cucu team A", "cucu point team a", "cucu point for Team A",
        "cucu team a scored", "cucu win", "cucu ours", "cucu we got that one", "cucu we won that point", "cucu they missed",
        "cucu they lost", "cucu we take this one", "cucu that's our point",
        "cucu punto nuestro", "cucu nuestro", "cucu ganamos", "cucu punto para nosotros", "cucu hemos ganado", "cucu equipo A",
        "cucu punto para el equipo a", "cucu han fallado ellos y ganamos", "cucu fallaron",
    )

    @Test fun manyWaysToGiveThemThePoint() = point(THEM,
        "cucu their point", "cucu point them", "cucu they scored", "cucu their score", "cucu their scores", "cucu they win", "cucu they won",
        "cucu we lost", "cucu we lose", "cucu they got it", "cucu they got the score", "cucu they got the point", "cucu team B",
        "cucu team bee", "cucu point team b", "cucu point for team B", "cucu lose", "cucu theirs", "cucu they got that one",
        "cucu we lost that point", "cucu we missed",
        "cucu punto suyo", "cucu suyo", "cucu perdimos", "cucu punto para ellos", "cucu ganan ellos", "cucu equipo B",
        "cucu punto para el equipo b", "cucu hemos perdido", "cucu fallamos",
    )

    @Test fun mixedOrNegatedFreeWordingIsRefused() {
        for (p in listOf("cucu we did not win", "cucu they won and we won", "cucu I don't know who got it", "cucu maybe we scored",
            "cucu no ganamos")) {
            assertTrue(p, parser.parse(p) is Heard.NotUnderstood)
        }
    }

    @Test fun reasonsAreAttached() {
        assertEquals(Command.Point(US, "smash"), cmd("cucu our point smash"))
        assertEquals(Command.Point(THEM, "net"), cmd("cucu, their point, net"))
        assertEquals(Command.Point(THEM, "red"), cmd("cucu punto suyo red"))
        assertEquals(Command.ServePoint(true, "ace"), cmd("cucu ace"))
        assertEquals(Command.ServePoint(false, "double fault"), cmd("cucu double fault"))
        assertEquals(Command.ServePoint(false, "double fault"), cmd("cucu doble falta"))
    }

    @Test fun questionsAndActions() {
        val expect = mapOf(
            "cucu what's the score" to Command.Ask(Question.SCORE), "cucu score" to Command.Ask(Question.SCORE),
            "cucu ¿cómo vamos?" to Command.Ask(Question.SCORE), "cucu marcador" to Command.Ask(Question.SCORE),
            "cucu what is the set now" to Command.Ask(Question.SETS), "cucu what set" to Command.Ask(Question.SETS),
            "cucu ¿en qué set estamos?" to Command.Ask(Question.SETS),
            "cucu how many games" to Command.Ask(Question.GAMES), "cucu cuántos juegos" to Command.Ask(Question.GAMES),
            "cucu who serves" to Command.Ask(Question.SERVER), "cucu whose serve is it" to Command.Ask(Question.SERVER),
            "cucu ¿quién saca?" to Command.Ask(Question.SERVER),
            "cucu how long have we played" to Command.Ask(Question.TIME), "cucu cuánto llevamos" to Command.Ask(Question.TIME),
            "cucu stats" to Command.Ask(Question.POINTS),
            "cucu repeat" to Command.Ask(Question.REPEAT), "cucu repite" to Command.Ask(Question.REPEAT),
            "cucu help" to Command.Ask(Question.HELP), "cucu ayuda" to Command.Ask(Question.HELP),
            "cucu undo" to Command.Undo, "cucu take it back" to Command.Undo, "cucu wrong" to Command.Undo,
            "cucu deshacer" to Command.Undo, "cucu me equivoqué" to Command.Undo,
            "cucu we serve" to Command.SetServer(US), "cucu team A serves" to Command.SetServer(US),
            "cucu team B starts serving" to Command.SetFirstServer(THEM), "cucu they serve" to Command.SetServer(THEM),
            "cucu sacamos nosotros" to Command.SetServer(US), "cucu saca el equipo B" to Command.SetServer(THEM),
            "cucu switch server" to Command.Do(Action.SWAP_SERVER), "cucu cambia el saque" to Command.Do(Action.SWAP_SERVER),
            "cucu let" to Command.Do(Action.LET), "cucu se repite" to Command.Do(Action.LET),
            "cucu quiet" to Command.Do(Action.QUIET), "cucu silencio" to Command.Do(Action.QUIET),
            "cucu call every point" to Command.Do(Action.SPEAK), "cucu canta los puntos" to Command.Do(Action.SPEAK),
            "cucu stop listening" to Command.Do(Action.STOP_LISTENING), "cucu deja de escuchar" to Command.Do(Action.STOP_LISTENING),
            "cucu new match" to Command.Do(Action.NEW_MATCH), "cucu nuevo partido" to Command.Do(Action.NEW_MATCH),
            "cucu confirm" to Command.Do(Action.CONFIRM), "cucu confirmar" to Command.Do(Action.CONFIRM),
            "cucu golden point rules" to Command.Do(Action.GOLDEN_RULE), "cucu con punto de oro" to Command.Do(Action.GOLDEN_RULE),
            "cucu advantage rules" to Command.Do(Action.ADVANTAGE_RULE), "cucu con ventajas" to Command.Do(Action.ADVANTAGE_RULE),
            "cucu louder" to Command.Do(Action.LOUDER), "cucu más bajo" to Command.Do(Action.SOFTER),
            "cucu score please" to Command.Ask(Question.SCORE),
        )
        for ((said, c) in expect) assertEquals(said, c, cmd(said))
    }

    @Test fun ordinaryConversationNeverScores() {
        val chatter = listOf(
            "we lost the last one", "I think we win this", "nice shot", "sorry my fault", "come on", "our point", "their point",
            "they always win the long rallies", "thirty fifteen", "deuce", "advantage us", "game", "undo", "win", "lose",
            "we lead four games to three", "change ends", "what a point", "point", "it was out", "net", "what's the score",
            "can you undo the thing later", "", "punto nuestro", "ganamos", "iguales", "vamos", "qué golpe", "cuarenta quince",
            "the cuckoo clock is nice", "I said cucu earlier",
        )
        for (c in chatter) assertEquals("should ignore: $c", Heard.Chatter, parser.parse(c))
    }

    @Test fun announcerOwnPhrasesNeverScore() {
        for (lang in Lang.entries) for ((id, text) in Calls.clipCatalog(lang)) {
            val h = parser.parse(text)
            // The two coaching prompts quote the wake word; they must still never become a command.
            assertTrue("announcer phrase $id parsed: $text -> $h", h !is Heard.Cmd && h !is Heard.WakeOnly)
        }
    }

    @Test fun alternativesFindTheWakeWord() {
        assertEquals(Heard.Cmd(Command.Point(US)), parser.parseAlternatives(listOf("could you our point", "cuckoo our point")))
        assertEquals(Heard.Chatter, parser.parseAlternatives(listOf("I was going to say", "win")))
        assertEquals(Heard.WakeOnly, parser.parseAlternatives(listOf("cuckoo")))
    }

    @Test fun wakeWordCanBeSwitchedOff() {
        val p = CommandParser(requireWake = false)
        assertEquals(Heard.Cmd(Command.Point(US)), p.parse("our point"))
        assertEquals(Heard.Cmd(Command.Undo), p.parse("undo"))
        assertEquals(Heard.Chatter, p.parse("we got that one")) // free wording needs the wake word
        assertEquals(Heard.Chatter, p.parse("I think we win this"))
    }

    @Test fun customTeamNamesBecomeCommands() {
        val p = CommandParser(TeamNames("Blue", "Red"))
        assertEquals(Heard.Cmd(Command.Point(US)), p.parse("cucu blue"))
        assertEquals(Heard.Cmd(Command.Point(THEM)), p.parse("cucu point red"))
        assertEquals(Heard.Cmd(Command.ScoreCall(listOf("adv", "them"))), p.parse("cucu advantage red"))
    }

    // ---- Spoken scores ----

    private fun session(first: Team = US) = MatchSession(MatchRecord(startedAt = 0, config = MatchConfig(firstServer = first)))
    private fun MatchSession.p(vararg w: Team) = w.forEach { award(it, RallySource.TAP, 0) }
    private fun MatchSession.say(text: String, order: CallOrder = CallOrder.SERVER_FIRST): ScoreCallResult {
        val c = cmd(text) as? Command.ScoreCall ?: error("not a score call: $text -> ${parser.parse(text)}")
        return ScoreCallResolver.resolve(state, c.tokens, order)
    }

    @Test fun scoreCallTokens() {
        assertEquals(Command.ScoreCall(listOf("40", "15")), cmd("cucu forty fifteen"))
        assertEquals(Command.ScoreCall(listOf("40", "15")), cmd("cucu 40-15"))
        assertEquals(Command.ScoreCall(listOf("40", "15")), cmd("cucu 4015"))
        assertEquals(Command.ScoreCall(listOf("15", "0")), cmd("cucu fifteen love"))
        assertEquals(Command.ScoreCall(listOf("30", "all")), cmd("cucu thirty all"))
        assertEquals(Command.ScoreCall(listOf("40")), cmd("cucu 40"))
        assertEquals(Command.ScoreCall(listOf("deuce")), cmd("cucu deuce"))
        assertEquals(Command.ScoreCall(listOf("adv", "us")), cmd("cucu advantage us"))
        assertEquals(Command.ScoreCall(listOf("adv", "us")), cmd("cucu advantage team A"))
        assertEquals(Command.ScoreCall(listOf("adv", "server")), cmd("cucu ad in"))
        assertEquals(Command.ScoreCall(listOf("game")), cmd("cucu game"))
        assertEquals(Command.ScoreCall(listOf("game", "them")), cmd("cucu game team B"))
        assertEquals(Command.ScoreCall(listOf("match")), cmd("cucu game set and match"))
        assertEquals(Command.ScoreCall(listOf("40", "15")), cmd("cucu cuarenta quince"))
        assertEquals(Command.ScoreCall(listOf("30", "deuce")), cmd("cucu treinta iguales"))
        assertEquals(Command.ScoreCall(listOf("adv", "us")), cmd("cucu ventaja nosotros"))
        assertEquals(Command.ScoreCall(listOf("game", "them")), cmd("cucu juego para ellos"))
        assertEquals(Command.ScoreCall(listOf("golden")), cmd("cucu punto de oro"))
        assertEquals(Command.ScoreCall(listOf("50")), cmd("cucu 50")) // parsed, but never matches a real score
    }

    @Test fun spokenScoreAwardsExactlyOneRally() {
        val m = session()
        assertEquals(ScoreCallResult.Award(US), m.say("cucu fifteen love"))
        m.p(US)
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu fifteen all"))
        m.p(THEM)
        assertEquals(ScoreCallResult.Award(US), m.say("cucu thirty fifteen"))
        m.p(US)
        assertEquals(ScoreCallResult.AlreadyCurrent, m.say("cucu thirty fifteen"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu 40"))
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu thirty all"))
        assertEquals(ScoreCallResult.NoMatch, m.say("cucu 50"))
        assertEquals(ScoreCallResult.NoMatch, m.say("cucu game")) // nobody is on game point
        assertEquals(ScoreCallResult.NoMatch, m.say("cucu forty love")) // would need more than one rally
        m.p(US)
        assertEquals(ScoreCallResult.Award(US), m.say("cucu game"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu game team a"))
        assertEquals(ScoreCallResult.NoMatch, m.say("cucu game team b"))
    }

    @Test fun spokenScoreFollowsServerFirstOrder() {
        val m = session(first = THEM)
        m.p(US, US, THEM) // Team A 30, Team B (serving) 15
        assertEquals(ScoreCallResult.Award(US), m.say("cucu fifteen forty"))
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu thirty all"))
        // Said the other way round still fits only one outcome.
        assertEquals(ScoreCallResult.Award(US), m.say("cucu forty fifteen"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu forty fifteen", CallOrder.OURS_FIRST))
    }

    @Test fun deuceAdvantageAndAmbiguity() {
        val m = session()
        m.p(US, US, US, THEM, THEM) // 40-30
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu deuce"))
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu iguales"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu game"))
        m.p(THEM) // deuce
        assertEquals(ScoreCallResult.AlreadyCurrent, m.say("cucu deuce"))
        assertEquals(ScoreCallResult.Ambiguous, m.say("cucu advantage"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu advantage us"))
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu advantage team b"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu ad in")) // Team A serves
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu ventaja ellos"))
        m.p(US) // advantage Team A
        assertEquals(ScoreCallResult.Award(THEM), m.say("cucu deuce"))
        assertEquals(ScoreCallResult.Award(US), m.say("cucu game"))
        val even = session(); even.p(US, THEM) // 15-15
        assertEquals(ScoreCallResult.Ambiguous, even.say("cucu thirty"))
    }

    @Test fun tiebreakNumbersAndSetMatchCalls() {
        val m = session()
        repeat(5) { m.p(US, US, US, US); m.p(THEM, THEM, THEM, THEM) }
        m.p(US, US, US, US); m.p(THEM, THEM, THEM, THEM) // 6-6
        assertTrue(m.state.inTiebreak)
        assertEquals(ScoreCallResult.Award(m.state.server), m.say("cucu one zero"))
        m.p(US, US, THEM)
        val first = m.state.server
        val expected = if (first == US) "cucu three one" else "cucu one three"
        assertEquals(ScoreCallResult.Award(US), m.say(expected))
        val s = session()
        repeat(5) { s.p(US, US, US, US) }
        s.p(US, US, US) // 5-0, 40-0
        assertEquals(ScoreCallResult.Award(US), s.say("cucu set"))
        assertEquals(ScoreCallResult.Award(US), s.say("cucu game and set"))
        assertEquals(ScoreCallResult.NoMatch, s.say("cucu match"))
    }
}

class WakeServeLanguageTest {
    private val parser = CommandParser()
    private fun cmd(text: String, armed: Boolean = false): Command? = (parser.parse(text, armed) as? Heard.Cmd)?.command

    @Test fun newWakeWordsInEveryScript() {
        for (w in listOf("cucu", "coco", "gamja", "Gam ja", "gamza", "guma", "gooma", "goguma", "쿠쿠", "꾸꾸", "감자", "구마", "쿠쿠야")) {
            assertEquals(w, Command.Point(US), cmd("$w, our point"))
            assertEquals(w, Heard.WakeOnly, parser.parse(w))
        }
        assertEquals(Command.Point(THEM), cmd("감자 their point"))
    }

    @Test fun nearMissesOfTheWakeWordStillWake() {
        for (w in listOf("cucoo", "gamjah", "goomah", "kukku")) assertEquals(w, Command.Undo, cmd("$w undo"))
        // Ordinary words one letter away are never a wake word.
        for (w in listOf("cocoa", "gamma", "puma", "loco", "game")) assertEquals(w, Heard.Chatter, parser.parse("$w undo"))
    }

    @Test fun hangulSurvivesNormalising() {
        assertEquals("감자 our point", CommandParser.normalize("감자, our point!"))
        assertEquals("cancion", CommandParser.normalize("Canción"))
    }

    @Test fun startWithTeamBSetsTheFirstServer() {
        for (p in listOf("cucu change serve to start with team B", "cucu start with team B", "cucu team B serves first",
            "cucu they start", "gamja empieza el equipo B", "cucu cambia el saque para empezar con el equipo B",
            "guma change the serve so that team b starts the match")) {
            assertEquals(p, Command.SetFirstServer(THEM), cmd(p))
        }
        assertEquals(Command.SetFirstServer(US), cmd("cucu we start"))
        assertEquals(Command.SetServer(THEM), cmd("cucu change serve to team B"))
        assertEquals(Command.SetServer(US), cmd("cucu change the serve from team b to team a"))
        // A point said with a serve word stays a point, not a serve change.
        assertEquals(Command.Point(THEM), cmd("cucu they won the point"))
    }

    @Test fun voiceAndListeningLanguagesAreSeparate() {
        assertEquals(Command.SetLanguage(Lang.ES, Lang.EN), cmd("cucu I'll speak English but say the scores in Spanish"))
        assertEquals(Command.SetLanguage(Lang.ES, Lang.EN), cmd("cucu say like i say in english, but for the scores say speaker in spanish"))
        assertEquals(Command.SetLanguage(Lang.ES, null), cmd("cucu umpire in Spanish"))
        assertEquals(Command.SetLanguage(Lang.ES, null), cmd("cucu habla en español"))
        assertEquals(Command.SetLanguage(null, Lang.EN), cmd("cucu listen in English"))
        assertEquals(Command.SetLanguage(null, Lang.EN), cmd("cucu te hablo en inglés"))
        assertEquals(Command.SetLanguage(Lang.ES, Lang.ES), cmd("cucu everything in Spanish"))
        assertEquals(Heard.Chatter, parser.parse("I'll speak English but say the scores in Spanish"))
        assertEquals(Heard.NotUnderstood("the spanish team played really well today and won the tournament"),
            parser.parse("cucu the spanish team played really well today and won the tournament"))
    }

    @Test fun firstServerChangeKeepsEveryRally() {
        val m = MatchSession(MatchRecord(startedAt = 0))
        m.award(US, RallySource.TAP, 1); m.award(US, RallySource.TAP, 2)
        assertTrue(m.setFirstServer(THEM))
        assertEquals(THEM, m.state.server)
        assertEquals(2, m.record.rallies.size)
        assertEquals("30", m.state.pointLabel(US))
    }
}

class AiProtocolTest {
    @Test fun readsActions() {
        val cmds = AiProtocol.parse("""{"actions":[{"kind":"set_first_server","team":"B","value":""},
            {"kind":"voice_language","team":"none","value":"es"},{"kind":"listen_language","team":"none","value":"en"}]}""")
        assertEquals(listOf(Command.SetFirstServer(THEM), Command.SetLanguage(Lang.ES, Lang.EN)), cmds)
        assertEquals(listOf(Command.Ask(Question.SCORE)), AiProtocol.parse("""{"actions":[{"kind":"ask","team":"none","value":"score"}]}"""))
    }

    @Test fun neverMoreThanOnePointAndNothingFromJunk() {
        val two = AiProtocol.parse("""{"actions":[{"kind":"point","team":"A","value":""},{"kind":"point","team":"A","value":""}]}""")
        assertEquals(listOf(Command.Point(US)), two)
        assertEquals(emptyList<Command>(), AiProtocol.parse("""{"actions":[{"kind":"none","team":"none","value":""}]}"""))
        assertEquals(emptyList<Command>(), AiProtocol.parse("not json"))
        assertEquals(emptyList<Command>(), AiProtocol.parse("""{"actions":[{"kind":"point","team":"none","value":""},{"kind":"hack"}]}"""))
    }

    @Test fun promptCarriesStateButNoHistory() {
        val turn = AiProtocol.userTurn("start with team b", MatchState(MatchConfig()), TeamNames(), Lang.ES, Lang.EN)
        assertTrue(turn.contains("start with team b"))
        assertTrue(turn.contains("Umpire voice: es; players speak: en."))
        assertEquals(AiProtocol.KINDS, ((AiProtocol.SCHEMA["properties"] as Map<*, *>)["actions"] as Map<*, *>).let {
            (((it["items"] as Map<*, *>)["properties"] as Map<*, *>)["kind"] as Map<*, *>)["enum"]
        })
    }
}

class CommandGuideTest {
    @Test fun everyExampleInTheHelpScreenIsUnderstood() {
        val parser = CommandParser()
        for (es in listOf(false, true)) for (ex in CommandGuide.examples(es)) {
            assertTrue("guide example not understood: $ex -> ${parser.parse(ex)}", parser.parse(ex) is Heard.Cmd)
        }
    }
}
