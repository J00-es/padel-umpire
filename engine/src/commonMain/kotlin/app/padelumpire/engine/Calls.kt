package app.padelumpire.engine

import kotlinx.serialization.Serializable

/** One spoken piece. [clip] names a pre-rendered voice clip; [text] is what is said (and the TTS fallback). */
data class Seg(val clip: String?, val text: String)

data class Announcement(val segs: List<Seg>) {
    val text: String get() = segs.joinToString(" ") { it.text }
}

@Serializable
enum class Lang(val code: String, val label: String, val webOnly: Boolean = false) {
    EN("en", "English"),
    ES("es", "Español"),
    /** Català, 한국어 and Bisaya (Cebuano): PadelPop web only, short script only. */
    CA("ca", "Català", true),
    KO("ko", "한국어", true),
    CEB("ceb", "Bisaya", true);

    /** Two-language text for the Android apps and reports; the newer languages read the English. */
    fun t(en: String, es: String) = if (this == ES) es else en

    companion object {
        fun of(code: String?): Lang = entries.firstOrNull { it.code.equals(code, true) || it.name.equals(code, true) } ?: EN
    }
}

@Serializable
enum class CallOrder { OURS_FIRST, SERVER_FIRST }

@Serializable
data class TeamNames(val us: String = "Team A", val them: String = "Team B") {
    /** Pre-rendered clips only exist for the default "Team A / Team B" ("Equipo A / Equipo B") wording. */
    val isDefault: Boolean
        get() = us.trim().lowercase() in DEFAULT_US && them.trim().lowercase() in DEFAULT_THEM

    fun of(t: Team) = if (t == Team.US) us else them

    /** Name to show: default names follow the chosen language. */
    fun label(t: Team, lang: Lang): String = if (isDefault) {
        if (t == Team.US) lang.t("Team A", "Equipo A") else lang.t("Team B", "Equipo B")
    } else of(t)

    companion object {
        val DEFAULT_US = setOf("team a", "equipo a", "us", "nosotros", "")
        val DEFAULT_THEM = setOf("team b", "equipo b", "them", "ellos", "")
        fun defaults(lang: Lang) = TeamNames(lang.t("Team A", "Equipo A"), lang.t("Team B", "Equipo B"))
    }
}

data class CallSettings(
    val names: TeamNames = TeamNames(),
    /** Umpires call the server's score first. */
    val order: CallOrder = CallOrder.SERVER_FIRST,
    val announceChangeEnds: Boolean = true,
    /** Say who serves before each new game. */
    val announceServer: Boolean = true,
    val lang: Lang = Lang.EN,
    /** PadelPop's short script ([ShortCalls]): bare scores after games, Blue and Red for the default teams. */
    val short: Boolean = false,
)

/** Everything the umpire can say, in one language. [c] is a custom team name, or null for Team A / Team B. */
interface Phrasebook {
    fun ptsAll(i: Int): String
    fun pts(a: Int, b: Int): String
    val deuce: String
    val golden: String
    fun adv(t: Team, c: String?): String
    fun game(t: Team, c: String?): String
    val gamesAllZero: String
    fun gamesAll(n: Int): String
    fun gamesLead(t: Team, hi: Int, lo: Int, c: String?): String
    val tiebreak: String
    val matchTiebreak: String
    fun tbAll(n: Int): String
    fun tb(a: Int, b: Int): String
    fun setWon(t: Team, wg: Int, lg: Int, c: String?): String
    fun setWonTb(t: Team, c: String?): String
    val setsFirst: String
    fun setsAll(n: Int): String
    fun setsLead(t: Team, hi: Int, lo: Int, c: String?): String
    fun match(t: Team, ws: Int, ls: Int, c: String?): String
    fun matchOverReadout(t: Team, c: String?, ws: Int, ls: Int, sets: List<SetResult>): String
    val changeEnds: String
    val correction: String
    val newMatch: String
    val rulesAdv: String
    val rulesGolden: String
    val listening: String
    val micAttention: String
    val preview: String
    val nothingToUndo: String
    val matchOverNoPoint: String
    fun serve(t: Team, c: String?): String
    fun setNumber(n: Int): String
    val let: String
    val sayAgain: String
    val noMatch: String
    val whosePoint: String
    val quietOn: String
    val quietOff: String
    val micOff: String
    val help: String
    fun minutesPlayed(n: Int): String
    val confirmNewMatch: String
    val louder: String
    val softer: String
    val oneMoreSet: String
    val openPlay: String
    fun pointsWon(a: String, na: Int, b: String, nb: Int): String
}

private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

