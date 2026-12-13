package app.padelumpire.engine

/**
 * PadelPop's short script: the screen does the bookkeeping, so the voice says only what players need.
 * Ordinary points are unchanged ("Thirty, fifteen."). After a game: "Game, Blue. Four three." plus "Change ends." when due.
 * Teams are Blue and Red (azules / rojos) unless the players typed their own team names, which are spoken as typed.
 * New clip ids start with "s_"; point, deuce and tiebreak numbers reuse the existing clips.
 */
object ShortCalls {
    private interface Words {
        fun team(t: Team): String
        val num: List<String>
        val love: String
        fun all(n: String): String
        fun bare(hi: Int, lo: Int): String
        fun game(w: String): String
        fun set(w: String): String
        fun adv(w: String): String
        fun match(w: String): String
        fun serves(w: String, plural: Boolean): String
        fun servesFrom(w: String, side: Side, plural: Boolean): String
        val golden: String
        val superTb: String
        val newMatch: String
        fun readGames(hi: Int, lo: Int): String
        fun readSets(hi: Int, lo: Int): String
        /** Compact languages: "Games." / "Sets." said before a bare score clip. */
        val gamesLabel: String get() = ""
        val setsLabel: String get() = ""
        fun won(w: String, ws: Int, ls: Int, sets: List<SetResult>): String
        val backTo: String
        val notPossible: String
        val whosePoint: String
        val sayAgain: String
        val let: String
        val confirmNew: String
        val listening: String
        val quietOn: String
        val quietOff: String
        val micAttention: String
        val help: String
        val openPlay: String
    }

    private object En : Words {
        override fun team(t: Team) = if (t == Team.US) "Blue" else "Red"
        override val num = listOf("love", "one", "two", "three", "four", "five", "six", "seven")
        override val love = "love"
        override fun all(n: String) = "${cap(n)} all."
        override fun bare(hi: Int, lo: Int) = if (hi == lo) all(num[hi]) else "${cap(num[hi])} ${num[lo]}."
        override fun game(w: String) = "Game, $w."
        override fun set(w: String) = "Set, $w."
        override fun adv(w: String) = "Advantage $w."
        override fun match(w: String) = "Game, set and match, $w!"
        override fun serves(w: String, plural: Boolean) = "$w serves."
        override fun servesFrom(w: String, side: Side, plural: Boolean) = "$w serves, from the ${if (side == Side.LEFT) "left" else "right"}."
        override val golden = "Golden point."
        override val superTb = "Super tiebreak."
        override val newMatch = "New match."
        override fun readGames(hi: Int, lo: Int) = "Games " + (if (hi == lo) "${num[hi]} all." else "${num[hi]} ${num[lo]}.")
        override fun readSets(hi: Int, lo: Int) = "Sets " + (if (hi == lo) "${num[hi]} all." else "${num[hi]} ${num[lo]}.")
        override fun won(w: String, ws: Int, ls: Int, sets: List<SetResult>) =
            "$w won, ${num[ws]} ${num[ls]}. " + sets.joinToString(", ") { r ->
                if (r.matchTiebreak) "super tiebreak ${r.tiebreakUs} ${r.tiebreakThem}" else "${English.num(r.us)} ${English.num(r.them)}"
            } + "."
        override val backTo = "Back to"
        override val notPossible = "Not possible. It's"
        override val whosePoint = "Whose point? Blue or Red?"
        override val sayAgain = "Again?"
        override val let = "Let. Replay."
        override val confirmNew = "New match? Say confirm."
        override val listening = "Yes?"
        override val quietOn = "Games only."
        override val quietOff = "Every point."
        override val micAttention = "Check the mic."
        override val help = "Say cucu, then: our point, their point, score, or undo."
        override val openPlay = "Open play."
    }

