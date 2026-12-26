package ro.latimp.core

import java.security.SecureRandom
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject

/** Pachetul Familiei. */
object Family {
    data class Member(val user: String, val name: String, val items: List<JsonObject>, val gifts: List<JsonObject>)
    data class Row(val who: String, val title: String, val date: LocalDate)

    fun payload(state: JsonObject, names: Map<String, String>): JsonObject? = null
    fun member(user: String, plain: String): Member? = null
    fun rows(members: List<Member>, today: LocalDate): List<Row> = emptyList()
    fun newCode(random: SecureRandom): String = ""
    fun format(code: String): String = code
}
