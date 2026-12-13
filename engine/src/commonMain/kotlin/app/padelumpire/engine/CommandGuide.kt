package app.padelumpire.engine

/** The voice-command script shown on the Help screen and written to COMMANDS.md. */
object CommandGuide {
    /** The guide in one language. Català, 한국어 and Bisaya get the short PadelPop version. */
    fun sections(lang: Lang): List<Pair<String, List<String>>> = when (lang) {
        Lang.CA -> listOf(
            "Paraula d'activació" to listOf("Comença amb cucu, gamja o guma. També pots dir només la paraula, esperar la resposta i dir l'ordre."),
            "Punt per als blaus (nosaltres)" to listOf("«Cucu, punt nostre»  ·  «Cucu, punt blau»  ·  «Cucu, guanyem»  ·  «Cucu, hem guanyat»"),
            "Punt per als vermells (ells)" to listOf("«Cucu, punt seu»  ·  «Cucu, punt vermell»  ·  «Cucu, perdem»  ·  «Cucu, hem perdut»"),
            "O digues el marcador nou" to listOf("«Cucu, quinze zero»  ·  «Cucu, trenta iguals»  ·  «Cucu, iguals»  ·  «Cucu, avantatge blaus»  ·  «Cucu, joc»"),
            "Preguntar (no canvia res)" to listOf("«Cucu, marcador»  ·  «Cucu, com anem?»  ·  «Cucu, quin set?»  ·  «Cucu, qui treu?»  ·  «Cucu, ajuda»"),
            "Corregir" to listOf("«Cucu, desfer»  ·  «Cucu, esborra»  ·  «Cucu, es repeteix» (let)"),
            "Partit" to listOf("«Cucu, partit nou» i després «Cucu, confirmar»  ·  «Cucu, un set més»  ·  «Cucu, silenci»  ·  «Cucu, més fort»  ·  «Cucu, parla en català»"),
        )
        Lang.KO -> listOf(
            "호출어" to listOf("쿠쿠, 감자, 구마로 시작하세요. 호출어만 말하고 대답을 기다린 뒤 명령을 말해도 돼요."),
            "블루(우리) 포인트" to listOf("«쿠쿠, 우리 포인트»  ·  «쿠쿠, 블루 포인트»  ·  «쿠쿠, 우리 득점»"),
            "레드(상대) 포인트" to listOf("«쿠쿠, 상대 포인트»  ·  «쿠쿠, 레드 포인트»  ·  «쿠쿠, 상대 득점»"),
            "또는 새 스코어를 말하세요" to listOf("«쿠쿠, 피프틴 러브»  ·  «쿠쿠, 서티 올»  ·  «쿠쿠, 듀스»  ·  «쿠쿠, 어드밴티지 블루»  ·  «쿠쿠, 게임»"),
            "묻기 (바뀌는 건 없어요)" to listOf("«쿠쿠, 스코어»  ·  «쿠쿠, 몇 대 몇»  ·  «쿠쿠, 몇 세트»  ·  «쿠쿠, 누가 서브»  ·  «쿠쿠, 도움말»"),
            "고치기" to listOf("«쿠쿠, 취소»  ·  «쿠쿠, 되돌리기»  ·  «쿠쿠, 렛» (스코어 그대로)"),
            "경기" to listOf("«쿠쿠, 새 경기» 다음 «쿠쿠, 확인»  ·  «쿠쿠, 한 세트 더»  ·  «쿠쿠, 조용히»  ·  «쿠쿠, 크게»  ·  «쿠쿠, 한국어로»"),
        )
        Lang.CEB -> listOf(
            "Wake word" to listOf("Sugdi sa cucu, gamja o guma. Mahimo usab nimo isulti ang wake word ra, hulata ang tubag, dayon isulti ang command."),
            "Puntos sa Asul (kami)" to listOf("«Cucu, among puntos»  ·  «Cucu, puntos sa Asul»  ·  «Cucu, nidaog mi»"),
            "Puntos sa Pula (sila)" to listOf("«Cucu, ilang puntos»  ·  «Cucu, puntos sa Pula»  ·  «Cucu, nidaog sila»"),
            "O isulti ang bag-ong iskor" to listOf("«Cucu, fifteen love»  ·  «Cucu, thirty tabla»  ·  «Cucu, deuce»  ·  «Cucu, advantage»  ·  «Cucu, game»"),
            "Pangutana (walay mausab)" to listOf("«Cucu, iskor»  ·  «Cucu, unsa ang iskor?»  ·  «Cucu, kinsa ang mo-serve?»  ·  «Cucu, tabang»"),
            "Ayuha" to listOf("«Cucu, undo»  ·  «Cucu, sayop»  ·  «Cucu, let» (pareha ra ang iskor)"),
            "Match" to listOf("«Cucu, bag-ong duwa» dayon «Cucu, confirm»  ·  «Cucu, usa pa ka set»  ·  «Cucu, hilom»  ·  «Cucu, kusog pa»  ·  «Cucu, bisaya na»"),
        )
        else -> sections(lang == Lang.ES)
    }