    private object Es : Words {
        override fun team(t: Team) = if (t == Team.US) "azules" else "rojos"
        override val num = listOf("cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete")
        override val love = "cero"
        override fun all(n: String) = "${cap(n)} iguales."
        override fun bare(hi: Int, lo: Int) = if (hi == lo) all(num[hi]) else "${cap(num[hi])} ${num[lo]}."
        override fun game(w: String) = "Juego, $w."
        override fun set(w: String) = "Set, $w."
        override fun adv(w: String) = "Ventaja $w."
        override fun match(w: String) = "Juego, set y partido, ¡$w!"
        override fun serves(w: String, plural: Boolean) = if (plural) "Sacan $w." else "Saca $w."
        override fun servesFrom(w: String, side: Side, plural: Boolean) =
            (if (plural) "Sacan $w" else "Saca $w") + ", desde la ${if (side == Side.LEFT) "izquierda" else "derecha"}."
        override val golden = "Punto de oro."
        override val superTb = "Súper tie-break."
        override val newMatch = "Nuevo partido."
        override fun readGames(hi: Int, lo: Int) = "Juegos " + (if (hi == lo) "${num[hi]} iguales." else "${num[hi]} ${num[lo]}.")
        override fun readSets(hi: Int, lo: Int) = if (hi == lo) "${cap(if (hi == 1) "un" else num[hi])} ${if (hi == 1) "set" else "sets"} iguales."
            else "Sets ${num[hi]} ${num[lo]}."
        override fun won(w: String, ws: Int, ls: Int, sets: List<SetResult>) =
            "Ganan $w, ${num[ws]} ${num[ls]}. " + sets.joinToString(", ") { r ->
                if (r.matchTiebreak) "súper tie-break ${r.tiebreakUs} ${r.tiebreakThem}" else "${Spanish.num(r.us)} ${Spanish.num(r.them)}"
            } + "."
        override val backTo = "Volvemos a"
        override val notPossible = "No es posible. Va"
        override val whosePoint = "¿Azules o rojos?"
        override val sayAgain = "¿Otra vez?"
        override val let = "Let. Se repite."
        override val confirmNew = "¿Nuevo partido? Di confirmar."
        override val listening = "¿Sí?"
        override val quietOn = "Solo juegos."
        override val quietOff = "Cada punto."
        override val micAttention = "Revisa el micro."
        override val help = "Di cucu y después: punto nuestro, punto suyo, marcador o deshacer."
        override val openPlay = "Juego libre."
    }

    private object Ca : Words {
        override fun team(t: Team) = if (t == Team.US) "blaus" else "vermells"
        override val num = listOf("zero", "u", "dos", "tres", "quatre", "cinc", "sis", "set", "vuit", "nou")
        override val love = "zero"
        override fun all(n: String) = "${cap(n)} iguals."
        override fun bare(hi: Int, lo: Int) = if (hi == lo) all(num[hi]) else "${cap(num[hi])} ${num[lo]}."
        override fun game(w: String) = "Joc, $w."
        override fun set(w: String) = "Set, $w."
        override fun adv(w: String) = "Avantatge $w."
        override fun match(w: String) = "Joc, set i partit, $w!"
        override fun serves(w: String, plural: Boolean) = if (plural) "Treuen els $w." else "Treu $w."
        override fun servesFrom(w: String, side: Side, plural: Boolean) =
            (if (plural) "Treuen els $w" else "Treu $w") + ", des de ${if (side == Side.LEFT) "l'esquerra" else "la dreta"}."
        override val golden = "Punt d'or."
        override val superTb = "Súper tie-break."
        override val newMatch = "Partit nou."
        override fun readGames(hi: Int, lo: Int) = "Jocs " + (if (hi == lo) "${num[hi]} iguals." else "${num[hi]} ${num[lo]}.")
        override fun readSets(hi: Int, lo: Int) = if (hi == lo) "${cap(if (hi == 1) "un" else num[hi])} ${if (hi == 1) "set" else "sets"} iguals."
            else "Sets ${num[hi]} ${num[lo]}."
        override val gamesLabel = "Jocs."
        override val setsLabel = "Sets."
        override fun won(w: String, ws: Int, ls: Int, sets: List<SetResult>) =
            "Guanyen $w, ${num[ws]} ${num[ls]}. " + sets.joinToString(", ") { r ->
                if (r.matchTiebreak) "súper tie-break ${r.tiebreakUs} ${r.tiebreakThem}" else "${Catalan.num(r.us)} ${Catalan.num(r.them)}"
            } + "."
        override val backTo = "Tornem a"
        override val notPossible = "No pot ser. Anem"
        override val whosePoint = "Blaus o vermells?"
        override val sayAgain = "Una altra vegada?"
        override val let = "Let. Es repeteix."
        override val confirmNew = "Partit nou? Digues confirmar."
        override val listening = "Sí?"
        override val quietOn = "Només jocs."
        override val quietOff = "Cada punt."
        override val micAttention = "Revisa el micro."
        override val help = "Digues cucu i després: punt nostre, punt seu, marcador o desfer."
        override val openPlay = "Joc lliure."
    }

