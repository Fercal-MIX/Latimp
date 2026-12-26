package ro.latimp.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * „Eveniment de viață” (q9w): `lifeOpen` face planul, `lifeAdd` îl pune în agendă. Verificat cu `life-cases.json`, generat din codul site-ului.
 * Diferențe voite: zilele se numără în calendar (site-ul adună 24 de ore și greșește cu o zi peste schimbarea orei), iar „Impozit mașină” cade pe 31 martie, anul de după eveniment
 * (regula există pe site, dar compară numele cu „imp” și nu se aplică), și nu se dublează când există deja o mașină.
 */
object LifeEvents {
    enum class Kind { car, move, baby, wed, trip, job }

    /** Un rând din plan: [i] = locul lui în `LEV`, [name] = textul din foaie, [rep] = repetarea în luni, [dup] = există deja în agendă. */
    data class Row(val i: Int, val g: String, val t: String, val name: String, val date: LocalDate, val rep: Int, val dup: Boolean)

    private class Step(val g: String, val t: String, val n: String, val days: Long, val rep: Int)

    private val plans: Map<Kind, List<Step>> by lazy {
        val lev = Config.table("lev")
        Kind.entries.associateWith { k ->
            ((lev.getValue(k.name) as JsonArray)[1] as JsonArray).map { e -> (e as JsonArray).map { (it as JsonPrimitive).content }.let { Step(it[0], it[1], it[2], it[3].toLong(), it[4].toInt()) } }
        }
    }

    /** `(S.cars||[])[0]`. */
    private fun firstCar(state: JsonObject) = (state["cars"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().firstOrNull { ItemRules.text(it["id"]) != null }

    // pe site condiția cu mașina se cere și impozitului, care n-are `car`, deci el nu era niciodată găsit
    private fun exists(state: JsonObject, s: Step, car: JsonObject?, name: String) = (state["items"] as? JsonArray).orEmpty().any { x ->
        x is JsonObject && !Agenda.isEx(x) && ItemRules.text(x["g"]) == s.g && ItemRules.text(x["t"]) == s.t && (s.n.isEmpty() || ItemRules.text(x["n"]).let { it == s.n || it == name }) &&
            (s.g != "auto" || car == null || ItemRules.text(x["car"]) == ItemRules.text(car["id"]))
    }

    fun defaultDate(kind: Kind, today: LocalDate): LocalDate = today.plusDays(if (kind == Kind.wed || kind == Kind.trip) 60 else 0)

    /** Numele unui rând: al lui din `LEV` sau, când n-are, al tipului. */
    private val ownName = { t: String, n: String -> n.ifEmpty { ItemRules.text(Config.table("tyn")[t]).orEmpty() } }

    /** Planul pentru [kind], de la ziua [base]. [name] traduce numele (tipul și numele românesc); în altă limbă, un pas deja adăugat se recunoaște după oricare din ele. O dată trecută devine azi, în afară de nuntă și călătorie, unde se vede că pasul a întârziat. */
    fun rows(state: JsonObject, kind: Kind, base: LocalDate, today: LocalDate, name: (String, String) -> String = ownName): List<Row> {
        val car = firstCar(state)
        return plans.getValue(kind).mapIndexed { i, s ->
            val d = if (s.t == "imp") LocalDate.of(base.year + 1, 3, 31) else base.plusDays(s.days)
            val nm = name(s.t, s.n) + if (s.n.isEmpty() && car != null) " · " + ItemRules.text(car["n"]).orEmpty() else ""
            Row(i, s.g, s.t, nm, if (d < today && kind != Kind.wed && kind != Kind.trip) today else d, s.rep, exists(state, s, car, nm))
        }
    }

    /**
     * Pune în agendă rândurile alese. Ce există deja se caută din nou în [state], deci o a doua atingere nu adaugă nimic și dă aceeași stare. Fără mașină, „Mașină nouă” face una.
     * shortcut: `lifeAdd` are și limita FREE_ITEMS; aici e deschisă, ca în [ItemRules.save]; etapa 6.
     */
    fun add(state: JsonObject, kind: Kind, rows: List<Row>, now: LocalDateTime, newId: () -> String): JsonObject {
        val had = firstCar(state); val plan = plans.getValue(kind)
        val new = rows.filter { !exists(state, plan[it.i], had, it.name) }
        if (new.isEmpty()) return state
        val car = had ?: if (kind == Kind.car) JsonObject(mapOf("id" to JsonPrimitive(newId()), "n" to JsonPrimitive("Mașina mea"))) else null
        val items = (state["items"] as? JsonArray).orEmpty().filterNot { it is JsonObject && Agenda.isEx(it) } + new.map { r ->
            JsonObject(buildMap {
                put("id", JsonPrimitive(newId())); put("g", JsonPrimitive(r.g)); put("t", JsonPrimitive(r.t))
                put("n", if (r.g == "auto") car?.get("n") ?: JsonPrimitive("") else JsonPrimitive(r.name))
                put("d", JsonPrimitive("${r.date}")); put("rep", JsonPrimitive(r.rep)); put("note", JsonPrimitive(""))
                if (r.g == "auto") put("car", car!!.getValue("id"))
                if (r.g == "per") put("auto", JsonPrimitive(false))
            })
        }
        val cars = if (had == null && car != null) mapOf("cars" to JsonArray((state["cars"] as? JsonArray).orEmpty() + car)) else emptyMap()
        return Actions.habRec(JsonObject(state + cars + ("items" to JsonArray(items))), now)
    }
}
