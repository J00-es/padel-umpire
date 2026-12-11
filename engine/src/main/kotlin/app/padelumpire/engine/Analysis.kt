package app.padelumpire.engine

import kotlin.math.roundToInt

data class TeamStats(
    var pointsWon: Int = 0,
    var servicePointsWon: Int = 0,
    var servicePointsPlayed: Int = 0,
    var serviceGamesWon: Int = 0,
    var serviceGamesPlayed: Int = 0,
    var breakPointChances: Int = 0,
    var breakPointsConverted: Int = 0,
    var breakPointsFaced: Int = 0,
    var breakPointsSaved: Int = 0,
    var deuceGamesWon: Int = 0,
    var goldenPointsWon: Int = 0,
    var pressurePointsWon: Int = 0,
    var tiebreaksWon: Int = 0,
    var longestPointRun: Int = 0,
    var longestGameRun: Int = 0,
    val reasons: MutableMap<String, Int> = sortedMapOf(),
)

data class SetSplit(val set: Int, val pointsUs: Int, val pointsThem: Int, val result: SetResult?)

data class Analysis(
    val headline: String,
    val us: TeamStats,
    val them: TeamStats,
    val totalPoints: Int,
    val deuceGames: Int,
    val goldenPoints: Int,
    val pressurePoints: Int,
    val tiebreaks: Int,
    /** Cumulative point difference (us minus them) after every rally. */
    val momentum: List<Int>,
    val sets: List<SetSplit>,
    val wordsBeforeWon: List<Pair<String, Int>>,
    val wordsBeforeLost: List<Pair<String, Int>>,
    val insights: List<String>,
    val durationMinutes: Int?,
)

/** Turns a match record into "why we won / why we lost". Pure, deterministic, on-device. */
object MatchAnalyzer {
    private val STOP = setOf(
        "the", "a", "an", "and", "or", "to", "of", "in", "on", "it", "is", "its", "i", "you", "we", "they", "he", "she",
        "that", "this", "was", "be", "so", "for", "at", "with", "my", "your", "our", "me", "do", "dont", "im", "yeah",
        "yes", "no", "ok", "okay", "oh", "uh", "um", "just", "like", "but", "not", "are", "what", "there", "here", "go",
        "get", "got", "can", "have", "has", "all", "one", "two", "if", "then", "now", "up", "them", "us", "win", "lose",
        // Español
        "que", "de", "la", "el", "los", "las", "un", "una", "y", "o", "en", "es", "si", "lo", "se", "te", "le", "por",
        "con", "para", "pero", "muy", "mas", "ya", "eso", "esto", "esta", "este", "esa", "ese", "del", "al", "mi", "tu",
        "su", "nos", "como", "pues", "vale", "bueno", "ahi", "aqui", "yo", "nosotros", "ellos", "ganamos", "perdimos",
        "hay", "son", "fue", "era", "han", "has", "hemos", "estoy", "estas", "eh", "ah",
    )