object English : Phrasebook {
    private val W = listOf(
        "love", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty",
    )
    private val P = listOf("love", "fifteen", "thirty", "forty")
    fun num(n: Int, zero: String = "love") = if (n == 0) zero else W.getOrElse(n) { n.toString() }
    private fun us(t: Team) = if (t == Team.US) "Team A" else "Team B"
    private fun leads(t: Team, c: String?) = c?.let { "$it lead" } ?: "${us(t)} leads"
    private fun pl(n: Int, w: String) = if (n == 1) w else "${w}s"

    override fun ptsAll(i: Int) = "${cap(P[i])} all."
    override fun pts(a: Int, b: Int) = "${cap(P[a])}, ${P[b]}."
    override val deuce = "Deuce."
    override val golden = "Deuce. Golden point."
    override fun adv(t: Team, c: String?) = "Advantage ${c ?: us(t)}."
    override fun game(t: Team, c: String?) = "Game, ${c ?: us(t)}."
    override val gamesAllZero = "New set."
    override fun gamesAll(n: Int) = "${cap(num(n))} ${pl(n, "game")} all."
    override fun gamesLead(t: Team, hi: Int, lo: Int, c: String?) = "${leads(t, c)} ${num(hi)} ${pl(hi, "game")} to ${num(lo)}."
    override val tiebreak = "Tiebreak."
    override val matchTiebreak = "Match tiebreak."
    override fun tbAll(n: Int) = "${cap(num(n, "zero"))} all."
    override fun tb(a: Int, b: Int) = "${cap(num(a, "zero"))}, ${num(b, "zero")}."
    override fun setWon(t: Team, wg: Int, lg: Int, c: String?) = "Set to ${c ?: us(t)}, ${num(wg)} ${num(lg)}."
    override fun setWonTb(t: Team, c: String?) = "Set to ${c ?: us(t)}."
    override val setsFirst = "First set."
    override fun setsAll(n: Int) = "${cap(num(n))} ${pl(n, "set")} all."
    override fun setsLead(t: Team, hi: Int, lo: Int, c: String?) = "${leads(t, c)} ${num(hi)} ${pl(hi, "set")} to ${num(lo)}."
    override fun match(t: Team, ws: Int, ls: Int, c: String?) = 
        "Game, set and match, ${c ?: us(t)}. ${cap(num(ws))} ${pl(ws, "set")} to ${num(ls)}."
    override fun matchOverReadout(t: Team, c: String?, ws: Int, ls: Int, sets: List<SetResult>) =
        "Match over. ${c ?: us(t)} won, ${num(ws)} sets to ${num(ls)}. " + sets.joinToString(", ") { r ->
            if (r.matchTiebreak) "match tiebreak ${r.tiebreakUs} ${r.tiebreakThem}" else "${num(r.us)} ${num(r.them)}"
        } + "."
    override val changeEnds = "Change ends."
    override val correction = "Correction."
    override val newMatch = "New match. Love all."
    override val rulesAdv = "Advantage scoring."
    override val rulesGolden = "Golden point scoring."
    override val listening = "Listening."
    override val micAttention = "Microphone needs attention."
    override val preview = "Good afternoon. I'll be your umpire today. Thirty, fifteen. Team A leads four games to three. One set all."
    override val nothingToUndo = "Nothing to undo."
    override val matchOverNoPoint = "The match is over. Say undo, or start a new match."
    override fun serve(t: Team, c: String?) = "${c ?: us(t)} to serve."
    override fun setNumber(n: Int) = "${listOf("First", "Second", "Third", "Fourth", "Fifth", "Sixth", "Seventh").getOrElse(n - 1) { "Set $n" }} set."
    override val let = "Let. Replay the point."
    override val sayAgain = "Sorry, say that again."
    override val noMatch = "That doesn't match the score."
    override val whosePoint = "Whose point? Say cucu, our point. Or cucu, their point."
    override val quietOn = "Quiet mode. I'll only call games."
    override val quietOff = "Calling every point."
    override val micOff = "Microphone off."
    override val help = "Say cucu, then: our point, their point, or the new score. You can also ask: score, what set, who serves. Or say undo, or new match."
    override fun minutesPlayed(n: Int) = if (n == 1) "One minute played." else "$n minutes played."
    override val confirmNewMatch = "Start a new match? Say cucu, confirm."
    override val louder = "Louder."
    override val softer = "Softer."
    override val oneMoreSet = "One more set."
    override val openPlay = "Open play. Keep going as long as you like."
    override fun pointsWon(a: String, na: Int, b: String, nb: Int) = "Points won. $a, $na. $b, $nb."
}