    private object Ko : Words {
        override fun team(t: Team) = if (t == Team.US) "블루" else "레드"
        override val num = listOf("영", "일", "이", "삼", "사", "오", "육", "칠", "팔", "구")
        override val love = "영"
        override fun all(n: String) = "$n 대 $n."
        override fun bare(hi: Int, lo: Int) = if (hi == lo) all(num[hi]) else "${num[hi]} 대 ${num[lo]}."
        override fun game(w: String) = "게임, $w."
        override fun set(w: String) = "세트, $w."
        override fun adv(w: String) = "어드밴티지 $w."
        override fun match(w: String) = "게임, 세트 앤 매치, $w!"
        override fun serves(w: String, plural: Boolean) = "$w 서브."
        override fun servesFrom(w: String, side: Side, plural: Boolean) = "$w 서브, ${if (side == Side.LEFT) "왼쪽" else "오른쪽"}에서."
        override val golden = "골든 포인트."
        override val superTb = "슈퍼 타이브레이크."
        override val newMatch = "새 경기."
        override fun readGames(hi: Int, lo: Int) = "게임 스코어 ${num[hi]} 대 ${num[lo]}."
        override fun readSets(hi: Int, lo: Int) = "세트 스코어 ${num[hi]} 대 ${num[lo]}."
        override val gamesLabel = "게임 스코어."
        override val setsLabel = "세트 스코어."
        override fun won(w: String, ws: Int, ls: Int, sets: List<SetResult>) =
            "$w 승리, ${num[ws]} 대 ${num[ls]}. " + sets.joinToString(", ") { r ->
                if (r.matchTiebreak) "슈퍼 타이브레이크 ${r.tiebreakUs} 대 ${r.tiebreakThem}" else "${Korean.num(r.us)} 대 ${Korean.num(r.them)}"
            } + "."
        override val backTo = "정정."
        override val notPossible = "그건 안 돼요. 지금"
        override val whosePoint = "블루? 레드?"
        override val sayAgain = "다시요?"
        override val let = "렛. 다시 하세요."
        override val confirmNew = "새 경기? 확인이라고 말하세요."
        override val listening = "네?"
        override val quietOn = "게임만."
        override val quietOff = "모든 포인트."
        override val micAttention = "마이크를 확인하세요."
        override val help = "쿠쿠 다음에: 우리 포인트, 상대 포인트, 스코어, 취소라고 말하세요."
        override val openPlay = "자유 경기."
    }

