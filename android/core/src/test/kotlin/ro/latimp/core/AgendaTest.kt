package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/agenda-cases.json")!!.readText()).jsonObject
    private val today = LocalDate.parse(fx["today"]!!.jsonPrimitive.content)
    private val VERBS = mapOf("se reînnoiește" to Agenda.Verb.RENEWS, "expiră" to Agenda.Verb.EXPIRES, "scadentă" to Agenda.Verb.DUE,
        "de plătit" to Agenda.Verb.TO_PAY, "programat" to Agenda.Verb.SCHEDULED, "are loc" to Agenda.Verb.HAPPENS)
    private val tyn = fx["tyn"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }

    private fun ids(): () -> String { var n = 0; return { "u${++n}" } }

    @Test fun rollMatchesWebOracle() = fx["states"]!!.jsonArray.forEach { c -> val o = c.jsonObject
        assertEquals(o["rolled"], Agenda.roll(o["in"]!!.jsonObject, today, ids())) }

    @Test fun rowsMatchWebOracle() = fx["states"]!!.jsonArray.forEach { c -> val o = c.jsonObject
        val st = Agenda.roll(o["in"]!!.jsonObject, today, ids()); val mt = Agenda.maxT(st)
        o["rows"]!!.jsonArray.map { it.jsonObject }.forEach { r -> val x = st["items"]!!.jsonArray.first { it.jsonObject["id"] == r["id"] }.jsonObject
            val ok = Agenda.okDate(x["d"]?.jsonPrimitive?.contentOrNull)
            assertEquals(r["left"] is JsonNull, !ok)
            if (ok) {
                assertEquals(r["left"]!!.jsonPrimitive.int, Agenda.left(x["d"]!!.jsonPrimitive.content, today))
                assertEquals(r["sev"]!!.jsonPrimitive.content, Agenda.sev(Agenda.left(x["d"]!!.jsonPrimitive.content, today), mt).name.lowercase().let { if (it == "none") "" else it }) }
            assertEquals(r["title"]!!.jsonPrimitive.content, Agenda.title(x, tyn))
            val st = r["stat"]!!
            if (ok) { val s = st.jsonObject
                val verb = s["verb"]!!.let { if (it is JsonNull) null else VERBS.getValue(it.jsonPrimitive.content) }
                assertEquals(Agenda.Status(Agenda.Kind.valueOf(s["kind"]!!.jsonPrimitive.content), s["n"]!!.jsonPrimitive.int, verb), Agenda.status(x, today, mt)) }
            if (x["g"]?.jsonPrimitive?.content == "sub") assertEquals(r["monthly"]!!.jsonPrimitive.double, Agenda.monthly(x), 1e-9) } }

    @Test fun invalidDatesAreSkipped() { val s = buildJsonObject { putJsonArray("items") { addJsonObject { put("id","a"); put("g","sub"); put("d","2026-02-30") }; addJsonObject { put("id","b"); put("g","sub"); put("d","2026-12-20") } } }
        assertEquals(listOf("b","a"), Agenda.sorted(s["items"]!!.jsonArray.map { it.jsonObject }, LocalDate.of(2026,12,16)).map { it["id"]!!.jsonPrimitive.content }) }

    @Test fun statusBranches() { val t = LocalDate.of(2026,12,16)
        fun x(g: String, d: String) = buildJsonObject { put("g", g); put("d", d) }
        assertEquals(Agenda.Status(Agenda.Kind.PASSED, 1), Agenda.status(x("per","2026-12-15"), t, 7))
        assertEquals(Agenda.Status(Agenda.Kind.EXPIRED, 2), Agenda.status(x("auto","2026-12-14"), t, 7))
        assertEquals(Agenda.Status(Agenda.Kind.OVERDUE, 3), Agenda.status(x("fac","2026-12-13"), t, 7))
        assertEquals(Agenda.Status(Agenda.Kind.OVERDUE, 1), Agenda.status(x("fis","2026-12-15"), t, 7))
        assertEquals(Agenda.Status(Agenda.Kind.SOON, 0, Agenda.Verb.RENEWS), Agenda.status(x("sub","2026-12-16"), t, 7))
        assertEquals(Agenda.Status(Agenda.Kind.SOON, 2, Agenda.Verb.DUE), Agenda.status(x("fac","2026-12-18"), t, 7))
        assertEquals(Agenda.Status(Agenda.Kind.LATER, 8), Agenda.status(x("sub","2026-12-24"), t, 7)) }

    // Site-ul: `x.ex` e adevărat pentru orice valoare JS „truthy”; exemplele reale poartă `ex:1`.
    @Test fun isExUsesJsTruthiness() {
        fun x(json: String) = Json.parseToJsonElement(json).jsonObject
        assertTrue(Agenda.isEx(x("""{"ex":1}""")));  assertTrue(Agenda.isEx(x("""{"ex":true}""")));  assertTrue(Agenda.isEx(x("""{"ex":"da"}""")))
        assertFalse(Agenda.isEx(x("""{"ex":0}"""))); assertFalse(Agenda.isEx(x("""{"ex":false}"""))); assertFalse(Agenda.isEx(x("""{"ex":null}"""))); assertFalse(Agenda.isEx(x("""{"ex":""}"""))); assertFalse(Agenda.isEx(x("{}")))
    }

    @Test fun addMonthsFollowsJsDate() {
        assertEquals(LocalDate.of(2027,2,28), Agenda.addMonths(LocalDate.of(2027,1,31), 1, 0))
        assertEquals(LocalDate.of(2028,2,29), Agenda.addMonths(LocalDate.of(2028,1,31), 1, 31))
        assertEquals(LocalDate.of(2027,3,31), Agenda.addMonths(LocalDate.of(2027,2,28), 1, 31))
        assertEquals(LocalDate.of(2028,1,15), Agenda.addMonths(LocalDate.of(2026,12,10), 13, 15))
    }

    @Test fun okDateRules() {
        assertTrue(Agenda.okDate("2028-02-29")); assertFalse(Agenda.okDate("2027-02-29"))
        assertFalse(Agenda.okDate("2026-2-3")); assertFalse(Agenda.okDate("")); assertFalse(Agenda.okDate(null)); assertFalse(Agenda.okDate("0050-01-01")); assertFalse(Agenda.okDate("0500-01-01"))
    }
}
