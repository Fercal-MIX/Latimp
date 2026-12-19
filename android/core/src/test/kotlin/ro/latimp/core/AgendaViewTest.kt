package ro.latimp.core

import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaViewTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/view-cases.json")!!.readText()).jsonObject
    private val cases = fx["cases"]!!.jsonArray.map { it.jsonObject }
    private fun objs(e: JsonElement?) = e!!.jsonArray.map { it.jsonObject }
    private fun id(x: JsonObject) = x["id"]!!.jsonPrimitive.content
    private fun ids(a: List<JsonObject>) = a.map(::id)
    private fun today(c: JsonObject) = LocalDate.parse(c["today"]!!.jsonPrimitive.content)
    private fun strs(e: JsonElement?) = e!!.jsonArray.map { it.jsonPrimitive.content }

    @Test fun chipsMatchWebOracle() = cases.forEach { c ->
        val want = c["chips"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int }
        assertEquals(want, AgendaView.chips(objs(c["items"]))) }

    @Test fun filteredMatchesWebOracle() = cases.forEach { c ->
        c["filtered"]!!.jsonObject.forEach { (fil, want) ->
            assertEquals("filtrul $fil, ${c["today"]}", strs(want), ids(AgendaView.filtered(objs(c["items"]), fil, today(c)))) } }

    @Test fun searchMatchesWebOracle() {
        val s = fx["search"]!!.jsonObject; val st = s["state"]!!.jsonObject; val t = LocalDate.parse(s["today"]!!.jsonPrimitive.content)
        val tyn = fx["tyn"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }; val gn = fx["gn"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
        s["queries"]!!.jsonArray.map { it.jsonObject }.forEach { q ->
            val want = q["ids"]!!.let { if (it is JsonNull) null else strs(it) }
            assertEquals("căutarea „${q["q"]!!.jsonPrimitive.content}”", want, AgendaView.search(st, q["q"]!!.jsonPrimitive.content, t, tyn, gn)?.let(::ids)) } }

    @Test fun searchUnderTwoLettersIsNull() {
        val st = buildJsonObject { putJsonArray("items") { addJsonObject { put("id", "a"); put("g", "per"); put("t", "prog"); put("n", "Îi"); put("d", "2026-12-20") } } }
        val t = LocalDate.of(2026, 12, 16)
        listOf("", " ", "a", " î ", "ş").forEach { assertNull(it, AgendaView.search(st, it, t, emptyMap(), emptyMap())) }
        assertEquals(listOf("a"), AgendaView.search(st, "ÎI", t, emptyMap(), emptyMap())?.let(::ids)) }

    @Test fun diaFoldsRomanianLetters() {
        assertEquals("masina taranca sedinta", AgendaView.dia("Mașină ŢĂRÂNCĂ şedinţa"))
        assertEquals("iii", AgendaView.dia("Îîi")) }

    @Test fun monthGridMatchesWebOracle() = cases.forEach { c ->
        val items = objs(c["items"]); val mx = c["maxT"]!!.jsonPrimitive.int
        c["months"]!!.jsonArray.map { it.jsonObject }.forEach { m ->
            for ((key, list) in listOf("days" to items, "daysSub" to AgendaView.filtered(items, "sub", today(c)))) {
                val (off, days) = AgendaView.month(list, today(c), m["cmo"]!!.jsonPrimitive.int, mx)
                val tag = "${c["today"]} cmo ${m["cmo"]} $key"
                assertEquals(tag, m["off"]!!.jsonPrimitive.int, off)
                val want = objs(m[key])
                assertEquals(tag, want.size, days.size)
                want.zip(days).forEach { (w, d) ->
                    val dt = "$tag zi ${w["day"]}"
                    assertEquals(dt, LocalDate.of(m["year"]!!.jsonPrimitive.int, m["month"]!!.jsonPrimitive.int, w["day"]!!.jsonPrimitive.int), d.date)
                    assertEquals(dt, w["t"]!!.jsonPrimitive.boolean, d.today)
                    assertEquals(dt, w["h"]!!.jsonPrimitive.boolean, d.holiday != null)
                    assertEquals(dt, w["count"]!!.jsonPrimitive.int, d.count)
                    assertEquals(dt, w["dot"]!!.let { if (it is JsonNull) null else when (it.jsonPrimitive.content) { "d" -> Agenda.Sev.D; "wa" -> Agenda.Sev.WA; else -> Agenda.Sev.NONE } }, d.dot) } } } }

    @Test fun monthEdgeCases() {
        // februarie bisect care începe marți; iunie 2025 începe duminica (decalaj 6)
        val (off, days) = AgendaView.month(emptyList(), LocalDate.of(2028, 2, 10), 0, 7)
        assertEquals(1, off); assertEquals(29, days.size); assertTrue(days.single { it.today }.date == LocalDate.of(2028, 2, 10))
        assertEquals(6, AgendaView.month(emptyList(), LocalDate.of(2025, 6, 15), 0, 7).first)
        assertEquals(LocalDate.of(2027, 1, 1), AgendaView.month(emptyList(), LocalDate.of(2026, 12, 16), 1, 7).second.first().date) }

    @Test fun holidaysMatchWebOracle() {
        val h = fx["holidays"]!!.jsonObject
        h["merged"]!!.jsonObject.forEach { (y, want) ->
            assertEquals("anul $y", want.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content }, AgendaView.holidays(y.toInt()).map { it.first.toString() to it.second }) }
        // 1 iunie 2026 e și Ziua Copilului, și a doua zi de Rusalii
        assertEquals("Ziua Copilului, A doua zi de Rusalii", AgendaView.holidays(2026).first { it.first == LocalDate.of(2026, 6, 1) }.second) }

    @Test fun upcomingMatchesWebOracle() = cases.forEach { c ->
        val items = objs(c["items"])
        assertEquals(strs(c["upcoming"]), ids(AgendaView.upcoming(items, today(c))))
        assertEquals(listOfNotNull(c["island"]!!.let { if (it is JsonNull) null else it.jsonPrimitive.content }), ids(AgendaView.upcoming(items, today(c), 1))) }

    @Test fun upcomingSkipsExamplesPastAndInvalid() {
        val t = LocalDate.of(2026, 12, 16)
        val a = listOf("p" to "2026-12-15", "e" to "2026-12-16", "z" to "2026-02-30", "ok" to "2026-12-17").map { (i, d) -> buildJsonObject { put("id", i); put("d", d); if (i == "e") put("ex", 1) } }
        assertEquals(listOf("ok"), ids(AgendaView.upcoming(a, t))) }

    @Test fun urgentMatchesWebOracle() = objs(fx["urgentCases"]).forEach { c ->
        val st = c["state"]!!.jsonObject; val t = LocalDate.parse(c["today"]!!.jsonPrimitive.content); val maxT = Agenda.maxT(st)
        assertEquals(strs(c["urg"]), ids(AgendaView.urgent(st, t, maxT, Instant.parse(c["now"]!!.jsonPrimitive.content))))
        assertEquals(c["badge"]!!.jsonPrimitive.int, AgendaView.urgentCount(st, t, maxT)) }

    @Test fun snoozedReadsFullAndDateOnlyStamps() {
        val now = Instant.parse("2026-12-16T12:00:00Z")
        fun snz(v: String) = buildJsonObject { put("snz", v) }
        assertTrue(AgendaView.snoozed(snz("2026-12-16T12:00:00.001Z"), now)); assertFalse(AgendaView.snoozed(snz("2026-12-16T12:00:00.000Z"), now))
        assertTrue(AgendaView.snoozed(snz("2026-12-17"), now)); assertFalse(AgendaView.snoozed(snz("2026-12-16"), now))
        assertFalse(AgendaView.snoozed(snz(""), now)); assertFalse(AgendaView.snoozed(snz("mâine"), now)); assertFalse(AgendaView.snoozed(buildJsonObject {}, now)) }
}