    private object Ceb : Words {
        override fun team(t: Team) = if (t == Team.US) "Asul" else "Pula"
        override val num = listOf("sero", "usa", "duha", "tulo", "upat", "lima", "unom", "pito", "walo", "siyam")
        override val love = "sero"
        override fun all(n: String) = "${cap(n)} tabla."
        override fun bare(hi: Int, lo: Int) = if (hi == lo) all(num[hi]) else "${cap(num[hi])} ${num[lo]}."
        override fun game(w: String) = "Game, $w."
        override fun set(w: String) = "Set, $w."
        override fun adv(w: String) = "Advantage $w."
        override fun match(w: String) = "Game, set ug match, $w!"
        override fun serves(w: String, plural: Boolean) = "$w ang mo-serve."
        override fun servesFrom(w: String, side: Side, plural: Boolean) = "$w ang mo-serve, gikan sa ${if (side == Side.LEFT) "wala" else "tuo"}."
        override val golden = "Golden point."
        override val superTb = "Super tiebreak."
        override val newMatch = "Bag-ong duwa."
        override fun readGames(hi: Int, lo: Int) = "Games " + (if (hi == lo) "${num[hi]} tabla." else "${num[hi]} ${num[lo]}.")
        override fun readSets(hi: Int, lo: Int) = "Sets " + (if (hi == lo) "${num[hi]} tabla." else "${num[hi]} ${num[lo]}.")
        override val gamesLabel = "Games."
        override val setsLabel = "Sets."
        override fun won(w: String, ws: Int, ls: Int, sets: List<SetResult>) =
            "Midaog ang $w, ${num[ws]} ${num[ls]}. " + sets.joinToString(", ") { r ->
                if (r.matchTiebreak) "super tiebreak ${r.tiebreakUs} ${r.tiebreakThem}" else "${Cebuano.num(r.us)} ${Cebuano.num(r.them)}"
            } + "."
        override val backTo = "Balik sa"
        override val notPossible = "Dili pwede. Karon"
        override val whosePoint = "Asul o Pula?"
        override val sayAgain = "Unsa to?"
        override val let = "Let. Usba."
        override val confirmNew = "Bag-ong duwa? Ingna og confirm."
        override val listening = "Oo?"
        override val quietOn = "Games ra."
        override val quietOff = "Matag puntos."
        override val micAttention = "Tan-awa ang mic."
        override val help = "Ingna og cucu, dayon: among puntos, ilang puntos, iskor, o undo."
        override val openPlay = "Libre nga duwa."
    }

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
    private fun w(lang: Lang): Words = when (lang) { Lang.ES -> Es; Lang.CA -> Ca; Lang.KO -> Ko; Lang.CEB -> Ceb; Lang.EN -> En }
    private fun key(t: Team) = if (t == Team.US) "us" else "them"
    private fun custom(t: Team, s: CallSettings): String? = if (s.names.isDefault) null else s.names.of(t)
    private fun teamWord(t: Team, s: CallSettings) = custom(t, s) ?: w(s.lang).team(t)

    /** "Four three.", "Three all.", "One love." with the leader first. */
    private fun bareMax(lang: Lang) = if (lang.webOnly) 9 else 7
    private fun bare(hi: Int, lo: Int, lang: Lang): Seg =
        if (hi <= bareMax(lang)) Seg(if (hi == lo) "s_all_$hi" else "s_n_${hi}_$lo", w(lang).bare(hi, lo))
        else Seg(null, "$hi $lo.")

    private fun gamesBare(st: MatchState, lang: Lang): Seg = bare(maxOf(st.gamesUs, st.gamesThem), minOf(st.gamesUs, st.gamesThem), lang)

    fun serveSeg(state: MatchState, s: CallSettings, side: Side? = null): Seg {
        val t = state.server
        val c = custom(t, s)
        val word = teamWord(t, s)
        val plural = c == null
        return if (side == null) Seg(if (c == null) "s_serve_${key(t)}" else null, w(s.lang).serves(word, plural))
        else Seg(if (c == null) "s_serve_${key(t)}_${side.name.lowercase()}" else null, w(s.lang).servesFrom(word, side, plural))
    }

    fun pointCall(state: MatchState, s: CallSettings): Seg {
        if (!state.inTiebreak && state.isGoldenPoint) return Seg("s_golden", w(s.lang).golden)
        state.advantage?.takeIf { !state.inTiebreak }?.let { adv ->
            val c = custom(adv, s)
            return Seg(if (c == null) "s_adv_${key(adv)}" else null, w(s.lang).adv(teamWord(adv, s)))
        }
        if (s.lang.webOnly && state.inTiebreak) {
            // Compact languages: "Blue. Four three." from the leader's colour and a bare score, no per-score tiebreak lines.
            val pu = state.points(Team.US); val pt = state.points(Team.THEM)
            return bare(maxOf(pu, pt), minOf(pu, pt), s.lang)
        }
        return Calls.pointCall(state, s)
    }

    /** Tiebreak leader in compact languages ("Blue."), said before the bare score. */
    private fun tbLeader(state: MatchState, s: CallSettings): Seg? {
        if (!s.lang.webOnly || !state.inTiebreak) return null
        val pu = state.points(Team.US); val pt = state.points(Team.THEM)
        if (pu == pt) return null
        val t = if (pu > pt) Team.US else Team.THEM
        return Seg(if (custom(t, s) == null) "s_lead_${key(t)}" else null, cap(teamWord(t, s)) + ".")
    }

