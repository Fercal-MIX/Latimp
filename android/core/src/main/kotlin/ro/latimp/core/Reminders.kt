package ro.latimp.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject

object Reminders {
    data class Item(val id: String, val due: String, val late: Boolean = false)
    data class Reminder(val at: Instant, val title: String, val body: String, val tag: String, val late: Boolean = false, val items: List<Item> = emptyList())
    data class Banner(val title: String, val body: String)

    fun itemId(tag: String): String? = TODO()
    fun plan(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject, names: Map<String, String>, shown: (Item) -> Boolean = { false }): List<Reminder> = TODO()
    fun days(state: JsonObject, item: JsonObject?, rl: JsonObject): Pair<List<Int>, Boolean> = TODO()
    fun at(state: JsonObject, due: LocalDate, k: Int, zone: ZoneId): Instant = TODO()
    fun set(nt: JsonObject, key: String, value: String): JsonObject? = TODO()
    fun paused(state: JsonObject, today: LocalDate): Boolean = TODO()
    fun pause(state: JsonObject, until: LocalDate?, today: LocalDate): JsonObject? = TODO()
    fun banner(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject, names: Map<String, String>): Pair<JsonObject, Banner?> = TODO()
}
