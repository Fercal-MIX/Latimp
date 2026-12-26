package ro.latimp.core

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `recap-cases.json` vine din `wkBody` (q5c și q9w), `wkCard` (q5c), `yrData` (q5f) și `carCost` (q5e). */
class RecapTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/recap-cases.json")!!.readText()).jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun num(e: JsonElement?) = e!!.jsonPrimitive.double
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun cases(k: String) = fx[k]!!.jsonArray.map { it.jsonObject }
    private fun day(c: JsonObject) = LocalDate.parse(str(c["today"]))
    private fun ids(l: List<JsonObject>) = l.map { str(it["id"]) }

    @Test fun weekMatchesWebOracle() {
        for (c in cases("weeks")) {
            val s = c["state"]!!.jsonObject; val today = day(c); val w = Recap.week(s, today)
            for (web in listOf("out", "ro").map { c[it]!!.jsonObject }) { // aceleași cifre în UTC și în București
                assertEquals("$today", web["list"]!!.jsonArray.map(::str), ids(w.list)); assertEquals("$today", num(web["subs"]), w.subs, 1e-9)
                assertEquals("$today", web["key"]!!.jsonPrimitive.content, Recap.weekKey(today)); assertEquals("$today ${s["wkd"]} ${s["nt"]}", web["show"]!!.jsonPrimitive.boolean, Recap.showWeek(s, today))
                val days = web["days"] as? JsonArray
                assertEquals("$today", days.orEmpty().map { it.jsonArray[1].jsonPrimitive.int }, w.days.map { it.n })
                if (days == null) { assertNull(w.top); continue }
                assertEquals("$today", web["top"]!!.jsonPrimitive.int, w.days.indexOfFirst { it === w.top }); assertEquals("$today", num(web["pay"]), w.pay, 1e-9)
                assertEquals("$today", web["bd"]!!.jsonPrimitive.int, w.birthdays); assertEquals("$today", web["pri"]!!.jsonArray.map(::str), ids(w.actions))
            }
            // Zilele de sub bare: cele din calendar. În București site-ul scrie duminica de două ori când se schimbă ora toamna.
            assertEquals("$today", c["out"]!!.jsonObject["days"]?.jsonArray.orEmpty().map { str(it.jsonArray[0]) }, w.days.map { "${it.date}" })
        }
        assertEquals("2026-12-28", Recap.weekKey(LocalDate.of(2027, 1, 3)))
    }

    @Test fun yearMatchesWebOracle() = cases("years").forEach { c ->
        val web = c["out"]!!.jsonObject; val y = Recap.year(c["state"]!!.jsonObject, day(c), ZoneId.of(str(c["zone"]))); val name = "${c["today"]} ${c["zone"]}"
        assertEquals(name, listOf("Y", "done", "tl", "sv", "gv").map { web[it]!!.jsonPrimitive.int }, listOf(y.year, y.done, y.listed, y.saved, y.gifts))
        assertEquals(name, num(web["paid"]), y.paid, 1e-9); assertEquals(name, num(web["sav"]), y.saving, 1e-9)
        assertEquals(name, web["ch"]!!.jsonArray.map(::str), y.tried)
    }

    @Test fun carYearMatchesWebOracle() = cases("cars").forEach { c ->
        assertEquals("${c["id"]} ${c["today"]}", (c["out"] as? JsonArray)?.let { num(it[0]) to it[1].jsonPrimitive.int }, Recap.carYear(fx["carState"]!!.jsonObject, str(c["id"]), day(c)))
    }

    @Test fun wrongTypesDoNotThrow() {
        val today = LocalDate.of(2026, 12, 16)
        for (bad in listOf("null", "5", "\"x\"", "{}", "[null,5,\"x\",[1]]", """{"a":null,"b":5,"m":{"2026-01":null,"2026-02":7,"2026-03":{"t":{}}},"c":{"given":5},"d":{"given":[null,5]}}""")) {
            val s = obj("""{"items":[null,5,{"id":"a","g":"auto","car":"k","k":true,"d":$bad,"p":$bad,"hist":$bad},{"id":"b","g":$bad,"t":$bad,"d":"2026-12-17","p":$bad},{"id":"c","g":"sub","k":$bad,"p":$bad}],"nt":$bad,"wkd":$bad,"ch":$bad,"tl":$bad,"saved":$bad,"ppl":$bad}""")
            assertEquals(bad, listOf("b"), ids(Recap.week(s, today).list)); assertFalse(Recap.showWeek(s, today)); assertNull(Recap.carYear(s, "k", today))
            assertEquals(bad, listOf(0, 0, 0, 0), Recap.year(s, today, ZoneId.of("UTC")).let { listOf(it.done, it.tried.size, it.saved, it.gifts) })
            Recap.week(obj("""{"items":$bad}"""), today); Recap.year(obj("""{"items":$bad}"""), today)
        }
        assertTrue(Recap.showWeek(obj("""{"nt":{"wk":true},"wkd":{"x":1}}"""), today))
    }
}