    fun afterRally(t: Transition, s: CallSettings): Announcement {
        val st = t.after
        val words = w(s.lang)
        val out = ArrayList<Seg>()
        fun changeEnds() { if (t.changeEnds && s.announceChangeEnds) out += Seg("change_ends", Calls.book(s.lang).changeEnds) }
        when {
            t.matchWinner != null -> {
                val wn = t.matchWinner
                out += Seg(if (custom(wn, s) == null) "s_match_${key(wn)}" else null, words.match(teamWord(wn, s)))
            }
            t.setWinner != null -> {
                val r = st.completedSets.last()
                val wn = t.setWinner
                out += Seg(if (custom(wn, s) == null) "s_set_${key(wn)}" else null, words.set(teamWord(wn, s)))
                if (!r.matchTiebreak) out += bare(maxOf(r.us, r.them), minOf(r.us, r.them), s.lang)
                if (st.setsUs == st.setsThem && st.config.setsToWin > 1) out += setsSegs(st.setsUs, st.setsThem, s.lang)
                if (t.matchTiebreakStarted) out += Seg("s_super_tb", words.superTb)
                changeEnds()
                if (s.announceServer) out += serveSeg(st, s)
            }
            t.gameWinner != null -> {
                if (t.tiebreakStarted) {
                    out += gamesBare(st, s.lang)
                    out += Seg("tiebreak", Calls.book(s.lang).tiebreak)
                } else {
                    val wn = t.gameWinner
                    out += Seg(if (custom(wn, s) == null) "s_game_${key(wn)}" else null, words.game(teamWord(wn, s)))
                    out += gamesBare(st, s.lang)
                }
                changeEnds()
                if (s.announceServer) out += serveSeg(st, s)
            }
            else -> {
                tbLeader(st, s)?.let { out += it }
                out += pointCall(st, s)
                changeEnds()
            }
        }
        return Announcement(out)
    }

    /** "Cucu, score": "Thirty, fifteen. Games four three. Sets one all." */
    fun fullScore(state: MatchState, s: CallSettings): Announcement {
        val words = w(s.lang)
        if (state.isOver) {
            val wn = state.winner!!
            val ws = state.sets(wn); val ls = state.sets(wn.other())
            // Default teams: "Game, set and match, Blue! Sets two one." from recorded clips, in the chosen voice.
            if (custom(wn, s) == null && ws <= 4) return Announcement(listOf(
                Seg("s_match_${key(wn)}", words.match(teamWord(wn, s))),
            ) + setsSegs(ws, ls, s.lang))
            return Announcement(listOf(Seg(null, words.won(cap(teamWord(wn, s)), ws, ls, state.completedSets))))
        }
        val out = ArrayList<Seg>()
        if (state.inMatchTiebreak) out += Seg("s_super_tb", words.superTb)
        else if (state.inTiebreak) out += Seg("tiebreak", Calls.book(s.lang).tiebreak)
        tbLeader(state, s)?.let { out += it }
        out += pointCall(state, s)
        if (!state.inMatchTiebreak) out += readGames(state, s.lang)
        out += readSets(state, s.lang)
        return Announcement(out)
    }

    private fun readGames(state: MatchState, lang: Lang): List<Seg> {
        val hi = maxOf(state.gamesUs, state.gamesThem); val lo = minOf(state.gamesUs, state.gamesThem)
        if (lang.webOnly) return listOf(Seg("s_rd_games", w(lang).gamesLabel), bare(hi, lo, lang))
        return listOf(Seg(if (hi <= 7) (if (hi == lo) "s_rd_games_all_$hi" else "s_rd_games_${hi}_$lo") else null, w(lang).readGames(hi, lo)))
    }

    /** "Sets two one." In compact languages a "Sets." clip and a bare score clip. */
    private fun setsSegs(a: Int, b: Int, lang: Lang): List<Seg> {
        val hi = maxOf(a, b); val lo = minOf(a, b)
        if (lang.webOnly) return listOf(Seg("s_rd_sets", w(lang).setsLabel), bare(hi, lo, lang))
        return listOf(Seg(if (hi <= 4) (if (hi == lo) "s_rd_sets_all_$hi" else "s_rd_sets_${hi}_$lo") else null, w(lang).readSets(hi, lo)))
    }

