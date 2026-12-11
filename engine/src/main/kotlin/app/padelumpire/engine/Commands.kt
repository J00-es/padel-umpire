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
    data class Do(val what: Action) : Command
}

enum class Question { SCORE, SETS, GAMES, SERVER, TIME, POINTS, REPEAT, HELP }
enum class Action {
    LET, QUIET, SPEAK, STOP_LISTENING, NEW_MATCH, CONFIRM, SWAP_SERVER, GOLDEN_RULE, ADVANTAGE_RULE, LOUDER, SOFTER,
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
        into += listOf(n, "point $n", "$n point", "$n wins", "$n win", "point for $n", "punto $n", "punto para $n", "punto de $n")
        if (' ' !in n) words += n
    }

    /** [armed] is true shortly after the wake word was heard on its own. */
    fun parse(utterance: String, armed: Boolean = false): Heard {
        val n = normalize(utterance)
        if (n.isEmpty()) return Heard.Chatter
        val rest = stripWake(n)
        if (rest == null) {
            if (requireWake && !armed) return Heard.Chatter
            return command(n, loose = armed)?.let { Heard.Cmd(it) } ?: if (armed) Heard.NotUnderstood(n) else Heard.Chatter
        }
        if (rest.isEmpty()) return Heard.WakeOnly
        return command(rest, loose = true)?.let { Heard.Cmd(it) } ?: Heard.NotUnderstood(rest)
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
        return null
    }

    /** [loose] (only after the wake word) also accepts free wording such as "we got that one". */
    private fun command(text: String, loose: Boolean): Command? {
        if (text.split(' ').size > 8) return null
        var n = " $text "
        for ((from, to) in TEAM_ALIASES) n = n.replace(" $from ", " $to ")
        n = n.trim()
        for (p in POLITE) n = n.removeSuffix(" $p").removePrefix("$p ")
        n = n.trim()
        EXACT[n]?.let { return it }
        point(n)?.let { return it }
        // "our point smash", "punto suyo red", "lose double fault"
        for (reason in REASONS) {
            if (n.endsWith(" $reason")) {
                val head = n.removeSuffix(" $reason").trim()
                point(head)?.let { return it.copy(reason = reason) }
            }
        }
        scoreCall(n)?.let { return it }
        return if (loose) loosePoint(n) else null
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
            "cucu", "cu cu", "cuckoo", "cuckoos", "cuco", "cucú", "coo coo", "coocoo", "ku ku", "kuku", "koo koo", "kooku",
            "cuku", "kucu", "cucu's", "cooco", "cuckoo's", "coucou", "cou cou", "q q", "kuckoo", "cucko", "cuko",
        ).map { normalize(it) }.distinct()
        private val LEAD_INS = listOf("hey", "ok", "okay", "oye", "hola", "eh")
        private val POLITE = listOf("please", "por favor", "now", "ahora")
        private val POINT_VALUES = setOf(0, 15, 30, 40)

        /** Every way a recognizer spells the two teams, folded to "team a" / "team b". */
        private val TEAM_ALIASES: List<Pair<String, String>> = listOf(
            "team a" to "team a", "team ay" to "team a", "team hey" to "team a", "team eh" to "team a", "team 8" to "team a",
            "teammate" to "team a", "tim a" to "team a", "equipo a" to "team a", "el equipo a" to "team a", "pareja a" to "team a",
            "team b" to "team b", "team be" to "team b", "team bee" to "team b", "team v" to "team b", "tim b" to "team b",
            "equipo b" to "team b", "el equipo b" to "team b", "equipo be" to "team b", "equipo v" to "team b", "pareja b" to "team b",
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

        private val US = setOf(
            "our point", "point us", "point for us", "point to us", "us point", "us", "ours", "point ours", "we win", "we won",
            "win", "won", "we got it", "we take it", "point our", "mine", "my point", "we scored", "we score", "our score",
            "our scores", "we got the point", "we got the score", "we got that", "we got one", "we won the point", "we won it",
            "we take the point", "score for us", "one for us", "team a", "point team a", "team a point",
            "point for team a", "point to team a", "team a wins", "team a scored", "team a scores", "point a",
            // Español
            "punto nuestro", "nuestro punto", "nuestro", "nosotros", "punto nosotros", "punto para nosotros", "ganamos",
            "ganado", "para nosotros", "el punto es nuestro", "punto a favor", "mio", "punto mio", "hemos ganado", "marcamos",
            "anotamos", "tanto nuestro", "ganamos el punto", "nos lo llevamos", "punto team a", "punto para team a", "gana team a",
        ).map { normalize(it) }.toSet()
        private val THEM = setOf(
            "their point", "point them", "point for them", "point to them", "them point", "them", "theirs", "point theirs",
            "they win", "they won", "lose", "lost", "we lose", "we lost", "they got it", "point their", "yours", "your point",
            "they scored", "they score", "their score", "their scores", "they got the point", "they got the score", "they got that",
            "they got one", "they won the point", "they won it", "they take the point", "we lost the point", "we lost it",
            "we missed", "score for them", "one for them", "team b", "point team b", "team b point", "point for team b",
            "point to team b", "team b wins", "team b scored", "team b scores", "point b",
            // Español
            "punto suyo", "su punto", "suyo", "ellos", "punto ellos", "punto para ellos", "punto de ellos", "perdimos",
            "perdido", "para ellos", "ganan ellos", "el punto es suyo", "punto en contra", "tuyo", "punto tuyo", "hemos perdido",
            "han ganado", "marcan ellos", "tanto suyo", "perdimos el punto", "se lo llevan", "fallamos", "punto team b",
            "punto para team b", "gana team b",
        ).map { normalize(it) }.toSet()
        private val US_WORDS = setOf("us", "our", "ours", "we", "nosotros", "nuestro", "nuestra", "nuestros")
        private val THEM_WORDS = setOf("them", "their", "theirs", "they", "ellos", "suyo", "suya", "suyos")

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
                "team a to serve", "serve team a", "team a serving", "team a starts", "team a starts serving", "we start", "we start serving",
                "saca team a", "empieza team a", "empezamos nosotros", "empezamos sacando", "sacamos nosotros", "sacamos", "saque nuestro", "nuestro saque", "saco yo", "nos toca sacar")
            add(Command.SetServer(Team.THEM), "they serve", "their serve", "they are serving", "they're serving", "serve them", "their service", "team b serves",
                "team b serve", "team b to serve", "serve team b", "team b serving", "team b starts", "team b starts serving", "they start",
                "they start serving", "saca team b", "empieza team b", "empiezan ellos", "empiezan sacando", "sacan ellos", "sacan", "saque suyo", "su saque", "les toca sacar")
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
            add(Command.Do(Action.LOUDER), "louder", "volume up", "speak up", "speak louder", "turn it up", "más alto", "sube el volumen",
                "más volumen", "más fuerte")
            add(Command.Do(Action.SOFTER), "softer", "volume down", "quieter", "speak softer", "turn it down", "más bajo", "baja el volumen",
                "menos volumen")
            add(Command.ServePoint(true, "ace"), "ace", "service winner", "saque directo", "punto de saque")
            add(Command.ServePoint(false, "double fault"), "double fault", "double", "doble falta", "doble")
        }

        /** Multi-word score phrases, replaced before tokenising. */
        private val SCORE_PHRASES: List<Pair<String, String>> = listOf(
            "game set and match" to "match", "game set match" to "match", "juego set y partido" to "match",
            "game and set" to "set", "juego y set" to "set",
            "golden point" to "golden", "punto de oro" to "golden", "punto oro" to "golden",
            "ad in" to "adv server", "ad out" to "adv receiver", "advantage in" to "adv server", "advantage out" to "adv receiver",
            "advantage server" to "adv server", "advantage receiver" to "adv receiver",
            "ventaja al saque" to "adv server", "ventaja al resto" to "adv receiver",
            "all square" to "all", "a piece" to "all",
        ).sortedByDescending { it.first.length }

        private val SCORE_TOKENS = setOf("deuce", "adv", "game", "set", "match", "all", "golden", "server", "receiver", "us", "them")
        private val FILLER = setOf("to", "for", "a", "the", "is", "its", "it", "and", "para", "de", "el", "la", "es", "y", "por", "al")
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
            // Tiebreak numbers
            listOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
                "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "sixteen" to 16, "seventeen" to 17,
                "eighteen" to 18, "nineteen" to 19, "twenty" to 20,
                "uno" to 1, "un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8,
                "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "dieciséis" to 16,
                "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20,
            ).forEach { (w, v) -> put(normalize(w), v.toString()) }
        }

        fun normalize(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace("’", "'")
            .replace(Regex("(\\d)\\s*[-:–]\\s*(\\d)"), "$1 $2")
            .replace(Regex("[^a-z0-9' ]"), " ")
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
        is Command.Do -> "do-${c.what}"
    }
}
