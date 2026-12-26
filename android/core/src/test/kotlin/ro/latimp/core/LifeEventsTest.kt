package ro.latimp.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `life-cases.json` vine din `lifeOpen` și `lifeAdd` (q9w). */
class LifeEventsTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/life-cases.json")!!.readText()).jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun cases(k: String) = fx[k]!!.jsonArray.map { it.jsonObject }
    private fun state(c: JsonObject) = fx["states"]!!.jsonObject[str(c["state"])]!!.jsonObject
    private fun kind(c: JsonObject) = LifeEvents.Kind.valueOf(str(c["kind"]))
    private fun name(c: JsonObject) = "${c["state"]} ${c["kind"]} ${c["today"] ?: c["now"]} ${c["base"]}"
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun ids(): () -> String { var n = 0; return { "u${++n}" } }
    private fun items(s: JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject }

    @Test fun lifeRowsMatchWebOracle() {
        var early = 0
        for (c in cases("rows")) {
            val today = LocalDate.parse(str(c["today"])); val base = LocalDate.parse(str(c["base"]))
            if (c["asked"] is JsonNull) assertEquals(name(c), base, LifeEvents.defaultDate(kind(c), today))
            val want = c["rows"]!!.jsonArray.map { r -> r.jsonArray.let { LifeEvents.Row(it[0].jsonPrimitive.int, str(it[1]), str(it[2]), str(it[3]), LocalDate.parse(str(it[4])), it[5].jsonPrimitive.int, it[6].jsonPrimitive.boolean) } }
            val got = LifeEvents.rows(state(c), kind(c), base, today)
            assertEquals(name(c), want.map { if (it.t == "imp") it.copy(date = taxDay(base, today)) else it }, got)
            // ce scrie site-ul azi, ca diferența să se vadă dacă regula lui se repară
            want.filter { it.t == "imp" }.forEach { assertEquals(name(c), maxOf(base.minusDays(1), today), it.date) }
            // Diferență voită: site-ul adună 24 de ore, deci peste schimbarea orei data iese cu o zi mai devreme; noi numărăm zile.
            c["ro"]!!.jsonArray.zip(want).forEach { (ro, w) -> if (str(ro) != "${w.date}") { early++; assertEquals(name(c), w.date.minusDays(1), LocalDate.parse(str(ro))) } }
        }
        assertTrue("cazurile cu schimbarea orei lipsesc din oracol", early > 50)
        assertEquals(LifeEvents.Kind.entries.map { it.name }.toSet(), cases("rows").map { str(it["kind"]) }.toSet())
    }

    /**
     * Diferență voită: impozitul cade pe 31 martie, anul de după eveniment. Asta vrea și codul din `lifeOpen`, dar el compară numele cu „imp”, nu tipul,
     * deci pe site regula nu se aplică și impozitul cade în ziua dinaintea evenimentului sau azi.
     */
    private fun taxDay(base: LocalDate, today: LocalDate) = maxOf(LocalDate.of(base.year + 1, 3, 31), today)

    @Test fun lifeAddMatchesWebOracle() = cases("adds").forEach { c ->
        val now = LocalDateTime.parse(str(c["now"])); val off = c["off"]!!.jsonArray.map { it.jsonPrimitive.int }
        val rows = LifeEvents.rows(state(c), kind(c), LocalDate.parse(str(c["base"])), now.toLocalDate()).filter { !it.dup && it.i !in off }
        val web = c["out"]!!.jsonObject
        val want = web["items"]!!.jsonArray.map { e -> if ((e.jsonObject["id"] as? JsonPrimitive)?.content?.startsWith("u") == true && e.jsonObject["t"] == JsonPrimitive("imp")) JsonObject(e.jsonObject + ("d" to JsonPrimitive("${taxDay(LocalDate.parse(str(c["base"])), now.toLocalDate())}"))) else e }
        assertEquals(name(c), JsonObject(web + ("items" to JsonArray(want))), LifeEvents.add(state(c), kind(c), rows, now, ids()))
    }

    // A doua atingere vine cu aceleași rânduri; foaia redeschisă, cu rânduri noi. „Impozit mașină” n-are mașină pe el, iar site-ul îl dublează; noi nu.
    @Test fun lifeAddTwiceAddsNothing() {
        val now = LocalDateTime.of(2026, 12, 16, 10, 0); val today = now.toLocalDate()
        for (cars in listOf("[]", """[{"id":"k1","n":"Dacia"}]""", """[null,{"n":"fără id"}]""")) for (kind in LifeEvents.Kind.entries) {
            val id = ids(); val s0 = obj("""{"cars":$cars,"items":[{"id":"real","g":"per","t":"zi","n":"Ana","d":"2027-01-10","zz":1}]}""")
            val rows = LifeEvents.rows(s0, kind, today, today)
            assertTrue("$kind", rows.none { it.dup })
            val once = LifeEvents.add(s0, kind, rows, now, id)
            assertEquals("$kind $cars", 1 + rows.size, items(once).size)
            assertEquals(items(s0)[0], items(once)[0])
            assertEquals("$kind: aceleași rânduri", once, LifeEvents.add(once, kind, rows, now, id))
            val again = LifeEvents.rows(once, kind, today.plusDays(40), today)
            assertTrue("$kind: $again", again.all { it.dup })
            assertEquals("$kind: rânduri noi", once, LifeEvents.add(once, kind, again, now, id))
        }
        // doar restul planului, la mașina făcută prima dată
        val id = ids(); val none = obj("""{"cars":[],"items":[]}"""); val rows = LifeEvents.rows(none, LifeEvents.Kind.car, today, today)
        val all = LifeEvents.add(LifeEvents.add(none, LifeEvents.Kind.car, rows.take(1), now, id), LifeEvents.Kind.car, rows, now, id)
        assertEquals(1, all["cars"]!!.jsonArray.size); assertEquals(rows.map { it.t }, items(all).map { str(it["t"]) })
        assertEquals(setOf(str(all["cars"]!!.jsonArray[0].jsonObject["id"])), items(all).filter { str(it["g"]) == "auto" }.map { str(it["car"]) }.toSet())
    }

    // Aplicația în engleză scrie numele traduse; un pas adăugat în română (sau de pe site) și unul adăugat în engleză se recunosc amândouă.
    @Test fun translatedNamesAreNotDoubled() {
        val now = LocalDateTime.of(2026, 12, 16, 10, 0); val today = now.toLocalDate(); val en = { t: String, n: String -> "en " + n.ifEmpty { t } }
        for (kind in LifeEvents.Kind.entries) {
            val id = ids(); val s0 = obj("""{"cars":[{"id":"k1","n":"Dacia"}],"items":[]}"""); val rows = LifeEvents.rows(s0, kind, today, today, en)
            assertTrue("$kind", rows.all { it.name.startsWith("en ") && (it.g == "auto") == it.name.endsWith(" · Dacia") })
            val once = LifeEvents.add(s0, kind, rows, now, id); assertEquals(rows.filter { it.g != "auto" }.map { it.name }, items(once).filter { str(it["g"]) != "auto" }.map { str(it["n"]) })
            assertTrue("$kind", LifeEvents.rows(once, kind, today, today, en).all { it.dup }); assertEquals("$kind", once, LifeEvents.add(once, kind, rows, now, id))
            assertTrue("$kind: adăugate în română", LifeEvents.rows(LifeEvents.add(s0, kind, LifeEvents.rows(s0, kind, today, today), now, id), kind, today, today, en).all { it.dup })
        }
    }

    @Test fun carTaxIsDueOnTheLastDayOfMarchAfterTheEvent() {
        fun tax(base: String, today: String) = LifeEvents.rows(obj("""{"items":[]}"""), LifeEvents.Kind.car, LocalDate.parse(base), LocalDate.parse(today)).single { it.t == "imp" }.let { "${it.date}" to it.rep }
        assertEquals("2027-03-31" to 12, tax("2026-12-31", "2026-12-16")); assertEquals("2028-03-31" to 12, tax("2027-01-01", "2026-12-16")); assertEquals("2029-03-31" to 12, tax("2028-02-29", "2026-12-16"))
        assertEquals("o mașină luată demult: azi", "2026-12-16" to 12, tax("2024-05-05", "2026-12-16"))
    }

    @Test fun weddingInLessThanHalfAYearKeepsThePastDate() {
        val today = LocalDate.of(2026, 12, 16)
        fun dates(kind: LifeEvents.Kind, base: LocalDate) = LifeEvents.rows(obj("""{"items":[]}"""), kind, base, today).map { "${it.date}" }
        assertEquals(listOf("2026-09-02", "2026-12-01", "2027-01-30", "2027-03-31"), dates(LifeEvents.Kind.wed, LocalDate.of(2027, 3, 1)))
        assertEquals("un eveniment trecut pornește de azi", listOf("2026-12-16", "2026-12-16", "2026-12-30"), dates(LifeEvents.Kind.job, LocalDate.of(2026, 10, 1)))
    }

    @Test fun wrongTypesDoNotThrow() {
        val now = LocalDateTime.of(2026, 12, 16, 10, 0)
        for (bad in listOf("null", "5", "\"x\"", "{}", "[null,5,\"x\",[1],{\"id\":{},\"g\":[],\"t\":{},\"n\":[],\"car\":{}}]")) for (kind in LifeEvents.Kind.entries) {
            val s = obj("""{"items":$bad,"cars":$bad,"hab":$bad}"""); val rows = LifeEvents.rows(s, kind, now.toLocalDate(), now.toLocalDate())
            val out = LifeEvents.add(s, kind, rows, now, ids())
            assertEquals("$bad $kind", rows.size, out["items"]!!.jsonArray.count { (((it as? JsonObject)?.get("id") as? JsonPrimitive)?.content ?: "").startsWith("u") })
        }
    }
}