/** Spanish padel umpire wording (Spain): "quince, nada", "iguales", "ventaja para nosotros". */
object Spanish : Phrasebook {
    private val W = listOf(
        "cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez",
        "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho", "diecinueve", "veinte",
    )
    private val P = listOf("nada", "quince", "treinta", "cuarenta")
    fun num(n: Int) = W.getOrElse(n) { n.toString() }
    /** Counting form before a masculine noun: "un juego", "dos sets". */
    private fun count(n: Int) = if (n == 1) "un" else num(n)
    private fun eq(t: Team) = if (t == Team.US) "el Equipo A" else "el Equipo B"
    private fun para(t: Team, c: String?) = "para ${c ?: eq(t)}"
    private fun lead(t: Team, c: String?) = "Gana ${c ?: eq(t)}"
    private fun juegos(n: Int) = if (n == 1) "juego" else "juegos"
    private fun sets(n: Int) = if (n == 1) "set" else "sets"

    override fun ptsAll(i: Int) = if (i == 0) "Cero iguales." else "${cap(P[i])} iguales."
    override fun pts(a: Int, b: Int) = "${cap(P[a])}, ${P[b]}."
    override val deuce = "Iguales."
    override val golden = "Iguales. Punto de oro."
    override fun adv(t: Team, c: String?) = "Ventaja ${para(t, c)}."
    override fun game(t: Team, c: String?) = "Juego ${para(t, c)}."
    override val gamesAllZero = "Nuevo set."
    override fun gamesAll(n: Int) = "Iguales a ${count(n)} ${juegos(n)}."
    override fun gamesLead(t: Team, hi: Int, lo: Int, c: String?) = "${lead(t, c)} ${count(hi)} ${juegos(hi)} a ${num(lo)}."
    override val tiebreak = "Tie-break."
    override val matchTiebreak = "Súper tie-break."
    override fun tbAll(n: Int) = "${cap(num(n))} iguales."
    override fun tb(a: Int, b: Int) = "${cap(num(a))}, ${num(b)}."
    override fun setWon(t: Team, wg: Int, lg: Int, c: String?) = "Set ${para(t, c)}, ${num(wg)} ${num(lg)}."
    override fun setWonTb(t: Team, c: String?) = "Set ${para(t, c)}."
    override val setsFirst = "Primer set."
    override fun setsAll(n: Int) = "Iguales a ${count(n)} ${sets(n)}."
    override fun setsLead(t: Team, hi: Int, lo: Int, c: String?) = "${lead(t, c)} ${count(hi)} ${sets(hi)} a ${num(lo)}."
    override fun match(t: Team, ws: Int, ls: Int, c: String?) = 
        "Juego, set y partido ${para(t, c)}. ${cap(count(ws))} ${sets(ws)} a ${num(ls)}."
    override fun matchOverReadout(t: Team, c: String?, ws: Int, ls: Int, sets: List<SetResult>) =
        "Partido terminado. Ganó ${c ?: eq(t)}, ${count(ws)} ${sets(ws)} a ${num(ls)}. " +
            sets.joinToString(", ") { r ->
                if (r.matchTiebreak) "súper tie-break ${r.tiebreakUs} ${r.tiebreakThem}" else "${num(r.us)} ${num(r.them)}"
            } + "."
    override val changeEnds = "Cambio de lado."
    override val correction = "Corrección."
    override val newMatch = "Nuevo partido. Cero iguales."
    override val rulesAdv = "Con ventajas."
    override val rulesGolden = "Con punto de oro."
    override val listening = "Escuchando."
    override val micAttention = "El micrófono necesita atención."
    override val preview = "Buenas tardes. Hoy seré su árbitro. Treinta, quince. Gana el Equipo A cuatro juegos a tres. Iguales a un set."
    override val nothingToUndo = "No hay nada que deshacer."
    override val matchOverNoPoint = "El partido ha terminado. Di deshacer, o empieza un partido nuevo."
    override fun serve(t: Team, c: String?) = "Saca ${c ?: eq(t)}."
    override fun setNumber(n: Int) = "${listOf("Primer", "Segundo", "Tercer", "Cuarto", "Quinto", "Sexto", "Séptimo").getOrElse(n - 1) { "Set $n," }} set."
    override val let = "Let. Se repite el punto."
    override val sayAgain = "Perdón, repite."
    override val noMatch = "Eso no cuadra con el marcador."
    override val whosePoint = "¿De quién es el punto? Di cucu, punto nuestro. O cucu, punto suyo."
    override val quietOn = "Modo silencio. Solo cantaré los juegos."
    override val quietOff = "Cantaré todos los puntos."
    override val micOff = "Micrófono apagado."
    override val help = "Di cucu y después: punto nuestro, punto suyo, o el marcador nuevo. También puedes preguntar: marcador, qué set, quién saca. O di deshacer, o nuevo partido."
    override fun minutesPlayed(n: Int) = if (n == 1) "Lleváis un minuto." else "Lleváis $n minutos."
    override val confirmNewMatch = "¿Empezar un partido nuevo? Di cucu, confirmar."
    override val louder = "Más alto."
    override val softer = "Más bajo."
    override val oneMoreSet = "Un set más."
    override val openPlay = "Juego libre. Seguid todo lo que queráis."
    override fun pointsWon(a: String, na: Int, b: String, nb: Int) = "Puntos ganados. $a, $na. $b, $nb."
}

