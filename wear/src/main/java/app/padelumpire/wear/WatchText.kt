package app.padelumpire.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The watch's languages follow the phone's app language: English and Spanish are written inline at each call
 * (tr(en, es)), Català and 한국어 come from the table below, keyed by the English text, the same way the web app does
 * it (web/src/i18n.ts). A key with {} matches any text there, and the same pieces go into the translation's {} in
 * order. Anything missing shows English.
 */
object Lang {
    /** "en", "es", "ca" or "ko": the phone's app language, as the score last said. */
    var cur by mutableStateOf("en")

    fun tr(lang: String): Tr = when (lang) {
        "es" -> { _, es -> es }
        "ca", "ko" -> { en, _ -> translate(en, lang) }
        else -> { en, _ -> en }
    }

    fun translate(en: String, lang: String): String {
        val i = if (lang == "ca") 0 else if (lang == "ko") 1 else return en
        D[en]?.let { return it[i] }
        for ((re, row) in patterns) {
            val m = re.matchEntire(en) ?: continue
            var out = row[i]
            m.groupValues.drop(1).forEach { out = out.replaceFirst("{}", it) }
            return out
        }
        return en
    }

    private val patterns: List<Pair<Regex, Array<String>>> by lazy {
        D.filterKeys { "{}" in it }.map { (k, v) ->
            Regex(k.split("{}").joinToString("(.*?)") { Regex.escape(it) }) to v
        }
    }

