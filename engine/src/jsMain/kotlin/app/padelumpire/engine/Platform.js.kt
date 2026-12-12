package app.padelumpire.engine

actual object Platform {
    actual fun newId(): String = js("crypto.randomUUID()") as String

    actual fun stripAccents(s: String): String {
        val str: dynamic = s
        return str.normalize("NFD").replace(js("new RegExp('\\\\p{Mn}+', 'gu')"), "").normalize("NFC") as String
    }

    actual val notWordChars = Regex("[^a-z0-9' \\p{Script=Hangul}]")

    actual fun clockTime(ms: Long): String {
        val d: dynamic = js("new Date(0)")
        d.setTime(ms.toDouble())
        return d.toLocaleTimeString("en-GB", js("({hour12: false})")) as String
    }
}