/**
 * The newer languages speak only PadelPop's short script ([ShortCalls]), so these books cover the lines that script uses
 * (points, deuce, tiebreak numbers, change of ends, set numbers, rules, volume). The rest falls back to English text with no clip.
 */
object Catalan : Phrasebook by English {
    private val W = listOf(
        "zero", "u", "dos", "tres", "quatre", "cinc", "sis", "set", "vuit", "nou", "deu",
        "onze", "dotze", "tretze", "catorze", "quinze", "setze", "disset", "divuit", "dinou", "vint",
    )
    private val P = listOf("zero", "quinze", "trenta", "quaranta")
    fun num(n: Int) = W.getOrElse(n) { n.toString() }
    override fun ptsAll(i: Int) = "${cap(P[i])} iguals."
    override fun pts(a: Int, b: Int) = "${cap(P[a])}, ${P[b]}."
    override val deuce = "Iguals."
    override val golden = "Iguals. Punt d'or."
    override val gamesAllZero = "Set nou."
    override val tiebreak = "Tie-break."
    override val matchTiebreak = "Súper tie-break."
    override fun tbAll(n: Int) = "${cap(num(n))} iguals."
    override fun tb(a: Int, b: Int) = "${cap(num(a))}, ${num(b)}."
    override val setsFirst = "Primer set."
    override val changeEnds = "Canvi de costat."
    override val correction = "Correcció."
    override val newMatch = "Partit nou."
    override val rulesAdv = "Amb avantatges."
    override val rulesGolden = "Amb punt d'or."
    override val listening = "Escoltant."
    override val micAttention = "Revisa el micròfon."
    override val nothingToUndo = "No hi ha res a desfer."
    override val matchOverNoPoint = "El partit ha acabat. Digues desfer, o comença un partit nou."
    override fun setNumber(n: Int) = "${listOf("Primer", "Segon", "Tercer", "Quart", "Cinquè", "Sisè", "Setè").getOrElse(n - 1) { "Set $n," }} set."
    override val sayAgain = "Perdó, repeteix."
    override val micOff = "Micròfon apagat."
    override fun minutesPlayed(n: Int) = if (n == 1) "Porteu un minut." else "Porteu $n minuts."
    override val louder = "Més fort."
    override val softer = "Més fluix."
    override val oneMoreSet = "Un set més."
    override val openPlay = "Joc lliure. Seguiu tant com vulgueu."
    override fun pointsWon(a: String, na: Int, b: String, nb: Int) = "Punts guanyats. $a, $na. $b, $nb."
}

/** Korean: tennis loanwords for points (피프틴, 서티, 포티, 듀스), Sino-Korean numbers for games and tiebreaks. */
object Korean : Phrasebook by English {
    private val W = listOf(
        "영", "일", "이", "삼", "사", "오", "육", "칠", "팔", "구", "십",
        "십일", "십이", "십삼", "십사", "십오", "십육", "십칠", "십팔", "십구", "이십",
    )
    private val P = listOf("러브", "피프틴", "서티", "포티")
    fun num(n: Int) = W.getOrElse(n) { n.toString() }
    override fun ptsAll(i: Int) = "${P[i]} 올."
    override fun pts(a: Int, b: Int) = "${P[a]}, ${P[b]}."
    override val deuce = "듀스."
    override val golden = "듀스. 골든 포인트."
    override val gamesAllZero = "새 세트."
    override val tiebreak = "타이브레이크."
    override val matchTiebreak = "슈퍼 타이브레이크."
    override fun tbAll(n: Int) = "${num(n)} 대 ${num(n)}."
    override fun tb(a: Int, b: Int) = "${num(a)} 대 ${num(b)}."
    override val setsFirst = "첫 번째 세트."
    override val changeEnds = "코트 체인지."
    override val correction = "정정."
    override val newMatch = "새 경기."
    override val rulesAdv = "어드밴티지 방식."
    override val rulesGolden = "골든 포인트 방식."
    override val listening = "듣고 있어요."
    override val micAttention = "마이크를 확인하세요."
    override val nothingToUndo = "취소할 것이 없어요."
    override val matchOverNoPoint = "경기가 끝났어요. 취소라고 하거나 새 경기를 시작하세요."
    override fun setNumber(n: Int) = "${listOf("첫", "두", "세", "네", "다섯", "여섯", "일곱").getOrElse(n - 1) { "$n" }} 번째 세트."
    override val sayAgain = "다시 말해 주세요."
    override val micOff = "마이크 꺼짐."
    override fun minutesPlayed(n: Int) = "${n}분 경기했어요."
    override val louder = "크게."
    override val softer = "작게."
    override val oneMoreSet = "한 세트 더."
    override val openPlay = "자유 경기. 원하는 만큼 계속하세요."
    override fun pointsWon(a: String, na: Int, b: String, nb: Int) = "획득 포인트. $a $na, $b $nb."
}

