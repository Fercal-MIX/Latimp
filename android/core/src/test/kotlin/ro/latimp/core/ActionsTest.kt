package ro.latimp.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionsTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/actions-cases.json")!!.readText()).jsonObject
    private val today = LocalDate.parse(fx["today"]!!.jsonPrimitive.content)
    private val nowDefault = LocalDateTime.parse(fx["now"]!!.jsonPrimitive.content)
    private val zone = ZoneId.of(fx["zone"]!!.jsonPrimitive.content)
    private fun cases(k: String) = fx[k]!!.jsonArray.map { it.jsonObject }
    private fun str(o: JsonObject, k: String) = o[k]!!.jsonPrimitive.content
    private fun rulesOf(e: JsonElement?) = Config.rl(e as? JsonObject)

    @Test fun renewMatchesWebOracle() {
        val kinds = mutableSetOf<String>()
        cases("renew").forEachIndexed { i, c ->
            val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonObject
            val now = LocalDateTime.parse(str(inp, "now"))
            val r = Actions.renew(inp["state"]!!.jsonObject, str(inp, "id"), now.toLocalDate(), now)
            val kind = str(out, "kind"); kinds += kind
            when (r) {
                is Actions.Renewed.Moved -> { assertEquals("caz $i", "moved", kind); assertEquals("caz $i", out["state"], r.state); assertEquals("caz $i", str(out, "d"), r.d) }
                is Actions.Renewed.Removed -> { assertEquals("caz $i", "removed", kind); assertEquals("caz $i", out["state"], r.state) }
                is Actions.Renewed.OpenEdit -> { assertEquals("caz $i", "edit", kind); assertEquals("caz $i", out["state"], r.state) }
                is Actions.Renewed.NoOp -> { assertEquals("caz $i", "noop", kind); assertEquals("caz $i", out["state"], r.state) }
            }
        }
        assertEquals(setOf("moved", "removed", "edit", "noop"), kinds)
    }

    private val snz = fx["snooze"]!!.jsonObject
    private val snzStates = snz["states"]!!.jsonArray.map { it.jsonObject }
    private val snzCases = snz["cases"]!!.jsonArray.map { it.jsonObject }

    @Test fun snoozeOptionsMatchWebOracle() {
        val sizes = mutableSetOf<Int>()
        snzCases.forEachIndexed { i, c ->
            val opts = Actions.snoozeOptions(snzStates[c["s"]!!.jsonPrimitive.int], str(c, "id"), LocalDateTime.parse(str(c, "now")), zone)
            assertEquals("caz $i", c["out"]!!.jsonArray.map { str(it.jsonObject, "label") to str(it.jsonObject, "until") }, opts.map { it.label to it.until })
            sizes += opts.size
        }
        assertTrue(sizes.containsAll(setOf(0, 1, 2, 3, 4)))
        assertTrue(snzCases.any { it["now"]!!.jsonPrimitive.content.startsWith("2027-03-25") }) // trecerea la ora de vară
    }

    @Test fun snoozeMatchesWebOracle() = snzCases.forEachIndexed { i, c ->
        val state = snzStates[c["s"]!!.jsonPrimitive.int]
        c["out"]!!.jsonArray.forEach { o -> val opt = Actions.SnoozeOpt(str(o.jsonObject, "label"), str(o.jsonObject, "until"))
            val x = Actions.snooze(state, str(c, "id"), opt)["items"]!!.jsonArray[0].jsonObject
            assertEquals("caz $i", o.jsonObject["snz"], x["snz"]); assertEquals("caz $i", o.jsonObject["snc"], x["snc"]) }
    }

    @Test fun itpCalcMatchesWebOracle() = cases("itp").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject
        assertEquals("caz $i", str(c, "out"), Actions.itpCalc(str(inp, "fr"), today, rulesOf(inp["rules"])))
    }

    @Test fun fxApplyMatchesWebOracle() = cases("fx").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonObject
        val state = inp["state"]!!.jsonObject
        val r = Actions.fxApply(state, inp["fx"] as? JsonObject, rulesOf(inp["rules"]))
        assertEquals("caz $i", out["state"], r)
        if (!out["changed"]!!.jsonPrimitive.boolean) assertSame("caz $i", state, r)
    }

    @Test fun primaryActionMatchesWebOracle() {
        val pr = fx["primary"]!!.jsonObject
        val extras = pr["extras"]!!.jsonArray.map { it.jsonObject }
        val offs = pr["offs"]!!.jsonArray.map { it.jsonPrimitive.int }
        fun maxT(d: Int) = Agenda.maxT(buildJsonObject { putJsonObject("nt") { put("d", d) } })
        pr["cases"]!!.jsonArray.forEachIndexed { i, e ->
            val a = e.jsonArray
            val d = today.plusDays(a[2].jsonPrimitive.int.toLong()).toString()
            val x = buildJsonObject { put("id", "x"); put("g", a[0]); put("t", a[1]); put("n", ""); put("d", d)
                extras[a[3].jsonPrimitive.int].forEach { (k, v) -> put(k, if (v == JsonPrimitive("=d")) JsonPrimitive(d) else v) } }
            assertEquals("caz $i $x", a[5].jsonPrimitive.content, Actions.primaryAction(x, today, maxT(a[4].jsonPrimitive.int)).name)
        }
        assertTrue(offs.size == 6 && pr["cases"]!!.jsonArray.any { it.jsonArray[4].jsonPrimitive.int == 30 })
        pr["odd"]!!.jsonArray.forEach { o -> assertEquals(str(o.jsonObject, "out"), Actions.primaryAction(o.jsonObject["x"]!!.jsonObject, today, 7).name) }
    }

    @Test fun subscriptionCategoryMatchesWebOracle() {
        val cs = cases("abCat")
        cs.forEachIndexed { i, c ->
            val inp = c["in"]!!.jsonObject
            fun s(k: String) = (inp[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            assertEquals("caz $i", str(c, "out"), Config.abCat(s("n"), s("g") ?: "sub", s("cat")))
        }
        assertEquals(setOf("str", "muz", "clo", "tel", "spo", "joc", "pre", "alt", "fac"), cs.map { str(it, "out") }.toSet())
        assertEquals(listOf("str", "muz", "clo", "tel", "spo", "joc", "pre", "alt", "est"), Config.subCategories)
    }

    @Test fun providerCatalogIsTheSitesSvc() {
        assertEquals(20, Config.svc.size)
        assertEquals(listOf("Netflix", "sub", "#b1060f", "netflix.com", 1), Config.svc[0].let { listOf(it.name, it.group, it.color, it.site, it.guide) })
        assertEquals(12, Config.svc.count { it.group == "sub" }); assertEquals(8, Config.svc.count { it.group == "fac" })
        assertEquals("Digi", Config.svc[12].name)
    }

    @Test fun rlMatchesWebOracle() = cases("rl").forEachIndexed { i, c -> assertEquals("caz $i", c["out"], rulesOf(c["in"])) }

    @Test fun fxRateMatchesWebOracle() = cases("rate").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject
        val cu = (inp["cu"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
        assertEquals("caz $i", c["out"]!!.jsonPrimitive.double, Config.fxRate(cu, inp["fx"] as? JsonObject, rulesOf(inp["rules"])), 0.0)
    }
}
