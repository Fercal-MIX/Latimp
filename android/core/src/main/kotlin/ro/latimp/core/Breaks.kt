package ro.latimp.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Weekendul și minivacanțele (q4c), cu ce e în agendă atunci și bugetul de ieșiri (q5e). Verificat cu `leisure-cases.json`. Zilele se numără în calendar; site-ul adună 24 de ore și greșește cu o zi peste schimbarea orei.
 */
object Breaks {
    /** Zile libere legate, [from]..[to], cu sărbătorile din ele. [leave]: ziua de concediu care lungește pauza la [withLeave] zile; `null` dacă niciuna n-o leagă de alte zile libere. */
    class Break(val from: LocalDate, val to: LocalDate, val names: List<String>, val leave: LocalDate?, val withLeave: Int?) { val days: Int get() = between(from, to) + 1 }

    private fun between(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b).toInt()

    /** `breaks`: câte una pentru fiecare sărbătoare din timpul săptămânii, de azi până la sfârșitul lui `today.year + 2`. Se calculează din nou la fiecare apel: ecranul o ține minte pe zi. */
    fun next(today: LocalDate): List<Break> {
        val hol = (today.year - 1..today.year + 2).flatMap(AgendaView::holidays); val days = hol.map { it.first }.toSet()
        fun off(d: LocalDate) = d.dayOfWeek >= DayOfWeek.SATURDAY || d in days
        fun run(d: LocalDate, step: Long) = generateSequence(d) { it.plusDays(step) }.takeWhile(::off)
        return hol.map { it.first }.filter { it >= today && it.dayOfWeek < DayOfWeek.SATURDAY }.map { run(it, -1).last() to run(it, 1).last() }.distinct().map { (a, b) ->
            val best = listOf(a.minusDays(1) to -1L, b.plusDays(1) to 1L).map { (d, step) -> d to run(d.plusDays(step), step).count() }.filter { it.second > 0 }.maxByOrNull { it.second }
            Break(a, b, hol.filter { it.first in a..b }.flatMap { it.second.split(", ") }, best?.first, best?.let { between(a, b) + 2 + it.second })
        }
    }

    /** Minivacanța din cardul weekendului: prima, dacă începe în cel mult 45 de zile. */
    fun soon(today: LocalDate): Break? = next(today).firstOrNull()?.takeIf { between(today, it.from) <= 45 }

    private fun items(s: JsonObject) = (s["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filterNot(Agenda::isEx)
        .mapNotNull { x -> ItemRules.text(x["d"])?.takeIf(Agenda::okDate)?.let { LocalDate.parse(it) to x } }

    /** `brItems`: ce e de rezolvat în zilele libere (fără cele personale). */
    fun inBreak(s: JsonObject, b: Break): List<JsonObject> = items(s).filter { (d, x) -> d in b.from..b.to && ItemRules.text(x["g"]) != "per" }.map { it.second }

    /** `brWarn` și `brLine`: pauza care începe în cel mult 30 de zile, dacă are ceva de rezolvat în ea. */
    fun warn(s: JsonObject, today: LocalDate): Pair<Break, List<JsonObject>>? =
        next(today).firstOrNull { between(today, it.from) in 0..30 }?.let { b -> inBreak(s, b).ifEmpty { null }?.let { b to it } }

    /** `wkndDays`: sâmbăta și duminica; duminica, tot weekendul acesta. */
    fun weekend(today: LocalDate): Pair<LocalDate, LocalDate> = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).let { it.minusDays(1) to it }

    /** `wkndBusy`: termenele din weekend, cu ziua lor, în ordinea agendei. */
    fun weekendBusy(s: JsonObject, today: LocalDate): List<Pair<LocalDate, JsonObject>> = weekend(today).let { (sat, sun) -> items(s).filter { it.first in listOf(sat, sun) } }

    /** `budWk`: bugetul de ieșiri pe un weekend; 0 dacă nu e pus. */
    fun budget(s: JsonObject): Double = ItemRules.plus((s["bud"] as? JsonObject)?.get("fun")).let { if (it > 0) it / 4 else 0.0 }

    /** `wkndIdeas`: [a] pentru weekend, cu agenda și vremea în Detalii și bugetul pus de om. [en] = în engleză, cu numele tipurilor din [names]: textul se vede în câmp. */
    fun weekendAsk(a: Ask, s: JsonObject, today: LocalDate, names: Map<String, String> = Config.table("tyn").mapValues { ItemRules.text(it.value).orEmpty() }, en: Boolean = false): Ask {
        val b = budget(s); val sat = if (en) "Saturday" else "sâmbătă"; val sun = if (en) "Sunday" else "duminică"
        val busy = weekendBusy(s, today).joinToString("; ") { (d, x) -> (if (d.dayOfWeek == DayOfWeek.SATURDAY) sat else sun) + ": " + Agenda.title(x, names) }
        return a.copy(time = "O zi", bud = if (b == 0.0) a.bud else if (b < 50) "Sub 50 lei" else if (b < 150) "Sub 150 lei" else Leisure.ANY_BUDGET,
            det = ((if (busy.isEmpty()) "" else (if (en) "This weekend I already have" else "În weekend am deja") + ": $busy. ") + (a.wx?.let { if (en) "Weather: ${Leisure.en(it).lowercase()}." else "Vremea: ${it.lowercase()}." } ?: "")).take(200))
    }

    /** `brIdeas`: [a] pentru minivacanța [b]; [day] scrie o dată („sâm., 2 ian.”), în limba textului. Diferență voită: site-ul scrie „1 zile libere”, ziua de două ori și „ian..”. */
    fun breakAsk(a: Ask, b: Break, en: Boolean = false, day: (LocalDate) -> String): Ask = (day(b.from) + if (b.days == 1) "" else " – " + day(b.to)).removeSuffix(".").let { r ->
        a.copy(time = "Weekend", det = (if (en) "We have ${b.days} ${if (b.days == 1) "day" else "days"} off, $r. We'd like a short trip or some outings." else "Avem ${if (b.days == 1) "o zi liberă" else "${b.days} zile libere"}, $r. Vrem o mică vacanță sau ieșiri.").take(200))
    }
}
