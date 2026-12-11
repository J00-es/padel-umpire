package app.padelumpire.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

fun main(args: Array<String>) {
    val obj = JsonObject(Calls.clipCatalog().mapValues { JsonPrimitive(it.value) })
    File(args[0]).writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), obj))
    println("Wrote ${obj.size} clips to ${args[0]}")
}
