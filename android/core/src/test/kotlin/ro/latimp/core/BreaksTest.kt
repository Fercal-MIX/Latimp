package ro.latimp.core

import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `leisure-cases.json`: `breaks`, `wkndDays`, `wkndBusy`, `forYou` (q4c), `brItems`, `brWarn`, `budWk` (q5e); datele stau ca zile ISO, nu în cuvinte. */
class BreaksTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/leisure-cases.json")!!.readText()).jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun strs(e: JsonElement?) = e!!.jsonArray.map(::str)
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private val agenda = fx["weekState"]!!.jsonObject
    private val names = Config.table("tyn").mapValues { ItemRules.text(it.value).orEmpty() }
    private fun title(x: JsonObject) = Agenda.title(x, names)
    private fun row(b: Breaks.Break) = buildJsonArray { add("${b.from}"); add("${b.to}"); add(b.days); add(b.names.joinToString(", ")); add(b.leave?.toString()); add(b.withLeave) }

    @Test fun breaksMatchWebOracle() {
        for (c in fx["breaks"]!!.jsonArray.map { it.jsonArray }) assertEquals(str(c[0]), c[1], JsonArray(Breaks.next(LocalDate.parse(str(c[0]))).map(::row)))
        for (c in fx["next"]!!.jsonArray.map { it.jsonArray }) assertEquals(str(c[0]), c[1], row(Breaks.next(LocalDate.parse(str(c[0]))).first()))
    }

    @Test fun weekendMatchesWebOracle() {
        var soon = 0; var warned = 0
        for (c in fx["weeks"]!!.jsonArray.map { it.jsonObject }) {
            val day = LocalDate.parse(str(c["today"])); val (sat, sun) = Breaks.weekend(day)
            assertEquals("$day", strs(c["days"]), listOf("$sat", "$sun"))
            assertEquals("$day", strs(c["busy"]), Breaks.weekendBusy(agenda, day).map { (d, x) -> (if (d.dayOfWeek == DayOfWeek.SATURDAY) "sâmbătă" else "duminică") + ": " + title(x) })
            val line = Breaks.soon(day)?.let { b -> "${b.from} – ${b.to}: ${b.days} ${if (b.days == 1) "zi liberă" else "zile libere"}" + (b.leave?.let { ", sau ${b.withLeave} cu o zi de concediu ($it)" } ?: "") }
            assertEquals("$day", (c["soon"] as JsonPrimitive).contentOrNull, line); if (line != null) soon++
            val warn = Breaks.warn(agenda, day)?.let { (b, l) -> listOf("${b.from} – ${b.to}", l.joinToString(", ") { "${title(it)} (${str(it["d"])})" }) }
            assertEquals("$day", (c["warn"] as? JsonArray)?.let(::strs), warn); if (warn != null) warned++
        }
        assertTrue("$soon $warned", soon > 100 && warned > 30)
    }

    @Test fun weekendOnSundayAndNewYear() {
        fun w(d: String) = Breaks.weekend(LocalDate.parse(d)).toList().map { "$it" }
        assertEquals(listOf("2027-01-02", "2027-01-03"), w("2026-12-31")); assertEquals(listOf("2027-01-02", "2027-01-03"), w("2027-01-02")); assertEquals("duminică seara e tot weekendul acesta", listOf("2027-01-02", "2027-01-03"), w("2027-01-03"))
        assertEquals(listOf("2027-01-09", "2027-01-10"), w("2027-01-04")); assertEquals("ora de vară", listOf("2027-03-27", "2027-03-28"), w("2027-03-28")); assertEquals("ora de iarnă", listOf("2027-10-30", "2027-10-31"), w("2027-10-31"))
        // minivacanța care trece în anul nou, privită din 31 decembrie și din mijlocul ei
        val ny = Breaks.next(LocalDate.of(2026, 12, 31)).first(); assertEquals("2027-01-01 2027-01-03 3", "${ny.from} ${ny.to} ${ny.days}")
        val later = Breaks.next(LocalDate.of(2027, 1, 2)).first(); assertEquals("2027-01-06", "${later.from}"); assertEquals(5, later.withLeave)
        // Paștele și 1 Mai lipite, în 2027
        assertEquals(listOf("Vinerea Mare", "Ziua Muncii", "Paștele", "A doua zi de Paște"), Breaks.next(LocalDate.of(2027, 4, 1)).first().names)
    }

    @Test fun weekendRequestMatchesWeb() {
        for (c in fx["weekAsk"]!!.jsonArray.map { it.jsonObject }) {
            val day = LocalDate.parse(str(c["today"])); val s = JsonObject(agenda + ("bud" to c["bud"]!!)); val name = "$day ${c["bud"]}"
            assertEquals(name, c["week"]!!.jsonPrimitive.double, Breaks.budget(s), 1e-9)
            assertEquals(name, askOf(c["out"]), Breaks.weekendAsk(askOf(c["a"]), s, day)); assertEquals(name, askOf(c["br"]).let { a -> a.copy(det = a.det.replace(Regex("Avem 1 zile libere, (\\S+) – \\1"), "Avem o zi liberă, $1")) }, Breaks.breakAsk(askOf(c["a"]), Breaks.next(day).first()) { "$it" })
        }
    }

    @Test fun requestsInEnglish() {
        val sat = LocalDate.of(2027, 1, 2); val s = obj("""{"items":[{"id":"r","g":"auto","t":"rca","n":"B 12","d":"2027-01-03"}]}""")
        assertEquals("This weekend I already have: Sunday: Insurance · B 12. Weather: rain.", Breaks.weekendAsk(Ask(wx = "Ploaie"), s, sat, mapOf("rca" to "Insurance"), true).det); assertEquals("", Breaks.weekendAsk(Ask(), obj("{}"), sat, emptyMap(), true).det)
        fun day(d: LocalDate) = "${d.dayOfMonth} iun."
        val june = Breaks.next(LocalDate.of(2027, 6, 1))
        assertEquals("Avem o zi liberă, 1 iun. Vrem o mică vacanță sau ieșiri.", Breaks.breakAsk(Ask(), june[0], day = ::day).det); assertEquals("Avem 3 zile libere, 19 iun. – 21 iun. Vrem o mică vacanță sau ieșiri.", Breaks.breakAsk(Ask(), june[1], day = ::day).det)
        assertEquals("We have 2 days off, 2027-01-06 – 2027-01-07. We'd like a short trip or some outings.", Breaks.breakAsk(Ask(), Breaks.next(sat).first(), true) { "$it" }.det); assertEquals("I want something from my list: .", Leisure.listAsk(s, "film", true))
    }

    @Test fun damagedAgendaDoesNotThrow() {
        val day = LocalDate.of(2026, 12, 31)
        for (bad in listOf("null", "5", "{}", "[null,5,{}]", """[{"d":{}},{"d":"2027-01-02","g":[]}]""")) { val s = obj("""{"items":$bad,"bud":$bad}"""); Breaks.weekendBusy(s, day); Breaks.warn(s, day); assertEquals(0.0, Breaks.budget(s), 0.0); Breaks.weekendAsk(Ask(), s, day) }
        assertNull(Breaks.warn(obj("{}"), day))
    }
}
