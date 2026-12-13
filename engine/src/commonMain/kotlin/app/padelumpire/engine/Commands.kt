package app.padelumpire.engine

sealed interface Command {
    /** "Cucu, our point" (optionally with a reason: "cucu, our point, smash"). */
    data class Point(val team: Team, val reason: String? = null) : Command

    /** "Cucu, ace" / "cucu, double fault": the point goes to the server / the receiver. */
    data class ServePoint(val serverWins: Boolean, val reason: String) : Command

    /** "Cucu, forty fifteen" / "cucu, deuce" / "cucu, game": the new score, said out loud. */
    data class ScoreCall(val tokens: List<String>) : Command

    data class Ask(val what: Question) : Command
    data object Undo : Command

    /** "Cucu, we serve" / "cucu, they serve": fixes who is serving. */
    data class SetServer(val team: Team) : Command

    /** "Cucu, start with team B": team B served the first game of the match. Every rally is kept. */
    data class SetFirstServer(val team: Team) : Command

    /**
     * "Cucu, scores in Spanish" (voice) / "cucu, I'll speak English" (listen). Null leaves that side as it is.
     */
    data class SetLanguage(val voice: Lang?, val listen: Lang?) : Command
    data class Do(val what: Action) : Command
}

enum class Question { SCORE, SETS, GAMES, SERVER, TIME, POINTS, REPEAT, HELP }
enum class Action {
    LET, QUIET, SPEAK, STOP_LISTENING, NEW_MATCH, CONFIRM, SWAP_SERVER, GOLDEN_RULE, ADVANTAGE_RULE, LOUDER, SOFTER, ONE_MORE_SET,
}

/** What one utterance turned out to be. */
sealed interface Heard {
    data class Cmd(val command: Command) : Heard
    /** Just the wake word: the next utterance is a command. */
    data object WakeOnly : Heard
    /** Wake word heard, but the rest is not a command. */
    data class NotUnderstood(val rest: String) : Heard
    /** Ordinary talk. Goes to the transcript, never scores. */
    data object Chatter : Heard
}

/**
 * Voice-command matcher, English and Spanish at once.
 *
 * With the wake word on (default) nothing counts unless the utterance starts with "cucu",
 * and the WHOLE rest must be a command. Ordinary conversation and the umpire's own calls
 * never match.
 */
