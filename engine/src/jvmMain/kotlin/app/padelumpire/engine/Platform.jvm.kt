package app.padelumpire.engine

import java.text.Normalizer

actual object Platform {
    actual fun newId(): String = java.util.UUID.randomUUID().toString()

    actual fun stripAccents(s: String): String = Normalizer.normalize(
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), ""),
        Normalizer.Form.NFC,
    )

    actual val notWordChars = Regex("[^a-z0-9' \\p{IsHangul}]")

    actual fun clockTime(ms: Long): String = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.UK).format(java.util.Date(ms))
}
