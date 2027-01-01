package ro.latimp.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Pașii unui termen (`ss`: text și `dn` = făcut), din q5f. Verificat cu `steps-cases.json`, generat din codul site-ului.
 * shortcut: pe site sunt Control (`can("steps")`); aici sunt deschiși, `gate` vine la etapa 6.
 */
object Steps {
    const val MAX = 12
    private const val LENGTH = 60

    private fun list(x: JsonObject) = (x["ss"] as? JsonArray).orEmpty()

    /** Aceeași stare dacă termenul lipsește sau [f] nu are ce schimba (`null`). */
    private fun change(state: JsonObject, id: String, f: (List<JsonElement>) -> List<JsonElement>?): JsonObject {
        val items = state["items"] as? JsonArray ?: return state
        val i = items.indexOfFirst { ItemRules.text((it as? JsonObject)?.get("id")) == id }
        if (i < 0) return state
        val x = items[i] as JsonObject; val ss = f(list(x)) ?: return state
        return JsonObject(state + ("items" to JsonArray(items.toMutableList().also { it[i] = JsonObject(x + ("ss" to JsonArray(ss))) })))
    }

    /** `STP`: pașii propuși pentru tipul termenului, fără cei pe care îi are deja. */
    fun suggested(item: JsonObject): List<String> {
        val have = list(item).map { ItemRules.text((it as? JsonObject)?.get("t")) }
        return (Config.table("stp")[ItemRules.text(item["t"]) ?: ""] as? JsonArray).orEmpty().mapNotNull(ItemRules::text).filter { it !in have }
    }

    /** `stepAdd`: cel mult 60 de caractere și 12 pași; un text gol sau o listă plină nu adaugă nimic. */
    fun add(state: JsonObject, id: String, text: String): JsonObject = change(state, id) { l ->
        ItemRules.jsTrim(text).take(LENGTH).ifEmpty { null }?.takeIf { l.size < MAX }?.let { l + JsonObject(mapOf("t" to JsonPrimitive(it), "dn" to JsonPrimitive(false))) }
    }

    /** `stepTg`. */
    fun toggle(state: JsonObject, id: String, i: Int): JsonObject = change(state, id) { l ->
        (l.getOrNull(i) as? JsonObject)?.let { s -> l.toMutableList().also { it[i] = JsonObject(s + ("dn" to JsonPrimitive(!Agenda.truthy(s["dn"])))) } }
    }

    /** `stepDel`. */
    fun remove(state: JsonObject, id: String, i: Int): JsonObject = change(state, id) { l -> if (i in l.indices) l.filterIndexed { k, _ -> k != i } else null }

    /** `stepTag`: câți sunt făcuți din câți; `null` fără pași. */
    fun progress(item: JsonObject): Pair<Int, Int>? = list(item).ifEmpty { null }?.let { l -> l.count { Agenda.truthy((it as? JsonObject)?.get("dn")) } to l.size }
}
