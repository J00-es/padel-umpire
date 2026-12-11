package app.padelumpire.engine

sealed interface Command {
    data class Point(val team: Team, val reason: String? = null) : Command
    data object Score : Command
    data object Undo : Command
}

/**
 * Strict voice-command matcher. The WHOLE utterance must be a command (optionally followed by
 * one reason word, e.g. "win smash"). Ordinary conversation never matches, because sentences
 * like "we lost the last one" are not an exact command phrase.
 */
class CommandParser(names: TeamNames = TeamNames()) {

    private val usPhrases = mutableSetOf(
        "win", "we win", "won", "we won", "winner us", "point us", "us point", "our point", "point to us", "us",
        "point ours", "ours",
    )
    private val themPhrases = mutableSetOf(
        "lose", "we lose", "lost", "we lost", "point them", "them point", "their point", "point to them", "them",
        "they win", "they won", "theirs", "point theirs",
    )
    private val scorePhrases = setOf(
        "score", "the score", "whats the score", "what is the score", "current score", "score please", "tell me the score",
        "what's the score",
    )
    private val undoPhrases = setOf("undo", "undo that", "undo point", "undo last", "undo last point", "go back")

    init {
        addNamePhrases(names.us, usPhrases)
        addNamePhrases(names.them, themPhrases)
        // A custom team name must never be claimed by both sides.
        val clash = usPhrases intersect themPhrases
        usPhrases.removeAll(clash); themPhrases.removeAll(clash)
    }

    private fun addNamePhrases(name: String, into: MutableSet<String>) {
        val n = normalize(name)
        if (n.isBlank() || n == "us" || n == "them") return
        into += n; into += "point $n"; into += "$n point"; into += "$n wins"; into += "$n win"
    }

    fun parse(utterance: String): Command? {
        val n = normalize(utterance)
        if (n.isEmpty() || n.split(' ').size > 5) return null
        if (n in scorePhrases) return Command.Score
        if (n in undoPhrases) return Command.Undo
        matchPoint(n)?.let { return it }
        // "win smash", "lose net", "lose double fault"
        for (reason in REASONS) {
            if (n.endsWith(" $reason")) {
                val head = n.removeSuffix(" $reason").trim()
                val p = matchPoint(head) ?: continue
                return p.copy(reason = reason)
            }
        }
        return null
    }

    private fun matchPoint(n: String): Command.Point? = when (n) {
        in usPhrases -> Command.Point(Team.US)
        in themPhrases -> Command.Point(Team.THEM)
        else -> null
    }

    /** Picks the first recognizer alternative that is a command; alternatives are only trusted for short top results. */
    fun parseAlternatives(alternatives: List<String>): Command? {
        if (alternatives.isEmpty()) return null
        parse(alternatives[0])?.let { return it }
        if (normalize(alternatives[0]).split(' ').size > 2) return null
        return alternatives.drop(1).take(2).firstNotNullOfOrNull { parse(it) }
    }

    companion object {
        val REASONS = listOf(
            "double fault", "smash", "volley", "lob", "winner", "ace", "net", "out", "error", "glass", "wall",
            "bandeja", "vibora", "return", "drop shot", "unforced",
        )

        fun normalize(s: String): String = s.lowercase()
            .replace("’", "'")
            .replace(Regex("[^a-z0-9' ]"), " ")
            .replace("'", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .let { if (it == "what s the score") "whats the score" else it }
    }
}

/**
 * Stops one spoken command from counting twice. Android can deliver the same final result twice,
 * and people sometimes repeat a command; both are rejected inside [windowMs]. Results that belong
 * to a recognition session that already produced a command are also rejected.
 */
class CommandGate(private val windowMs: Long = 2500) {
    private var lastCommand: Command? = null
    private var lastAt: Long = Long.MIN_VALUE / 2
    private val usedSessions = ArrayDeque<Long>()

    sealed interface Verdict {
        data object Accept : Verdict
        data class Reject(val why: String) : Verdict
    }

    fun check(cmd: Command, nowMs: Long, sessionId: Long): Verdict {
        if (sessionId in usedSessions) return Verdict.Reject("same recognition session")
        val sameKind = lastCommand?.let { kind(it) == kind(cmd) } ?: false
        if (sameKind && nowMs - lastAt < windowMs) return Verdict.Reject("duplicate within ${windowMs}ms")
        // Any point right after another point is almost certainly an echo, not a real rally.
        if (cmd is Command.Point && lastCommand is Command.Point && nowMs - lastAt < windowMs) {
            return Verdict.Reject("second point within ${windowMs}ms")
        }
        lastCommand = cmd
        lastAt = nowMs
        usedSessions.addLast(sessionId)
        while (usedSessions.size > 50) usedSessions.removeFirst()
        return Verdict.Accept
    }

    /** Taps and undo reset the window so a deliberate manual action is never blocked by a voice echo. */
    fun noteManualAction(nowMs: Long) {
        lastCommand = null
        lastAt = nowMs - windowMs
    }

    private fun kind(c: Command): String = when (c) {
        is Command.Point -> "point-${c.team}"
        Command.Score -> "score"
        Command.Undo -> "undo"
    }
}
