package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemRulesTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/save-cases.json")!!.readText()).jsonObject
    private val today = LocalDate.parse(fx["today"]!!.jsonPrimitive.content)
    private fun ids(): () -> String { var n = 0; return { "u${++n}" } }
    private fun cases(k: String) = fx[k]!!.jsonArray.map { it.jsonObject }

    @Test fun saveMatchesWebOracle() = cases("save").forEachIndexed { i, c ->
        val inp = c["in"]!!.jsonObject; val out = c["out"]!!.jsonObject
        val r = ItemRules.save(inp["state"]!!.jsonObject, inp["cur"]!!.jsonObject, today, ids())
        if (out.containsKey("err")) assertEquals("caz $i", out["err"]!!.jsonPrimitive.content, (r as Saved.Err).message)
        else assertEquals("caz $i", out["state"], (r as Saved.Ok).state)
    }

    @Test fun validationMatchesWebOracle() {
        val errs = cases("save").filter { it["out"]!!.jsonObject.containsKey("err") }
        assertTrue(errs.size >= 15)
        errs.forEach { c -> val inp = c["in"]!!.jsonObject
            val r = ItemRules.save(inp["state"]!!.jsonObject, inp["cur"]!!.jsonObject, today, ids())
            assertEquals(c["out"]!!.jsonObject["err"]!!.jsonPrimitive.content, (r as Saved.Err).message) }
    }

    @Test fun editKeepsUnknownKeys() {
        val c = cases("save").first { val cur = it["in"]!!.jsonObject["cur"]!!.jsonObject; cur["id"]?.jsonPrimitive?.content == "a2" && cur["n"]?.jsonPrimitive?.content == "Spotify Duo" }
        val inp = c["in"]!!.jsonObject
        val before = inp["state"]!!.jsonObject["items"]!!.jsonArray.first { it.jsonObject["id"]!!.jsonPrimitive.content == "a2" }.jsonObject
        val ok = ItemRules.save(inp["state"]!!.jsonObject, inp["cur"]!!.jsonObject, today, ids()) as Saved.Ok
        val after = ok.state["items"]!!.jsonArray.first { it.jsonObject["id"]!!.jsonPrimitive.content == "a2" }.jsonObject
        assertEquals("a2", ok.id)
        listOf("att", "hist", "snz", "zz").forEach { assertEquals(before[it], after[it]) }
        assertEquals(JsonPrimitive("Spotify Duo"), after["n"]); assertTrue(!after.containsKey("ex"))
    }

    @Test fun draftNewMatchesWebOracle() = cases("draftNew").forEach { c -> val inp = c["in"]!!.jsonObject
        val type = inp["type"]!!.let { if (it is JsonNull) null else it.jsonPrimitive.content }
        assertEquals(c["out"], ItemRules.draftNew(inp["group"]!!.jsonPrimitive.content, type, today)) }

    @Test fun carsMigrateMatchesWebOracle() = cases("carsMigrate").forEach { c ->
        assertEquals(c["out"], ItemRules.carsMigrate(c["in"]!!.jsonObject, ids())) }

    @Test fun tablesMatchWebOracle() {
        val t = fx["tables"]!!.jsonObject
        assertEquals(t["gord"]!!.jsonArray.map { it.jsonPrimitive.content }, ItemRules.GORD)
        assertEquals(t["xt"]!!.jsonObject.mapValues { e -> e.value.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int } }, ItemRules.XT)
        assertEquals(t["at"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int }, ItemRules.AT)
        assertEquals(t["pt"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int }, ItemRules.PT)
    }

    @Test fun removeMatchesWebOracleAndUndoRestores() = cases("remove").forEach { c -> val inp = c["in"]!!.jsonObject
        val st = inp["state"]!!.jsonObject; val (s2, rm) = ItemRules.remove(st, inp["id"]!!.jsonPrimitive.content)
        assertEquals(c["afterDelete"], s2); assertNotNull(rm)
        assertEquals(c["afterUndo"], ItemRules.restore(s2, rm!!.first, rm.second))
        if (st["items"]!!.jsonArray.map { it.jsonObject["id"] }.let { it.size == it.toSet().size }) assertEquals(st, ItemRules.restore(s2, rm.first, rm.second)) }

    @Test fun removeThenRestoreIsIdentity() {
        val st = cases("remove")[0]["in"]!!.jsonObject["state"]!!.jsonObject
        val (s2, rm) = ItemRules.remove(st, "a2"); assertEquals(st, ItemRules.restore(s2, rm!!.first, rm.second))
        assertEquals(st to null, ItemRules.remove(st, "nope"))
    }

    @Test fun rollMigratesCarsLikeTheSite() {
        val st = LtState.parse("""{"items":[{"id":"a","g":"auto","t":"itp","n":"Dacia","d":"2099-01-01","rep":12}]}""")
        val r = Agenda.roll(st, today, ids())
        assertEquals("u1", r["items"]!!.jsonArray[0].jsonObject["car"]!!.jsonPrimitive.content)
    }
}
