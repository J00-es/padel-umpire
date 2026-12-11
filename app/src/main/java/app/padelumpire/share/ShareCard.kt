package app.padelumpire.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import app.padelumpire.R
import app.padelumpire.engine.Lang
import app.padelumpire.engine.MatchAnalyzer
import app.padelumpire.engine.MatchRecord
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.PadelScoring
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The score as a picture to share, in the Cucu desk look: cream paper, ink, forest green,
 * Instrument Serif for the headline and DM Sans for the numbers. Made on the phone, nothing uploaded.
 */
object ShareCard {
    const val W = 1080
    const val H = 1350

    private const val PAPER = 0xFFF2F1EB.toInt()
    private const val SURFACE = 0xFFFFFFFF.toInt()
    private const val INK = 0xFF161613.toInt()
    private const val SOFT = 0xFF6E6E68.toInt()
    private const val MUTED = 0xFF9C9C95.toInt()
    private const val LINE = 0xFFE4E3DC.toInt()
    private const val WELL = 0xFFEAE9E1.toInt()
    private const val FOREST = 0xFF1F3A2F.toInt()
    private const val FOREST_SOFT = 0xFFDCEBE1.toInt()
    private const val AMBER = 0xFF8A6A1F.toInt()
    private const val AMBER_TINT = 0xFFF3EBD9.toInt()

    private class Fonts(val serif: Typeface, val italic: Typeface, val sans: Typeface, val bold: Typeface, val mono: Typeface)

    private fun fonts(ctx: Context): Fonts {
        val serif = runCatching { ResourcesCompat.getFont(ctx, R.font.instrument_serif) }.getOrNull() ?: Typeface.SERIF
        val italic = runCatching { ResourcesCompat.getFont(ctx, R.font.instrument_serif_italic) }.getOrNull()
            ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val sans = runCatching { ResourcesCompat.getFont(ctx, R.font.dm_sans) }.getOrNull() ?: Typeface.SANS_SERIF
        val bold = if (Build.VERSION.SDK_INT >= 28) Typeface.create(sans, 700, false) else Typeface.create(sans, Typeface.BOLD)
        return Fonts(serif, italic, sans, bold, Typeface.MONOSPACE)
    }