    private fun readSets(state: MatchState, lang: Lang): List<Seg> {
        if (state.config.setsToWin == 1 || (state.setsUs == 0 && state.setsThem == 0)) return emptyList()
        return setsSegs(state.setsUs, state.setsThem, lang)
    }

    /** "What set?": "Second set. Sets one love." */
    fun whatSet(state: MatchState, s: CallSettings): Announcement {
        val n = state.setNumber
        val out = mutableListOf(Seg(if (n == 1) "sets_first" else if (n <= 7) "set_no_$n" else null, Calls.book(s.lang).setNumber(n)))
        out += readSets(state, s.lang)
        return Announcement(out)
    }

    /** "How many games?": "Games four three. Sets one all." */
    fun whatGames(state: MatchState, s: CallSettings): Announcement = Announcement(readGames(state, s.lang) + readSets(state, s.lang))

    /** Everything the short script can say in one language, including the lines it shares with [Calls]. */
    fun voiceCatalog(lang: Lang): Map<String, String> {
        val shared = Regex("^(pts_|deuce|${if (lang.webOnly) "" else "tb_|"}tiebreak|change_ends|sets_first|set_no_|rules_|mic_off|louder|softer|one_more_set)")
        val m = LinkedHashMap<String, String>()
        m.putAll(clipCatalog(lang))
        Calls.clipCatalog(lang).forEach { (k, v) -> if (shared.containsMatchIn(k)) m[k] = v }
        m.putAll(Hype.clipCatalog(lang))
        return m
    }

    private fun lower(seg: Seg) = seg.copy(text = seg.text.replaceFirstChar { it.lowercase() })

    /** Undo: "Back to thirty, fifteen." */
    fun undo(state: MatchState, s: CallSettings): Announcement =
        if (state.isOver) fullScore(state, s)
        else Announcement(listOfNotNull(Seg("s_back_to", w(s.lang).backTo), tbLeader(state, s), lower(pointCall(state, s))))

    /** A spoken score that cannot be right: "Not possible. It's thirty, fifteen." */
    fun noMatch(state: MatchState, s: CallSettings): Announcement =
        Announcement(listOfNotNull(Seg("s_not_possible", w(s.lang).notPossible), tbLeader(state, s), lower(pointCall(state, s))))

    fun newMatch(config: MatchConfig, s: CallSettings) =
        Announcement(listOf(Seg("s_new_match", w(s.lang).newMatch), serveSeg(PadelScoring.initial(config), s)))

    fun whoServes(state: MatchState, s: CallSettings, side: Side?) = Announcement(listOf(serveSeg(state, s, side)))

    fun whosePoint(lang: Lang) = one("s_whose_point", w(lang).whosePoint)
    fun sayAgain(lang: Lang) = one("s_say_again", w(lang).sayAgain)
    fun let(lang: Lang) = one("s_let", w(lang).let)
    fun confirmNewMatch(lang: Lang) = one("s_confirm_new", w(lang).confirmNew)
    fun listening(lang: Lang) = one("s_listening", w(lang).listening)
    fun quiet(on: Boolean, lang: Lang) = if (on) one("s_quiet_on", w(lang).quietOn) else one("s_quiet_off", w(lang).quietOff)
    fun micAttention(lang: Lang) = one("s_mic_attention", w(lang).micAttention)
    fun help(lang: Lang) = one("s_help", w(lang).help)
    fun openPlay(lang: Lang) = one("s_open_play", w(lang).openPlay)

    private fun one(clip: String, text: String) = Announcement(listOf(Seg(clip, text)))

