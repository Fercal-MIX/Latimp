package ro.latimp.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * „Săptămâna ta” (`wkBody`, q5c, cu barele din q9w), „Anul tău” (`yrData`, q5f) și costul mașinii (`carCost`, q5e). Verificat cu `recap-cases.json`, generat din codul site-ului.
 * shortcut: rezumatul și istoricul sunt Control pe site; aici sunt deschise, `gate` vine la etapa 6.
 */
object Recap {
    class Day(val date: LocalDate, val n: Int)

    /**
     * Săptămâna e azi și încă șase zile, ca în notificarea de luni. Diferență voită: pe site propoziția și lista iau și ziua a opta, deci nu se potrivesc cu barele și cu cifrele de sub ele.
     * [list]: termenele, după dată; [subs]: suma abonamentelor dintre ele. Fără niciunul, restul e gol:
     * [days] = barele, [top] = bara evidențiată (textul „Cea mai plină zi” apare doar de la 2 termene), [pay] = tot ce e de plătit, [actions] = cel mult două butoane (Rezolvă la tipurile din [Config.guideTypes], altfel salt la card).
     */
    class Week(val list: List<JsonObject>, val subs: Double, val days: List<Day>, val top: Day?, val pay: Double, val birthdays: Int, val actions: List<JsonObject>)

    /** [paid] și [done]: din istoricul termenelor; [saving]: pe lună, din abonamentele „de anulat” (foaia arată ×12); [tried]: lucrurile noi; [listed]: bifate din liste; [saved]: idei salvate anul acesta. */
    class Year(val year: Int, val done: Int, val paid: Double, val saving: Double, val tried: List<String>, val listed: Int, val saved: Int, val gifts: Int)

    private fun text(x: JsonObject, k: String) = ItemRules.text(x[k])
    private fun objects(e: JsonElement?) = (e as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    private fun values(e: JsonElement?) = (e as? JsonObject).orEmpty().values.filterIsInstance<JsonObject>()
    /** `+x||0`. */
    private fun plus(e: JsonElement?) = ItemRules.plus(e).let { if (it.isNaN()) 0.0 else it }
    /** `+x>0?+x:0`. */
    private fun paid(x: JsonObject) = plus(x["p"]).coerceAtLeast(0.0)

    fun week(state: JsonObject, today: LocalDate): Week {
        val near = objects(state["items"]).filterNot(Agenda::isEx).mapNotNull { x -> text(x, "d")?.takeIf(Agenda::okDate)?.let { x to Agenda.left(it, today) } }.filter { it.second in 0..6 }
        val sorted = near.sortedBy { it.second }.map { it.first }
        val subs = sorted.filter { text(it, "g") == "sub" }.sumOf { plus(it["p"]) }
        if (near.isEmpty()) return Week(sorted, subs, emptyList(), null, 0.0, 0, emptyList())
        val days = (0..6).map { i -> Day(today.plusDays(i.toLong()), near.count { it.second == i }) }
        val items = near.map { it.first } // în ordinea din agendă, ca pe site
        return Week(sorted, subs, days, days.maxBy { it.n }, items.sumOf { paid(it) }, items.count { text(it, "g") == "per" && text(it, "t") in setOf("zi", "onom") },
            items.filter { text(it, "t") in Config.guideTypes || text(it, "g") == "fac" || text(it, "g") == "fis" }.take(2))
    }

    /** `wkKey`: lunea săptămânii; ce se scrie în `wkd` când omul închide cardul. */
    fun weekKey(today: LocalDate): String = "${today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))}"

    /** `wkCard`: cardul apare cu rezumatul pornit (`nt.wk`), până e închis în săptămâna asta. */
    fun showWeek(state: JsonObject, today: LocalDate): Boolean = Agenda.truthy((state["nt"] as? JsonObject)?.get("wk")) && text(state, "wkd") != weekKey(today)

    /** [zone]: anul în care a fost salvată o idee ține de ora locală. */
    fun year(state: JsonObject, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Year {
        val items = objects(state["items"])
        val done = items.flatMap { objects(it["hist"]) }.filter { e -> text(e, "d")?.takeIf(Agenda::okDate)?.let { Agenda.pd(it).year } == today.year }
        val tried = ((state["ch"] as? JsonObject)?.get("m") as? JsonObject).orEmpty().filterKeys { it.take(4) == "${today.year}" }.values.mapNotNull { v -> (v as? JsonObject)?.let { text(it, "t") } }
        return Year(today.year, done.size, done.sumOf { paid(it) },
            items.filter { Agenda.truthy(it["k"]) && text(it, "g") == "sub" && !Agenda.isEx(it) }.sumOf { Agenda.monthly(it) }, tried,
            objects(state["tl"]).count { Agenda.truthy(it["dn"]) },
            objects(state["saved"]).count { Instant.ofEpochMilli(plus(it["ts"]).toLong()).atZone(zone).year == today.year },
            values(state["ppl"]).flatMap { objects(it["given"]) }.count { ItemRules.plus(it["y"]) == today.year.toDouble() })
    }

    /** `carCost`: cât s-a plătit pentru mașină în ultimele 365 de zile și din câte plăți notate; `null` fără niciuna. */
    fun carYear(state: JsonObject, carId: String, today: LocalDate): Pair<Double, Int>? =
        objects(state["items"]).filter { text(it, "g") == "auto" && text(it, "car") == carId }.flatMap { objects(it["hist"]) }
            .filter { e -> paid(e) > 0 && text(e, "d")?.takeIf(Agenda::okDate)?.let { Agenda.pd(it) >= today.minusDays(365) } == true }
            .ifEmpty { null }?.let { l -> l.sumOf { paid(it) } to l.size }
}