    fun analyze(r: MatchRecord, lang: Lang = Lang.EN): Analysis {
        val trans = PadelScoring.transitions(r.config, r.rallies)
        val us = TeamStats()
        val them = TeamStats()
        fun st(t: Team) = if (t == Team.US) us else them

        val momentum = ArrayList<Int>()
        var diff = 0
        var runTeam: Team? = null
        var run = 0
        var gameRunTeam: Team? = null
        var gameRun = 0
        var deuceGames = 0
        var goldenPoints = 0
        var pressure = 0
        var tiebreaks = 0
        var gameReachedDeuce = false
        val splits = LinkedHashMap<Int, IntArray>()

        trans.forEachIndexed { i, t ->
            val b = t.before
            val w = t.pointWinner
            val rally = r.rallies[i]
            st(w).pointsWon++
            rally.reason?.let { st(w).reasons.merge(it, 1, Int::plus) }
            splits.getOrPut(b.setNumber) { IntArray(2) }[if (w == Team.US) 0 else 1]++

            diff += if (w == Team.US) 1 else -1
            momentum += diff
            if (w == runTeam) run++ else { runTeam = w; run = 1 }
            st(w).longestPointRun = maxOf(st(w).longestPointRun, run)

            if (!b.inTiebreak) {
                val server = b.server
                st(server).servicePointsPlayed++
                if (w == server) st(server).servicePointsWon++
                if (b.isBreakPoint) {
                    st(server.other()).breakPointChances++
                    st(server).breakPointsFaced++
                    if (w == server) st(server).breakPointsSaved++ else st(server.other()).breakPointsConverted++
                }
                if (b.isDeuce) gameReachedDeuce = true
                if (b.isGoldenPoint) { goldenPoints++; st(w).goldenPointsWon++ }
            }
            val isPressure = if (b.inTiebreak) maxOf(b.pointsUs, b.pointsThem) >= (if (b.inMatchTiebreak) 8 else 5)
            else (b.pointsUs >= 2 && b.pointsThem >= 2) || b.isGamePointFor(Team.US) || b.isGamePointFor(Team.THEM)
            if (isPressure) { pressure++; st(w).pressurePointsWon++ }

            if (t.gameWinner != null) {
                val gw = t.gameWinner
                if (b.inTiebreak) {
                    tiebreaks++; st(gw).tiebreaksWon++
                } else {
                    st(b.server).serviceGamesPlayed++
                    if (gw == b.server) st(b.server).serviceGamesWon++
                    if (gameReachedDeuce) { deuceGames++; st(gw).deuceGamesWon++ }
                }
                gameReachedDeuce = false
                if (gw == gameRunTeam) gameRun++ else { gameRunTeam = gw; gameRun = 1 }
                st(gw).longestGameRun = maxOf(st(gw).longestGameRun, gameRun)
            }
        }

        val state = trans.lastOrNull()?.after ?: PadelScoring.initial(r.config)
        val sets = splits.map { (n, a) -> SetSplit(n, a[0], a[1], state.completedSets.getOrNull(n - 1)) }
        val (wordsWon, wordsLost) = talk(r)
        val total = trans.size
        val score = "${state.setsUs}–${state.setsThem} (${ScoreText.completedSets(state)})"
        val headline = when {
            total == 0 -> lang.t("No rallies recorded yet.", "Aún no hay puntos registrados.")
            state.winner == Team.US -> lang.t("You won $score.", "Ganasteis $score.")
            state.winner == Team.THEM -> lang.t("You lost $score.", "Perdisteis $score.")
            else -> lang.t("In progress: ", "En juego: ") + ScoreText.compact(state, lang) + "."
        }
        val duration = if (r.rallies.size >= 2) ((r.rallies.last().atMillis - r.rallies.first().atMillis) / 60000).toInt() else null
        val a = Analysis(
            headline, us, them, total, deuceGames, goldenPoints, pressure, tiebreaks, momentum, sets,
            wordsWon, wordsLost, emptyList(), duration,
        )
        return a.copy(insights = insights(a, state, r, lang))
    }

    private fun pct(n: Int, d: Int) = if (d == 0) 0 else (n * 100.0 / d).roundToInt()

