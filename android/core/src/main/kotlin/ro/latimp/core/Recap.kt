package ro.latimp.core

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject

object Recap {
    class Day(val date: LocalDate, val n: Int)
    class Week(val list: List<JsonObject>, val subs: Double, val days: List<Day>, val top: Day?, val pay: Double, val birthdays: Int, val actions: List<JsonObject>)
    class Year(val year: Int, val done: Int, val paid: Double, val saving: Double, val tried: List<String>, val listed: Int, val saved: Int, val gifts: Int)
    fun week(state: JsonObject, today: LocalDate): Week = TODO()
    fun weekKey(today: LocalDate): String = TODO()
    fun showWeek(state: JsonObject, today: LocalDate): Boolean = TODO()
    fun year(state: JsonObject, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Year = TODO()
    fun carYear(state: JsonObject, carId: String, today: LocalDate): Pair<Double, Int>? = TODO()
}
