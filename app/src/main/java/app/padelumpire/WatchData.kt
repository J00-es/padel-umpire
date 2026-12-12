package app.padelumpire

import android.content.Context
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.UiLang
import app.padelumpire.ui.v3.badge
import app.padelumpire.ui.v3.serverLabel
import app.padelumpire.ui.v3.teamTitle
import app.padelumpire.ui.v3.teamWord
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.WatchScore
import app.padelumpire.engine.ScoreText
import java.io.File

/** The score as PadelPop sends it to the watch: the same names, points, serve and badge as the phone's scoreboard. */
fun watchScore(ui: UiState, serve: app.padelumpire.engine.ServeView?): WatchScore {
    val s = ui.state
    val lang = UiLang.current
    val nameA = ui.record.names.label(Team.US, lang)
    val nameB = ui.record.names.label(Team.THEM, lang)
    return WatchScore(
        matchId = ui.record.id,
        nameA = teamTitle(ui, Team.US, nameA), nameB = teamTitle(ui, Team.THEM, nameB),
        pointsA = s.pointLabel(Team.US), pointsB = s.pointLabel(Team.THEM),
        gamesA = s.gamesUs, gamesB = s.gamesThem, setsA = s.setsUs, setsB = s.setsThem, setNumber = s.setNumber,
        server = if (s.isOver) null else (serve?.serverTeam ?: s.server).let { if (it == Team.US) "us" else "them" },
        serverName = serve?.let { v ->
            serverLabel(ui.record.lineup.name(v.serverTeam, v.serverSide).ifBlank { teamWord(ui, v.serverTeam, if (v.serverTeam == Team.US) nameA else nameB) })
        } ?: "",
        box = serve?.box?.let { if (it == Side.LEFT) "L" else "R" },
        badge = if (s.isOver) "" else badge(s, teamWord(ui, Team.US, nameA), teamWord(ui, Team.THEM, nameB)),
        winner = s.winner?.let { if (it == Team.US) "us" else "them" },
        sets = ScoreText.completedSets(s),
        rallies = ui.record.rallies.size,
        lang = lang.code,
    )
}

/** Shot statistics the watch sent for each match, kept on this phone only (files/watch/<match id>.json). */
class WatchStatsStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "watch")

    fun save(m: MatchMotion) {
        dir.mkdirs()
        File(dir, safe(m.matchId) + ".json").writeText(m.encode())
    }

    fun load(matchId: String): MatchMotion? = MatchMotion.decode(File(dir, safe(matchId) + ".json").takeIf { it.exists() }?.readText())

    fun file(matchId: String): File? = File(dir, safe(matchId) + ".json").takeIf { it.exists() }

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
}
