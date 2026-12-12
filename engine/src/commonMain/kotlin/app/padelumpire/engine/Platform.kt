package app.padelumpire.engine

/** The few things the engine needs from the platform it runs on (Android/JVM or the web). */
expect object Platform {
    /** A new random id for players and matches. */
    fun newId(): String

    /** Drops accents (é → e) but keeps Hangul syllables whole. Input is already lowercase. */
    fun stripAccents(s: String): String

    /** Everything that is not a-z, 0-9, an apostrophe, a space or Hangul. */
    val notWordChars: Regex

    /** "HH:mm:ss" in the phone's time zone. */
    fun clockTime(ms: Long): String
}
