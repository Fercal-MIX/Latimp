package ro.latimp.core

import java.math.BigDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Starea aplicației în exact formatul site-ului (cheia `buzunar.v2`); câmpurile necunoscute se păstrează. */
object LtState {
    const val KEY = "buzunar.v2"

    private const val FRESH =
        """{"cars":[],"saved":[],"items":[],"pro":false,"credits":0,"used":0,"day":"","photos":0,"theme":"auto","warn":30,"onb":false,"stats":false,"aic":0,"inv":null,"fam":null,"acct":null,"nt":{"d":7,"h":"09:00","rep":false,"n":3,"i":7,"day":false,"wk":false},"ui":{"fs":"n","simple":false,"motion":"auto"},"nl":0,"wkd":"","aiq":0,"sub":null,"prof":null,"nh":[],"np":"","ppl":{},"bud":null,"nd":"","lang":"ro","tl":[],"ch":null,"poll":null,"ref":"","rfu":0,"rfg":0,"bx":null,"bw":false,"rep":0,"at":0,"st":{"first":"","days":{},"adds":0,"reads":0,"taps":{}}}"""

    private val json = Json

    fun fresh(): JsonObject = json.parseToJsonElement(FRESH) as JsonObject

    /** Ca `mig()` din site (1.42): valorile lui [o] peste `fresh()`, cu `nt` și `ui` completate cu implicitele și fără termenele de exemplu. */
    fun migrate(o: JsonObject): JsonObject {
        val b = fresh()
        val nt = (o["nt"] as? JsonObject)?.let { JsonObject((b["nt"] as JsonObject) + it) } ?: (b["nt"] as JsonObject)
        val ui = (o["ui"] as? JsonObject)?.let { JsonObject((b["ui"] as JsonObject) + it) } ?: (b["ui"] as JsonObject)
        // `!o.nt && +o.warn`: fără nt (lipsă, null, fals), un warn numeric nenul devine nt.d
        val w = if (isFalsy(o["nt"])) jsNumber(o["warn"]) else null
        val ntFinal = if (w != null && w != 0.0 && !w.isNaN()) JsonObject(nt + ("d" to num(w))) else nt
        return withoutExamples(JsonObject(b + o + mapOf("nt" to ntFinal, "ui" to ui)))
    }

    /** Agenda fără elementele cu `ex`; restul rămâne neatins, în aceeași ordine. */
    internal fun withoutExamples(o: JsonObject): JsonObject {
        val items = o["items"] as? JsonArray ?: return o
        return JsonObject(o + ("items" to JsonArray(items.filterNot { it is JsonObject && Agenda.isEx(it) })))
    }

    /** Text gol sau JSON stricat dă `fresh()`, ca `JSON.parse(... || "{}")` din site, dar fără excepție. */
    fun parse(s: String): JsonObject = parseOrNull(s) ?: fresh()

    /** Varianta strictă: `null` dacă textul nu e un obiect JSON valid (cine apelează decide ce face cu el). */
    fun parseOrNull(s: String): JsonObject? =
        try { json.parseToJsonElement(s) as? JsonObject } catch (_: Exception) { null }

    fun encode(o: JsonObject): String = json.encodeToString(JsonObject.serializer(), o)

    internal fun isFalsy(e: JsonElement?): Boolean = when {
        e == null || e is JsonNull -> true
        e is JsonPrimitive && !e.isString -> e.content == "false" || e.doubleOrNull?.let { it == 0.0 || it.isNaN() } == true
        e is JsonPrimitive -> e.content.isEmpty()
        else -> false
    }

    // `+x` din JS pentru valorile care contează aici (număr, text numeric, boolean); restul dau NaN.
    private fun jsNumber(e: JsonElement?): Double? {
        if (e !is JsonPrimitive || e is JsonNull) return null
        return when {
            e.isString -> e.content.trim().let { if (it.isEmpty()) 0.0 else it.toDoubleOrNull() }
            e.content == "true" -> 1.0
            else -> e.doubleOrNull
        }
    }

    // JSON.stringify de JS scrie null pentru Infinity/NaN
    internal fun num(d: Double): JsonElement = if (!d.isFinite()) JsonNull else if (d == Math.rint(d) && Math.abs(d) < 1e15) JsonPrimitive(d.toLong()) else JsonPrimitive(BigDecimal(BigDecimal.valueOf(d).stripTrailingZeros().toPlainString())) // 12345678.5, nu 1.23456785E7
}