class CommandParser(
    names: TeamNames = TeamNames(),
    private val requireWake: Boolean = true,
    extraWakeWords: List<String> = emptyList(),
) {
    private val wake: List<String> = (DEFAULT_WAKE + extraWakeWords.map { normalize(it) }.filter { it.isNotBlank() })
        .distinct().sortedByDescending { it.length }

    private val usPhrases = US.toMutableSet()
    private val themPhrases = THEM.toMutableSet()
    private val usWords = US_WORDS.toMutableSet()
    private val themWords = THEM_WORDS.toMutableSet()

    init {
        addNamePhrases(names.us, usPhrases, usWords)
        addNamePhrases(names.them, themPhrases, themWords)
        // A custom team name must never be claimed by both sides.
        val clash = usPhrases intersect themPhrases
        usPhrases.removeAll(clash); themPhrases.removeAll(clash)
    }

    private fun addNamePhrases(name: String, into: MutableSet<String>, words: MutableSet<String>) {
        val n = normalize(name)
        if (n.isBlank() || name.trim().lowercase() in TeamNames.DEFAULT_US || name.trim().lowercase() in TeamNames.DEFAULT_THEM) return
        into += listOf(n, "point $n", "$n point", "$n wins", "$n win", "point for $n", "punto $n", "punto para $n", "punto de $n",
            "$n scored", "$n scores", "$n won", "$n got it", "$n won the point", "$n scored again", "marca $n", "$n marca")
        if (' ' !in n) words += n
    }

    /** [armed] is true shortly after the wake word was heard on its own. */
    fun parse(utterance: String, armed: Boolean = false): Heard {
        val n = normalize(utterance)
        if (n.isEmpty()) return Heard.Chatter
        val rest = stripWake(n)
        if (rest == null) {
            if (requireWake && !armed) return Heard.Chatter
            if (armed) return command(n, loose = true)?.let { Heard.Cmd(it) } ?: Heard.NotUnderstood(n)
            // No wake word: only plain, explicit commands. Score words ("thirty fifteen", "deuce", "game")
            // are how the umpire itself talks, so they never score here, and a point must name a team or say "point" / "scored".
            return when (val c = command(n, loose = false)) {
                null, is Command.ScoreCall, is Command.ServePoint -> Heard.Chatter
                is Command.Point -> if (explicitPoint(n)) Heard.Cmd(c) else Heard.Chatter
                else -> Heard.Cmd(c)
            }
        }
        if (rest.isEmpty()) return Heard.WakeOnly
        return command(rest, loose = true)?.let { Heard.Cmd(it) } ?: Heard.NotUnderstood(rest)
    }

    private val teamNames: List<String> = (listOf("team a", "team b", "equipo a", "equipo b", "team", "equipo", "pareja", "teammate") +
        listOf(names.us, names.them).map { normalize(it) }.filter { it.isNotBlank() })

    /** Without the wake word a point needs a team name or a scoring word, never just "us", "won" or "ellos". */
    private fun explicitPoint(n: String): Boolean {
        val words = n.split(' ')
        if (words.any { it in POINT_WORDS }) return true
        val padded = " $n "
        return teamNames.any { padded.contains(" $it ") }
    }

    /** Looks at the recognizer's top alternatives and keeps the most useful reading. */
    fun parseAlternatives(alternatives: List<String>, armed: Boolean = false): Heard {
        if (alternatives.isEmpty()) return Heard.Chatter
        val results = alternatives.take(3).map { parse(it, armed) }
        results.firstOrNull { it is Heard.Cmd }?.let { cmd ->
            // Without a wake word, only trust lower alternatives when the top result is short.
            val viaWake = requireWake || armed
            if (viaWake || results[0] is Heard.Cmd || normalize(alternatives[0]).split(' ').size <= 2) return cmd
        }
        results.firstOrNull { it is Heard.WakeOnly }?.let { return it }
        results.firstOrNull { it is Heard.NotUnderstood }?.let { return it }
        return Heard.Chatter
    }

    /** Returns the text after the wake word, "" for the wake word alone, or null when there is none. */
    private fun stripWake(n: String): String? {
        var s = n
        for (lead in LEAD_INS) if (s.startsWith("$lead ")) { s = s.removePrefix("$lead "); break }
        for (w in wake) {
            if (s == w) return ""
            if (s.startsWith("$w ")) return s.removePrefix("$w ").trim()
        }
        // Near misses of a one-word wake word: "cucoo", "gamjah", "goomah". Never an ordinary word.
        val first = s.substringBefore(' ')
        if (first.length >= 4 && first !in NOT_WAKE && fuzzyWake.any { it.length >= 4 && closeEnough(first, it) }) {
            return s.substringAfter(' ', "").trim()
        }
        return null
    }

    private val fuzzyWake = wake.filter { ' ' !in it }

    /** [loose] (only after the wake word) also accepts free wording such as "we got that one". */
    private fun command(text: String, loose: Boolean): Command? {
        val size = text.split(' ').size
        if (size > 16) return null
        var n = " $text "
        for ((from, to) in TEAM_ALIASES) n = n.replace(" $from ", " $to ")
        n = n.trim()
        for (p in POLITE) n = n.removeSuffix(" $p").removePrefix("$p ")
        n = n.trim()
        EXACT[n]?.let { return it }
        // Long sentences are only ever language or serve settings ("I'll speak English but say the scores in Spanish").
        if (loose) language(n)?.let { return it }
        if (size > 8) return if (loose) looseServe(n) else null
        point(n)?.let { return it }
        // "our point smash", "punto suyo red", "lose double fault"
        for (reason in REASONS) {
            if (n.endsWith(" $reason")) {
                val head = n.removeSuffix(" $reason").trim()
                point(head)?.let { return it.copy(reason = reason) }
            }
        }
        scoreCall(n)?.let { return it }
        if (!loose) return null
        return looseServe(n) ?: loosePoint(n)
    }

    /**
     * "Change serve to start with team B", "team B serves first", "they start", "empieza sacando el equipo B".
     * A start word means the first server of the match; without one it is the server right now.
     */
    private fun looseServe(n: String): Command? {
        val words = n.split(' ')
        if (words.any { it in NEGATIONS || it in WIN_WORDS || it in LOSE_WORDS }) return null
        val start = words.any { it in START_WORDS } || " $n ".contains(" first ")
        val serve = words.any { it in SERVE_WORDS }
        if (!start && !serve) return null
        val a = " $n ".contains(" team a ") || words.any { it in LOOSE_US } || words.any { it in US_SERVE_VERBS }
        val b = " $n ".contains(" team b ") || words.any { it in LOOSE_THEM } || words.any { it in THEM_SERVE_VERBS }
        val team = when {
            a && !b -> Team.US
            b && !a -> Team.THEM
            // "change serve to team b": both may appear only when one is the target after "to / with / a / con".
            else -> targetTeam(words) ?: return null
        }
        return if (start) Command.SetFirstServer(team) else Command.SetServer(team)
    }

    private fun targetTeam(words: List<String>): Team? {
        for (i in words.indices.reversed()) {
            if (words[i] in setOf("to", "with", "con", "para", "by", "por") || (words[i] == "a" && (i == 0 || words[i - 1] != "team"))) {
                val tail = words.drop(i + 1).joinToString(" ")
                if (tail.startsWith("team a")) return Team.US
                if (tail.startsWith("team b")) return Team.THEM
            }
        }
        return null
    }

    /**
     * Language switches. Each clause ("... but ...", "... y ...") is read on its own: a clause about how the
     * players talk ("I'll speak English", "escucha en inglés") sets the listening language, any other clause
     * ("scores in Spanish", "habla en español", "umpire in Spanish") the voice. "Everything in Spanish" sets both.
     */
    private fun language(n: String): Command.SetLanguage? {
        if (LANG_WORDS.keys.none { " $n ".contains(" $it ") }) return null
        var voice: Lang? = null
        var listen: Lang? = null
        for (clause in n.split(Regex(" (but|and|pero|y|while|mientras|then|luego) "))) {
            val words = clause.split(' ')
            val lang = words.firstNotNullOfOrNull { LANG_WORDS[it] } ?: continue
            if (words.any { it in NEGATIONS && it != "if" && it != "si" }) return null
            val both = words.any { it in BOTH_WORDS }
            val listenSide = words.any { it in LISTEN_CUES }
            when {
                both -> { voice = lang; listen = lang }
                listenSide -> listen = lang
                else -> voice = lang
            }
        }
        if (voice == null && listen == null) return null
        // Anything else in the sentence must be talk about language, not a point.
        val others = n.split(' ').filterNot {
            it in LANG_WORDS || it in LANG_FILLER || it in LISTEN_CUES || it in BOTH_WORDS || it in VOICE_CUES
        }
        if (others.size > 2) return null
        return Command.SetLanguage(voice, listen)
    }

    /**
     * Free wording after the wake word: "we got that one", "they scored again", "hemos ganado el punto".
     * Needs a clear side and a clear win/lose word; anything mixed or negated is refused.
     */
    private fun loosePoint(n: String): Command.Point? {
        val words = n.split(' ')
        if (words.any { it in NEGATIONS }) return null
        val us = words.any { it in LOOSE_US } || " $n ".contains(" team a ")
        val them = words.any { it in LOOSE_THEM } || " $n ".contains(" team b ")
        val win = words.any { it in WIN_WORDS }
        val lose = words.any { it in LOSE_WORDS }
        val usWin = words.any { it in US_WIN_VERBS }
        val usLose = words.any { it in US_LOSE_VERBS }
        val themWin = words.any { it in THEM_WIN_VERBS }
        val themLose = words.any { it in THEM_LOSE_VERBS }
        val forUs = (us && !them && win && !lose) || (them && !us && lose) || usWin || themLose
        val forThem = (them && !us && win && !lose) || (us && !them && lose) || themWin || usLose
        return when {
            forUs && !forThem -> Command.Point(Team.US)
            forThem && !forUs -> Command.Point(Team.THEM)
            else -> null
        }
    }

    private fun point(n: String): Command.Point? = when (n) {
        in usPhrases -> Command.Point(Team.US)
        in themPhrases -> Command.Point(Team.THEM)
        else -> null
    }

    /** Turns "forty fifteen", "40-15", "cuarenta iguales", "advantage us", "game" into score tokens. */
    private fun scoreCall(n: String): Command.ScoreCall? {
        var s = " $n ".replace(" team a ", " teama ").replace(" team b ", " teamb ")
        for ((phrase, token) in SCORE_PHRASES) s = s.replace(" $phrase ", " $token ")
        val out = ArrayList<String>()
        for (w in s.trim().split(' ').filter { it.isNotBlank() }) {
            when {
                w in FILLER -> {}
                w in SCORE_TOKENS -> out += w
                w == "teama" -> out += "us"
                w == "teamb" -> out += "them"
                w in usWords -> out += "us"
                w in themWords -> out += "them"
                SCORE_WORDS[w] != null -> out += SCORE_WORDS[w]!!
                w.all { it.isDigit() } -> out += splitDigits(w) ?: return null
                else -> return null
            }
        }
        if (out.isEmpty() || out.size > 4) return null
        // Must contain an actual score word; a bare "us" or "server" is not a score.
        if (out.none { it in SCORE_CORE || it[0].isDigit() }) return null
        return Command.ScoreCall(out)
    }

    /** "4015" -> 40 15, "150" -> 15 0, "3030" -> 30 30. Plain numbers stay as they are. */
    private fun splitDigits(w: String): List<String>? {
        val v = w.toIntOrNull() ?: return null
        if (v in POINT_VALUES || v <= 20) return listOf(v.toString())
        for (cut in 1 until w.length) {
            val a = w.substring(0, cut).toIntOrNull() ?: continue
            val b = w.substring(cut).toIntOrNull() ?: continue
            if (a in POINT_VALUES && b in POINT_VALUES) return listOf(a.toString(), b.toString())
        }
        return if (v < 100) listOf(v.toString()) else null
    }

    companion object {
        /** How speech recognizers tend to spell "cucu" in English and Spanish. */
        val DEFAULT_WAKE = listOf(
            // cucu / 쿠쿠 / 꾸꾸
            "cucu", "cu cu", "cuckoo", "cuckoos", "cuco", "cucú", "coo coo", "coocoo", "ku ku", "kuku", "koo koo", "kooku",
            "cuku", "kucu", "cucu's", "cooco", "cuckoo's", "coucou", "cou cou", "q q", "kuckoo", "cucko", "cuko",
            "coco", "coco's", "koko", "ko ko", "co co", "cookoo", "cukoo", "kukoo", "kuku's", "cuca", "cocu", "gugu", "goo goo",
            "googoo", "ggu ggu", "kkukku", "kku kku", "cucú cucú", "쿠쿠", "꾸꾸", "꾸꾸야", "쿠쿠야", "구구",
            // gamja / 감자
            "gamja", "gam ja", "gamza", "gamcha", "gamjah", "gum ja", "gumja", "gumjah", "kamja", "kam ja", "gamjia", "gamya",
            "come ja", "comja", "감자", "감자야",
            // guma / 구마 (goguma)
            "guma", "goo ma", "gooma", "goomah", "gumma", "gouma", "kuma", "kooma", "goguma", "go guma", "구마", "구마야", "고구마",
        ).map { normalize(it) }.distinct()

        /** Ordinary words one letter away from a wake word, never taken as one. */
        private val NOT_WAKE = setOf("cocoa", "coca", "cuba", "gamma", "comma", "puma", "duma", "kuna", "cuna", "luma", "gums",
            "cuca", "coach", "couch", "look", "cook", "book", "good", "game", "gamer", "games", "come", "coma", "gum", "kama", "karma",
            "goma", "coke", "cocos", "loco", "poco", "foco", "coto", "cono", "guru", "gaza", "kuna", "cucumber").filter { normalize(it) !in DEFAULT_WAKE }.toSet()

        /** Edit distance of at most one (one letter added, dropped or changed). */
        internal fun closeEnough(a: String, b: String): Boolean {
            if (a == b) return true
            if (kotlin.math.abs(a.length - b.length) > 1) return false
            var i = 0; var j = 0; var edits = 0
            while (i < a.length && j < b.length) {
                if (a[i] == b[j]) { i++; j++; continue }
                if (++edits > 1) return false
                when {
                    a.length > b.length -> i++
                    a.length < b.length -> j++
                    else -> { i++; j++ }
                }
            }
            return edits + (a.length - i) + (b.length - j) <= 1
        }
        private val LEAD_INS = listOf("hey", "ok", "okay", "oye", "hola", "eh")
        private val POLITE = listOf("please", "por favor", "now", "ahora")
        private val POINT_VALUES = setOf(0, 15, 30, 40)

        /** Every way a recognizer spells the two teams, folded to "team a" / "team b". */
        private val TEAM_ALIASES: List<Pair<String, String>> = listOf(
            "team a" to "team a", "team ay" to "team a", "team hey" to "team a", "team eh" to "team a", "team 8" to "team a",
            "teammate" to "team a", "tim a" to "team a", "equipo a" to "team a", "el equipo a" to "team a", "pareja a" to "team a",
            "team b" to "team b", "team be" to "team b", "team bee" to "team b", "team v" to "team b", "tim b" to "team b",
            "equipo b" to "team b", "el equipo b" to "team b", "equipo be" to "team b", "equipo v" to "team b", "pareja b" to "team b",
            // PadelPop: the halves are blue and red. Only together with a team or point word, so "red" alone never scores.
            "team blue" to "team a", "point blue" to "point team a", "blue point" to "point team a", "game blue" to "game team a",
            "advantage blue" to "advantage team a", "point for blue" to "point team a",
            "team red" to "team b", "point red" to "point team b", "red point" to "point team b", "game red" to "game team b",
            "advantage red" to "advantage team b", "point for red" to "point team b",
            "score a" to "point team a", "score b" to "point team b", "advantage a" to "advantage team a", "advantage b" to "advantage team b",
            "equipo azul" to "team a", "los azules" to "team a", "punto azul" to "punto team a", "punto azules" to "punto team a",
            "punto para azules" to "punto team a", "juego azul" to "juego team a", "juego azules" to "juego team a",
            "ventaja azul" to "ventaja team a", "ventaja azules" to "ventaja team a",
            "equipo rojo" to "team b", "los rojos" to "team b", "punto rojo" to "punto team b", "punto rojos" to "punto team b",
            "punto para rojos" to "punto team b", "juego rojo" to "juego team b", "juego rojos" to "juego team b",
            // Català: blaus i vermells
            "els blaus" to "team a", "punt blau" to "punt team a", "punt blaus" to "punt team a", "punt per als blaus" to "punt team a",
            "punt dels blaus" to "punt team a", "joc blaus" to "joc team a", "avantatge blaus" to "avantatge team a",
            "els vermells" to "team b", "punt vermell" to "punt team b", "punt vermells" to "punt team b", "punt per als vermells" to "punt team b",
            "punt dels vermells" to "punt team b", "joc vermells" to "joc team b", "avantatge vermells" to "avantatge team b",
            "ventaja a" to "ventaja team a", "ventaja b" to "ventaja team b", "ventaja roja" to "ventaja team b", "ventaja rojo" to "ventaja team b", "ventaja rojos" to "ventaja team b",
        ).sortedByDescending { it.first.length }
        private val NEGATIONS = setOf("not", "no", "dont", "didnt", "never", "nor", "ni", "nunca", "isnt", "wasnt", "if", "si", "maybe", "quiza")
        private val LOOSE_US = setOf("we", "our", "ours", "us", "i", "my", "mine", "nosotros", "nuestro", "nuestra", "mio", "yo")
        private val LOOSE_THEM = setOf("they", "their", "theirs", "them", "ellos", "suyo", "suya", "ellas")
        private val WIN_WORDS = setOf("point", "points", "score", "scores", "scored", "win", "wins", "won", "got", "get", "gets",
            "take", "takes", "took", "winner", "punto", "puntos", "gana", "tanto")
        private val LOSE_WORDS = setOf("lose", "loses", "lost", "missed", "miss", "error", "fault", "mistake", "failed", "fallo", "pierde")
        private val US_WIN_VERBS = setOf("ganamos", "marcamos", "anotamos", "ganado", "gane")
        private val US_LOSE_VERBS = setOf("perdimos", "fallamos", "perdido", "falle", "perdi")
        private val THEM_WIN_VERBS = setOf("ganan", "ganaron", "marcan", "marcaron", "anotan")
        private val THEM_LOSE_VERBS = setOf("fallan", "fallaron", "pierden", "perdieron")
        private val SCORE_CORE = setOf("deuce", "adv", "game", "set", "match", "all", "golden")

        private val START_WORDS = setOf("start", "starts", "started", "starting", "begin", "begins", "began", "beginning",
            "empieza", "empiezan", "empezamos", "empezar", "empezo", "empezaron", "comienza", "comienzan", "comenzamos", "inicia")
        private val SERVE_WORDS = setOf("serve", "serves", "serving", "served", "server", "service", "saque", "saca", "sacan",
            "sacamos", "sacar", "sacando", "saco", "servicio", "sirve", "sirven")
        private val US_SERVE_VERBS = setOf("sacamos", "empezamos", "comenzamos", "saco")
        private val THEM_SERVE_VERBS = setOf("sacan", "empiezan", "comienzan", "sirven")

        private val LANG_WORDS: Map<String, Lang> = mapOf(
            "english" to Lang.EN, "ingles" to Lang.EN, "inglish" to Lang.EN,
            "spanish" to Lang.ES, "espanol" to Lang.ES, "castellano" to Lang.ES, "spain" to Lang.ES,
            "catalan" to Lang.CA, "catala" to Lang.CA, "korean" to Lang.KO, "coreano" to Lang.KO, "한국어" to Lang.KO,
            "bisaya" to Lang.CEB, "cebuano" to Lang.CEB, "visayan" to Lang.CEB, "binisaya" to Lang.CEB,
        )
        /** Words that say the sentence is about how the players speak. */
        private val LISTEN_CUES = setOf("i", "ill", "im", "we", "well", "were", "listen", "listening", "hear", "understand",
            "escucha", "escuchame", "escuchar", "hablo", "hablamos", "hablare", "entiende", "entiendeme", "yo", "nosotros", "commands", "comandos", "mic", "micro")
        private val VOICE_CUES = setOf("speak", "speaks", "say", "says", "call", "calls", "umpire", "speaker", "scores", "score",
            "announce", "announcer", "voice", "talk", "read", "habla", "hablas", "di", "dime", "canta", "marcador", "voz",
            "arbitro", "puntos", "anuncia", "lee", "you", "tu", "your")
        private val BOTH_WORDS = setOf("everything", "all", "todo", "switch", "change", "cambia", "cambiar", "mode", "modo", "app")
        private val LANG_FILLER = setOf("in", "en", "to", "the", "a", "will", "please", "por", "favor", "for", "of", "de", "el",
            "la", "los", "las", "con", "with", "now", "ahora", "from", "desde", "only", "solo", "it", "its", "be", "lo", "al",
            "but", "and", "pero", "y", "while", "mientras", "then", "luego", "keep", "stay", "is", "are", "language", "idioma",
            "say", "said", "que", "me", "te", "le", "les", "us", "them")

        private val US = setOf(
            "our point", "point us", "point for us", "point to us", "us point", "us", "ours", "point ours", "we win", "we won",
            "win", "won", "we got it", "we take it", "point our", "mine", "my point", "we scored", "we score", "our score",
            "our scores", "we got the point", "we got the score", "we got that", "we got one", "we won the point", "we won it",
            "we take the point", "score for us", "one for us", "team a", "point team a", "team a point",
            "point for team a", "point to team a", "team a wins", "team a scored", "team a scores", "point a",
            "team a won", "team a won it", "team a wins the point", "team a won the point", "team a got it", "team a gets it",
            "team a takes it", "team a scored again", "team a scored the point", "team a scored that one", "team a got the point",
            "team a has scored", "team a gets the point", "another one team a", "team a again", "team a one more",
            "marca team a", "team a marca", "team a ha marcado", "punto otra vez team a", "otro punto team a", "otro para team a",
            // Español
            "punto nuestro", "punto a", "nuestro punto", "nuestro", "nosotros", "punto nosotros", "punto para nosotros", "ganamos",
            "ganado", "para nosotros", "el punto es nuestro", "punto a favor", "mio", "punto mio", "hemos ganado", "marcamos",
            "anotamos", "tanto nuestro", "ganamos el punto", "nos lo llevamos", "punto team a", "punto para team a", "gana team a",
            // Català
            "punt nostre", "nostre", "el punt es nostre", "punt per nosaltres", "nosaltres", "punt a favor", "guanyem", "hem guanyat",
            "hem guanyat el punt", "punt team a", "punt per a team a", "guanya team a",
            // 한국어
            "우리 포인트", "우리 점수", "우리 득점", "우리", "우리꺼", "우리 거", "포인트 우리", "우리가 이겼어", "우리 팀 포인트",
            "블루 포인트", "블루 득점", "블루 점수", "블루 팀", "블루팀", "블루 팀 포인트", "포인트 블루",
            // Bisaya (and the Filipino a phone may hear)
            "among puntos", "amo", "amoa", "amo ni", "puntos namo", "kami", "nidaog mi", "daog mi", "puntos sa asul", "puntos asul",
            "asul puntos", "punto namin", "amin", "sa amin", "atin", "puntos para sa amo",
        ).map { normalize(it) }.toSet()
        private val THEM = setOf(
            "their point", "point them", "point for them", "point to them", "them point", "them", "theirs", "point theirs",
            "they win", "they won", "lose", "lost", "we lose", "we lost", "they got it", "point their", "yours", "your point",
            "they scored", "they score", "their score", "their scores", "they got the point", "they got the score", "they got that",
            "they got one", "they won the point", "they won it", "they take the point", "we lost the point", "we lost it",
            "we missed", "score for them", "one for them", "team b", "point team b", "team b point", "point for team b",
            "point to team b", "team b wins", "team b scored", "team b scores", "point b",
            "team b won", "team b won it", "team b wins the point", "team b won the point", "team b got it", "team b gets it",
            "team b takes it", "team b scored again", "team b scored the point", "team b scored that one", "team b got the point",
            "team b has scored", "team b gets the point", "another one team b", "team b again", "team b one more",
            "marca team b", "team b marca", "team b ha marcado", "punto otra vez team b", "otro punto team b", "otro para team b",
            // Español
            "punto suyo", "punto b", "su punto", "suyo", "ellos", "punto ellos", "punto para ellos", "punto de ellos", "perdimos",
            "perdido", "para ellos", "ganan ellos", "el punto es suyo", "punto en contra", "tuyo", "punto tuyo", "hemos perdido",
            "han ganado", "marcan ellos", "tanto suyo", "perdimos el punto", "se lo llevan", "fallamos", "punto team b",
            "punto para team b", "gana team b",
            // Català
            "punt seu", "seu", "el punt es seu", "punt per ells", "ells", "punt en contra", "perdem", "hem perdut", "hem perdut el punt",
            "punt team b", "punt per a team b", "guanya team b",
            // 한국어
            "상대 포인트", "상대 점수", "상대 득점", "상대", "상대꺼", "상대 거", "포인트 상대", "그쪽 포인트", "상대 팀 포인트",
            "레드 포인트", "레드 득점", "레드 점수", "레드 팀", "레드팀", "레드 팀 포인트", "포인트 레드",
            // Bisaya
            "ilang puntos", "ila", "ilaha", "puntos nila", "sila", "nidaog sila", "daog sila", "puntos sa pula", "puntos pula",
            "pula puntos", "punto nila", "kanila", "sa kanila", "puntos para sa ila",
        ).map { normalize(it) }.toSet()
        private val POINT_WORDS = setOf("point", "scored", "scores", "score", "punto", "tanto", "marcamos", "marcan", "marcaron", "anotamos", "anotan",
            "punt", "포인트", "득점", "점수", "puntos")
        private val US_WORDS = setOf("us", "our", "ours", "we", "nosotros", "nuestro", "nuestra", "nuestros", "nosaltres", "nostre", "우리", "amo", "kami")
        private val THEM_WORDS = setOf("them", "their", "theirs", "they", "ellos", "suyo", "suya", "suyos", "ells", "seu", "상대", "ila", "sila")

        val REASONS = listOf(
            "double fault", "smash", "volley", "lob", "winner", "ace", "net", "out", "error", "glass", "wall", "fence",
            "bandeja", "vibora", "return", "drop shot", "unforced", "chiquita", "bajada", "let cord", "body",
            // Español
            "doble falta", "remate", "volea", "globo", "ganador", "red", "fuera", "cristal", "pared", "reja", "resto",
            "dejada", "saque", "no forzado", "por tres", "por cuatro",
        )

        private fun q(x: Question) = Command.Ask(x)
        private val EXACT: Map<String, Command> = buildMap {
            fun add(c: Command, vararg p: String) = p.forEach { put(normalize(it), c) }
            add(q(Question.SCORE), "score", "the score", "what's the score", "what is the score", "current score", "tell me the score",
                "whats the score now", "how are we doing", "who's winning", "who is winning", "where are we", "full score", "read the score",
                "marcador", "el marcador", "cómo vamos", "cuánto vamos", "resultado", "qué marcador", "cómo va el marcador",
                "quién gana", "quién va ganando", "dime el marcador", "cómo va", "a cuánto vamos", "cuál es el marcador")
            add(q(Question.SETS), "sets", "what set", "what set is it", "which set", "what is the set", "what's the set", "set score",
                "how many sets", "what set are we in", "which set is it", "the sets",
                "qué set", "en qué set estamos", "qué set es", "cuántos sets", "cómo vamos de sets", "los sets", "en qué set vamos")
            add(q(Question.GAMES), "games", "what's the game score", "game score", "how many games", "what game", "the games", "games score",
                "what are the games", "juegos", "cuántos juegos", "cómo vamos de juegos", "los juegos", "qué juego", "marcador de juegos")
            add(q(Question.SERVER), "who serves", "who's serving", "who is serving", "whose serve", "whose serve is it", "serve", "server",
                "who has the serve", "whose turn to serve", "who serves now",
                "quién saca", "de quién es el saque", "saque", "quién sirve", "a quién le toca sacar", "quién tiene el saque", "quién saca ahora")
            add(q(Question.TIME), "how long", "match time", "how long have we played", "time", "how long have we been playing", "duration",
                "cuánto llevamos", "tiempo", "cuánto tiempo llevamos", "tiempo de partido", "duración")
            add(q(Question.POINTS), "points", "stats", "statistics", "points won", "how many points", "total points", "who has more points",
                "estadísticas", "puntos ganados", "cuántos puntos", "puntos totales", "puntos")
            add(q(Question.REPEAT), "repeat", "say again", "again", "repeat that", "say that again", "pardon", "what did you say", "come again",
                "repite", "otra vez", "repetir", "repítelo", "qué has dicho", "cómo dices")
            add(q(Question.HELP), "help", "commands", "what can i say", "ayuda", "comandos", "qué puedo decir")
            add(Command.Undo, "undo", "undo that", "undo point", "undo last", "undo last point", "go back", "take it back", "take that back",
                "wrong", "mistake", "my mistake", "cancel that", "cancel", "delete that", "remove that", "remove last point", "scratch that",
                "deshacer", "deshaz", "borrar", "borra", "anular", "anula", "deshacer punto", "atrás", "me equivoqué", "corrige", "corregir",
                "quita el punto", "borra el punto", "cancelar", "cancela", "error mío")
            add(Command.SetServer(Team.US), "we serve", "our serve", "we are serving", "we're serving", "serve us", "our service", "i serve", "team a serves", "team a serve",
                "team a to serve", "serve team a", "team a serving",
                "saca team a", "sacamos nosotros", "sacamos", "saque nuestro", "nuestro saque", "saco yo", "nos toca sacar")
            add(Command.SetFirstServer(Team.US), "team a starts", "team a starts serving", "we start", "we start serving", "start with team a",
                "team a serves first", "team a first", "we serve first", "we started", "we started serving", "team a started",
                "empieza team a", "empezamos nosotros", "empezamos sacando", "empezamos", "empieza sacando team a", "empezamos con team a")
            add(Command.SetServer(Team.THEM), "they serve", "their serve", "they are serving", "they're serving", "serve them", "their service", "team b serves",
                "team b serve", "team b to serve", "serve team b", "team b serving",
                "saca team b", "sacan ellos", "sacan", "saque suyo", "su saque", "les toca sacar")
            add(Command.SetFirstServer(Team.THEM), "team b starts", "team b starts serving", "they start", "they start serving", "start with team b",
                "team b serves first", "team b first", "they serve first", "they started", "they started serving", "team b started",
                "empieza team b", "empiezan ellos", "empiezan sacando", "empiezan", "empieza sacando team b", "empezamos con team b")
            add(Command.Do(Action.LET), "let", "replay", "replay the point", "play a let", "play it again", "let ball", "play two", "repeat the point",
                "se repite", "repetir punto", "se repite el punto", "repetimos", "repetimos el punto", "bola nula", "nulo")
            add(Command.Do(Action.QUIET), "quiet", "mute", "silence", "be quiet", "quiet mode", "only games", "stop calling points",
                "silencio", "calla", "cállate", "modo silencio", "solo juegos", "no cantes los puntos")
            add(Command.Do(Action.SPEAK), "speak", "unmute", "call every point", "call the points", "talk", "every point",
                "habla", "canta los puntos", "canta todos los puntos", "todos los puntos", "quita el silencio")
            add(Command.Do(Action.STOP_LISTENING), "stop listening", "stop", "pause", "pause listening", "mic off", "microphone off", "go to sleep",
                "deja de escuchar", "para de escuchar", "pausa", "apaga el micro", "apaga el micrófono", "micro apagado", "duerme")
            add(Command.Do(Action.NEW_MATCH), "new match", "start new match", "start a new match", "new game", "restart", "restart match",
                "reset", "reset match", "start over", "nuevo partido", "partido nuevo", "empezar de nuevo", "reiniciar", "reinicia",
                "reiniciar partido", "empezar partido")
            add(Command.Do(Action.CONFIRM), "confirm", "confirmed", "yes confirm", "i confirm", "do it", "confirmar", "confirmo", "confirmado",
                "sí confirmo", "hazlo", "adelante")
            add(Command.Do(Action.SWAP_SERVER), "switch server", "swap server", "wrong server", "change server", "switch serve", "swap serve",
                "other server", "change serve", "cambia el saque", "cambiar saque", "cambio de saque", "saque equivocado", "saca el otro")
            add(Command.Do(Action.GOLDEN_RULE), "golden point rules", "use golden point", "play golden point", "golden point mode",
                "golden rules", "no advantage", "no ad", "jugamos con punto de oro", "con punto de oro", "modo punto de oro", "sin ventajas")
            add(Command.Do(Action.ADVANTAGE_RULE), "advantage rules", "use advantage", "play advantage", "advantage mode", "classic rules",
                "classic scoring", "play with advantage", "jugamos con ventajas", "con ventajas", "modo ventajas", "reglas clásicas")
            add(Command.SetLanguage(Lang.ES, null), "speak spanish", "speak in spanish", "umpire in spanish", "scores in spanish",
                "spanish voice", "spanish umpire", "habla en espanol", "habla espanol", "en espanol", "marcador en espanol")
            add(Command.SetLanguage(Lang.EN, null), "speak english", "speak in english", "umpire in english", "scores in english",
                "english voice", "english umpire", "habla en ingles", "habla ingles", "en ingles", "marcador en ingles")
            add(Command.SetLanguage(Lang.CA, null), "speak catalan", "speak in catalan", "umpire in catalan", "catalan voice",
                "habla en catalan", "en catalan", "parla en catala", "en catala", "parla catala")
            add(Command.SetLanguage(Lang.KO, null), "speak korean", "speak in korean", "umpire in korean", "korean voice",
                "habla en coreano", "한국어로", "한국어로 말해", "한국어로 해줘")
            add(Command.SetLanguage(Lang.CEB, null), "speak bisaya", "speak in bisaya", "umpire in bisaya", "bisaya voice", "speak cebuano",
                "bisaya na", "binisaya na", "sa bisaya")
            // Català, 한국어, Bisaya
            add(q(Question.SCORE), "com anem", "quin es el marcador", "resultat", "com va", "스코어", "점수", "몇 대 몇", "스코어 알려줘",
                "지금 스코어", "현재 스코어", "iskor", "unsa ang iskor", "unsay iskor", "pila na", "pila na ang iskor")
            add(q(Question.SETS), "quin set", "en quin set som", "몇 세트", "세트 스코어", "unsa nga set", "pila na ang set")
            add(q(Question.GAMES), "jocs", "quants jocs", "게임 스코어", "몇 게임", "pila na ang game", "pila na ang games")
            add(q(Question.SERVER), "qui treu", "de qui es el servei", "a qui li toca treure", "누가 서브", "서브 누구", "누구 서브",
                "kinsa mo serve", "kinsa ang mo serve", "kinsay mo serve")
            add(q(Question.REPEAT), "repeteix", "una altra vegada", "com dius", "다시 말해줘", "뭐라고", "다시", "unsa to", "usba")
            add(q(Question.HELP), "ajuda", "que puc dir", "도움말", "도움", "명령어", "tabang")
            add(Command.Undo, "desfer", "desfes", "esborra", "enrere", "corregeix", "m he equivocat", "취소", "되돌리기", "되돌려",
                "실수", "잘못했어", "bawi", "sayop", "kanselahon", "i undo")
            add(Command.Do(Action.LET), "es repeteix", "repetir punt", "repetim", "렛", "다시 하기", "포인트 다시", "usba ang puntos")
            add(Command.Do(Action.QUIET), "silenci", "nomes jocs", "조용히", "게임만", "hilom", "games ra")
            add(Command.Do(Action.SPEAK), "parla", "cada punt", "모든 포인트", "말해", "matag puntos")
            add(Command.Do(Action.NEW_MATCH), "partit nou", "nou partit", "새 경기", "새 게임", "새로 시작", "bag ong duwa", "bag ong game")
            add(Command.Do(Action.CONFIRM), "confirmar", "confirmo", "확인", "확인해", "네 확인", "sige", "sige confirm")
            add(Command.Do(Action.LOUDER), "mes fort", "크게", "더 크게", "kusog pa", "kusog")
            add(Command.Do(Action.SOFTER), "mes fluix", "작게", "더 작게", "hinay", "hinay hinay")
            add(Command.Do(Action.ONE_MORE_SET), "un set mes", "un altre set", "한 세트 더", "usa pa ka set")
            add(Command.Do(Action.LOUDER), "louder", "volume up", "speak up", "speak louder", "turn it up", "más alto", "sube el volumen",
                "más volumen", "más fuerte")
            add(Command.Do(Action.SOFTER), "softer", "volume down", "quieter", "speak softer", "turn it down", "más bajo", "baja el volumen",
                "menos volumen")
            add(Command.Do(Action.ONE_MORE_SET), "one more set", "another set", "play another set", "lets play another set",
                "add a set", "add another set", "extra set", "one more", "keep playing", "we keep playing", "lets keep playing",
                "otro set", "un set más", "uno más", "un set mas", "jugamos otro set", "seguimos jugando", "seguimos", "otro más",
                "añade un set", "un set extra")
            add(Command.ServePoint(true, "ace"), "ace", "service winner", "saque directo", "punto de saque")
            add(Command.ServePoint(false, "double fault"), "double fault", "double", "doble falta", "doble")
        }

        /** Multi-word score phrases, replaced before tokenising. */
        private val SCORE_PHRASES: List<Pair<String, String>> = listOf(
            "game set and match" to "match", "game set match" to "match", "juego set y partido" to "match",
            "game and set" to "set", "juego y set" to "set",
            "golden point" to "golden", "punto de oro" to "golden", "punto oro" to "golden", "punt d or" to "golden", "골든 포인트" to "golden",
            "joc set i partit" to "match", "게임 세트 앤 매치" to "match", "game set ug match" to "match",
            "ad in" to "adv server", "ad out" to "adv receiver", "advantage in" to "adv server", "advantage out" to "adv receiver",
            "advantage server" to "adv server", "advantage receiver" to "adv receiver",
            "ventaja al saque" to "adv server", "ventaja al resto" to "adv receiver",
            "all square" to "all", "a piece" to "all",
        ).sortedByDescending { it.first.length }

        private val SCORE_TOKENS = setOf("deuce", "adv", "game", "set", "match", "all", "golden", "server", "receiver", "us", "them")
        private val FILLER = setOf("to", "for", "a", "the", "is", "its", "it", "and", "para", "de", "el", "la", "es", "y", "por", "al",
            "i", "대", "ug", "sa", "ang")
        private val SCORE_WORDS: Map<String, String> = buildMap {
            fun add(token: String, vararg w: String) = w.forEach { put(normalize(it), token) }
            add("0", "love", "zero", "nil", "nothing", "nada", "cero")
            add("15", "fifteen", "quince")
            add("30", "thirty", "treinta")
            add("40", "forty", "fourty", "cuarenta")
            add("deuce", "deuce", "juice", "deuces", "iguales", "igualados", "empate")
            add("adv", "advantage", "ad", "add", "ventaja", "advantages")
            add("game", "game", "juego")
            add("match", "match", "partido")
            add("all", "all", "apiece", "each")
            // Català, 한국어, Bisaya
            add("0", "zero", "러브", "영", "sero")
            add("15", "quinze", "피프틴")
            add("30", "trenta", "서티")
            add("40", "quaranta", "포티")
            add("deuce", "iguals", "듀스", "tabla")
            add("adv", "avantatge", "어드밴티지")
            add("game", "joc", "게임")
            add("match", "partit", "매치")
            add("all", "올")
            // Tiebreak numbers
            listOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
                "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "sixteen" to 16, "seventeen" to 17,
                "eighteen" to 18, "nineteen" to 19, "twenty" to 20,
                "uno" to 1, "un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8,
                "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "dieciséis" to 16,
                "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20,
                "u" to 1, "quatre" to 4, "cinc" to 5, "sis" to 6, "vuit" to 8, "nou" to 9, "deu" to 10,
                "일" to 1, "이" to 2, "삼" to 3, "사" to 4, "오" to 5, "육" to 6, "칠" to 7, "팔" to 8, "구" to 9, "십" to 10,
                "usa" to 1, "duha" to 2, "tulo" to 3, "upat" to 4, "lima" to 5, "unom" to 6, "pito" to 7, "walo" to 8, "siyam" to 9, "napulo" to 10,
            ).forEach { (w, v) -> put(normalize(w), v.toString()) }
        }

        /** Lowercase, accents dropped (Hangul kept whole), punctuation to spaces. */
        fun normalize(s: String): String = Platform.stripAccents(s.lowercase())
            .replace("’", "'")
            .replace(Regex("(\\d)\\s*[-:–]\\s*(\\d)"), "$1 $2")
            .replace(Regex("(\\d)\\s*대\\s*(\\d)"), "$1 대 $2")
            .replace(Platform.notWordChars, " ")
            .replace("'", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

/** What a spoken score ("forty fifteen", "deuce", "game") means for the current match. */
sealed interface ScoreCallResult {
    /** Exactly one team winning the next rally produces the stated score. */
    data class Award(val team: Team) : ScoreCallResult
    /** The stated score is already the score. */
    data object AlreadyCurrent : ScoreCallResult
    /** Either team winning would fit (e.g. "forty" at 30–30). */
    data object Ambiguous : ScoreCallResult
    data object NoMatch : ScoreCallResult
}

/**
 * Resolves a spoken score by comparing it with the two possible next states of the deterministic
 * engine. It never jumps more than one rally, so a misheard call cannot corrupt the score.
 */
object ScoreCallResolver {
    fun resolve(state: MatchState, tokens: List<String>, order: CallOrder): ScoreCallResult {
        if (state.isOver) return ScoreCallResult.NoMatch
        val us = strength(PadelScoring.award(state, Team.US), tokens, order)
        val them = strength(PadelScoring.award(state, Team.THEM), tokens, order)
        return when {
            us > them -> ScoreCallResult.Award(Team.US)
            them > us -> ScoreCallResult.Award(Team.THEM)
            us > 0 -> ScoreCallResult.Ambiguous
            pointForms(state, order, changed = null, servedBy = state.server).any { it.first == tokens } -> ScoreCallResult.AlreadyCurrent
            else -> ScoreCallResult.NoMatch
        }
    }

    /** 0 = does not describe this outcome; higher = more explicit match. */
    private fun strength(t: Transition, tokens: List<String>, order: CallOrder): Int {
        val w = t.pointWinner
        val who = if (w == Team.US) "us" else "them"
        val side = if (t.before.server == w) "server" else "receiver"
        val forms = ArrayList<Pair<List<String>, Int>>()
        if (t.gameWinner != null) {
            forms += listOf("game") to 2
            forms += listOf("game", who) to 3
            forms += listOf(who, "game") to 3
            forms += listOf("game", side) to 3
            if (t.setWinner != null) {
                forms += listOf("set") to 2; forms += listOf("set", who) to 3; forms += listOf(who, "set") to 3
                forms += listOf("game", "set") to 2
            }
            if (t.matchWinner != null) {
                forms += listOf("match") to 2; forms += listOf("match", who) to 3; forms += listOf(who, "match") to 3
            }
        } else forms += pointForms(t.after, order, changed = w, servedBy = t.before.server)
        return forms.filter { it.first == tokens }.maxOfOrNull { it.second } ?: 0
    }

    /** All the ways people say a mid-game score. */
    private fun pointForms(s: MatchState, order: CallOrder, changed: Team?, servedBy: Team): List<Pair<List<String>, Int>> {
        val out = ArrayList<Pair<List<String>, Int>>()
        // The team that served the rally says its own score first (matters in tiebreaks, where the serve moves).
        val first = if (order == CallOrder.SERVER_FIRST) servedBy else Team.US
        fun label(t: Team) = if (s.inTiebreak) s.points(t).toString() else s.pointLabel(t)
        val a = label(first)
        val b = label(first.other())
        if (!s.inTiebreak && s.isDeuce) {
            out += listOf("deuce") to 2
            out += listOf("40", "all") to 2
            out += listOf("40", "40") to 2
            out += listOf("40", "deuce") to 2 // "cuarenta iguales"
            out += listOf("all") to 1
            if (s.isGoldenPoint) { out += listOf("golden") to 2; out += listOf("deuce", "golden") to 2 }
            return out
        }
        s.advantage?.let { adv ->
            val who = if (adv == Team.US) "us" else "them"
            val side = if (s.server == adv) "server" else "receiver"
            out += listOf("adv", who) to 3
            out += listOf(who, "adv") to 3
            out += listOf("adv", side) to 3
            out += listOf("adv") to 2
            return out
        }
        if (a == b) {
            out += listOf(a, "all") to 2
            out += listOf(a, a) to 2
            out += listOf(a, "deuce") to 2 // "treinta iguales" tokenises as 30 + iguales
        } else {
            out += listOf(a, b) to 2
            out += listOf(b, a) to 1
            // "Cucu, forty": just the number that changed.
            if (changed != null) out += listOf(label(changed)) to 1
        }
        return out
    }
}

/**
 * Stops one spoken command from counting twice. Android can deliver the same final result twice,
 * and people sometimes repeat a command; both are rejected inside [windowMs]. Results that belong
 * to a recognition session that already produced a command are also rejected.
 */
class CommandGate(private val windowMs: Long = 2500) {
    private var lastKind: String? = null
    private var lastAt: Long = Long.MIN_VALUE / 2
    private val usedSessions = ArrayDeque<Long>()

    sealed interface Verdict {
        data object Accept : Verdict
        data class Reject(val why: String) : Verdict
    }

    fun check(cmd: Command, nowMs: Long, sessionId: Long): Verdict {
        if (sessionId in usedSessions) return Verdict.Reject("same recognition session")
        val kind = kind(cmd)
        if (kind == lastKind && nowMs - lastAt < windowMs) return Verdict.Reject("duplicate within ${windowMs}ms")
        // Any point right after another point is almost certainly an echo, not a real rally.
        if (kind.startsWith("point") && lastKind?.startsWith("point") == true && nowMs - lastAt < windowMs) {
            return Verdict.Reject("second point within ${windowMs}ms")
        }
        lastKind = kind
        lastAt = nowMs
        usedSessions.addLast(sessionId)
        while (usedSessions.size > 50) usedSessions.removeFirst()
        return Verdict.Accept
    }

    /** Taps and undo reset the window so a deliberate manual action is never blocked by a voice echo. */
    fun noteManualAction(nowMs: Long) {
        lastKind = null
        lastAt = nowMs - windowMs
    }

    private fun kind(c: Command): String = when (c) {
        is Command.Point -> "point-${c.team}"
        is Command.ServePoint -> "point-serve-${c.serverWins}"
        is Command.ScoreCall -> "point-call"
        is Command.Ask -> "ask-${c.what}"
        Command.Undo -> "undo"
        is Command.SetServer -> "server-${c.team}"
        is Command.SetFirstServer -> "first-server-${c.team}"
        is Command.SetLanguage -> "language-${c.voice}-${c.listen}"
        is Command.Do -> "do-${c.what}"
    }
}