/** Bisaya (Cebuano): points in the English that Filipino players use (fifteen, thirty, deuce), counts in Cebuano. */
object Cebuano : Phrasebook by English {
    private val W = listOf(
        "sero", "usa", "duha", "tulo", "upat", "lima", "unom", "pito", "walo", "siyam", "napulo",
        "napulog usa", "napulog duha", "napulog tulo", "napulog upat", "napulog lima", "napulog unom", "napulog pito",
        "napulog walo", "napulog siyam", "kawhaan",
    )
    private val P = listOf("love", "fifteen", "thirty", "forty")
    fun num(n: Int) = W.getOrElse(n) { n.toString() }
    override fun ptsAll(i: Int) = "${cap(P[i])} tabla."
    override fun pts(a: Int, b: Int) = "${cap(P[a])}, ${P[b]}."
    override val deuce = "Deuce."
    override val golden = "Deuce. Golden point."
    override val gamesAllZero = "Bag-ong set."
    override val tiebreak = "Tiebreak."
    override val matchTiebreak = "Super tiebreak."
    override fun tbAll(n: Int) = "${cap(num(n))} tabla."
    override fun tb(a: Int, b: Int) = "${cap(num(a))}, ${num(b)}."
    override val setsFirst = "Unang set."
    override val changeEnds = "Ilis og side."
    override val correction = "Koreksyon."
    override val newMatch = "Bag-ong duwa."
    override val rulesAdv = "Advantage nga iskor."
    override val rulesGolden = "Golden point nga iskor."
    override val listening = "Naminaw ko."
    override val micAttention = "Tan-awa ang mic."
    override val nothingToUndo = "Walay ma-undo."
    override val matchOverNoPoint = "Human na ang duwa. Ingna og undo, o sugdi og bag-ong duwa."
    override fun setNumber(n: Int) = if (n == 1) "Unang set." else
        "${listOf("Ikaduha", "Ikatulo", "Ikaupat", "Ikalima", "Ikaunom", "Ikapito").getOrElse(n - 2) { "Set $n," }} nga set."
    override val sayAgain = "Unsa to? Usba."
    override val micOff = "Gipalong ang mic."
    override fun minutesPlayed(n: Int) = if (n == 1) "Usa ka minuto na." else "$n ka minuto na."
    override val louder = "Kusog pa."
    override val softer = "Hinay-hinay."
    override val oneMoreSet = "Usa pa ka set."
    override val openPlay = "Libre nga duwa. Padayon lang kutob sa gusto ninyo."
    override fun pointsWon(a: String, na: Int, b: String, nb: Int) = "Puntos nga nadaog. $a, $na. $b, $nb."
}

/**
 * Builds everything the umpire says. Calm umpire wording; short calls for ordinary rallies.
 * Clip ids are the same in every language; only the words differ.
 */
object Calls {
    const val MAX_TB_CLIP = 10

    fun book(lang: Lang): Phrasebook = when (lang) {
        Lang.ES -> Spanish
        Lang.CA -> Catalan
        Lang.KO -> Korean
        Lang.CEB -> Cebuano
        Lang.EN -> English
    }

    private fun first(state: MatchState, s: CallSettings): Team =
        if (s.order == CallOrder.SERVER_FIRST) state.server else Team.US

    private fun key(t: Team) = if (t == Team.US) "us" else "them"
    private fun custom(t: Team, s: CallSettings): String? = if (s.names.isDefault) null else s.names.of(t)

    /** The short call after an ordinary rally, e.g. "Thirty, fifteen." */
    fun pointCall(state: MatchState, s: CallSettings): Seg {
        val b = book(s.lang)
        val ta = first(state, s)
        val pa = state.points(ta)
        val pb = state.points(ta.other())
        if (state.inTiebreak) {
            return if (pa == pb) Seg(if (pa <= MAX_TB_CLIP) "tb_all_$pa" else null, b.tbAll(pa))
            else Seg(if (pa <= MAX_TB_CLIP && pb <= MAX_TB_CLIP) "tb_${pa}_$pb" else null, b.tb(pa, pb))
        }
        if (state.isGoldenPoint) return Seg("golden_point", b.golden)
        if (state.isDeuce) return Seg("deuce", b.deuce)
        state.advantage?.let { adv ->
            val c = custom(adv, s)
            return Seg(if (c == null) "adv_${key(adv)}" else null, b.adv(adv, c))
        }
        val ia = minOf(pa, 3)
        val ib = minOf(pb, 3)
        return if (ia == ib) Seg("pts_all_$ia", b.ptsAll(ia)) else Seg("pts_${ia}_$ib", b.pts(ia, ib))
    }

