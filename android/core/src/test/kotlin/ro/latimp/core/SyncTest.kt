package ro.latimp.core

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SyncTest {
    private val cases = Json.parseToJsonElement(javaClass.getResource("/web/sync-cases.json")!!.readText()).jsonArray.map { it.jsonObject }

    private fun obj(e: JsonElement?) = e as? JsonObject
    private fun JsonObject.o(k: String) = this[k]!!.jsonObject
    private fun name(c: JsonObject) = c["name"]!!.jsonPrimitive.content
    private fun base(b: JsonObject) = Sync.Base(b["rev"]!!.jsonPrimitive.long, obj(b["s"]))

    @Test fun mergeMatchesWebOracle() = cases.forEach { c ->
        assertEquals(name(c), c.o("merge"), Sync.merge(obj(c.o("base")["s"]), c.o("local"), c.o("remote")))
        assertEquals(name(c), c.o("up"), Sync.up(c.o("local")))
        assertEquals(name(c), c["sameBase"]!!.jsonPrimitive.boolean, Sync.same(c.o("local"), obj(c.o("base")["s"])))
        assertEquals(name(c), c["sameRemote"]!!.jsonPrimitive.boolean, Sync.same(c.o("local"), c.o("remote")))
    }

    @Test fun pulledMatchesWebOracle() = cases.forEach { c ->
        val got = Sync.pulled(c.o("local"), base(c.o("base")), c["rev"]!!.jsonPrimitive.long, c.o("remote"), c["now"]!!.jsonPrimitive.long)!!
        val want = c.o("pulled")
        assertEquals(name(c), want.o("state"), got.state)
        assertEquals(name(c), base(want.o("base")), got.base)
        assertEquals(name(c), want["push"]!!.jsonPrimitive.boolean, got.push)
        assertNull(name(c), Sync.pulled(c.o("local"), base(c.o("base")), base(c.o("base")).rev, c.o("remote"), 1L))
    }

    @Test fun familyCodeNeverGoesUp() {
        val s = JsonObject(LtState.fresh() + ("fam" to JsonPrimitive("COD")))
        assertFalse("fam" in Sync.up(s))
        cases.forEach { c -> assertFalse(name(c), "fam" in Sync.up(c.o("pulled").o("state"))) }
    }

    @Test fun keyOrderIsNotAChange() {
        fun flip(e: JsonElement): JsonElement = when (e) {
            is JsonObject -> JsonObject(e.entries.reversed().associate { it.key to flip(it.value) })
            is JsonArray -> JsonArray(e.map(::flip))
            else -> e
        }
        cases.forEach { c -> assertTrue(name(c), Sync.same(c.o("local"), flip(c.o("local")).jsonObject)) }
        // serverul poate întoarce 12.0 pentru 12: aceeași valoare
        fun p(s: String) = Json.parseToJsonElement(s).jsonObject
        assertTrue(Sync.same(p("""{"items":[{"id":"a","p":12}]}"""), p("""{"items":[{"p":12.0,"id":"a"}]}""")))
        assertFalse(Sync.same(p("""{"p":12}"""), p("""{"p":"12"}""")))
        assertFalse(Sync.same(p("""{"p":null}"""), p("{}")))
    }

    @Test fun exampleItemsDoNotCount() {
        cases.forEach { c ->
            val want = c["real"]!!.jsonArray.map { it.jsonPrimitive.int }
            assertEquals(name(c), want, listOf(c.o("local"), c.o("remote"), obj(c.o("base")["s"])).map(Sync::realCount))
        }
    }

    // Termenul schimbat în ambele părți: câștigă cel de aici, ca pe site, dar documentele se unesc după id, față de bază.
    @Test fun documentsAreMergedById() {
        fun side(n: String, att: String?) = buildJsonObject {
            putJsonArray("items") { addJsonObject { put("id", "a"); put("n", n); if (att != null) putJsonArray("att") { att.forEach { d -> addJsonObject { put("id", "$d"); put("n", "$d.pdf") } } } } }
        }
        fun got(base: JsonObject?, l: JsonObject, r: JsonObject) = Sync.merge(base, l, r)["items"]!!.jsonArray.single().jsonObject
        fun JsonObject.ids() = (this["att"] as? JsonArray)?.joinToString("") { it.jsonObject["id"]!!.jsonPrimitive.content }
        for ((what, l, r, want) in listOf(
            listOf("adăugat dincolo", "1", "12", "12"), listOf("adăugat în ambele", "13", "12", "132"), listOf("scos dincolo", "1", "", ""),
            listOf("scos aici", "", "1", ""), listOf("scos aici, adăugat dincolo", "", "12", "2"), listOf("peste limită", "1345", "1267", "1345267"),
        )) got(side("vechi", "1"), side("aici", l), side("dincolo", r)).let { assertEquals(what, want, it.ids()); assertEquals(what, "aici", it["n"]!!.jsonPrimitive.content) }
        assertEquals("primul, adăugat dincolo", "1", got(side("vechi", null), side("aici", null), side("dincolo", "1")).ids())
        assertEquals("fără bază", "12", got(null, side("aici", "1"), side("dincolo", "12")).ids())
        side("aici", null).let { l -> assertEquals("fără documente, exact ca înainte", "${l["items"]!!.jsonArray[0]}", "${got(side("vechi", null), l, side("dincolo", null))}") }
        assertEquals("schimbat doar aici", "", got(side("vechi", "1"), side("aici", ""), side("vechi", "1")).ids()); assertEquals("schimbat doar dincolo", "2", got(side("vechi", "1"), side("vechi", "1"), side("dincolo", "2")).ids())
    }

    // Exemplele ies la încărcare, dar baza și contul le mai pot avea (site-ul publicat, copia de pe disc a unei versiuni vechi).
    @Test fun examplesRemovedDoNotDeleteInCloud() {
        fun item(id: String, more: String = "") = """{"id":"$id","g":"sub","t":"sub","n":"$id","p":10,"c":"m","d":"2026-12-20"$more}"""
        fun raw(vararg l: String) = JsonObject(LtState.fresh() + Json.parseToJsonElement("""{"at":5,"items":[${l.joinToString(",")}]}""").jsonObject)
        fun ids(s: JsonObject?) = s!!["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        val ex = item("e", ""","ex":1"""); val a = item("a"); val c = item("c"); val edited = item("e", ""","note":"al meu"""")
        val base = Sync.Base(3, raw(ex, a)); val local = LtState.migrate(raw(ex, a))
        fun pull(l: JsonObject, vararg r: String) = Sync.pulled(l, base, 4, raw(*r), 9)!!.also {
            assertEquals("nimic de trimis la nesfârșit", it.push, !Sync.same(it.state, it.base.s)); assertEquals("niciun exemplu", ids(it.state).size, Sync.realCount(it.state))
        }

        assertEquals(listOf("a"), ids(local)); assertTrue("scoaterea exemplelor nu e o schimbare de trimis", Sync.same(local, base.s))
        // exemplul pe care celălalt telefon l-a editat (deci a devenit termen adevărat, cu același id) nu se pierde
        assertEquals(listOf("e", "a"), ids(pull(local, edited, a).state))
        val changed = LtState.migrate(raw(ex, a, c))
        pull(changed, edited, a).let { assertEquals(listOf("e", "a", "c"), ids(it.state)); assertTrue(it.push); assertTrue("note" in it.state["items"]!!.jsonArray[0].jsonObject) }
        // și invers: editat aici cu o versiune mai veche, neatins dincolo
        assertEquals(listOf("e", "a"), ids(pull(raw(edited, a), ex, a, item("g", ""","ex":true""")).state))
        // celălalt telefon încă are exemple: nu se întorc, cu sau fără schimbări aici
        assertEquals(listOf("a"), ids(pull(local, ex, a, item("g", ""","ex":1""")).state)); assertFalse(pull(local, ex, a).push)
        assertEquals(listOf("a", "c"), ids(pull(changed, ex, a).state))
        // o ștergere adevărată rămâne ștergere, în ambele sensuri
        assertEquals(listOf("c"), ids(pull(LtState.migrate(raw(ex, c)), ex, a).state)); assertEquals(emptyList<String>(), ids(pull(local, ex).state))
        // un telefon pe site-ul 1.41 a schimbat exemplul fără să-l editeze și îl trimite peste termenul adevărat, deja sincronizat aici: termenul rămâne și pleacă înapoi
        val here = LtState.migrate(raw(edited, a)); val marked = item("e", ""","ex":1,"k":true"""); val old = Sync.merge(base.s, raw(marked, a), Sync.up(here))
        assertEquals("așa îl trimite site-ul", Json.parseToJsonElement(marked), old["items"]!!.jsonArray[0])
        for (mine in listOf(here, LtState.migrate(raw(edited, a, c)))) {
            val got = Sync.pulled(mine, Sync.Base(4, here), 5, old, 9)!!
            assertEquals(ids(mine), ids(got.state)); assertEquals(Json.parseToJsonElement(edited), got.state["items"]!!.jsonArray[0]); assertTrue("pleacă înapoi în cont", got.push); assertFalse(Sync.same(got.state, got.base.s))
            assertEquals("și ajunge pe celălalt telefon", Json.parseToJsonElement(edited), Sync.merge(old, old, Sync.up(got.state))["items"]!!.jsonArray[0])
        }
        // șters aici, exemplul lui nu îl readuce
        assertEquals(listOf("a"), ids(Sync.pulled(LtState.migrate(raw(a)), Sync.Base(4, here), 5, old, 9)!!.state))
        // ce trimitem noi, citit de site-ul publicat (`merge3`): exemplele lui pleacă, termenele lui rămân
        val up = Sync.up(changed)
        assertEquals(listOf("a", "c", "d"), ids(Sync.merge(base.s, raw(ex, a, item("d")), up))); assertEquals(listOf("a", "c", "e"), ids(Sync.merge(base.s, raw(edited, a), up)))
    }
}
