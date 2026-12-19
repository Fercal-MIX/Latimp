package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `saveCar`/`delCar` (q3a) și `fisPack` (q3c): așteptările sunt scrise după codul site-ului. */
class CarRulesTest {
    private val st = LtState.parse("""{"cars":[{"id":"c1","n":"Dacia"},{"id":"c2","n":"B 123 ABC"}],"items":[
        {"id":"i1","g":"auto","t":"itp","n":"Dacia","car":"c1","d":"2027-01-14"},{"id":"i2","g":"auto","t":"rca","n":"Dacia","car":"c1","d":"2027-02-14"},
        {"id":"i3","g":"auto","t":"itp","n":"B 123 ABC","car":"c2","d":"2027-03-14"},{"id":"s1","g":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}],"zz":1}""")
    private fun ok(r: Saved) = (r as Saved.Ok)
    private fun names(s: kotlinx.serialization.json.JsonObject) = s["cars"]!!.jsonArray.map { it.jsonObject["n"]!!.jsonPrimitive.content }
    private fun itemNames(s: kotlinx.serialization.json.JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["n"]!!.jsonPrimitive.content }

    @Test fun newCarIsAppendedWithTrimmedNameCutAt30() {
        val r = ok(ItemRules.saveCar(st, null, "  " + "x".repeat(40) + " ", { "new1" }))
        assertEquals(listOf("Dacia", "B 123 ABC", "x".repeat(30)), names(r.state))
        assertEquals("new1", r.id); assertEquals(st["items"], r.state["items"]); assertEquals(st["zz"], r.state["zz"])
    }

    @Test fun renamingACarRenamesItsItemsOnly() {
        val r = ok(ItemRules.saveCar(st, "c1", "Logan", { "never" }))
        assertEquals(listOf("Logan", "B 123 ABC"), names(r.state))
        assertEquals(listOf("Logan", "Logan", "B 123 ABC", "Netflix"), itemNames(r.state))
        assertEquals("c1", r.id)
    }

    @Test fun emptyNameIsRefusedWithSiteMessage() {
        assertEquals(Saved.Err("Completează numărul sau numele"), ItemRules.saveCar(st, null, "   ", { "n" }))
        assertEquals(Saved.Err("Completează numărul sau numele"), ItemRules.saveCar(st, "c1", "", { "n" }))
    }

    @Test fun duplicateNameIsRefusedByNormalisedName() { // normC: fără spații și semne, fără majuscule
        assertEquals(Saved.Err("Ai deja o mașină cu acest nume"), ItemRules.saveCar(st, null, "b123abc", { "n" }))
        assertEquals(Saved.Err("Ai deja o mașină cu acest nume"), ItemRules.saveCar(st, "c1", "B-123-ABC", { "n" }))
    }

    @Test fun savingACarUnderItsOwnNameIsAllowed() {
        val r = ok(ItemRules.saveCar(st, "c1", "dacia", { "n" }))
        assertEquals(listOf("dacia", "B 123 ABC"), names(r.state))
    }

    @Test fun unknownIdChangesNothingButStillSaves() { // `if(k){…}`: fără mașină nu se întâmplă nimic, dar site-ul tot spune „Salvat”
        assertEquals(st, ok(ItemRules.saveCar(st, "nope", "Logan", { "n" })).state)
    }

    @Test fun missingCarsArrayIsCreated() {
        val r = ok(ItemRules.saveCar(LtState.parse("""{"items":[]}"""), null, "Logan", { "k" }))
        assertEquals(listOf("Logan"), names(r.state))
    }

    @Test fun deletingACarDeletesItsItems() {
        val r = ItemRules.delCar(st, "c1")
        assertEquals(listOf("B 123 ABC"), names(r))
        assertEquals(listOf("i3", "s1"), r["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        assertEquals(2, ItemRules.carItems(st, "c1")); assertEquals(0, ItemRules.carItems(st, "nope"))
        assertEquals(st, ItemRules.delCar(st, "nope"))
    }

    private fun fis(today: String, base: String = """{"items":[]}"""): Pair<kotlinx.serialization.json.JsonObject, Int> { var k = 0; return ItemRules.fisPack(LtState.parse(base), LocalDate.parse(today)) { "f" + ++k } }

    @Test fun fisPackAddsTheThreeUsualDeadlinesInSiteOrder() {
        val (s, n) = fis("2026-12-19")
        assertEquals(3, n)
        val a = s["items"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("imp", "du", "imp2"), a.map { it["t"]!!.jsonPrimitive.content })
        assertEquals(listOf("2027-03-31", "2027-04-25", "2027-09-30"), a.map { it["d"]!!.jsonPrimitive.content }) // trecute în anul acesta, deci anul viitor
        assertEquals(listOf("31", "25", "30"), a.map { it["ad"]!!.jsonPrimitive.content })
        val x = a[0]
        assertEquals(listOf("id", "g", "t", "n", "d", "rep", "auto", "ad", "note", "sh", "p"), x.keys.toList())
        assertEquals(JsonNull, x["p"]); assertEquals(JsonPrimitive(false), x["auto"]); assertEquals("fis", x["g"]!!.jsonPrimitive.content)
    }

    @Test fun fisPackKeepsThisYearWhenNotPassedYetAndSkipsExisting() {
        val (s, n) = fis("2026-03-31", """{"items":[{"id":"x","g":"fis","t":"du","d":"2026-04-25"},{"id":"y","g":"per","t":"imp","d":"2026-04-25"}]}""")
        assertEquals(2, n) // „imp” e adăugat și cu un „imp” de alt grup; „du” fiscal există deja
        val a = s["items"]!!.jsonArray.map { it.jsonObject }.drop(2)
        assertEquals(listOf("imp" to "2026-03-31", "imp2" to "2026-09-30"), a.map { it["t"]!!.jsonPrimitive.content to it["d"]!!.jsonPrimitive.content }) // 31 martie, azi: nu e „înainte de azi”
        assertEquals(0, fis("2026-12-19", """{"items":[{"g":"fis","t":"imp"},{"g":"fis","t":"du"},{"g":"fis","t":"imp2"}]}""").second)
        assertTrue(fis("2026-12-19").first["items"] is JsonArray)
    }
}