    fun gamesStatus(state: MatchState, s: CallSettings): Seg {
        val b = book(s.lang)
        val gu = state.gamesUs
        val gt = state.gamesThem
        if (gu == gt) return if (gu == 0) Seg("games_all_0", b.gamesAllZero) else Seg("games_all_$gu", b.gamesAll(gu))
        val leader = if (gu > gt) Team.US else Team.THEM
        val hi = maxOf(gu, gt)
        val lo = minOf(gu, gt)
        val c = custom(leader, s)
        return Seg(if (c == null) "games_lead_${key(leader)}_${hi}_$lo" else null, b.gamesLead(leader, hi, lo, c))
    }

    fun setsStatus(state: MatchState, s: CallSettings): Seg? {
        val b = book(s.lang)
        val su = state.setsUs
        val st = state.setsThem
        if (state.config.setsToWin == 1) return null
        if (su == 0 && st == 0) return Seg("sets_first", b.setsFirst)
        if (su == st) return Seg("sets_all_$su", b.setsAll(su))
        val leader = if (su > st) Team.US else Team.THEM
        val hi = maxOf(su, st)
        val lo = minOf(su, st)
        val c = custom(leader, s)
        return Seg(if (c == null) "sets_lead_${key(leader)}_${hi}_$lo" else null, b.setsLead(leader, hi, lo, c))
    }

    private fun serveSeg(state: MatchState, s: CallSettings): Seg {
        val c = custom(state.server, s)
        return Seg(if (c == null) "serve_${key(state.server)}" else null, book(s.lang).serve(state.server, c))
    }

    /** What the umpire says after a rally. */
    fun afterRally(t: Transition, s: CallSettings): Announcement {
        if (s.short) return ShortCalls.afterRally(t, s)
        val b = book(s.lang)
        val st = t.after
        val out = ArrayList<Seg>()
        when {
            t.matchWinner != null -> {
                val w = t.matchWinner
                val ws = st.sets(w)
                val ls = st.sets(w.other())
                val c = custom(w, s)
                out += Seg(if (c == null) "match_${key(w)}_${ws}_$ls" else null, b.match(w, ws, ls, c))
            }
            t.setWinner != null -> {
                val r = st.completedSets.last()
                val w = t.setWinner
                val c = custom(w, s)
                out += if (r.matchTiebreak) Seg(if (c == null) "set_${key(w)}_tb" else null, b.setWonTb(w, c))
                else {
                    val wg = if (w == Team.US) r.us else r.them
                    val lg = if (w == Team.US) r.them else r.us
                    Seg(if (c == null) "set_${key(w)}_${wg}_$lg" else null, b.setWon(w, wg, lg, c))
                }
                setsStatus(st, s)?.let { out += it }
                if (t.matchTiebreakStarted) out += Seg("match_tiebreak", b.matchTiebreak)
                if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", b.changeEnds)
                if (s.announceServer) out += serveSeg(st, s)
            }
            t.gameWinner != null -> {
                val c = custom(t.pointWinner, s)
                out += Seg(if (c == null) "game_${key(t.pointWinner)}" else null, b.game(t.pointWinner, c))
                out += gamesStatus(st, s)
                if (t.tiebreakStarted) out += Seg("tiebreak", b.tiebreak)
                if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", b.changeEnds)
                if (s.announceServer) out += serveSeg(st, s)
            }
            else -> {
                out += pointCall(st, s)
                if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", b.changeEnds)
            }
        }
        return Announcement(out)
    }

    /** "What's the score?" — reads points, games in this set and sets, changing nothing. */
    fun fullScore(state: MatchState, s: CallSettings): Announcement {
        if (s.short) return ShortCalls.fullScore(state, s)
        val b = book(s.lang)
        if (state.isOver) {
            val w = state.winner!!
            return Announcement(listOf(Seg(null,
                b.matchOverReadout(w, custom(w, s), state.sets(w), state.sets(w.other()), state.completedSets))))
        }
        val out = ArrayList<Seg>()
        if (state.inMatchTiebreak) out += Seg("match_tiebreak", b.matchTiebreak)
        else if (state.inTiebreak) out += Seg("tiebreak", b.tiebreak)
        out += pointCall(state, s)
        if (!state.inMatchTiebreak) out += gamesStatus(state, s)
        setsStatus(state, s)?.let { out += it }
        return Announcement(out)
    }

