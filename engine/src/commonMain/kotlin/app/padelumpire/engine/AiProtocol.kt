package app.padelumpire.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The optional AI helper's contract. It is asked only after the wake word was heard and the built-in
 * parser could not read the rest, and it answers with a short list of actions in a fixed JSON shape.
 * Only text is sent: never audio, names of players or the match history.
 */
object AiProtocol {
    /** The cheapest current Claude model: a call costs a small fraction of a cent. */
    const val DEFAULT_MODEL = "claude-haiku-5-5"
    const val MAX_ACTIONS = 4

    val KINDS = listOf(
        "point", "ace", "double_fault", "undo", "set_server", "set_first_server", "ask", "let", "quiet", "speak",
        "stop_listening", "new_match", "confirm", "swap_server", "golden_rule", "advantage_rule", "louder", "softer",
        "one_more_set", "voice_language", "listen_language", "none",
    )
    private val ASKS = mapOf(
        "score" to Question.SCORE, "sets" to Question.SETS, "games" to Question.GAMES, "server" to Question.SERVER,
        "time" to Question.TIME, "points" to Question.POINTS, "repeat" to Question.REPEAT, "help" to Question.HELP,
    )

    val SYSTEM = """
You turn one spoken command for a padel scoring app into actions. The players said a wake word (cucu, gamja or guma),
then the words you get. Speech recognition may have misheard words, and the players may mix English and Spanish.

Teams: "team A" is the phone owner's side (we, us, our, nosotros). "team B" is the other side (they, them, their, ellos).

Return {"actions": [...]} with at most $MAX_ACTIONS actions, each {"kind", "team", "value"}:
- point (team A or B): one rally was won. "we lost" = point B, "they missed" = point A. At most one point.
- ace / double_fault: point to the server / receiver. team "none".
- undo: take back the last point.
- set_server (team): this team serves now. set_first_server (team): this team served first in the match ("start with team B").
- ask: value score, sets, games, server, time, points, repeat or help.
- let, quiet (only call games), speak (call every point), stop_listening, new_match, confirm, swap_server,
  golden_rule, advantage_rule, louder, softer, one_more_set (play another set / keep playing after the match).
- voice_language: value "en" or "es", the language the umpire speaks the scores in.
- listen_language: value "en" or "es", the language the players will speak commands in.
Use team "none" and value "" when they do not apply.

If the words are ordinary conversation, a question about something else, unclear, or only possibly a command,
return {"actions": [{"kind": "none", "team": "none", "value": ""}]}. Never guess a point.
""".trim()

    /** One user turn: the words after the wake word plus just enough state to resolve them. */
    fun userTurn(words: String, state: MatchState, names: TeamNames, voice: Lang, listen: Lang): String = buildString {
        appendLine("Words: \"${words.take(300)}\"")
        appendLine("Score now: ${ScoreText.compact(state)}; serving: ${if (state.server == Team.US) "team A" else "team B"}" +
            (if (state.isOver) "; match over" else ""))
        appendLine("Team A is also called \"${names.us.take(40)}\", team B \"${names.them.take(40)}\".")
        append("Umpire voice: ${voice.code}; players speak: ${listen.code}.")
    }

    /** JSON Schema for structured output, as plain maps and lists. */
    val SCHEMA: Map<String, Any> = mapOf(
        "type" to "object",
        "additionalProperties" to false,
        "required" to listOf("actions"),
        "properties" to mapOf(
            "actions" to mapOf(
                "type" to "array",
                "items" to mapOf(
                    "type" to "object",
                    "additionalProperties" to false,
                    "required" to listOf("kind", "team", "value"),
                    "properties" to mapOf(
                        "kind" to mapOf("type" to "string", "enum" to KINDS),
                        "team" to mapOf("type" to "string", "enum" to listOf("A", "B", "none")),
                        "value" to mapOf("type" to "string"),
                    ),
                ),
            ),
        ),
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Reads the model's answer into commands. Anything unknown or incomplete is dropped, a second point
     * is dropped (one utterance is one rally at most), and a broken answer gives an empty list.
     */
    fun parse(text: String): List<Command> {
        val root = runCatching { json.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull() ?: return emptyList()
        val actions = root["actions"] as? JsonArray ?: return emptyList()
        val out = ArrayList<Command>()
        var points = 0
        for (a in actions.take(MAX_ACTIONS)) {
            val o = a as? JsonObject ?: continue
            val kind = runCatching { o["kind"]?.jsonPrimitive?.content }.getOrNull() ?: continue
            val teamS = runCatching { o["team"]?.jsonPrimitive?.content }.getOrNull()
            val value = runCatching { o["value"]?.jsonPrimitive?.content }.getOrNull().orEmpty().lowercase().trim()
            val team = when (teamS?.uppercase()) { "A" -> Team.US; "B" -> Team.THEM; else -> null }
            val lang = when (value) { "en", "english" -> Lang.EN; "es", "spanish" -> Lang.ES; else -> null }
            val cmd: Command = when (kind) {
                "point" -> Command.Point(team ?: continue)
                "ace" -> Command.ServePoint(true, "ace")
                "double_fault" -> Command.ServePoint(false, "double fault")
                "undo" -> Command.Undo
                "set_server" -> Command.SetServer(team ?: continue)
                "set_first_server" -> Command.SetFirstServer(team ?: continue)
                "ask" -> Command.Ask(ASKS[value] ?: continue)
                "let" -> Command.Do(Action.LET)
                "quiet" -> Command.Do(Action.QUIET)
                "speak" -> Command.Do(Action.SPEAK)
                "stop_listening" -> Command.Do(Action.STOP_LISTENING)
                "new_match" -> Command.Do(Action.NEW_MATCH)
                "confirm" -> Command.Do(Action.CONFIRM)
                "swap_server" -> Command.Do(Action.SWAP_SERVER)
                "golden_rule" -> Command.Do(Action.GOLDEN_RULE)
                "advantage_rule" -> Command.Do(Action.ADVANTAGE_RULE)
                "louder" -> Command.Do(Action.LOUDER)
                "softer" -> Command.Do(Action.SOFTER)
                "one_more_set" -> Command.Do(Action.ONE_MORE_SET)
                "voice_language" -> Command.SetLanguage(lang ?: continue, null)
                "listen_language" -> Command.SetLanguage(null, lang ?: continue)
                else -> continue
            }
            if (cmd is Command.Point || cmd is Command.ServePoint) { if (++points > 1) continue }
            out += cmd
        }
        return merge(out)
    }

    /** "Voice Spanish" + "listen English" become one language change. */
    private fun merge(cmds: List<Command>): List<Command> {
        val langs = cmds.filterIsInstance<Command.SetLanguage>()
        if (langs.size < 2) return cmds
        val merged = Command.SetLanguage(langs.lastOrNull { it.voice != null }?.voice, langs.lastOrNull { it.listen != null }?.listen)
        val first = cmds.indexOfFirst { it is Command.SetLanguage }
        return cmds.filterIndexed { i, c -> c !is Command.SetLanguage || i == first }.map { if (it is Command.SetLanguage) merged else it }
    }
}
