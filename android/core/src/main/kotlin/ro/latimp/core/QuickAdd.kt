package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject

object QuickAdd {
    data class Found(val g: String, val t: String, val n: String, val d: LocalDate?, val p: Double?)
    fun parse(raw: String, today: LocalDate): Found = Found("per", "alt", "", null, null)
    fun draft(f: Found, today: LocalDate): JsonObject = ItemRules.draftNew(f.g, f.t, today)
}
