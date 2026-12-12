package app.padelumpire.engine

/** The voice-command script shown on the Help screen and written to COMMANDS.md. */
object CommandGuide {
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
