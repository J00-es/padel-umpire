package app.padelumpire.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** Writes tools/clips_en.json and tools/clips_es.json: the scripts the bundled voices are rendered from. */
fun main(args: Array<String>) {
    for (lang in Lang.entries) {
        if (lang.webOnly) {
            // Català, 한국어, Bisaya: the web's short script only, with the lines it shares with the full script.
            val v3 = JsonObject(ShortCalls.voiceCatalog(lang).mapValues { JsonPrimitive(it.value) })
            File(args[0], "clips_v3_${lang.code}.json").writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), v3))
            println("Wrote ${v3.size} PadelPop clips for ${lang.code}")
            continue
        }
        val obj = JsonObject(Calls.clipCatalog(lang).mapValues { JsonPrimitive(it.value) })
        val f = File(args[0], "clips_${lang.code}.json")
        f.writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), obj))
        println("Wrote ${obj.size} clips to $f")
        // PadelPop (v3 only): the short script, and Arena's hype lines.
        val v3 = JsonObject((ShortCalls.clipCatalog(lang) + Hype.clipCatalog(lang)).mapValues { JsonPrimitive(it.value) })
        File(args[0], "clips_v3_${lang.code}.json").writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), v3))
        println("Wrote ${v3.size} PadelPop clips")
    }
    val md = StringBuilder("# Voice commands\n\nEvery command starts with the wake word **cucu**. Team A is \"we / us / our\", Team B is \"they / them / their\".\n" +
        "Without the wake word nothing ever scores. English and Spanish commands are both understood in either app language,\nas long as the phone's recognizer hears them (it listens in the app language).\n")
    for ((title, es) in listOf("English" to false, "Español" to true)) {
        md.append("\n## $title\n")
        for ((h, lines) in CommandGuide.sections(es)) { md.append("\n### $h\n\n"); lines.forEach { md.append("- $it\n") } }
    }
    md.append("\n## How a spoken score is understood\n\nAfter any rally only two scores are possible. The umpire compares what you said with both:\n\n" +
        "- fits one of them: that team gets the point\n- fits both (for example \"advantage\" at deuce, or \"thirty\" at 15 all): it asks whose point it was\n" +
        "- is already the score: it just reads the score back\n- fits neither (for example \"50\", or a jump of two points): it says so and changes nothing\n\n" +
        "The score is said server first by default (Settings can switch to Team A first); the reversed order is accepted when it is unambiguous.\n")
    File(args[0]).parentFile.resolve("COMMANDS.md").writeText(md.toString())
}