    private fun insights(a: Analysis, s: MatchState, r: MatchRecord, L: Lang): List<String> {
        if (a.totalPoints == 0) return listOf(L.t("Play some rallies and the analysis will appear here.", "Juega algunos puntos y aquí aparecerá el análisis."))
        val out = ArrayList<Pair<Double, String>>() // weight, sentence
        val us = a.us
        val them = a.them
        val won = s.winner == Team.US
        val lost = s.winner == Team.THEM
        fun top3(m: Map<String, Int>) = m.entries.sortedByDescending { it.value }.take(3).joinToString(", ") { "${it.key} ×${it.value}" }
        fun words(l: List<Pair<String, Int>>) = l.take(4).joinToString(", ") { "“${it.first}” ×${it.second}" }

        val share = pct(us.pointsWon, a.totalPoints)
        out += 5.0 to L.t("You won $share% of all points (${us.pointsWon} of ${a.totalPoints}).",
            "Ganasteis el $share% de los puntos (${us.pointsWon} de ${a.totalPoints}).")
        if (won && share < 50) out += 9.0 to L.t("You won fewer points overall but won the ones that mattered: that is clutch play.",
            "Ganasteis menos puntos en total pero los importantes: eso es saber cerrar.")
        if (lost && share > 50) out += 9.0 to L.t(
            "You won more points ($share%) but lost the big ones. The match was decided on pressure points, not overall level.",
            "Ganasteis más puntos ($share%) pero perdisteis los importantes. El partido se decidió en los puntos de presión, no por nivel general.")

        val bpUs = pct(us.breakPointsConverted, us.breakPointChances)
        val bpThem = pct(them.breakPointsConverted, them.breakPointChances)
        if (us.breakPointChances + them.breakPointChances > 0) {
            val gap = (us.breakPointsConverted - them.breakPointsConverted).toDouble()
            out += (4.0 + kotlin.math.abs(gap) * 2) to L.t(
                "Break points: you converted ${us.breakPointsConverted} of ${us.breakPointChances} ($bpUs%); they converted ${them.breakPointsConverted} of ${them.breakPointChances} ($bpThem%).",
                "Bolas de break: convertisteis ${us.breakPointsConverted} de ${us.breakPointChances} ($bpUs%); ellos ${them.breakPointsConverted} de ${them.breakPointChances} ($bpThem%).")
        }
        if (us.serviceGamesPlayed > 0 || them.serviceGamesPlayed > 0) {
            val hu = pct(us.serviceGamesWon, us.serviceGamesPlayed)
            val ht = pct(them.serviceGamesWon, them.serviceGamesPlayed)
            out += (3.0 + kotlin.math.abs(hu - ht) / 10.0) to L.t(
                "Serve: you held ${us.serviceGamesWon}/${us.serviceGamesPlayed} service games ($hu%); they held ${them.serviceGamesWon}/${them.serviceGamesPlayed} ($ht%).",
                "Saque: mantuvisteis ${us.serviceGamesWon}/${us.serviceGamesPlayed} juegos al saque ($hu%); ellos ${them.serviceGamesWon}/${them.serviceGamesPlayed} ($ht%).")
        }
        if (a.pressurePoints >= 4) {
            val p = pct(us.pressurePointsWon, a.pressurePoints)
            out += (3.0 + kotlin.math.abs(p - 50) / 8.0) to when {
                p >= 55 -> L.t("Under pressure (30–30, deuce, game points) you won $p% of points. That is where you made the difference.",
                    "Bajo presión (30–30, iguales, bolas de juego) ganasteis el $p% de los puntos. Ahí marcasteis la diferencia.")
                p <= 45 -> L.t("Under pressure (30–30, deuce, game points) you won only $p% of points. Tight moments cost you.",
                    "Bajo presión (30–30, iguales, bolas de juego) solo ganasteis el $p% de los puntos. Los momentos ajustados os costaron.")
                else -> L.t("Pressure points were even: you won $p%.", "Los puntos de presión estuvieron igualados: ganasteis el $p%.")
            }
        }
        if (a.deuceGames > 0) out += (2.0 + kotlin.math.abs(us.deuceGamesWon * 2 - a.deuceGames)) to
            L.t("Deuce games: you won ${us.deuceGamesWon} of ${a.deuceGames}.", "Juegos con iguales: ganasteis ${us.deuceGamesWon} de ${a.deuceGames}.")
        if (a.goldenPoints > 0) out += (2.0 + kotlin.math.abs(us.goldenPointsWon * 2 - a.goldenPoints)) to
            L.t("Golden points: you won ${us.goldenPointsWon} of ${a.goldenPoints}.", "Puntos de oro: ganasteis ${us.goldenPointsWon} de ${a.goldenPoints}.")
        if (a.tiebreaks > 0) out += 6.0 to L.t("Tiebreaks: you won ${us.tiebreaksWon} of ${a.tiebreaks}.", "Tie-breaks: ganasteis ${us.tiebreaksWon} de ${a.tiebreaks}.")

        val best = if (us.longestPointRun >= them.longestPointRun)
            L.t("Your best run was ${us.longestPointRun} points in a row", "Vuestra mejor racha fue de ${us.longestPointRun} puntos seguidos")
        else L.t("Their best run was ${them.longestPointRun} points in a row", "Su mejor racha fue de ${them.longestPointRun} puntos seguidos")
        out += 2.0 to L.t("$best; longest game streak: you ${us.longestGameRun}, them ${them.longestGameRun}.",
            "$best; racha de juegos más larga: vosotros ${us.longestGameRun}, ellos ${them.longestGameRun}.")

        if (a.sets.size >= 2) {
            val first = a.sets.first()
            val last = a.sets.last()
            val p1 = pct(first.pointsUs, first.pointsUs + first.pointsThem)
            val p2 = pct(last.pointsUs, last.pointsUs + last.pointsThem)
            if (kotlin.math.abs(p1 - p2) >= 8) out += 5.0 to (
                L.t("Your point share went from $p1% in set ${first.set} to $p2% in set ${last.set}",
                    "Vuestro porcentaje de puntos pasó del $p1% en el set ${first.set} al $p2% en el set ${last.set}") +
                    if (p2 < p1) L.t(": a drop worth looking at (fitness, focus or their adjustments).",
                        ": una caída a revisar (físico, concentración o sus ajustes).")
                    else L.t(": you grew into the match.", ": fuisteis a más.")
                )
        }
        if (them.reasons.isNotEmpty()) out += 6.0 to L.t("Points you lost, by reason you called: ", "Puntos perdidos, por el motivo que dijisteis: ") + top3(them.reasons) + "."
        if (us.reasons.isNotEmpty()) out += 4.0 to L.t("Points you won, by reason you called: ", "Puntos ganados, por el motivo que dijisteis: ") + top3(us.reasons) + "."
        if (a.wordsBeforeLost.isNotEmpty()) out += 3.0 to L.t("Said most before points you lost: ", "Lo más dicho antes de puntos perdidos: ") + words(a.wordsBeforeLost) + "."
        if (a.wordsBeforeWon.isNotEmpty()) out += 2.0 to L.t("Said most before points you won: ", "Lo más dicho antes de puntos ganados: ") + words(a.wordsBeforeWon) + "."
        if (r.undoCount > 0) out += 0.5 to L.t("Score corrections (undo) used: ${r.undoCount}.", "Correcciones (deshacer) usadas: ${r.undoCount}.")
        return listOf(a.headline) + out.sortedByDescending { it.first }.map { it.second }
    }

