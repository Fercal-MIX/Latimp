package ro.latimp.core

import kotlinx.serialization.json.JsonObject

object Steps {
    fun suggested(item: JsonObject): List<String> = TODO()
    fun add(state: JsonObject, id: String, text: String): JsonObject = TODO()
    fun toggle(state: JsonObject, id: String, i: Int): JsonObject = TODO()
    fun remove(state: JsonObject, id: String, i: Int): JsonObject = TODO()
    fun progress(item: JsonObject): Pair<Int, Int>? = TODO()
}
