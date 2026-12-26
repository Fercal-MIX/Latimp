package ro.latimp.core

import java.security.SecureRandom
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Pachetul Familiei: ce pleacă (`famPush` din q7f, `famGifts` din q5e), ce se acceptă la citire (`famPull` din q7f) și rândurile cardului (`famCard` din q4b).
 * Verificat cu `family-cases.json`, generat din codul site-ului. Criptarea e în [FamilyCrypto]. Pachetele celorlalți sunt text străin: ce nu e bun se sare.
 */
object Family {
    data class Member(val user: String, val name: String, val items: List<JsonObject>, val gifts: List<JsonObject>)
    data class Row(val who: String, val title: String, val date: LocalDate)

    private const val FA = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val ITEMS = 100
    private const val GIFTS = 50

    private fun clip(e: JsonElement?, n: Int) = (ItemRules.text(e) ?: "").take(n)
    private fun flag(e: JsonElement?) = JsonPrimitive(if (Agenda.truthy(e)) 1 else 0)
    private fun objects(e: JsonElement?) = (e as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    /**
     * Pachetul de criptat, `{w, it, gc}`; `null` fără familie. Cheile se numesc una câte una: nota, prețul și restul câmpurilor nu au pe unde pleca.
     * [names] sunt numele tipurilor în română, oricare ar fi limba telefonului: titlul ajunge și la cei de pe site.
     */
    fun payload(state: JsonObject, names: Map<String, String>): JsonObject? {
        val fam = state["fam"] as? JsonObject ?: return null
        val items = objects(state["items"]).filter { Agenda.truthy(it["sh"]) && ItemRules.text(it["g"]) != "sub" }.take(ITEMS).map { x ->
            JsonObject(buildMap {
                put("n", JsonPrimitive(Agenda.title(x, names)))
                for (k in listOf("d", "t", "g")) (x[k] as? JsonPrimitive)?.let { put(k, it) }
                put("rep", ItemRules.num(Agenda.numOr0(x["rep"])))
                put("a", flag(x["auto"]))
            })
        }
        val gifts = (state["ppl"] as? JsonObject).orEmpty().values.filterIsInstance<JsonObject>().flatMap { p ->
            objects(p["gifts"]).filter { Agenda.truthy(it["sh"]) }.map { JsonObject(mapOf("p" to JsonPrimitive(clip(p["n"], 40)), "t" to JsonPrimitive(clip(it["t"], 80)), "me" to flag(it["me"]))) }
        }.take(GIFTS)
        return JsonObject(mapOf("w" to JsonPrimitive(ItemRules.text(fam["who"]) ?: ""), "it" to JsonArray(items), "gc" to JsonArray(gifts)))
    }

    /** Fără familie încă: e bifat ceva ce ar pleca imediat ce există una. */
    fun ticked(state: JsonObject): Boolean = payload(JsonObject(state + ("fam" to JsonObject(emptyMap()))), emptyMap())!!.let { p -> listOf("it", "gc").any { (p[it] as JsonArray).isNotEmpty() } }

    /**
     * Ieșirea din familie (`famLeave`): fără cod și cu totul debifat, ca la altă familie să nu plece singur ce se distribuia în asta.
     * Site-ul uită cadourile bifate, iar ele ar ajunge la familia următoare. Ce nu era bifat rămâne neatins (site-ul scoate `sh` și de acolo):
     * altfel fiecare termen ar părea schimbat aici și ar acoperi la unire ce s-a schimbat pe alt telefon.
     */
    fun left(state: JsonObject): JsonObject {
        fun unchecked(l: JsonElement?) = (l as? JsonArray)?.let { a -> JsonArray(a.map { if (it is JsonObject && Agenda.truthy(it["sh"])) JsonObject(it - "sh") else it }) } ?: l
        return JsonObject(state + buildMap<String, JsonElement> {
            put("fam", JsonNull)
            unchecked(state["items"])?.let { put("items", it) }
            (state["ppl"] as? JsonObject)?.let { all -> put("ppl", JsonObject(all.mapValues { (_, p) -> if (p is JsonObject && "gifts" in p) JsonObject(p + ("gifts" to unchecked(p["gifts"])!!)) else p })) }
        })
    }

    /** Pachetul decriptat al altcuiva; `null` dacă nu e un obiect JSON. */
    fun member(user: String, plain: String): Member? {
        // un pachet cu sute de mii de paranteze una în alta umple stiva la citire
        val p = try { LtState.parseOrNull(plain) } catch (_: StackOverflowError) { null } ?: return null
        // întâi tăierea, apoi curățarea, ca pe site; valorile care nu sunt simple nu se păstrează
        fun list(k: String, max: Int) = (p[k] as? JsonArray).orEmpty().take(max).filterIsInstance<JsonObject>().map { o -> JsonObject(o.filterValues { it is JsonPrimitive }) }
        return Member(user, clip(p["w"], 30), list("it", ITEMS), list("gc", GIFTS))
    }

    /** Termenele celorlalți, după dată; una trecută care se repetă singură merge înainte, cu cel mult 600 de pași, ca pe site. */
    fun rows(members: List<Member>, today: LocalDate): List<Row> = members.flatMap { m ->
        m.items.mapNotNull { x ->
            val d0 = ItemRules.text(x["d"])
            if (!Agenda.okDate(d0)) return@mapNotNull null
            // un „număr” de sute de mii de cifre se citește în timp pătratic
            fun short(k: String) = x[k]?.takeIf { ItemRules.text(it).orEmpty().length <= 20 }
            var d = Agenda.pd(d0!!)
            val step = Agenda.numOr0(short("rep")).toInt()
            if (step > 0 && Agenda.truthy(short("a"))) { var i = 0; while (d < today && i++ < 600) d = Agenda.addMonths(d, step, 0) }
            // o repetare absurdă trece de anul 9999
            if (d.year > 9999) null else Row(m.name, clip(x["n"], 60), d)
        }
    }.sortedBy { it.date }

    fun newCode(random: SecureRandom): String = String(CharArray(10) { FA[random.nextInt(FA.length)] })

    /** `fmtCode`: XXXXX-XXXXX. */
    fun format(code: String): String = code.take(5) + "-" + code.drop(5)
}