    fun undo(state: MatchState, s: CallSettings): Announcement = if (s.short) ShortCalls.undo(state, s) else
        Announcement(listOf(Seg("correction", book(s.lang).correction)) + fullScore(state, s).segs)

    fun newMatch(config: MatchConfig, s: CallSettings): Announcement {
        if (s.short) return ShortCalls.newMatch(config, s)
        val b = book(s.lang)
        return Announcement(listOf(Seg("new_match", b.newMatch), rules(config, s.lang), serveSeg(PadelScoring.initial(config), s)))
    }

    fun rules(config: MatchConfig, lang: Lang): Seg {
        val b = book(lang)
        return if (config.deuceRule == DeuceRule.ADVANTAGE) Seg("rules_adv", b.rulesAdv) else Seg("rules_golden", b.rulesGolden)
    }
    fun rulesChanged(config: MatchConfig, lang: Lang) = Announcement(listOf(rules(config, lang)))
    fun confirmNewMatch(lang: Lang, short: Boolean = false) = if (short) ShortCalls.confirmNewMatch(lang) else simple("confirm_new", book(lang).confirmNewMatch)
    /** "One more set": then where the match stands now. */
    fun oneMoreSet(state: MatchState, s: CallSettings): Announcement {
        val head = if (state.config.open) (if (s.short) ShortCalls.openPlay(s.lang) else simple("open_play", book(s.lang).openPlay)) else simple("one_more_set", book(s.lang).oneMoreSet)
        return Announcement(head.segs + whatSet(state, s).segs)
    }

    fun volume(up: Boolean, lang: Lang) = if (up) simple("louder", book(lang).louder) else simple("softer", book(lang).softer)
    fun pointsWon(us: Int, them: Int, s: CallSettings) = Announcement(listOf(Seg(null,
        book(s.lang).pointsWon(s.names.label(Team.US, s.lang), us, s.names.label(Team.THEM, s.lang), them))))

    fun nothingToUndo(lang: Lang) = Announcement(listOf(Seg(null, book(lang).nothingToUndo)))
    fun matchOverNoPoint(lang: Lang) = Announcement(listOf(Seg(null, book(lang).matchOverNoPoint)))
    fun micAttention(lang: Lang, short: Boolean = false) = if (short) ShortCalls.micAttention(lang) else Announcement(listOf(Seg("mic_attention", book(lang).micAttention)))
    fun listening(lang: Lang, short: Boolean = false) = if (short) ShortCalls.listening(lang) else Announcement(listOf(Seg("listening", book(lang).listening)))
    fun preview(lang: Lang) = Announcement(listOf(Seg("preview", book(lang).preview)))

    private fun simple(clip: String, text: String) = Announcement(listOf(Seg(clip, text)))
    fun let(lang: Lang, short: Boolean = false) = if (short) ShortCalls.let(lang) else simple("let", book(lang).let)
    fun sayAgain(lang: Lang, short: Boolean = false) = if (short) ShortCalls.sayAgain(lang) else simple("say_again", book(lang).sayAgain)
    fun whosePoint(lang: Lang, short: Boolean = false) = if (short) ShortCalls.whosePoint(lang) else simple("whose_point", book(lang).whosePoint)
    fun quiet(on: Boolean, lang: Lang, short: Boolean = false) = if (short) ShortCalls.quiet(on, lang) else if (on) simple("quiet_on", book(lang).quietOn) else simple("quiet_off", book(lang).quietOff)
    fun micOff(lang: Lang) = simple("mic_off", book(lang).micOff)
    fun help(lang: Lang, short: Boolean = false) = if (short) ShortCalls.help(lang) else simple("help", book(lang).help)
    fun minutesPlayed(n: Int, lang: Lang) = Announcement(listOf(Seg(null, book(lang).minutesPlayed(n))))

    /** "That doesn't match the score." followed by the real score. */
    fun noMatch(state: MatchState, s: CallSettings) = if (s.short) ShortCalls.noMatch(state, s) else
        Announcement(listOf(Seg("no_match", book(s.lang).noMatch)) + fullScore(state, s).segs)

    /** "Who serves?" */
    fun whoServes(state: MatchState, s: CallSettings, side: Side? = null) =
        if (s.short) ShortCalls.whoServes(state, s, side) else Announcement(listOf(serveSeg(state, s)))

    /** "What set is it?" -> "Second set. One set all." */
    fun whatSet(state: MatchState, s: CallSettings): Announcement {
        if (state.isOver) return fullScore(state, s)
        if (s.short) return ShortCalls.whatSet(state, s)
        val n = state.setNumber
        val out = mutableListOf(Seg(if (n == 1) "sets_first" else if (n <= 7) "set_no_$n" else null, book(s.lang).setNumber(n)))
        if (n > 1) setsStatus(state, s)?.let { out += it }
        return Announcement(out)
    }