    fun sections(es: Boolean): List<Pair<String, List<String>>> = if (es) listOf(
        "Palabra de activación" to listOf(
            "Empieza con cucu, gamja o guma (también 쿠쿠, 꾸꾸, 감자, 구마). Si tu teléfono la escribe distinto, usa Ajustes › Enseñar la palabra.",
            "También puedes decir solo la palabra, esperar a que el árbitro conteste y decir la orden.",
        ),
        "Punto para el Equipo A (nosotros)" to listOf(
            "«Cucu, punto nuestro»", "«Cucu, ganamos»  ·  «Cucu, nuestro»  ·  «Cucu, punto para nosotros»",
            "«Cucu, hemos ganado»  ·  «Cucu, Equipo A»  ·  «Cucu, punto Equipo A»", "«Cucu, fallaron»",
        ),
        "Punto para el Equipo B (ellos)" to listOf(
            "«Cucu, punto suyo»", "«Cucu, perdimos»  ·  «Cucu, suyo»  ·  «Cucu, punto para ellos»",
            "«Cucu, ganan ellos»  ·  «Cucu, Equipo B»  ·  «Cucu, punto Equipo B»", "«Cucu, fallamos»",
        ),
        "O di el marcador nuevo" to listOf(
            "«Cucu, quince nada»  ·  «Cucu, treinta iguales»  ·  «Cucu, cuarenta quince»",
            "«Cucu, cuarenta» (solo el número que cambia)", "«Cucu, iguales»  ·  «Cucu, punto de oro»",
            "«Cucu, ventaja nosotros»  ·  «Cucu, ventaja ellos»  ·  «Cucu, ventaja al saque»  ·  «Cucu, ventaja al resto»",
            "«Cucu, juego»  ·  «Cucu, juego para ellos»  ·  «Cucu, juego y set»  ·  «Cucu, juego, set y partido»",
            "Tie-break: «Cucu, tres dos»  ·  «Cucu, cinco iguales»",
            "El árbitro compara lo que dices con los dos únicos marcadores posibles tras un punto. Si no cuadra, lo dice y no cambia nada; si cuadra con los dos, pregunta de quién es el punto.",
        ),
        "Con motivo (para el análisis)" to listOf(
            "«Cucu, punto nuestro, remate»  ·  «Cucu, punto suyo, red»  ·  «…fuera», «…volea», «…globo», «…cristal»",
            "«Cucu, saque directo» (punto para quien saca)  ·  «Cucu, doble falta» (punto para quien resta)",
        ),
        "Preguntar (no cambia nada)" to listOf(
            "«Cucu, marcador»  ·  «Cucu, ¿cómo vamos?»", "«Cucu, ¿en qué set estamos?»  ·  «Cucu, ¿cuántos juegos?»",
            "«Cucu, ¿quién saca?»", "«Cucu, ¿cuánto llevamos?»  ·  «Cucu, puntos ganados»", "«Cucu, repite»  ·  «Cucu, ayuda»",
        ),
        "Corregir" to listOf(
            "«Cucu, deshacer»  ·  «Cucu, borra»  ·  «Cucu, me equivoqué» (también deshace un juego, set o partido)",
            "«Cucu, se repite» (let: no cambia el marcador)",
        ),
        "Saque" to listOf(
            "«Cucu, sacamos nosotros»  ·  «Cucu, saca el Equipo A»", "«Cucu, sacan ellos»  ·  «Cucu, saca el Equipo B»",
            "«Cucu, cambia el saque»",
            "Quién sacó primero: «Cucu, empieza el Equipo B»  ·  «Gamja, empezamos nosotros»  ·  «Cucu, cambia el saque para empezar con el Equipo B»",
        ),
        "Idiomas" to listOf(
            "«Cucu, habla en español»  ·  «Cucu, marcador en inglés» (la voz del árbitro)",
            "«Cucu, te hablo en inglés» (el idioma en que escucha)",
            "«Cucu, te hablo en inglés pero canta el marcador en español»  ·  «Cucu, todo en español»",
        ),
        "Partido y árbitro" to listOf(
            "«Cucu, nuevo partido» y después «Cucu, confirmar»", "«Cucu, con punto de oro»  ·  «Cucu, con ventajas»",
            "«Cucu, otro set»  ·  «Cucu, seguimos jugando» (también al acabar el último set)",
            "«Cucu, silencio» (solo canta juegos)  ·  «Cucu, canta los puntos»",
            "«Cucu, más alto»  ·  «Cucu, más bajo» (volumen del teléfono y después el refuerzo del árbitro)",
            "«Cucu, deja de escuchar»",
        ),
    ) else listOf(
        "Wake word" to listOf(
            "Start with cucu, gamja or guma (also 쿠쿠, 꾸꾸, 감자, 구마). If your phone spells it differently, use Settings › Teach my wake word.",
            "You can also say just the wake word, wait for the umpire to answer, then say the command.",
        ),
        "Point for Team A (us)" to listOf(
            "“Cucu, our point”", "“Cucu, we scored”  ·  “Cucu, our score”  ·  “Cucu, we win”  ·  “Cucu, we got it”",
            "“Cucu, point us”  ·  “Cucu, Team A”  ·  “Cucu, point Team A”", "“Cucu, they missed”  ·  “Cucu, win”",
        ),
        "Point for Team B (them)" to listOf(
            "“Cucu, their point”", "“Cucu, they scored”  ·  “Cucu, their score”  ·  “Cucu, they win”  ·  “Cucu, they got it”",
            "“Cucu, we lost”  ·  “Cucu, point them”  ·  “Cucu, Team B”  ·  “Cucu, point Team B”", "“Cucu, we missed”  ·  “Cucu, lose”",
        ),
        "Or say the new score" to listOf(
            "“Cucu, fifteen love”  ·  “Cucu, thirty all”  ·  “Cucu, forty fifteen”",
            "“Cucu, forty” (just the number that changed)", "“Cucu, deuce”  ·  “Cucu, golden point”",
            "“Cucu, advantage us”  ·  “Cucu, advantage them”  ·  “Cucu, advantage Team A”  ·  “Cucu, ad in”  ·  “Cucu, ad out”",
            "“Cucu, game”  ·  “Cucu, game Team B”  ·  “Cucu, game and set”  ·  “Cucu, game, set and match”",
            "Tiebreak: “Cucu, three two”  ·  “Cucu, five all”",
            "The umpire compares what you say with the only two scores possible after one rally. If it fits neither, it says so and changes nothing; if it fits both, it asks whose point it was.",
        ),
        "With a reason (for the analysis)" to listOf(
            "“Cucu, our point, smash”  ·  “Cucu, their point, net”  ·  “…out”, “…volley”, “…lob”, “…glass”",
            "“Cucu, ace” (point to the server)  ·  “Cucu, double fault” (point to the receiver)",
        ),
        "Ask (changes nothing)" to listOf(
            "“Cucu, score”  ·  “Cucu, what's the score?”", "“Cucu, what set is it?”  ·  “Cucu, how many games?”",
            "“Cucu, who serves?”", "“Cucu, how long have we played?”  ·  “Cucu, stats”", "“Cucu, repeat”  ·  “Cucu, help”",
        ),
        "Fix a mistake" to listOf(
            "“Cucu, undo”  ·  “Cucu, take it back”  ·  “Cucu, wrong” (also undoes a game, set or match)",
            "“Cucu, let” (replay the point, score unchanged)",
        ),
        "Serve" to listOf(
            "“Cucu, we serve”  ·  “Cucu, Team A serves”", "“Cucu, they serve”  ·  “Cucu, Team B serves”", "“Cucu, switch server”",
            "Who served first: “Cucu, start with Team B”  ·  “Gamja, Team A starts”  ·  “Cucu, change serve to start with Team B”",
        ),
        "Languages" to listOf(
            "“Cucu, speak Spanish”  ·  “Cucu, scores in English” (the umpire's voice)",
            "“Cucu, I'll speak English” (what it listens for)",
            "“Cucu, I'll speak English but say the scores in Spanish”  ·  “Guma, everything in Spanish”",
        ),
        "Match and umpire" to listOf(
            "“Cucu, new match” then “Cucu, confirm”", "“Cucu, golden point rules”  ·  “Cucu, advantage rules”",
            "“Cucu, one more set”  ·  “Cucu, keep playing” (after the last set too)",
            "“Cucu, quiet” (only calls games)  ·  “Cucu, call every point”",
            "“Cucu, louder”  ·  “Cucu, softer” (phone volume, then the umpire's own boost)",
            "“Cucu, stop listening”",
        ),
    )

    /** Every quoted example in the guide, without the quotes: used by tests to prove the guide is true. */
    fun examples(es: Boolean): List<String> = sections(es).flatMap { it.second }
        .flatMap { Regex(if (es) "«([^»]+)»" else "“([^”]+)”").findAll(it).map { m -> m.groupValues[1] } }
        .filter { !it.startsWith("…") }
}
