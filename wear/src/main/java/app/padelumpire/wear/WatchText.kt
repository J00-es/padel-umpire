package app.padelumpire.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The watch's languages follow the phone's app language: English and Spanish are written inline at each call
 * (tr(en, es)), Català comes from the table below, keyed by the English text, the same way the web app does
 * it (web/src/i18n.ts). A key with {} matches any text there, and the same pieces go into the translation's {} in
 * order. Anything missing shows English.
 */
object Lang {
    /** "en", "es" or "ca": the phone's app language, as the score last said. */
    var cur by mutableStateOf("en")

    fun tr(lang: String): Tr = when (lang) {
        "es" -> { _, es -> es }
        "ca" -> { en, _ -> translate(en, lang) }
        else -> { en, _ -> en }
    }

    fun translate(en: String, lang: String): String {
        if (lang != "ca") return en
        D[en]?.let { return it }
        for ((re, row) in patterns) {
            val m = re.matchEntire(en) ?: continue
            var out = row
            m.groupValues.drop(1).forEach { out = out.replaceFirst("{}", it) }
            return out
        }
        return en
    }

    private val patterns: List<Pair<Regex, String>> by lazy {
        D.filterKeys { "{}" in it }.map { (k, v) ->
            Regex(k.split("{}").joinToString("(.*?)") { Regex.escape(it) }) to v
        }
    }

    private val D: Map<String, String> = mapOf(
        "{} examples" to "{} exemples",
        "{} shots · hardest {}" to "{} cops · màx {}",
        "{} shots" to "{} cops",
        "+1 SET" to "+1 SET",
        "BACK" to "ENRERE",
        "Back" to "Enrere",
        "Big numbers" to "Números grans",
        "Blue left, Red right, like the court" to "Blau a l'esquerra, vermell a la dreta, com la pista",
        "COLOURS" to "COLORS",
        "DONE" to "FET",
        "Done" to "Fet",
        "EDIT" to "EDITAR",
        "End match" to "Acabar el partit",
        "Forget every example" to "Esborrar tots els exemples",
        "Four slices: the serve's box lights up" to "Quatre porcions: s'il·lumina la del servei",
        "GAME" to "JOC",
        "GAMES" to "JOCS",
        "Halves, serve pill and mini court" to "Meitats, servei i minipista",
        "Just the points, huge" to "Només els punts, enormes",
        "LANGUAGE" to "IDIOMA",
        "LAYOUT" to "DISSENY",
        "LEFT" to "ESQUERRA",
        "LOOK" to "ESTIL",
        "LOUDER" to "MÉS FORT",
        "Language" to "Idioma",
        "Less" to "Menys",
        "MATCH" to "PARTIT",
        "More" to "Més",
        "NEW MATCH" to "NOU",
        "NEXT: " to "ARA: ",
        "New match" to "Partit nou",
        "No shots counted yet." to "Encara no hi ha cops.",
        "Not taught yet" to "Sense ensenyar",
        "Off" to "Desactivat",
        "On · racket arm" to "Activat · braç de la pala",
        "On" to "Activada",
        "One more set" to "Un set més",
        "Open PadelPop on your phone and start a match." to "Obre PadelPop al mòbil i comença un partit.",
        "PHONE APP CLOSED" to "APP DEL MÒBIL TANCADA",
        "NO PHONE" to "SENSE MÒBIL",
        "Open PadelPop on your phone to score from the watch." to "Obre PadelPop al mòbil per puntuar des del rellotge.",
        "POINTS" to "PUNTS",
        "Phone not connected. Keep it near and open PadelPop." to "Mòbil no connectat. Tingues-lo a prop i obre PadelPop.",
        "Pizza" to "Pizza",
        "Play this shot, at least {} times. Tap when done." to "Fes aquest cop, com a mínim {} vegades. Toca en acabar.",
        "Point {}" to "Punt {}",
        "READ" to "LLEGIR",
        "RIGHT" to "DRETA",
        "Read the score" to "Llegir el marcador",
        "SERVER" to "SERVEI",
        "SERVES" to "SERVEIX",
        "SERVING NOW" to "SERVEIX ARA",
        "SET" to "SET",
        "SETS" to "SETS",
        "SOFTER" to "MÉS FLUIX",
        "STATS" to "DADES",
        "Same players · who serves?" to "Mateixos jugadors · qui serveix?",
        "Short calls" to "Frases curtes",
        "Shot counting" to "Comptar cops",
        "Side by side" to "Costat a costat",
        "So the watch can name them" to "Perquè el rellotge els reconegui",
        "Start again" to "Començar de zero",
        "Start now" to "Començar ja",
        "TAP A HALF TO SCORE" to "TOCA UNA MEITAT PER PUNTUAR",
        "TAP TO GIVE THE SERVE" to "TOCA PER DONAR EL SERVEI",
        "TEACH ME" to "ENSENYA'M",
        "THIS MATCH" to "AQUEST PARTIT",
        "Tap again to end" to "Toca un altre cop per acabar",
        "Tap twice" to "Toca dues vegades",
        "Teach at least two shots to start naming them." to "Ensenya com a mínim dos cops per començar.",
        "Teach me your shots" to "Ensenya'm els teus cops",
        "The phone says it now" to "El mòbil ho diu ara",
        "The watch names your shots. Teach more to make it better." to "El rellotge ja reconeix els teus cops. Ensenya-li'n més per millorar.",
        "This match" to "Aquest partit",
        "Top and bottom" to "A dalt i a baix",
        "UNDO" to "DESFER",
        "UNDONE" to "DESFET",
        "Umpire voice" to "Veu de l'àrbitre",
        "Undo" to "Desfer",
        "VOICE" to "VEU",
        "WHO SERVES FIRST?" to "QUI SERVEIX PRIMER?",
        "WHO SERVES?" to "QUI SERVEIX?",
        "WINS" to "GUANYA",
        "Without choosing who serves" to "Sense triar qui serveix",
        "avg" to "mitjana",
        "max" to "màx",
        "QUICK MATCH ON WATCH" to "PARTIT RÀPID AL RELLOTGE",
        "QUICK MATCH" to "PARTIT RÀPID",
        "Quick match on the watch" to "Partit ràpid al rellotge",
        "No phone needed" to "Sense mòbil",
        "On the watch only, no phone needed." to "Només al rellotge, sense mòbil.",
        "Best of 3 sets" to "Al millor de 3 sets",
        "1 set" to "1 set",
        "Golden point" to "Punt d'or",
        "Off · advantage" to "Desactivat · avantatge",
        "End quick match" to "Acabar el partit ràpid",
        "BLUE" to "BLAUS",
        "RED" to "VERMELLS",
        "GOLDEN POINT" to "PUNT D'OR",
        "DEUCE" to "IGUALS",
        "BREAK POINT" to "PILOTA DE BREAK",
        "SUPER TIEBREAK" to "SÚPER TIE-BREAK",
        "Counting your shots" to "Comptant els teus cops",
        "Match on" to "Partit en joc",
    )
}