    /** Words heard between rallies, grouped by whether we won the rally that followed. */
    private fun talk(r: MatchRecord): Pair<List<Pair<String, Int>>, List<Pair<String, Int>>> {
        val won = HashMap<String, Int>()
        val lost = HashMap<String, Int>()
        for (e in r.transcript) {
            if (e.kind != EntryKind.SPEECH) continue
            val next = r.rallies.getOrNull(e.rallyIndex) ?: continue
            val bucket = if (next.winner == Team.US) won else lost
            CommandParser.normalize(e.text).split(' ')
                .filter { it.length > 2 && it !in STOP }
                .toSet()
                .forEach { bucket.merge(it, 1, Int::plus) }
        }
        fun top(m: Map<String, Int>, other: Map<String, Int>) = m.entries
            .filter { it.value >= 2 && it.value > (other[it.key] ?: 0) }
            .sortedByDescending { it.value }
            .take(8)
            .map { it.key to it.value }
        return top(won, lost) to top(lost, won)
    }

    /** Plain-text report for sharing (e.g. paste into any assistant for deeper coaching). */
    fun report(r: MatchRecord, a: Analysis = analyze(r), lang: Lang = Lang.EN): String = buildString {
        val L = lang
        appendLine(L.t("PADEL MATCH REPORT", "INFORME DEL PARTIDO DE PÁDEL"))
        appendLine(L.t("Teams: ", "Equipos: ") + "${r.names.label(Team.US, L)} vs ${r.names.label(Team.THEM, L)}")
        if (r.players.isNotEmpty()) appendLine(L.t("Players: ", "Jugadores: ") +
            r.players.joinToString { "${it.name}${it.team?.let { t -> " (${r.names.label(t, L)})" } ?: ""}" })
        val best = r.config.bestOf
        appendLine((if (best == null) L.t("Rules: open play (as many sets as you like), ", "Reglas: juego libre (los sets que queráis), ")
            else L.t("Rules: best of $best, ", "Reglas: al mejor de $best, ")) +
            (if (r.config.deuceRule == DeuceRule.ADVANTAGE) L.t("advantage", "con ventajas") else L.t("golden point", "punto de oro")) +
            L.t(", tiebreak at ", ", tie-break a ") + "${r.config.gamesPerSet}-${r.config.gamesPerSet}")
        a.durationMinutes?.let { appendLine(L.t("Duration: $it min", "Duración: $it min")) }
        appendLine()
        appendLine(L.t("WHY", "POR QUÉ"))
        a.insights.forEach { appendLine("- $it") }
        appendLine()
        appendLine(L.t("SET BY SET (points won us–them)", "SET A SET (puntos ganados nosotros–ellos)"))
        a.sets.forEach { appendLine("Set ${it.set}: ${it.pointsUs}–${it.pointsThem}${it.result?.let { res -> L.t("  (games ", "  (juegos ") + res.label() + ")" } ?: ""}") }
        appendLine()
        appendLine(L.t("TRANSCRIPT", "TRANSCRIPCIÓN"))
        val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.UK)
        r.transcript.forEach { e ->
            appendLine("[${fmt.format(java.util.Date(e.atMillis))}] ${e.kind.name.padEnd(9)} ${e.score} | ${e.text}${e.note?.let { " ($it)" } ?: ""}")
        }
    }
}
