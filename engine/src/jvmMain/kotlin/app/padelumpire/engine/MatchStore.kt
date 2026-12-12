package app.padelumpire.engine

import kotlinx.serialization.json.Json
import java.io.File

/** Local JSON storage. Every change is written atomically so a restart never loses the score. */
class MatchStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val active get() = File(dir, "active_match.json")
    private val historyDir get() = File(dir, "history").apply { mkdirs() }

    init { dir.mkdirs() }

    fun saveActive(r: MatchRecord) = writeAtomic(active, json.encodeToString(MatchRecord.serializer(), r))

    fun loadActive(): MatchRecord? = read(active)

    fun clearActive() { active.delete() }

    fun archive(r: MatchRecord) {
        if (r.rallies.isEmpty() && r.transcript.none { it.kind == EntryKind.SPEECH }) return
        writeAtomic(File(historyDir, "${r.id}.json"), json.encodeToString(MatchRecord.serializer(), r))
    }

    fun history(): List<MatchRecord> = (historyDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
        .mapNotNull { read(it) }
        .sortedByDescending { it.startedAt }

    fun load(id: String): MatchRecord? = read(File(historyDir, "$id.json")) ?: loadActive()?.takeIf { it.id == id }

    fun delete(id: String) { File(historyDir, "$id.json").delete() }

    fun encode(r: MatchRecord): String = json.encodeToString(MatchRecord.serializer(), r)

    private fun read(f: File): MatchRecord? = try {
        if (f.exists()) json.decodeFromString(MatchRecord.serializer(), f.readText()) else null
    } catch (e: Exception) {
        // Fall back to the previous good copy if the main file is damaged.
        val bak = File(f.path + ".bak")
        if (bak.exists()) runCatching { json.decodeFromString(MatchRecord.serializer(), bak.readText()) }.getOrNull() else null
    }

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (f.exists()) f.copyTo(File(f.path + ".bak"), overwrite = true)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
}