    fun render(ctx: Context, r: MatchRecord, lang: Lang, now: Long = System.currentTimeMillis()): Bitmap {
        val s = PadelScoring.replay(r.config, r.rallies)
        val f = fonts(ctx)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(PAPER)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        fun t(text: String, x: Float, y: Float, size: Float, face: Typeface, color: Int, align: Paint.Align = Paint.Align.LEFT, track: Float = 0f) {
            p.reset(); p.isAntiAlias = true; p.textSize = size; p.typeface = face; p.color = color; p.textAlign = align; p.letterSpacing = track
            c.drawText(text, x, y, p)
        }
        fun rect(l: Float, top: Float, rr: Float, b: Float, color: Int, radius: Float = 36f, stroke: Int? = null) {
            p.reset(); p.isAntiAlias = true; p.color = color; p.style = Paint.Style.FILL
            c.drawRoundRect(RectF(l, top, rr, b), radius, radius, p)
            if (stroke != null) { p.color = stroke; p.style = Paint.Style.STROKE; p.strokeWidth = 3f; c.drawRoundRect(RectF(l, top, rr, b), radius, radius, p) }
        }
        fun fit(text: String, max: Float, size: Float, face: Typeface): Float {
            p.reset(); p.typeface = face; var sz = size
            while (sz > 20f) { p.textSize = sz; if (p.measureText(text) <= max) break; sz -= 2f }
            return sz
        }
        val nameA = r.names.label(Team.US, lang)
        val nameB = r.names.label(Team.THEM, lang)
        val m = 72f

        // ---- Top bar ----
        t("Cucu", m, 130f, 84f, f.serif, INK)
        val date = SimpleDateFormat(if (lang == Lang.ES) "d MMM yyyy" else "d MMM yyyy", if (lang == Lang.ES) Locale("es", "ES") else Locale.UK).format(Date(r.startedAt))
        t(lang.t("PADEL · ", "PÁDEL · ") + date.uppercase(), W - m, 122f, 26f, f.mono, MUTED, Paint.Align.RIGHT, 0.08f)

        // ---- Headline ----
        val winner = s.winner
        val headTop = 270f
        val mp = Paint(Paint.ANTI_ALIAS_FLAG)
        fun width(text: String, size: Float, face: Typeface): Float { mp.textSize = size; mp.typeface = face; return mp.measureText(text) }
        if (winner != null) {
            val w = if (winner == Team.US) nameA else nameB
            val l = if (winner == Team.US) nameB else nameA
            val verb = lang.t("beat", "gana a")
            val sz = fit("$w $verb $l", W - 2 * m, 104f, f.serif)
            var x = m
            t("$w ", x, headTop, sz, f.serif, INK); x += width("$w ", sz, f.serif)
            t("$verb ", x, headTop, sz, f.italic, FOREST); x += width("$verb ", sz, f.italic)
            t(l, x, headTop, sz, f.serif, INK)
        } else {
            val live = lang.t("Live", "En juego")
            t(live, m, headTop, 104f, f.italic, FOREST)
            t(" · Set ${s.setNumber}", m + width(live, 104f, f.italic), headTop, 104f, f.serif, INK)
        }
        val sub = buildString {
            val done = ScoreText.completedSets(s)
            if (s.isOver) append(done) else append((if (done.isBlank()) "" else "$done  ·  ") + lang.t("games ", "juegos ") + ScoreText.games(s))
            r.endedAt?.let { append(lang.t("  ·  ${(it - r.startedAt) / 60_000} min", "  ·  ${(it - r.startedAt) / 60_000} min")) }
        }
        t(sub, m, headTop + 62f, 36f, f.sans, SOFT)

        // ---- Score table ----
        val tableTop = 400f
        val rowH = 170f
        rect(m, tableTop, W - m, tableTop + rowH * 2 + 70f, SURFACE, stroke = LINE)
        val sets = s.completedSets
        val liveCols = if (s.isOver) 0 else 2 // current games and points
        val cols = sets.size + liveCols
        val colW = 104f
        val colsRight = W - m - 40f
        val colsLeft = colsRight - cols * colW
        // Column headings.
        val headY = tableTop + 52f
        sets.forEachIndexed { i, _ -> t("S${i + 1}", colsLeft + colW * i + colW / 2, headY, 24f, f.mono, MUTED, Paint.Align.CENTER, 0.08f) }
        if (!s.isOver) {
            t(lang.t("GAMES", "JUEGOS"), colsLeft + colW * sets.size + colW / 2, headY, 20f, f.mono, MUTED, Paint.Align.CENTER, 0.04f)
            t(lang.t("PTS", "PTS"), colsLeft + colW * (sets.size + 1) + colW / 2, headY, 20f, f.mono, MUTED, Paint.Align.CENTER, 0.08f)
        }
        for ((i, team) in Team.entries.withIndex()) {
            val top = tableTop + 70f + rowH * i
            if (i == 1) { p.reset(); p.color = LINE; p.strokeWidth = 2f; c.drawLine(m + 32f, top, W - m - 32f, top, p) }
            val baseline = top + 78f
            val name = if (team == Team.US) nameA else nameB
            val won = winner == team
            val nameMax = colsLeft - m - 80f
            if (!s.isOver && s.server == team) { p.reset(); p.isAntiAlias = true; p.color = AMBER; c.drawCircle(m + 52f, baseline - 22f, 11f, p) }
            t(name, m + 76f, baseline, fit(name, nameMax, 58f, f.bold), f.bold, INK)
            if (won) t(lang.t("WINNER", "GANADOR"), m + 76f, baseline + 50f, 22f, f.mono, FOREST, track = 0.1f)
            val players = listOf(r.lineup.name(team, Side.LEFT), r.lineup.name(team, Side.RIGHT)).filter { it.isNotBlank() }.joinToString(" & ")
            if (players.isNotBlank()) t(players, m + 76f + if (won) 150f else 0f, baseline + 50f, fit(players, nameMax - 150f, 30f, f.sans), f.sans, SOFT)
            sets.forEachIndexed { k, set ->
                val g = if (team == Team.US) set.us else set.them
                val og = if (team == Team.US) set.them else set.us
                val txt = if (set.matchTiebreak) "${if (team == Team.US) set.tiebreakUs else set.tiebreakThem}" else "$g"
                t(txt, colsLeft + colW * k + colW / 2, baseline + 8f, 64f, if (g > og) f.bold else f.sans, if (g > og) INK else MUTED, Paint.Align.CENTER)
            }
            if (!s.isOver) {
                val gx = colsLeft + colW * sets.size + colW / 2
                t("${s.games(team)}", gx, baseline + 8f, 64f, f.bold, INK, Paint.Align.CENTER)
                val px = colsLeft + colW * (sets.size + 1)
                rect(px + 8f, baseline - 54f, px + colW - 8f, baseline + 26f, if (team == Team.US) FOREST_SOFT else AMBER_TINT, 18f)
                t(s.pointLabelOrTb(team), px + colW / 2, baseline + 8f, 50f, f.bold, if (team == Team.US) FOREST else AMBER, Paint.Align.CENTER)
            }
        }

        // ---- Stats ----
        val a = MatchAnalyzer.analyze(r, lang)
        val statsTop = tableTop + rowH * 2 + 110f
        val tiles = listOf(
            "${a.us.pointsWon}–${a.them.pointsWon}" to lang.t("Points won", "Puntos ganados"),
            "${a.us.serviceGamesWon}/${a.us.serviceGamesPlayed} · ${a.them.serviceGamesWon}/${a.them.serviceGamesPlayed}" to lang.t("Service games held", "Juegos de saque"),
            "${maxOf(a.us.longestPointRun, a.them.longestPointRun)}" to lang.t("Longest point run", "Racha más larga"),
            (a.durationMinutes ?: ((now - r.startedAt) / 60_000).toInt()).let { "$it′" } to lang.t("Minutes", "Minutos"),
        )
        val gap = 2f
        val tw = (W - 2 * m - gap) / 2
        val th = 150f
        rect(m, statsTop, W - m, statsTop + th * 2 + gap, LINE, 36f)
        tiles.forEachIndexed { i, (v, label) ->
            val x = m + (i % 2) * (tw + gap)
            val y = statsTop + (i / 2) * (th + gap)
            p.reset(); p.isAntiAlias = true; p.color = SURFACE
            c.save(); c.clipRect(x, y, x + tw, y + th)
            c.drawRect(x, y, x + tw, y + th, p)
            c.restore()
            t(v, x + 36f, y + 80f, fit(v, tw - 72f, 54f, f.bold), f.bold, INK)
            t(label, x + 36f, y + 122f, 26f, f.sans, MUTED)
        }
        // Rounded corners back over the tile grid.
        cornerMask(c, m, statsTop, W - m, statsTop + th * 2 + gap, 36f, PAPER)

        // ---- Verdict line ----
        val verdict = a.insights.firstOrNull() ?: a.headline
        val vy = statsTop + th * 2 + 66f
        wrap(c, p, verdict, m, vy, W - 2 * m, 36f, f.italic, INK, maxLines = 2)

        // ---- Footer ----
        rect(m, H - 58f, m + 20f, H - 38f, FOREST, 10f)
        t(lang.t("SCORED COURTSIDE WITH PADEL UMPIRE · CUCU", "MARCADOR EN PISTA CON PADEL UMPIRE · CUCU"), m + 36f, H - 40f, 22f, f.mono, SOFT, track = 0.08f)
        return bmp
    }