    /** Every short-script clip for one language (the ones not already in [Calls.clipCatalog]). */
    fun clipCatalog(lang: Lang): Map<String, String> {
        val words = w(lang)
        val m = LinkedHashMap<String, String>()
        for (t in Team.entries) {
            val k = key(t); val n = words.team(t)
            m["s_game_$k"] = words.game(n)
            m["s_set_$k"] = words.set(n)
            m["s_adv_$k"] = words.adv(n)
            m["s_match_$k"] = words.match(n)
            m["s_serve_$k"] = words.serves(n, true)
            m["s_serve_${k}_left"] = words.servesFrom(n, Side.LEFT, true)
            m["s_serve_${k}_right"] = words.servesFrom(n, Side.RIGHT, true)
        }
        val compact = lang.webOnly
        for (hi in 0..bareMax(lang)) for (lo in 0..hi) {
            if (hi == lo) m["s_all_$hi"] = words.bare(hi, lo) else m["s_n_${hi}_$lo"] = words.bare(hi, lo)
            if (compact || hi > 7) continue
            if (hi == lo) m["s_rd_games_all_$hi"] = words.readGames(hi, lo) else m["s_rd_games_${hi}_$lo"] = words.readGames(hi, lo)
        }
        if (compact) {
            m["s_rd_games"] = words.gamesLabel
            m["s_rd_sets"] = words.setsLabel
            for (t in Team.entries) m["s_lead_${key(t)}"] = cap(words.team(t)) + "."
        } else for (hi in 1..4) for (lo in 0..hi) {
            if (hi == lo) m["s_rd_sets_all_$hi"] = words.readSets(hi, lo) else m["s_rd_sets_${hi}_$lo"] = words.readSets(hi, lo)
        }
        m["s_golden"] = words.golden
        m["s_super_tb"] = words.superTb
        m["s_new_match"] = words.newMatch
        m["s_back_to"] = words.backTo
        m["s_not_possible"] = words.notPossible
        m["s_whose_point"] = words.whosePoint
        m["s_say_again"] = words.sayAgain
        m["s_let"] = words.let
        m["s_confirm_new"] = words.confirmNew
        m["s_listening"] = words.listening
        m["s_quiet_on"] = words.quietOn
        m["s_quiet_off"] = words.quietOff
        m["s_mic_attention"] = words.micAttention
        m["s_help"] = words.help
        m["s_open_play"] = words.openPlay
        return m
    }
}

/** Arena's hype lines: at most one per moment, and the biggest one wins. */
enum class HypeKind(val en: String, val es: String, val ca: String, val ko: String, val ceb: String) {
    // Ordered from biggest to smallest.
    VICTORY("VICTORY!", "¡VICTORIA!", "VICTÒRIA!", "승리!", "DAOG!"),
    MATCH_POINT("MATCH POINT!", "¡BOLA DE PARTIDO!", "PILOTA DE PARTIT!", "매치 포인트!", "MATCH POINT!"),
    SET_POINT("SET POINT!", "¡BOLA DE SET!", "PILOTA DE SET!", "세트 포인트!", "SET POINT!"),
    TIEBREAK("TIEBREAK! SHOWDOWN!", "¡TIE-BREAK! ¡AL LÍMITE!", "TIE-BREAK! AL LÍMIT!", "타이브레이크! 승부처!", "TIEBREAK! KINI NA!"),
    BAGEL("BAGEL!", "¡ROSCO!", "ROSCO!", "베이글!", "BAGEL!"),
    GOLDEN("GOLDEN POINT! NEXT POINT WINS!", "¡PUNTO DE ORO! ¡EL QUE GANE, SE LLEVA EL JUEGO!",
        "PUNT D'OR! QUI EL GUANYI, S'ENDÚ EL JOC!", "골든 포인트! 이기면 게임!", "GOLDEN POINT! ANG MODAOG, IYA ANG GAME!"),
    COMEBACK("COMEBACK!", "¡REMONTADA!", "REMUNTADA!", "역전!", "COMEBACK!"),
    BREAK("BREAK!", "¡ROTURA!", "TRENCADA!", "브레이크!", "BREAK!"),
    CLEAN_SWEEP("CLEAN SWEEP!", "¡JUEGO EN BLANCO!", "JOC EN BLANC!", "러브 게임!", "LIMPYO!"),
    UNSTOPPABLE("UNSTOPPABLE!", "¡IMPARABLE!", "IMPARABLE!", "막을 수 없다!", "DILI MAPUGNGAN!"),
    ON_FIRE("ON FIRE!", "¡EN LLAMAS!", "EN FLAMES!", "불타오른다!", "INIT KAAYO!"),
    HAT_TRICK("HAT TRICK!", "¡TRIPLETE!", "TRIPLET!", "해트트릭!", "HAT TRICK!"),
    ACE("ACE!", "¡ACE!", "ACE!", "에이스!", "ACE!"),
    OPENING("OPENING STRIKE!", "¡PRIMER GOLPE!", "PRIMER COP!", "첫 포인트!", "UNANG PUNTOS!");