    private val D: Map<String, Array<String>> = mapOf(
        "{} examples" to arrayOf("{} exemples", "예시 {}개"),
        "{} shots · hardest {}" to arrayOf("{} cops · màx {}", "{}번 스윙 · 최고 {}"),
        "{} shots" to arrayOf("{} cops", "{}번 스윙"),
        "+1 SET" to arrayOf("+1 SET", "+1세트"),
        "BACK" to arrayOf("ENRERE", "뒤로"),
        "Back" to arrayOf("Enrere", "뒤로"),
        "Big numbers" to arrayOf("Números grans", "큰 숫자"),
        "Blue left, Red right, like the court" to arrayOf("Blau a l'esquerra, vermell a la dreta, com la pista", "왼쪽 블루, 오른쪽 레드, 코트처럼"),
        "COLOURS" to arrayOf("COLORS", "색상"),
        "DONE" to arrayOf("FET", "완료"),
        "Done" to arrayOf("Fet", "완료"),
        "EDIT" to arrayOf("EDITAR", "수정"),
        "End match" to arrayOf("Acabar el partit", "경기 끝내기"),
        "Forget every example" to arrayOf("Esborrar tots els exemples", "예시 모두 지우기"),
        "Four slices: the serve's box lights up" to arrayOf("Quatre porcions: s'il·lumina la del servei", "네 조각: 서브 칸에 불이 들어와요"),
        "GAME" to arrayOf("JOC", "게임"),
        "GAMES" to arrayOf("JOCS", "게임"),
        "Halves, serve pill and mini court" to arrayOf("Meitats, servei i minipista", "반쪽 화면, 서브 표시, 미니 코트"),
        "Just the points, huge" to arrayOf("Només els punts, enormes", "포인트만 크게"),
        "LANGUAGE" to arrayOf("IDIOMA", "언어"),
        "LAYOUT" to arrayOf("DISSENY", "레이아웃"),
        "LEFT" to arrayOf("ESQUERRA", "왼쪽"),
        "LOOK" to arrayOf("ESTIL", "모양"),
        "LOUDER" to arrayOf("MÉS FORT", "크게"),
        "Language" to arrayOf("Idioma", "언어"),
        "Less" to arrayOf("Menys", "줄이기"),
        "MATCH" to arrayOf("PARTIT", "경기"),
        "More" to arrayOf("Més", "늘리기"),
        "NEW MATCH" to arrayOf("NOU", "새 경기"),
        "NEXT: " to arrayOf("ARA: ", "다음: "),
        "New match" to arrayOf("Partit nou", "새 경기"),
        "No shots counted yet." to arrayOf("Encara no hi ha cops.", "아직 센 스윙이 없어요."),
        "Not taught yet" to arrayOf("Sense ensenyar", "아직 안 배웠어요"),
        "Off" to arrayOf("Desactivat", "꺼짐"),
        "On · racket arm" to arrayOf("Activat · braç de la pala", "켜짐 · 라켓 쥔 팔"),
        "On" to arrayOf("Activada", "켜짐"),
        "One more set" to arrayOf("Un set més", "한 세트 더"),
        "Open PadelPop on your phone and start a match." to arrayOf("Obre PadelPop al mòbil i comença un partit.", "휴대폰에서 PadelPop을 열고 경기를 시작하세요."),
        "PHONE APP CLOSED" to arrayOf("APP DEL MÒBIL TANCADA", "휴대폰 앱이 닫혀 있어요"),
        "NO PHONE" to arrayOf("SENSE MÒBIL", "휴대폰 없음"),
        "Open PadelPop on your phone to score from the watch." to arrayOf("Obre PadelPop al mòbil per puntuar des del rellotge.", "워치로 점수를 매기려면 휴대폰에서 PadelPop을 여세요."),
        "POINTS" to arrayOf("PUNTS", "포인트"),
        "Phone not connected. Keep it near and open PadelPop." to arrayOf("Mòbil no connectat. Tingues-lo a prop i obre PadelPop.", "휴대폰이 연결되지 않았어요. 가까이 두고 PadelPop을 여세요."),
        "Pizza" to arrayOf("Pizza", "피자"),
        "Play this shot, at least {} times. Tap when done." to arrayOf("Fes aquest cop, com a mínim {} vegades. Toca en acabar.", "이 샷을 {}번 이상 치세요. 끝나면 누르세요."),
        "Point {}" to arrayOf("Punt {}", "{} 포인트"),
        "READ" to arrayOf("LLEGIR", "읽기"),
        "RIGHT" to arrayOf("DRETA", "오른쪽"),
        "Read the score" to arrayOf("Llegir el marcador", "점수 읽기"),
        "SERVER" to arrayOf("SERVEI", "서브"),
        "SERVES" to arrayOf("SERVEIX", "서브"),
        "SERVING NOW" to arrayOf("SERVEIX ARA", "지금 서브"),
        "SET" to arrayOf("SET", "세트"),
        "SETS" to arrayOf("SETS", "세트"),
        "SOFTER" to arrayOf("MÉS FLUIX", "작게"),
        "STATS" to arrayOf("DADES", "기록"),
        "Same players · who serves?" to arrayOf("Mateixos jugadors · qui serveix?", "같은 선수 · 누가 서브?"),
        "Short calls" to arrayOf("Frases curtes", "짧은 콜"),
        "Shot counting" to arrayOf("Comptar cops", "스윙 세기"),
        "Side by side" to arrayOf("Costat a costat", "나란히"),
        "So the watch can name them" to arrayOf("Perquè el rellotge els reconegui", "워치가 샷을 알아보도록"),
        "Start again" to arrayOf("Començar de zero", "처음부터"),
        "Start now" to arrayOf("Començar ja", "지금 시작"),
        "TAP A HALF TO SCORE" to arrayOf("TOCA UNA MEITAT PER PUNTUAR", "반쪽을 눌러 득점"),
        "TAP TO GIVE THE SERVE" to arrayOf("TOCA PER DONAR EL SERVEI", "눌러서 서브 주기"),
        "TEACH ME" to arrayOf("ENSENYA'M", "가르치기"),
        "THIS MATCH" to arrayOf("AQUEST PARTIT", "이번 경기"),
        "Tap again to end" to arrayOf("Toca un altre cop per acabar", "한 번 더 누르면 끝나요"),
        "Tap twice" to arrayOf("Toca dues vegades", "두 번 누르세요"),
        "Teach at least two shots to start naming them." to arrayOf("Ensenya com a mínim dos cops per començar.", "샷을 두 가지 이상 가르치면 이름을 붙여요."),
        "Teach me your shots" to arrayOf("Ensenya'm els teus cops", "내 샷 가르치기"),
        "The phone says it now" to arrayOf("El mòbil ho diu ara", "휴대폰이 바로 말해요"),
        "The watch names your shots. Teach more to make it better." to arrayOf("El rellotge ja reconeix els teus cops. Ensenya-li'n més per millorar.", "워치가 샷을 알아봐요. 더 가르칠수록 정확해져요."),
        "This match" to arrayOf("Aquest partit", "이번 경기"),
        "Top and bottom" to arrayOf("A dalt i a baix", "위아래"),
        "UNDO" to arrayOf("DESFER", "취소"),
        "UNDONE" to arrayOf("DESFET", "취소됨"),
        "Umpire voice" to arrayOf("Veu de l'àrbitre", "심판 목소리"),
        "Undo" to arrayOf("Desfer", "취소"),
        "VOICE" to arrayOf("VEU", "음성"),
        "WHO SERVES FIRST?" to arrayOf("QUI SERVEIX PRIMER?", "누가 먼저 서브?"),
        "WHO SERVES?" to arrayOf("QUI SERVEIX?", "누가 서브?"),
        "WINS" to arrayOf("GUANYA", "승리"),
        "Without choosing who serves" to arrayOf("Sense triar qui serveix", "서브 순서 없이"),
        "avg" to arrayOf("mitjana", "평균"),
        "max" to arrayOf("màx", "최고"),
        "Counting your shots" to arrayOf("Comptant els teus cops", "스윙을 세는 중"),
        "Match on" to arrayOf("Partit en joc", "경기 중"),
    )
}
