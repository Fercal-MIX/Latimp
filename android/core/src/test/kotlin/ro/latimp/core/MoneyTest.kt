package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/money-cases.json")!!.readText()).jsonObject
    private val names = fx["tyn"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
    private val cases = fx["cases"]!!.jsonArray.map { it.jsonObject }
    private val eps = 1e-9
    private fun items(c: JsonObject) = c["state"]!!.jsonObject["items"]!!.jsonArray.map { it.jsonObject }
    private fun today(c: JsonObject) = LocalDate.parse(c["today"]!!.jsonPrimitive.content)
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun dbl(e: JsonElement?) = e!!.jsonPrimitive.double
    private fun tag(c: JsonObject, i: Int) = "${c["today"]} #$i"

    @Test fun catOfMatchesWebOracle() = cases.forEachIndexed { i, c ->
        val want = c["catOf"]!!.jsonArray.map { str(it.jsonArray[0]) to str(it.jsonArray[1]) }
        assertEquals(tag(c, i), want, items(c).map { str(it["id"]) to Money.catOf(it) }) }

    @Test fun moneyMatchesWebOracle() = cases.forEachIndexed { i, c ->
        val its = items(c); val t = tag(c, i)
        c["mo"]!!.jsonArray.zip(its).forEach { (w, x) -> assertEquals("$t abMo ${str(w.jsonArray[0])}", dbl(w.jsonArray[1]), Money.monthly(x), eps) }
        val want = c["cats"]!!.jsonArray.map { it.jsonObject }; val got = Money.cats(its, names)
        assertEquals("$t categorii", want.map { str(it["k"]) }, got.map { it.k })
        want.zip(got).forEach { (w, g) ->
            assertEquals("$t ${g.k} total", dbl(w["v"]), g.v, eps)
            val wp = w["pays"]!!.jsonArray.map { it.jsonObject }
            assertEquals("$t ${g.k} plăți", wp.map { str(it["id"]) }, g.pays.map { it.id })
            wp.zip(g.pays).forEach { (a, b) ->
                assertEquals("$t ${b.id}", str(a["name"]), b.name); assertEquals(dbl(a["v"]), b.v, eps)
                assertEquals(a["y"]!!.jsonPrimitive.boolean, b.yearly); assertEquals(str(a["d"]), b.d) } }
        val s = c["sum"]!!.jsonObject; val m = Money.sum(its)
        assertEquals("$t sum.sub", dbl(s["sub"]), m.sub, eps); assertEquals(dbl(s["fac"]), m.fac, eps)
        assertEquals(dbl(s["est"]), m.est, eps); assertEquals(dbl(s["t"]), m.t, eps)
        assertTrue("$t fără NaN", got.all { it.v.isFinite() } && m.t.isFinite()) }

    // Diferență voită: site-ul ar face două grupuri „Estimări”.
    @Test fun chosenEstimatesJoinTheRarePayments() {
        val its = Json.parseToJsonElement("""[{"id":"s1","g":"sub","n":"Donație","p":30,"c":"m","cat":"est","d":"2027-01-05"},{"id":"r1","g":"auto","t":"rca","n":"Logan","p":1200,"rep":12,"d":"2027-02-01"},{"id":"n1","g":"sub","n":"Netflix","p":60,"c":"m","d":"2027-01-09"}]""").jsonArray.map { it.jsonObject }
        val c = Money.cats(its, names); assertEquals(listOf("est" to 130.0, "str" to 60.0), c.map { it.k to it.v }); assertEquals(listOf("r1", "s1"), c[0].pays.map { it.id })
        assertEquals(listOf("est" to 30.0), Money.cats(its.take(1), names).map { it.k to it.v }); assertEquals(listOf("est" to 100.0), Money.cats(its.subList(1, 2), names).map { it.k to it.v })
    }

    @Test fun totalMatchesWebOracle() = cases.forEachIndexed { i, c ->
        val got = Money.total(items(c), today(c)); val t = tag(c, i)
        val w = c["total"] ?: return@forEachIndexed assertTrue("$t fără NaN", got!!.total.isFinite()) // site-ul ar scrie NaN: nu e în oracol, dar la noi totalul rămâne finit
        if (w is JsonNull) return@forEachIndexed assertNull(t, got)
        w as JsonObject; got!!
        assertEquals("$t abonamente", dbl(w["subs"]), got.subs, eps); assertEquals("$t total", dbl(w["total"]), got.total, eps)
        assertEquals("$t facturi", w["bills"]!!.jsonArray.map { str(it.jsonArray[0]) }, got.bills.map { it.first })
        w["bills"]!!.jsonArray.zip(got.bills).forEach { (a, b) -> assertEquals(dbl(a.jsonArray[1]), b.second, eps) }
        assertEquals("$t prețuri schimbate", w["changes"]!!.jsonArray.map { str(it.jsonArray[0]) }, got.changes.map { str(it.first["id"]) })
        w["changes"]!!.jsonArray.zip(got.changes).forEach { (a, b) -> assertEquals(dbl(a.jsonArray[1]), b.second, eps); assertEquals(dbl(a.jsonArray[2]), b.third, eps) } }

    @Test fun forecastMatchesWebOracle() = cases.forEachIndexed { i, c ->
        val f = c["forecast"]!!.jsonObject; val (months, tot, avg) = Money.forecast(items(c), today(c)); val t = tag(c, i)
        assertEquals("$t total", dbl(f["tot"]), tot, eps); assertEquals("$t medie", dbl(f["avg"]), avg, eps)
        val want = f["months"]!!.jsonArray.map { it.jsonObject }; assertEquals(12, months.size)
        want.zip(months).forEach { (w, m) ->
            assertEquals("$t luna", LocalDate.parse(str(w["d"])), m.d); assertEquals("$t ${m.d}", dbl(w["v"]), m.v, eps)
            assertEquals("$t ${m.d} grea", w["hv"]!!.jsonPrimitive.boolean, Money.heavy(m.v, avg))
            assertEquals("$t ${m.d} plăți", w["items"]!!.jsonArray.map { str(it.jsonArray[0]) }, m.items.map { str(it.first["id"]) })
            w["items"]!!.jsonArray.zip(m.items).forEach { (a, b) -> assertEquals(dbl(a.jsonArray[1]), b.second, eps) } } }

    @Test fun budgetSetNormalizesLikeSite() = fx["bud"]!!.jsonArray.map { it.jsonObject }.forEach { c ->
        val bud = (c["bud"] as? JsonObject)
        assertEquals("${c["bud"]} ${c["key"]} „${c["raw"]!!.jsonPrimitive.content}”", c["out"], Money.budSet(bud, str(c["key"]), str(c["raw"]))) }

    @Test fun packMatchesWebOracle() = fx["pack"]!!.jsonArray.map { it.jsonObject }.forEach { c ->
        val got = Money.pack(c["radii"]!!.jsonArray.map { dbl(it) }, dbl(c["cx"]), dbl(c["cy"]), dbl(c["lim"])); val want = c["out"]!!.jsonArray.map { it.jsonObject }
        assertEquals("${c["radii"]}", want.size, got.size)
        want.zip(got).forEach { (w, b) -> assertEquals(dbl(w["x"]), b.x, 1e-6); assertEquals(dbl(w["y"]), b.y, 1e-6); assertEquals(dbl(w["r"]), b.r, 1e-6) } }

    @Test fun packSingleBubbleFits() {
        for (r in listOf(1.0, 50.0, 119.9, 120.0, 400.0)) {
            val b = Money.pack(listOf(r), 150.0, 150.0, 120.0).single()
            assertTrue("r=$r", b.r <= 120.0 + 1e-9 && b.r.isFinite() && b.x.isFinite() && b.y.isFinite())
            assertEquals(150.0, b.x, 1e-9); assertEquals(150.0, b.y, 1e-9) }
        assertTrue(Money.pack(emptyList(), 150.0, 150.0, 120.0).isEmpty())
    }
}
