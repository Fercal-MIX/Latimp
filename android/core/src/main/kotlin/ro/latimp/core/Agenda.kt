package ro.latimp.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Regulile Agendei, portate din `src/parts/q2.html` și `q3a.html`; ziua de azi vine mereu ca parametru. */
object Agenda {
    enum class Sev { D, WA, NONE }
    enum class Kind { PASSED, EXPIRED, OVERDUE, SOON, LATER }
    /** Verbul din `stat()` (q3c.html), după grup; se folosește doar la [Kind.SOON]. */
    enum class Verb { RENEWS, EXPIRES, DUE, TO_PAY, SCHEDULED, HAPPENS }
    data class Status(val kind: Kind, val n: Int, val verb: Verb? = null)

    private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")

    // `pd` din site: new Date(a, b-1, c), cu depășiri normalizate ca în JS
    internal fun pd(s: String): LocalDate {
        val (a, b, c) = s.split("-").map { it.toLong() }
        return LocalDate.of(a.toInt(), 1, 1).plusMonths(b - 1).plusDays(c - 1)
    }

    // Anii 0..99 se văd ca 1900+ în JS, iar `fmt` nu completează anul sub 1000, deci `fmt(pd(s)) == s` pică sub 1000.
    fun okDate(s: String?): Boolean = s != null && DATE.matches(s) && s.take(4).toInt() >= 1000 && pd(s).toString() == s

    fun left(d: String, today: LocalDate): Int = ChronoUnit.DAYS.between(today, pd(d)).toInt()

    /** `addM`: [anchorDay] 0 = ziua lui [d]; ziua se limitează la lungimea lunii țintă. */
    fun addMonths(d: LocalDate, n: Int, anchorDay: Int): LocalDate {
        val first = LocalDate.of(d.year, d.month, 1).plusMonths(n.toLong())
        val day = minOf(if (anchorDay != 0) anchorDay else d.dayOfMonth, first.lengthOfMonth())
        return first.plusDays(day - 1L)
    }

    private fun str(x: JsonObject, k: String): String? = (x[k] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content

    // `+x` din JS pentru număr sau text numeric; restul 0 (la fel ca `||0` / `||12` din site)
    internal fun numOr0(e: JsonElement?): Double {
        val p = e as? JsonPrimitive ?: return 0.0
        if (p is JsonNull) return 0.0
        val v = if (p.isString) p.content.trim().let { if (it.isEmpty()) 0.0 else it.toDoubleOrNull() } else p.doubleOrNull
        return if (v == null || v.isNaN()) 0.0 else v
    }

    /** `x.ex` din site: orice valoare adevărată în JS (aplicația scrie `ex:1`). */
    fun isEx(x: JsonObject): Boolean = truthy(x["ex"])

    /** `+x.p` (0 dacă lipsește sau nu e număr). */
    fun amount(x: JsonObject): Double = numOr0(x["p"])

    internal fun truthy(e: JsonElement?): Boolean {
        val p = e as? JsonPrimitive ?: return e != null
        if (p is JsonNull) return false
        return if (p.isString) p.content.isNotEmpty() else p.content == "true" || numOr0(p) != 0.0
    }

    /** `roll()` din site; începe cu `carsMigrate()`, ca el (id-urile mașinilor noi vin din [newId]). */
    fun roll(state0: JsonObject, today: LocalDate, newId: () -> String = { ItemRules.uid() }): JsonObject {
        val state = ItemRules.carsMigrate(state0, newId)
        val items = state["items"] as? JsonArray ?: return state
        val out = items.map { e ->
            val x = e as? JsonObject ?: return@map e
            val d0 = str(x, "d")
            val g = str(x, "g")
            if (!(g == "sub" || truthy(x["auto"])) || !okDate(d0)) return@map e
            val step = if (g == "sub") (if (str(x, "c") == "y") 12 else 1) else numOr0(x["rep"]).toInt().let { if (it == 0) 12 else it }
            var d = pd(d0!!)
            val a = numOr0(x["ad"]).toInt().let { if (it == 0) d.dayOfMonth else it }
            var i = 0
            while (d < today && i < 600) { d = addMonths(d, step, a); i++ }
            JsonObject(x + ("d" to JsonPrimitive(d.toString())))
        }
        return JsonObject(state + ("items" to JsonArray(out)))
    }

    fun maxT(state: JsonObject): Int {
        val d = numOr0((state["nt"] as? JsonObject)?.get("d"))
        return maxOf(1, Math.floor(d + 0.5).toInt())
    }

    fun sev(n: Int, maxT: Int): Sev = if (n <= 1) Sev.D else if (n <= maxT) Sev.WA else Sev.NONE

    fun title(x: JsonObject, names: Map<String, String>): String {
        val g = str(x, "g"); val t = str(x, "t"); val n = str(x, "n")
        val tn = t?.let { names[it] }
        return when {
            g == "auto" -> (tn ?: "Auto") + (n?.let { " · $it" } ?: "")
            g == "per" -> n ?: tn ?: ""
            g != "sub" && tn != null -> if (Regex("x[a-z]").matches(t!!)) n ?: tn else tn + (n?.let { " · $it" } ?: "")
            else -> n ?: ""
        }
    }

    fun monthly(x: JsonObject): Double {
        val p = numOr0(x["p"])
        return if (str(x, "c") == "y") p / 12 else p
    }

    /** Crescător după zile rămase, stabil; datele invalide la sfârșit. */
    fun sorted(items: List<JsonObject>, today: LocalDate): List<JsonObject> =
        items.sortedBy { x -> str(x, "d").takeIf { okDate(it) }?.let { left(it, today) } ?: Int.MAX_VALUE }

    /**
     * `stat()` din q3c.html. [maxT] ține locul lui `mT(x)`.
     * shortcut: memento personalizat pe element (`x.rd`) ignorat, folosește maxT; acces plătit la etapa 6.
     */
    fun status(x: JsonObject, today: LocalDate, maxT: Int): Status {
        val n = left(str(x, "d")!!, today)
        val g = str(x, "g")
        return when {
            n < 0 -> Status(if (g == "per") Kind.PASSED else if (g == "fac" || g == "fis") Kind.OVERDUE else Kind.EXPIRED, -n)
            n <= maxT -> Status(Kind.SOON, n, when (g) {
                "sub" -> Verb.RENEWS; "auto", "doc" -> Verb.EXPIRES; "fac" -> Verb.DUE; "fis" -> Verb.TO_PAY
                "casa", "san" -> Verb.SCHEDULED; else -> Verb.HAPPENS })
            else -> Status(Kind.LATER, n)
        }
    }
}
