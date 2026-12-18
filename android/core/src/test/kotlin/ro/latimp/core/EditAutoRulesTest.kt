package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 6 (2b2): regulile foii de editare, față de codul real al site-ului (`edit6` din `actions-cases.json`, generat de `web-fixtures.mjs`). */
class EditAutoRulesTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/actions-cases.json")!!.readText()).jsonObject
    private val today = LocalDate.parse(fx["today"]!!.jsonPrimitive.content)
    private val e6 = fx["edit6"]!!.jsonObject
    private fun cases(k: String) = e6[k]!!.jsonArray.map { it.jsonObject }
    private fun str(o: JsonObject, k: String) = o[k]!!.jsonPrimitive.content
    private fun nn(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content  // JsonNull este și JsonPrimitive
    private fun rulesOf(e: JsonElement?) = Config.rl(e as? JsonObject)
    private fun state(k0: JsonObject? = null) = JsonObject(mapOf("cars" to JsonArray(e6["cars"]!!.jsonArray.mapIndexed { i, c -> if (i == 0 && k0 != null) JsonObject(c.jsonObject + k0) else c }), "items" to JsonArray(emptyList())))

    @Test fun itpGoMatchesWebOracle() {
        var ok = 0; var bad = 0
        cases("itpGo").forEachIndexed { i, c ->
            val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonObject
            val draft = inp["draft"]!!.jsonObject; val fr = str(inp, "fr"); val st = state(inp["k0"]!!.jsonObject)
            val r = Actions.itpGo(draft, fr, today, rulesOf(inp["rules"]))
            if (r == null) {
                bad++
                assertEquals("caz $i", "Alege data primei înmatriculări", str(out, "toast")); assertEquals("caz $i", out["cur"], draft); assertEquals("caz $i", out["cars"], st["cars"])
            } else {
                ok++
                assertEquals("caz $i", out["cur"], r); assertTrue("caz $i", str(out, "toast").startsWith("Data calculată: ${str(r, "d")}."))
                assertEquals("caz $i", out["cars"], ItemRules.setCarField(st, draft["car"], "fr", fr)["cars"])
            }
        }
        assertTrue(ok > 50 && bad > 20)
    }

    @Test fun rovDurMatchesWebOracle() = cases("rovDur").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject
        assertEquals("caz $i", c["out"]!!.jsonObject["cur"], Actions.rovDur(inp["draft"]!!.jsonObject, inp["v"]!!.jsonPrimitive.content.toInt(), today))
    }

    @Test fun euSetMatchesWebOracle() = cases("euSet").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonObject; val d = inp["draft"]!!.jsonObject; val v = str(inp, "v")
        assertEquals("caz $i", out["cur"], JsonObject(d + ("eu" to JsonPrimitive(v))))
        assertEquals("caz $i", out["cars"], ItemRules.setCarField(state(), d["car"], "eu", v)["cars"])
    }

    @Test fun onomPickMatchesWebOracle() {
        var moved = 0
        cases("onom").forEachIndexed { i, c ->
            val inp = c["in"]!!.jsonObject; val d = inp["draft"]!!.jsonObject
            val r = str(inp, "i").toIntOrNull()?.let { Actions.onomPick(d, it, LocalDate.parse(str(inp, "now").take(10))) }
            if (r != null) moved++
            assertEquals("caz $i", c["out"]!!.jsonObject["cur"], r ?: d)
        }
        assertTrue(moved > 100)
        assertEquals(16, Config.onom.size)
    }

    @Test fun tipNotesMatchWebOracle() {
        val keys = (e6["tip"]!!.jsonArray.flatMap { it.jsonObject["out"]!!.jsonObject.keys } + Config.rl(null)["tips"]!!.jsonObject.keys + "zzz").toSet()
        cases("tip").forEachIndexed { i, c ->
            val rl = rulesOf(c["in"]); val out = c["out"]!!.jsonObject
            keys.forEach { k -> assertEquals("caz $i, $k", nn(out[k])?.takeIf { it.isNotEmpty() }, Config.tip(k, rl)) }
        }
        assertNull(Config.tip(null, Config.rl(null)))
    }

    @Test fun rovinietaFieldsMatchWebOracle() {
        val st = e6["auto"]!!.jsonObject["state"]!!.jsonObject
        val cars = st["cars"]!!.jsonArray.map { it.jsonObject }
        e6["auto"]!!.jsonObject["cases"]!!.jsonArray.map { it.jsonObject }.forEachIndexed { i, c ->
            val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonObject; val d = inp["draft"]!!.jsonObject; val rl = rulesOf(inp["rules"])
            val car = cars.firstOrNull { it["id"] == d["car"] }
            if (str(d, "t") == "itp") { assertEquals("caz $i", nn(out["fr"]), Actions.frShown(d, car)); return@forEachIndexed }
            val v = Actions.rovView(d, car, rl)
            val durOpts = listOf("0") + ((rl["rov"] as JsonObject)["dur"] as? JsonArray).orEmpty().map { it.jsonArray[0].jsonPrimitive.content }
            assertEquals("caz $i dur", nn(out["dur"]), durOpts.firstOrNull { it == v.dur })
            assertEquals("caz $i eu", nn(out["eu"]), Config.euroNorms.map { it.first }.firstOrNull { it == v.eu })
            val money = v.price?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
            val note = v.note + (money?.let { " Pentru ${v.durLabel}: $it lei${v.priceFrom?.let { f -> " (tariful din $f)" } ?: ""}." } ?: "") + " Site-urile neoficiale cer mai mult."
            assertEquals("caz $i note", str(out, "note"), note)
        }
        assertEquals(listOf("" to "Nu știu", "ev" to "Electrică", "e6" to "Euro 6", "e45" to "Euro 4 sau 5", "e03" to "Euro 3 sau mai veche"), Config.euroNorms)
    }
}