    val clip: String get() = "hype_" + name.lowercase()

    fun text(lang: Lang) = when (lang) { Lang.ES -> es; Lang.CA -> ca; Lang.KO -> ko; Lang.CEB -> ceb; Lang.EN -> en }
}

object Hype {
    /** The biggest moment of the last rally in [rallies], or null for an ordinary point. */
    fun detect(config: MatchConfig, rallies: List<Rally>): HypeKind? {
        if (rallies.isEmpty()) return null
        val ts = PadelScoring.transitions(config, rallies)
        val t = ts.last()
        val st = t.after
        val found = ArrayList<HypeKind>()
        if (t.matchWinner != null) found += HypeKind.VICTORY
        if (!st.isOver) {
            if (threatens(st) { it.matchWinner != null }) found += HypeKind.MATCH_POINT
            else if (threatens(st) { it.setWinner != null }) found += HypeKind.SET_POINT
        }
        if (t.tiebreakStarted || t.matchTiebreakStarted) found += HypeKind.TIEBREAK
        if (t.setWinner != null) st.completedSets.lastOrNull()?.let { r -> if (!r.matchTiebreak && minOf(r.us, r.them) == 0) found += HypeKind.BAGEL }
        if (!st.isOver && st.isGoldenPoint && !st.inTiebreak) found += HypeKind.GOLDEN
        if (t.gameWinner != null && !t.before.inTiebreak) {
            val wn = t.gameWinner
            // Points of this game, from its first rally to now.
            val game = ts.takeLastWhile { it === t || (it.gameWinner == null && it.setWinner == null) }
            var a = 0; var b = 0; var down = false
            for (g in game) { if (g.pointWinner == wn) a++ else b++; if (a == 0 && b >= 3) down = true }
            if (down) found += HypeKind.COMEBACK
            if (t.before.server != wn) found += HypeKind.BREAK
            if (b == 0) found += HypeKind.CLEAN_SWEEP
        }
        val streak = rallies.reversed().takeWhile { it.winner == t.pointWinner }.size
        when (streak) { 8 -> found += HypeKind.UNSTOPPABLE; 5 -> found += HypeKind.ON_FIRE; 3 -> found += HypeKind.HAT_TRICK }
        if (rallies.last().reason == "ace") found += HypeKind.ACE
        if (rallies.size == 1) found += HypeKind.OPENING
        return found.minByOrNull { it.ordinal }
    }

    private fun threatens(st: MatchState, wins: (Transition) -> Boolean) =
        Team.entries.any { wins(PadelScoring.award(st, it, simulate = true)) }

    /** The spoken line. A match won by Blue or Red names them; custom team names get the plain "VICTORY!". */
    fun seg(kind: HypeKind, winner: Team?, s: CallSettings): Seg {
        if (kind == HypeKind.VICTORY && winner != null && s.names.isDefault) {
            val k = if (winner == Team.US) "us" else "them"
            return Seg("hype_victory_$k", victory(winner, s.lang))
        }
        return Seg(kind.clip, kind.text(s.lang))
    }

    private fun victory(t: Team, lang: Lang) = when (lang) {
        Lang.ES -> if (t == Team.US) "¡VICTORIA AZUL!" else "¡VICTORIA ROJA!"
        Lang.CA -> if (t == Team.US) "VICTÒRIA BLAVA!" else "VICTÒRIA VERMELLA!"
        Lang.KO -> if (t == Team.US) "블루 승리!" else "레드 승리!"
        Lang.CEB -> if (t == Team.US) "DAOG ANG ASUL!" else "DAOG ANG PULA!"
        Lang.EN -> if (t == Team.US) "VICTORY, BLUE!" else "VICTORY, RED!"
    }

    fun clipCatalog(lang: Lang): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        for (k in HypeKind.entries) m[k.clip] = k.text(lang)
        m["hype_victory_us"] = victory(Team.US, lang)
        m["hype_victory_them"] = victory(Team.THEM, lang)
        return m
    }
}