    /** "How many games?" -> "We lead four games to three. One set all." */
    fun whatGames(state: MatchState, s: CallSettings): Announcement {
        if (state.isOver || state.inMatchTiebreak) return fullScore(state, s)
        if (s.short) return ShortCalls.whatGames(state, s)
        return Announcement(listOfNotNull(gamesStatus(state, s), setsStatus(state, s)))
    }

    /** A short sample game, for the "Hear a game" button. */
    fun sampleGame(lang: Lang): Announcement {
        val b = book(lang)
        return Announcement(listOf(
            Seg("deuce", b.deuce), Seg("adv_us", b.adv(Team.US, null)), Seg("game_us", b.game(Team.US, null)),
            Seg("games_lead_us_4_3", b.gamesLead(Team.US, 4, 3, null)), Seg("change_ends", b.changeEnds),
        ))
    }

    /** Every clip the app can play, with its text, for one language. Used to render the bundled voices. */
    fun clipCatalog(lang: Lang = Lang.EN): Map<String, String> {
        val b = book(lang)
        val m = LinkedHashMap<String, String>()
        for (a in 0..3) for (c in 0..3) {
            if (a == c) m["pts_all_$a"] = b.ptsAll(a) else m["pts_${a}_$c"] = b.pts(a, c)
        }
        m["deuce"] = b.deuce
        m["golden_point"] = b.golden
        m["adv_us"] = b.adv(Team.US, null)
        m["adv_them"] = b.adv(Team.THEM, null)
        m["game_us"] = b.game(Team.US, null)
        m["game_them"] = b.game(Team.THEM, null)
        m["games_all_0"] = b.gamesAllZero
        for (g in 1..6) m["games_all_$g"] = b.gamesAll(g)
        for (t in Team.entries) for (hi in 1..7) for (lo in 0 until hi) {
            if (hi == 7 && lo < 5) continue
            m["games_lead_${key(t)}_${hi}_$lo"] = b.gamesLead(t, hi, lo, null)
        }
        m["tiebreak"] = b.tiebreak
        m["match_tiebreak"] = b.matchTiebreak
        for (a in 0..MAX_TB_CLIP) for (c in 0..MAX_TB_CLIP) {
            if (a == c) m["tb_all_$a"] = b.tbAll(a) else m["tb_${a}_$c"] = b.tb(a, c)
        }
        for (t in Team.entries) {
            for ((wg, lg) in listOf(6 to 0, 6 to 1, 6 to 2, 6 to 3, 6 to 4, 7 to 5, 7 to 6)) {
                m["set_${key(t)}_${wg}_$lg"] = b.setWon(t, wg, lg, null)
            }
            m["set_${key(t)}_tb"] = b.setWonTb(t, null)
            for (hi in 1..4) for (lo in 0 until hi) m["sets_lead_${key(t)}_${hi}_$lo"] = b.setsLead(t, hi, lo, null)
            for ((ws, ls) in listOf(1 to 0, 2 to 0, 2 to 1, 3 to 0, 3 to 1, 3 to 2, 4 to 0, 4 to 1, 4 to 2, 4 to 3)) m["match_${key(t)}_${ws}_$ls"] = b.match(t, ws, ls, null)
        }
        m["sets_first"] = b.setsFirst
        m["sets_all_1"] = b.setsAll(1)
        m["sets_all_2"] = b.setsAll(2)
        m["sets_all_3"] = b.setsAll(3)
        m["change_ends"] = b.changeEnds
        m["correction"] = b.correction
        m["new_match"] = b.newMatch
        m["rules_adv"] = b.rulesAdv
        m["rules_golden"] = b.rulesGolden
        m["listening"] = b.listening
        m["mic_attention"] = b.micAttention
        m["preview"] = b.preview
        m["serve_us"] = b.serve(Team.US, null)
        m["serve_them"] = b.serve(Team.THEM, null)
        for (n in 2..7) m["set_no_$n"] = b.setNumber(n)
        m["let"] = b.let
        m["say_again"] = b.sayAgain
        m["no_match"] = b.noMatch
        m["whose_point"] = b.whosePoint
        m["quiet_on"] = b.quietOn
        m["quiet_off"] = b.quietOff
        m["mic_off"] = b.micOff
        m["help"] = b.help
        m["confirm_new"] = b.confirmNewMatch
        m["louder"] = b.louder
        m["softer"] = b.softer
        m["one_more_set"] = b.oneMoreSet
        m["open_play"] = b.openPlay
        return m
    }
}
