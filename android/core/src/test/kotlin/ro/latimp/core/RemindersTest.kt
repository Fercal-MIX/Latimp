package ro.latimp.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `reminder-cases.json` vine din codul real al site-ului; ce facem altfel, voit, e scris aici cu ambele valori. */
class RemindersTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/reminder-cases.json")!!.readText()).jsonObject
    private val names = fx["tyn"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
    private val bucharest = ZoneId.of("Europe/Bucharest")
    private fun cases(k: String) = fx[k]!!.jsonArray.map { it.jsonObject }
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun zone(c: JsonObject) = ZoneId.of(str(c["zone"]))
    private fun now(c: JsonObject) = Instant.parse(str(c["now"]))
    private fun rl(c: JsonObject) = Config.rl(c["rules"] as? JsonObject)
    private fun state(c: JsonObject) = LtState.migrate(c["state"]!!.jsonObject)
    private fun line(at: String, title: String, body: String, tag: String) = "$at|$title|$body|$tag"
    private fun lines(l: List<Reminders.Reminder>) = l.map { line(it.at.toString().let { s -> if ('.' in s) s else s.replace("Z", ".000Z") }, it.title, it.body, it.tag) }

    private val prepRo = "E momentul să te pregătești: vezi în LaTimp ce îți trebuie."
    private val prepEn = "Time to get ready: see what you need in LaTimp."

    /**
     * Diferențele voite: numele cazului → (ce dă doar site-ul, ce dăm doar noi). Site-ul adună DAY milisecunde, deci la schimbarea orei
     * greșește cu o oră sfârșitul pauzei, cu o zi pregătirea reînnoirii și ia în săptămână și lunea următoare; noi numărăm zile calendaristice.
     */
    private val differs: Map<String, Pair<List<String>, List<String>>> = buildMap {
        for (k in listOf("implicit", "rezumat săptămânal")) for ((lang, b) in listOf("ro" to prepRo, "en" to prepEn)) put("$k, $lang, America/New_York",
            listOf("2027-01-09T14:00:00.000Z|Pașaport|$b|lt-rn-1799503200000~do00002~r") to listOf("2027-01-10T14:00:00.000Z|Pașaport|$b|lt-rn-1799589600000~do00002~r"))
        put("ora schimbată 2027-03-22T01:00:00 09:00 Europe/Bucharest",
            listOf("2027-03-22T07:00:00.000Z|Săptămâna ta|2 termene săptămâna asta: Dentist, Curent · Enel.|lt-wk-1805698800000") to listOf("2027-03-22T07:00:00.000Z|Săptămâna ta|Un termen săptămâna asta: Dentist.|lt-wk-1805698800000"))
        put("DST pauză primăvara 00:30", emptyList<String>() to listOf("2027-03-28T21:30:00.000Z|Curent · Enel|Termenul e în 7 zile, pe 5 apr.|lt-1806269400000~abc1234~p"))
        put("DST pauză toamna 23:30", listOf("2027-10-31T21:30:00.000Z|Curent · Enel|Termenul e în 7 zile, pe 7 nov.|lt-1825018200000~abc1234~p") to emptyList())
        put("DST pregătire RCA", listOf("2027-03-19T07:00:00.000Z|RCA · Dacia|$prepRo|lt-rn-1805439600000~abc1234~r") to listOf("2027-03-20T07:00:00.000Z|RCA · Dacia|$prepRo|lt-rn-1805526000000~abc1234~r"))
        put("DST pregătire RCA adăugat în ajun", emptyList<String>() to listOf("2027-03-20T07:00:00.000Z|RCA · Dacia|$prepRo|lt-rn-1805526000000~abc1234~r"))
        put("DST săptămâna cu luni 29 martie", listOf("2027-03-22T07:00:00.000Z|Săptămâna ta|Un termen săptămâna asta: Curent · Enel.|lt-wk-1805698800000") to emptyList())
    }

    @Test fun planMatchesWebOracle() {
        val used = mutableSetOf<String>()
        cases("plan").forEach { c ->
            val name = str(c["name"])
            val web = c["plan"]!!.jsonArray.map { r -> r.jsonArray.let { line(str(it[0]), str(it[1]), str(it[2]), str(it[3])) } }
            val got = lines(Reminders.plan(state(c), now(c), zone(c), rl(c), names)).map { it.replace(" de zile", " zile") } // `dueText` scrie „20 de zile”
            val d = differs[name]
            if (d == null) assertEquals(name, web, got) else {
                used += name
                assertEquals("$name: doar pe site", d.first, web - got.toSet())
                assertEquals("$name: doar la noi", d.second, got - web.toSet())
                assertEquals("$name: restul, în aceeași ordine", web - d.first.toSet(), got - d.second.toSet())
            }
        }
        assertEquals("fiecare diferență voită are cazul ei", differs.keys, used)
    }

    /** Toate tipurile cu ghid, fiecare termen din jurul ambelor schimbări: site-ul e cu o zi mai devreme exact când schimbarea de pe 28 martie cade între pregătire și termen. */
    @Test fun preparationDayMatchesWebExceptAcrossSpringChange() {
        val change = LocalDate.of(2027, 3, 28)
        assertEquals(Config.guideTypes, fx["leads"]!!.jsonObject.keys)
        fx["leads"]!!.jsonObject.forEach { (t, v) ->
            val lead = v.jsonObject["lead"]!!.jsonPrimitive.int
            assertEquals(t, lead, Config.guide(t)!!.lead)
            var early = 0
            v.jsonObject["days"]!!.jsonArray.forEach { p ->
                val due = LocalDate.parse(str(p.jsonArray[0])); val web = LocalDate.parse(str(p.jsonArray[1])); val day = due.minusDays(lead.toLong())
                val st = LtState.migrate(Json.parseToJsonElement("""{"nt":{"d":0,"smart":false,"mr":false},"items":[{"id":"abc1234","g":"doc","t":"$t","n":"","d":"$due"}]}""").jsonObject)
                val got = Reminders.plan(st, day.minusDays(5).atTime(10, 0).atZone(bucharest).toInstant(), bucharest, Config.rl(null), names).single { it.tag.startsWith("lt-rn-") }
                assertEquals("$t $due", day.atTime(9, 0).atZone(bucharest).toInstant(), got.at)
                val crosses = day <= change && change < due
                assertEquals("$t $due pe site", if (crosses) day.minusDays(1) else day, web)
                if (crosses) early++
            }
            assertEquals("$t: termenele mutate cu o zi", lead, early)
        }
    }

    @Test fun planWithoutNtUsesDefaults() {
        val c = cases("plan").first { str(it["name"]) == "nt lipsă" }; val st = state(c)
        assertEquals(Reminders.plan(st, now(c), zone(c), rl(c), names), Reminders.plan(JsonObject(st - "nt"), now(c), zone(c), rl(c), names))
    }

    private val lateState = LtState.migrate(Json.parseToJsonElement("""{"nt":{"mr":false},"items":[{"id":"aaa1111","g":"fac","t":"cur","n":"Enel","d":"2027-01-20"},{"id":"bbb2222","g":"per","t":"prog","n":"Dentist","d":"2027-01-21"}]}""").jsonObject)
    private fun latePlan(now: String, shown: (Reminders.Item) -> Boolean = { false }) =
        Reminders.plan(lateState, LocalDate.parse(now).atTime(10, 0).atZone(bucharest).toInstant(), bucharest, Config.rl(null), names, shown)

    @Test fun lateMarksOnlyTheItemAddedTooClose() {
        val enel = Reminders.Item("aaa1111", "2027-01-20", late = true); val dentist = Reminders.Item("bbb2222", "2027-01-21")
        assertTrue("înainte de primul memento nimic nu e târziu", latePlan("2027-01-10").none { r -> r.late || r.items.any { it.late } })
        val both = latePlan("2027-01-13").single() // Enel a avut memento pe 13; pe 14 vine din nou, împreună cu Dentist, la timp
        assertEquals("Termenul e în 6 zile, pe 20 ian. Și încă 1 termen.", both.body)
        assertEquals(listOf(enel, dentist), both.items); assertFalse("are și un termen la timp", both.late)
        assertTrue(latePlan("2027-01-14").single().late)
    }

    @Test fun shownLateItemIsSkippedAndTheOthersStay() {
        val enelShown = { i: Reminders.Item -> i.id == "aaa1111" && i.due == "2027-01-20" }
        val r = latePlan("2027-01-13", enelShown).single()
        assertEquals("textul e despre termenul rămas", "Dentist", r.title)
        assertEquals("Termenul e în 7 zile, pe 21 ian.", r.body)
        assertEquals("bbb2222", Reminders.itemId(r.tag)); assertFalse(r.late)
        assertEquals("un memento la timp nu se sare niciodată", latePlan("2027-01-10"), latePlan("2027-01-10", enelShown))
        assertTrue(latePlan("2027-01-14") { true }.isEmpty())
    }

    // Implicit ca pe site (oracolul); cu `quiet`, un termen amânat tace până la clipa aleasă, iar restul grupului rămâne corect.
    @Test fun quietSilencesSnoozedItemsUntilTheirTime() {
        fun st(snz: String) = LtState.migrate(Json.parseToJsonElement("""{"nt":{"d":7,"rep":true,"n":2,"i":5,"mr":false,"wk":true},"items":[
            {"id":"aaa1111","g":"auto","t":"rca","n":"Dacia","d":"2027-02-15"$snz},{"id":"bbb2222","g":"per","t":"prog","n":"Dentist","d":"2027-02-15"}]}""").jsonObject)
        fun plan(s: JsonObject, quiet: Boolean) = Reminders.plan(s, LocalDate.of(2027, 1, 10).atTime(10, 0).atZone(bucharest).toInstant(), bucharest, Config.rl(null), names, quiet = quiet)
        fun day(r: Reminders.Reminder) = r.at.atZone(bucharest).toLocalDate().toString()
        val awake = st(""); val asleep = st(""","snz":"2027-02-09T10:00:00.000Z"""")
        assertEquals("fără amânare nu schimbă nimic", plan(awake, false), plan(awake, true))
        val site = plan(asleep, false); val ours = plan(asleep, true)
        assertEquals("pe site pregătirea și grupul de pe 8 sună", plan(awake, false), site.filterNot { it.tag.startsWith("lt-sz-") })
        val prep = site.single { it.tag.startsWith("lt-rn-") }
        assertTrue("pregătirea e înainte de clipa aleasă", day(prep) < "2027-02-09"); assertFalse(prep in ours)
        val first = ours.single { day(it) == "2027-02-08" && it.items.isNotEmpty() }
        assertEquals("Dentist", first.title); assertEquals("Termenul e în 7 zile, pe 15 feb.", first.body); assertEquals(listOf("bbb2222"), first.items.map { it.id })
        assertEquals("rezumatul săptămânii numără tot", site.filter { it.tag.startsWith("lt-wk-") }, ours.filter { it.tag.startsWith("lt-wk-") })
        assertEquals("2027-02-09", day(ours.single { it.tag.startsWith("lt-sz-") }))
        assertEquals("după clipa aleasă, din nou împreună", site.single { day(it) == "2027-02-13" }, ours.single { day(it) == "2027-02-13" })
    }

    // Adăugat prea aproape și amânat: memento-ul de la următoarea oră tace și el.
    @Test fun quietSilencesTheLateReminderToo() {
        val st = LtState.migrate(Json.parseToJsonElement("""{"nt":{"mr":false},"items":[{"id":"bbb2222","g":"per","t":"prog","n":"Dentist","d":"2027-01-21","snz":"2027-01-18T10:00:00.000Z"}]}""").jsonObject)
        fun tags(quiet: Boolean) = Reminders.plan(st, LocalDate.of(2027, 1, 15).atTime(10, 0).atZone(bucharest).toInstant(), bucharest, Config.rl(null), names, quiet = quiet).map { it.tag.startsWith("lt-sz-") }
        assertEquals(listOf(false, true), tags(false)); assertEquals(listOf(true), tags(true))
    }

    // 1.42: „cu 30 de zile înainte” nu se promite când mai sunt 24. `null` = nu mai vine niciunul.
    @Test fun firstReminderMatchesWebOracle() {
        cases("first").forEach { c ->
            assertEquals("${c["now"]} ${c["zone"]} ${c["nt"]} ${c["item"]}", c["out"]!!.jsonPrimitive.intOrNull, Reminders.firstRem(JsonObject(mapOf("nt" to c["nt"]!!)), c["item"]!!.jsonObject, now(c), zone(c), Config.rl(null)))
        }
        // o dată imposibilă nu e o dată (site-ul ar citi 2 martie, dar nici acolo nu ajunge vreuna aici)
        for (d in listOf("\"2027-02-30\"", "5", "null", "{}")) assertNull(Reminders.firstRem(LtState.fresh(), Json.parseToJsonElement("""{"t":"rca","d":$d}""").jsonObject, Instant.EPOCH, bucharest, Config.rl(null)))
    }

    // Un memento ratat se arată cu zilele rămase în ziua aceea; „Expired on” e traducerea din i18n-en.js.
    @Test fun dueTextSaysDeFromTwenty() {
        for ((n, s) in mapOf(2 to "2 zile", 19 to "19 zile", 20 to "20 de zile", 100 to "100 de zile", 101 to "101 zile", 119 to "119 zile", 365 to "365 de zile"))
            assertEquals("Termenul e în $s, pe 20 mar.", Reminders.dueText(n, LocalDate.of(2027, 3, 20), 0, en = false))
        // istoricul, citit și de site, rămâne în forma site-ului
        val st = LtState.migrate(Json.parseToJsonElement("""{"onb":true,"nl":1,"nt":{"d":30,"h":"09:00"},"items":[{"id":"a","g":"fac","t":"cur","n":"Enel","d":"2027-02-20"}]}""").jsonObject)
        assertEquals("Termenul e în 30 zile, pe 20 feb.", Reminders.banner(st, Instant.parse("2027-01-21T10:00:00Z"), bucharest, Config.rl(null), names).second!!.body)
    }
    @Test fun dueTextAfterTheDueDate() {
        val d = LocalDate.of(2027, 3, 20)
        assertEquals("A expirat pe 20 mar.", Reminders.dueText(-1, d, 0, en = false))
        assertEquals("Expired on 20 Mar. And 1 more.", Reminders.dueText(-1, d, 1, en = true))
    }

    @Test fun itemIdReadsTheTagLikeTheSite() {
        assertEquals("abc1234", Reminders.itemId("lt-1806269400000~abc1234~p")); assertEquals("abc1234", Reminders.itemId("lt-sz-1806269400000~abc1234"))
        listOf("", "lt-wk-1806269400000", "lt-tr-abc1234-2", "lt-1~ab").forEach { assertNull(it, Reminders.itemId(it)) }
    }

    @Test fun daysMatchWebOracle() = cases("days").forEach { c ->
        val (l, cut) = Reminders.days(JsonObject(mapOf("nt" to c["nt"]!!)), c["item"] as? JsonObject, Config.rl(null))
        assertEquals("$c", c["out"]!!.jsonArray[0].jsonArray.map { it.jsonPrimitive.int }, l)
        assertEquals("$c", c["out"]!!.jsonArray[1].jsonPrimitive.boolean, cut)
    }

    @Test fun atMatchesWebOracleAcrossClockChanges() = cases("at").forEach { c ->
        val st = JsonObject(mapOf("nt" to JsonObject(mapOf("h" to c["h"]!!))))
        assertEquals("$c", Instant.parse(str(c["out"])), Reminders.at(st, LocalDate.parse(str(c["due"])), c["k"]!!.jsonPrimitive.int, zone(c)))
    }

    @Test fun setMatchesWebOracle() = cases("set").forEach { c ->
        assertEquals("$c", c["out"] as? JsonObject, Reminders.set(c["nt"]!!.jsonObject, str(c["k"]), str(c["v"])))
    }

    @Test fun pauseMatchesWebOracle() = cases("pause").forEach { c ->
        val st = JsonObject(mapOf("np" to c["np"]!!, "zz" to JsonPrimitive(1))); val today = LocalDate.parse(str(c["today"]))
        assertEquals("$c", c["paused"]!!.jsonPrimitive.boolean, Reminders.paused(st, today))
        c["set"]!!.jsonArray.map { it.jsonArray }.forEach { (u, w) ->
            val got = Reminders.pause(st, u.jsonPrimitive.contentOrNull?.let(LocalDate::parse), today)
            assertEquals("${c["today"]} $u", if (w is JsonNull) null else JsonObject(st + ("np" to w)), got)
        }
    }

    /** Bannerul sare peste termenele „fără memento” (diferență voită; site-ul le arată și le numără): numărul cazului → (banner pe site, banner la noi). */
    private val bannerDiffers: Map<Int, Pair<Reminders.Banner, Reminders.Banner?>> = buildMap {
        fun b(title: String, body: String) = Reminders.Banner(title, body)
        for (i in listOf(0, 5, 7, 8, 12)) put(i, b("Curent · Trecut", "A expirat pe 14 dec. Și încă 5 termene.") to b("Curent · Trecut", "A expirat pe 14 dec. Și încă 4 termene."))
        put(1, b("Curent · Trecut", "A expirat pe 14 Dec. Și încă 5 termene.") to b("Curent · Trecut", "A expirat pe 14 Dec. Și încă 4 termene."))
        put(13, b("Pe zi", "Termenul e în 6 zile, pe 22 dec. Și încă 3 termene.") to b("Pe zi", "Termenul e în 6 zile, pe 22 dec. Și încă 2 termene."))
        put(19, b("Curent · Mut", "Termenul e în 7 zile, pe 23 dec.") to null)
        put(20, b("Curent · Mut", "Termenul e în 6 zile, pe 22 dec. Și încă 1 termen.") to b("Curent · Enel", "Termenul e în 7 zile, pe 23 dec."))
    }

    @Test fun bannerMatchesWebOracle() {
        val used = mutableSetOf<Int>()
        cases("banner").forEachIndexed { i, c ->
            val st = state(c); val w = c["out"]!!.jsonObject
            val web = (w["ban"] as? JsonArray)?.let { Reminders.Banner(str(it[0]), str(it[1])) }
            var want = web; var history = if (web == null) st["nh"]!! else w["nh"]!!
            bannerDiffers[i]?.let { (site, ours) ->
                used += i; assertEquals("#$i pe site", site, web); want = ours
                // istoricul: intrarea noastră în locul celei a site-ului, sau niciuna
                val first = history.jsonArray[0].jsonObject
                history = if (ours == null) st["nh"]!! else JsonArray(listOf(JsonObject(first + mapOf("t" to JsonPrimitive(ours.title), "b" to JsonPrimitive(ours.body)))) + history.jsonArray.drop(1))
            }
            val (next, got) = Reminders.banner(st, now(c), bucharest, rl(c), names)
            assertEquals("#$i banner", want, got)
            assertEquals("#$i starea", JsonObject(st + mapOf("nl" to w["nl"]!!, "nh" to history)), next)
        }
        assertEquals("fiecare diferență voită are cazul ei", bannerDiffers.keys, used)
    }

    /** O dată dincolo de ce încape în milisecunde (copie stricată) e nevalidă, ca pe site: memento-urile celelalte vin mai departe. */
    @Test fun hugeDatesDoNotStopThePlan() {
        val c = cases("plan").first { str(it["name"]) == "fără memento din timp, ro, Europe/Bucharest" }; val st = state(c); val want = Reminders.plan(st, now(c), zone(c), rl(c), names)
        for (v in listOf("+999999999-12-31T00:00:00Z", "-999999999-01-01T00:00:00Z", "+999999999-12-31")) {
            assertEquals(v, want, Reminders.plan(JsonObject(st + ("nt" to JsonObject(st["nt"]!!.jsonObject + ("test" to JsonPrimitive(v))))), now(c), zone(c), rl(c), names))
            assertFalse(v, AgendaView.snoozed(JsonObject(mapOf("snz" to JsonPrimitive(v))), now(c)))
        }
    }

    /** Ajutoarele refolosite dau ce dă site-ul, pe aceleași termene ca programul. */
    @Test fun reusedHelpersMatchWebOracle() = cases("parity").forEach { c ->
        val items = c["items"]!!.jsonArray.map { it.jsonObject }; val t = "${c["zone"]} ${c["now"]}"
        assertEquals("$t ttl", c["title"]!!.jsonArray.map(::str), items.map { Agenda.title(it, names) })
        assertEquals("$t snzOn", c["snoozed"]!!.jsonArray.map { it.jsonPrimitive.boolean }, items.map { AgendaView.snoozed(it, now(c)) })
        assertEquals("$t lead", c["lead"]!!.jsonArray.map { it.jsonPrimitive.intOrNull }, items.map { Config.guide((it["t"] as? JsonPrimitive)?.content, Config.rl(null))?.lead })
        val months = Money.forecast(items, now(c).atZone(zone(c)).toLocalDate()).first
        assertEquals("$t luni", c["months"]!!.jsonArray.map { str(it.jsonArray[0]) }, months.map { it.d.toString() })
        c["months"]!!.jsonArray.zip(months).forEach { (w, m) -> assertEquals("$t ${m.d}", w.jsonArray[1].jsonPrimitive.double, m.v, 1e-9) }
    }

    // Întrebarea de după primele termene nu ia ca exemplu unul trecut sau fără memento.
    @Test fun exampleIsTheNearestStillReminded() {
        val zone = ZoneId.of("Europe/Bucharest"); val now = java.time.LocalDateTime.of(2026, 12, 16, 10, 0).atZone(zone).toInstant()
        fun pick(vararg items: String) = Reminders.example(Json.parseToJsonElement("""{"nt":{"d":7,"h":"09:00"},"items":[${items.joinToString()}]}""").jsonObject, now, zone, Config.rl(null))?.get("id")?.jsonPrimitive?.content
        fun x(id: String, d: String, more: String = "") = """{"id":"$id","g":"per","t":"alt","n":"$id","d":"$d"$more}"""
        val past = x("past", "2026-07-01"); val soon = x("soon", "2026-12-18"); val far = x("far", "2027-05-01"); val next = x("next", "2027-01-10")
        assertEquals("next", pick(past, far, soon, next)); assertEquals("soon", pick(past, soon)); assertEquals(null, pick(past)); assertEquals("far", pick(x("quiet", "2027-01-05", ",\"mu\":true"), x("ex", "2027-01-04", ",\"ex\":1"), x("bad", "2027-02-31"), far))
    }
}
