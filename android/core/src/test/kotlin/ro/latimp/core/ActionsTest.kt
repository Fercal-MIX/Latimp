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
                Actions.Renewed.OpenEdit -> assertEquals("caz $i", "edit", kind)
                Actions.Renewed.NoOp -> assertEquals("caz $i", "noop", kind)
            }
        }
        assertEquals(setOf("moved", "removed", "edit", "noop"), kinds)
    }

    @Test fun snoozeOptionsMatchWebOracle() {
        val sizes = mutableSetOf<Int>()
        cases("snooze").forEachIndexed { i, c ->
            val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonArray
            val opts = Actions.snoozeOptions(inp["state"]!!.jsonObject, str(inp, "id"), LocalDateTime.parse(str(inp, "now")), zone)
            assertEquals("caz $i", out.map { str(it.jsonObject, "label") to str(it.jsonObject, "until") }, opts.map { it.label to it.until })
            sizes += opts.size
        }
        assertTrue(sizes.containsAll(setOf(0, 1, 2, 3, 4)))
    }

    @Test fun snoozeMatchesWebOracle() = cases("snooze").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonArray
        val state = inp["state"]!!.jsonObject
        out.forEach { o -> val opt = Actions.SnoozeOpt(str(o.jsonObject, "label"), str(o.jsonObject, "until"))
            assertEquals("caz $i", o.jsonObject["after"], Actions.snooze(state, str(inp, "id"), opt)) }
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

    @Test fun primaryActionMatchesWebOracle() = cases("primary").forEachIndexed { i, c ->
        assertEquals("caz $i ${c["in"]}", str(c, "out"), Actions.primaryAction(c["in"]!!.jsonObject["x"]!!.jsonObject, today, 7).name)
    }

    @Test fun rlMatchesWebOracle() = cases("rl").forEachIndexed { i, c -> assertEquals("caz $i", c["out"], rulesOf(c["in"])) }

    @Test fun fxRateMatchesWebOracle() = cases("rate").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject
        val cu = (inp["cu"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
        assertEquals("caz $i", c["out"]!!.jsonPrimitive.double, Config.fxRate(cu, inp["fx"] as? JsonObject, rulesOf(inp["rules"])), 0.0)
    }
}