    /** Paints paper over the square corners outside a rounded rectangle. */
    private fun cornerMask(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
        val path = android.graphics.Path().apply {
            fillType = android.graphics.Path.FillType.EVEN_ODD
            addRect(l - 4, t - 4, r + 4, b + 4, android.graphics.Path.Direction.CW)
            addRoundRect(RectF(l, t, r, b), rad, rad, android.graphics.Path.Direction.CW)
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        c.drawRoundRect(RectF(l, t, r, b), rad, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = LINE; style = Paint.Style.STROKE; strokeWidth = 3f })
    }

    private fun wrap(c: Canvas, p: Paint, text: String, x: Float, y: Float, width: Float, size: Float, face: Typeface, color: Int, maxLines: Int) {
        p.reset(); p.isAntiAlias = true; p.textSize = size; p.typeface = face; p.color = color
        val words = text.split(' ')
        var line = ""
        var yy = y
        var lines = 0
        for (w in words) {
            val next = if (line.isEmpty()) w else "$line $w"
            if (p.measureText(next) > width && line.isNotEmpty()) {
                lines++
                if (lines == maxLines) { c.drawText("$line…", x, yy, p); return }
                c.drawText(line, x, yy, p); yy += size * 1.3f; line = w
            } else line = next
        }
        if (line.isNotEmpty()) c.drawText(line, x, yy, p)
    }

    /** Text that goes with the picture, for apps that show both. */
    fun caption(r: MatchRecord, lang: Lang): String {
        val s = PadelScoring.replay(r.config, r.rallies)
        val a = r.names.label(Team.US, lang)
        val b = r.names.label(Team.THEM, lang)
        val sets = ScoreText.completedSets(s)
        return when (val w = s.winner) {
            null -> lang.t("Live: $a vs $b · ${sets.ifBlank { "set 1" }} · ${ScoreText.compact(s, lang)}", "En juego: $a vs $b · ${sets.ifBlank { "set 1" }} · ${ScoreText.compact(s, lang)}")
            else -> lang.t("${if (w == Team.US) a else b} won $sets", "${if (w == Team.US) a else b} ganó $sets")
        }
    }

    fun save(ctx: Context, bmp: Bitmap): File {
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "padel-score-${System.currentTimeMillis()}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    /** Builds the share sheet intent for the score picture. */
    fun intent(ctx: Context, r: MatchRecord, lang: Lang): Intent {
        val f = save(ctx, render(ctx, r, lang))
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.share", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption(r, lang))
            clipData = android.content.ClipData.newRawUri("score", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, lang.t("Share the score", "Compartir el marcador"))
    }
}

private fun MatchState.pointLabelOrTb(t: Team): String = if (inTiebreak) points(t).toString() else pointLabel(t)
