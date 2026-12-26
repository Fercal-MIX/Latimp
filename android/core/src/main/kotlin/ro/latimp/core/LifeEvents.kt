package ro.latimp.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonObject

object LifeEvents {
    enum class Kind { car, move, baby, wed, trip, job }
    data class Row(val i: Int, val g: String, val t: String, val name: String, val date: LocalDate, val rep: Int, val dup: Boolean)
    fun defaultDate(kind: Kind, today: LocalDate): LocalDate = TODO()
    fun rows(state: JsonObject, kind: Kind, base: LocalDate, today: LocalDate): List<Row> = TODO()
    fun add(state: JsonObject, kind: Kind, rows: List<Row>, now: LocalDateTime, newId: () -> String): JsonObject = TODO()
}
