package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject

object Profile {
    val KEYS: List<String> = emptyList()
    fun suggestions(state: JsonObject): List<Pair<String, String>> = TODO()
    fun select(state: JsonObject, keys: List<String>): JsonObject = TODO()
    fun skip(state: JsonObject, g: String, t: String): JsonObject = TODO()
    fun hide(state: JsonObject): JsonObject = TODO()
    fun draft(state: JsonObject, g: String, t: String, today: LocalDate): JsonObject = TODO()
}
