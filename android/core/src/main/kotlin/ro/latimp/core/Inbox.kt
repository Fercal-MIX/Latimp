package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject

/** Citirea unui mesaj partajat (q9x). */
object Inbox {
    fun parse(raw: String, today: LocalDate): JsonObject = JsonObject(emptyMap())
}
