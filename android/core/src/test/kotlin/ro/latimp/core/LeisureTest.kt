package ro.latimp.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.random.Random
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `leisure-cases.json` vine din q4a1, q4a2, q4c, q5e, q7c și q8d. */
class LeisureTest {
    private fun file(n: String) = Json.parseToJsonElement(javaClass.getResource("/web/$n")!!.readText()).jsonObject
    private val fx = file("leisure-cases.json")
    private val web = file("leisure.json")
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun strs(e: JsonElement?) = e!!.jsonArray.map(::str)
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun cases(k: String) = fx[k]!!.jsonArray.map { it.jsonObject }
    private fun idea(e: JsonElement?) = e!!.jsonObject.let { Idea(str(it["t"]), str(it["d"]), str(it["c"]), (it["m"] as? JsonPrimitive)?.content ?: "") }
    private fun state(e: JsonElement?) = e!!.jsonObject
    private val panel = fx["panels"]!!.jsonObject["big"]!!.jsonObject
    private val today = LocalDate.of(2027, 1, 1)
    private val jan = YearMonth.of(2027, 1)

    /** `Math.random()` din oracol: `Math.floor(x*n)`. */
    private class Draws(private val l: List<Double>) : Random() {
        private var i = 0
        override fun nextBits(bitCount: Int) = error("doar nextInt(until)")
        override fun nextInt(until: Int) = (l[i++] * until).toInt()
    }
    private fun draws(e: JsonElement?) = Draws(e!!.jsonArray.map { it.jsonPrimitive.double })

    @Test fun contentMatchesWeb() {
        val cats = web["cats"]!!.jsonArray.map { it.jsonObject }
        assertEquals(cats.map { c -> Triple(str(c["k"]), str(c["n"]), c["s"]!!.jsonArray.map { strs(it) }) }, Leisure.categories.map { c -> Triple(c.k, c.n, c.situations.map { it.toList() }) })
        assertEquals(listOf("home", "out", "soc", "me", "say"), Leisure.categories.map { it.k }); assertTrue(Leisure.categories.all { it.situations.size == 4 })
        assertEquals(web["fw"]!!.jsonArray.map { strs(it.jsonArray[2]) }, Leisure.filters.map { it.values }); assertEquals(listOf("who", "time", "wx", "en"), Leisure.filters.map { it.k })
        assertEquals(strs(web["buds"]), Leisure.budgets); assertEquals(Leisure.ANY_BUDGET, Leisure.budgets[0])
        assertEquals(web["tlk"]!!.jsonArray.map { strs(it) }, Leisure.lists.map { it.toList() })
    }

    @Test fun suggestionsMatchWebOracle() {
        val use = fx["use"]!!.jsonArray.associate { str(it.jsonArray[0]) to ask(it.jsonArray[1]) }
        val examples = web["exs"]!!.jsonArray.map { str(it.jsonArray[0]) }
        for (c in fx["now"]!!.jsonArray.map { it.jsonArray }) {
            val now = LocalDateTime.parse(str(c[0])); val got = Leisure.suggestions(now)
            assertEquals("$now", str(c[1]), Leisure.dayTitle(now)); assertEquals("$now", strs(c[2]) + examples, got.map { it.first })
            got.forEach { (t, a) -> assertEquals(t, use[t], a) }
        }
        for (c in cases("surprise")) assertEquals(ask(c["out"]), Leisure.surprise(ask(c["a"]), draws(c["r"])))
    }

    @Test fun ideasMatchWebOracle() {
        val panels = fx["panels"]!!.jsonObject; var again = 0
        for (c in cases("ideas")) {
            val p = str(c["p"]); val a = ask(c["a"]); val shown = strs(c["shown"]); val content = panels[p] as? JsonObject
            val got = Leisure.ideas(a, content, shown, draws(c["r"])); val name = "$p $a $shown"
            val whole = fx["whole"]!!.jsonObject[p]!!.jsonObject; if (shown.isEmpty()) assertEquals(name, strs(c["out"]).map { idea(whole[it]) }, got)
            // Diferență voită: la a doua întrebare bugetul și durata se aplică întâi pe toată lista; o verifică `askAgainGivesOtherIdeas`.
            if (shown.isNotEmpty() && a.cat != "say" && p in listOf("big", "small", "outOnly") && (a.bud != Leisure.ANY_BUDGET || a.time == "1 oră")) continue
            // Când nu mai rămân trei nearătate, site-ul amestecă tot; aici cele văzute de mult vin primele. Aceleași idei, altă ordine.
            if (strs(c["out"]).any { it in shown }) assertEquals(name, strs(c["out"]).sorted(), got.map { it.t }.sorted())
            else { assertEquals(name, strs(c["out"]), got.map { it.t }); if (shown.isNotEmpty() && p == "big" && a.cat != "say") again++ }
        }
        assertEquals("întrebarea repetată e încercată", 8, again)
        val cort = Leisure.ideas(Ask(), null, emptyList(), Random(1))[0]
        assertEquals(Idea("Cort din pături în sufragerie", "Cearșafuri, scaune și lanterne. Apoi cineva doarme în cort.", "gratis"), cort)
        assertEquals("parc", Leisure.ideas(Ask("out", "o1"), null, emptyList(), Random(1))[0].m)
    }

    @Test fun panelLinesParsed() {
        val lines = fx["lines"]!!.jsonArray.map { it.jsonArray }
        for (c in lines) {
            val want = (c[1] as? JsonObject)?.let { str(it["k"]) to idea(it) }
            assertEquals("${c[0]}", listOfNotNull(want), Leisure.panel(JsonObject(mapOf("fallback_ideas" to JsonArray(listOf(c[0]))))))
        }
        assertEquals(fx["linesAll"]!!.jsonPrimitive.int, lines.count { it[1] is JsonObject })
    }

    @Test fun brokenPanelFallsBack() {
        val own = Leisure.ideas(Ask(), null, emptyList(), Random(1))
        for (bad in listOf("{}", """{"fallback_ideas":null}""", """{"fallback_ideas":"x"}""", """{"fallback_ideas":{"0":"Acasă | T"}}""", """{"fallback_ideas":[null,5,[],{},"","Afară | altă categorie",{"t":{"x":1}}]}""")) assertEquals(bad, own, Leisure.ideas(Ask(), obj(bad), emptyList(), Random(1)))
        for (c in cases("events")) assertEquals("${c["c"]}", c["out"]!!.jsonArray.map { str(it.jsonArray[0]) to str(it.jsonArray[1]) }, Leisure.events(c["c"] as? JsonObject))
        for (c in cases("challenge")) assertEquals("${c["c"]}", (c["out"] as? JsonObject)?.let { Leisure.Challenge(str(it["title"]), str(it["text"]), strs(it["steps"])) }, Leisure.challenge(c["c"] as? JsonObject, jan))
        for (c in cases("offers")) assertEquals("${c["c"]}", c["out"]!!.jsonArray.map { str(it.jsonArray[0]) to strs(it.jsonArray[1]) }, Leisure.offers(c["c"] as? JsonObject, state(c["state"])))
        for (bad in listOf("null", "5", "\"x\"", "[]", "[null,[5]]", "{}", """{"month":{},"title":[]}""")) {
            val c = obj("""{"challenge":$bad,"rules":$bad,"try_lists":$bad,"fallback_ideas":$bad}""")
            assertNull(bad, Leisure.challenge(c, jan)); assertEquals(bad, 3, Leisure.events(c).size); assertEquals(bad, emptyList<Any>(), Leisure.offers(c, obj("{}"))); assertEquals(bad, own, Leisure.ideas(Ask(), c, emptyList(), Random(1)))
        }
    }

    // Diferență voită: pe site lista arătată se golește înainte de întrebare, deci regula „deja arătate” nu se aplică.
    @Test fun askAgainGivesOtherIdeas() {
        for (cat in listOf("home", "out", "soc", "me")) for (seed in 1..20) {
            val pool = Leisure.panel(panel).filter { it.first == cat }.map { it.second.t }.toSet(); val r = Random(seed)
            val shown = mutableListOf<String>()
            while (pool.size - shown.size >= 6) { val l = Leisure.ideas(Ask(cat), panel, shown, r).map { it.t }; assertEquals(6, l.size); assertTrue("$cat $l", l.none { it in shown }); shown += l }
            assertTrue(shown.size >= 18)
            val last = shown.takeLast(6) // după ce s-au văzut aproape toate, întâi cele de mult, nu cele de adineauri
            repeat(5) { val l = Leisure.ideas(Ask(cat), panel, shown, r).map { it.t }; assertTrue(l.size >= 3); assertTrue("$cat", l.none { it in shown.takeLast(6) }); shown += l }
            assertNotEquals(last, shown.takeLast(6))
        }
        // Cu buget, durată sau vreme alese, de la a doua întrebare toate ideile se potrivesc, cât există măcar două care se potrivesc.
        val fits = listOf<Pair<Ask, (Idea, Ask) -> Boolean>>(Ask(bud = "Sub 50 lei") to { i, _ -> i.c.lowercase() in setOf("gratis", "~30 lei") }, Ask(time = "O seară") to { i, a -> Leisure.tags(i, a).none { it == "o zi" || it == "weekend" } }, Ask(wx = "Ploaie") to { i, a -> "afară" !in Leisure.tags(i, a) })
        for ((ask, ok) in fits) for (cat in listOf("home", "out", "soc", "me")) {
            val a = ask.copy(cat = cat); val fitting = Leisure.panel(panel).filter { it.first == cat && ok(it.second, a) }.map { it.second.t }
            if (fitting.size < 2) continue
            for (seed in 1..20) { val r = Random(seed); val shown = Leisure.ideas(a, panel, emptyList(), r).map { it.t }.toMutableList()
                repeat(12) { n -> val l = Leisure.ideas(a, panel, shown, r); val new = fitting.filter { it !in shown }; assertTrue("$a ${n + 2}: $l", l.all { ok(it, a) })
                    if (new.size >= 3) assertTrue("$a ${n + 2}", l.none { it.t in shown }); shown += l.map { it.t } } }
        }
    }

    // Doar trei idei se potrivesc: aceleași, dar nu mereu în aceeași ordine.
    @Test fun fewIdeasDoNotFreeze() {
        val three = obj("""{"fallback_ideas":["Acasă | A | 1","Acasă | B | 2","Acasă | C | 3"]}"""); val r = Random(1); val shown = mutableListOf("A", "B", "C")
        val orders = (1..30).map { Leisure.ideas(Ask(), three, shown, r).map { it.t }.also { l -> assertEquals(setOf("A", "B", "C"), l.toSet()); shown += l } }.toSet()
        assertTrue("$orders", orders.size > 1)
    }

    // Puține idei potrivite: cele nearătate încă vin primele, celelalte amestecate.
    @Test fun fewIdeasShowTheNewOnesFirst() {
        val five = obj("""{"fallback_ideas":["Acasă | A | 1","Acasă | B | 2","Acasă | C | 3","Acasă | D | 4","Acasă | E | 5"]}""")
        for (seed in 1..20) Leisure.ideas(Ask(), five, listOf("A", "B", "C"), Random(seed)).map { it.t }.let { assertEquals(setOf("D", "E"), it.take(2).toSet()); assertEquals(5, it.size) }
    }

    @Test fun noRepeatsInOneSet() {
        val twice = JsonObject(mapOf("fallback_ideas" to JsonArray(panel["fallback_ideas"]!!.jsonArray.flatMap { listOf(it, it) })))
        for (seed in 1..50) for (c in listOf("home", "out", "soc", "me")) Leisure.ideas(Ask(c), twice, emptyList(), Random(seed)).map { it.t }.let { assertEquals(6, it.size); assertEquals(it.distinct(), it) }
        val same = obj("""{"fallback_ideas":["Acasă | A | 1","Acasă | A | 2","Acasă | A | 3"]}""")
        assertEquals(listOf(Idea("A", "1")), Leisure.ideas(Ask(), same, emptyList(), Random(1)))
    }

    @Test fun refineMatchesWebOracle() {
        for (c in fx["refine"]!!.jsonArray.map { it.jsonArray }) assertEquals("$c", ask(c[2]), Leisure.refine(ask(c[1]), str(c[0])))
        assertEquals(Ask("out", "o1", who = "Familie", det = "d"), Leisure.inCategory(Ask("home", "h3", who = "Familie", det = "d"), "out"))
    }

    @Test fun tagsMatchWebOracle() {
        for (c in cases("tags")) assertEquals("${c["x"]} ${c["a"]}", strs(c["out"]), Leisure.tags(idea(c["x"]), (c["a"] as? JsonArray)?.let(::ask)))
        // Diferență voită: o idee salvată nu ia eticheta categoriei alese acum („Puzzle” devenea „afară”)
        assertEquals(listOf("în casă"), Leisure.tags(Idea("Puzzle", "Cu o mie de piese"), Ask("home"))); assertEquals(emptyList<String>(), Leisure.tags(Idea("Puzzle", "Cu o mie de piese"), null))
    }

    @Test fun saveTogglesAndCaps() {
        for (c in cases("save")) {
            val s = state(c["state"]); val i = idea(c["x"]); val got = Leisure.save(s, i, c["now"]!!.jsonPrimitive.long)
            assertEquals("${s["saved"]?.toString()?.take(60)} $i", c["out"], got["saved"]); assertEquals(s - "saved", got - "saved")
        }
        for (c in cases("unsave")) { val s = state(c["state"]); assertEquals(c["out"], Leisure.unsave(s, Leisure.saved(s)[c["i"]!!.jsonPrimitive.int])["saved"]) }
        val full = JsonObject(mapOf("saved" to JsonArray((1..Leisure.SAVED_MAX).map { obj("""{"t":"T$it","d":"D","c":"","m":"","ts":$it}""") })))
        assertSame("plină: aceeași stare", full, Leisure.save(full, Idea("Nouă", "D"), 1)); assertEquals(59, Leisure.saved(Leisure.save(full, Idea("T5", "D"), 1)).size)
        assertSame("a doua apăsare pe „Șterge”", full, Leisure.unsave(full, Idea("Dispărută", "D")))
    }

    @Test fun draftMatchesWeb() = cases("drafts").forEach { c -> assertEquals("${c["today"]}", c["out"], Leisure.toDraft(idea(c["x"]), LocalDate.parse(str(c["today"])))) }

    @Test fun listsMatchWeb() {
        val l = fx["lists"]!!.jsonObject; val states = l["states"]!!.jsonArray.map { it.jsonObject }
        fun each(k: String, f: (JsonObject, JsonObject) -> Unit) = l[k]!!.jsonArray.map { it.jsonObject }.forEach { f(it, states[it["i"]!!.jsonPrimitive.int]) }
        each("add") { c, s ->
            val got = Leisure.listAdd(s, "rest", str(c["n"])) { "u1" }; val tl = (got["tl"] as? JsonArray).orEmpty(); val name = "${c["i"]} „${c["n"]}”"
            assertEquals(name, c["size"]!!.jsonPrimitive.int, tl.size); assertEquals(name, c["first"], tl.firstOrNull() ?: JsonNull)
            if (tl.size == (s["tl"] as? JsonArray).orEmpty().size) assertSame(name, s, got)
        }
        each("del") { c, s -> assertEquals("$c", c["out"], (Leisure.listDelete(s, str(c["id"]))["tl"] as? JsonArray) ?: JsonArray(emptyList())) }
        l["det"]!!.jsonArray.map { it.jsonArray }.forEach { assertEquals(str(it[1]), Leisure.listAsk(states[2], str(it[0]))) }
        assertEquals(listOf("film", "Dune", "false"), Leisure.listed(states[2])[0].let { listOf(it.k, it.n, "${it.done}") })
    }

    @Test fun tickingAListItemTicksTheMonth() {
        val l = fx["lists"]!!.jsonObject; val states = l["states"]!!.jsonArray.map { it.jsonObject }; var ticked = 0
        for (c in l["done"]!!.jsonArray.map { it.jsonObject }) {
            val s = states[c["i"]!!.jsonPrimitive.int]; val id = str(c["id"]); val day = LocalDate.parse(str(c["today"]))
            val was = Leisure.listed(s).firstOrNull { it.id == id }?.done; val got = Leisure.listDone(s, id, was != true, day)
            assertEquals("$c", strs(c["dn"]), Leisure.listed(got).filter { it.done }.map { it.id })
            // pe site `S.ch.m={}` apare și când nu se bifează luna
            fun months(e: JsonElement?) = ((e as? JsonObject)?.get("m") as? JsonObject).orEmpty()
            assertEquals("$c", months(c["ch"]), months(got["ch"])); if (got["ch"] != s["ch"]) ticked++
            if (was != null) assertSame("a doua apăsare nu schimbă nimic", got, Leisure.listDone(got, id, was != true, day))
        }
        assertTrue(ticked > 2)
    }

    @Test fun challengeMatchesWeb() = cases("ch").forEach { c ->
        val s = state(c["state"]); val day = LocalDate.parse(str(c["today"])); val name = "$day ${s["ch"]?.toString()?.take(80)}"
        assertEquals(name, c["streak"]!!.jsonPrimitive.int, Leisure.streak(s, YearMonth.from(day)))
        for ((k, on) in listOf("on" to true, "off" to false)) Leisure.challengeSet(s, on).let { if (Leisure.challengeOn(s) == on) assertSame(name, s, it) else assertEquals(name, c[k], it["ch"]) }
        for (d in c["done"]!!.jsonArray.map { it.jsonArray }) {
            val t = (d[0] as? JsonPrimitive)?.contentOrNull; val got = Leisure.challengeDone(s, t, day)
            if (t?.isBlank() ?: (Leisure.doneIn(s, YearMonth.from(day)) == null)) assertSame(name, s, got) else assertEquals("$name ${t?.take(20)}", d[1], got["ch"])
        }
    }

    @Test fun streakAcrossYears() {
        var s = obj("{}")
        for (d in listOf("2026-11-30", "2026-12-31", "2027-01-01")) s = Leisure.challengeDone(s, "Ceva", LocalDate.parse(d))
        assertEquals(3, Leisure.streak(s, jan)); assertEquals("luna asta încă nu e bifată", 3, Leisure.streak(s, jan.plusMonths(1))); assertEquals(0, Leisure.streak(s, jan.plusMonths(2)))
        assertTrue(Leisure.challengeOn(s)); assertEquals("Ceva", Leisure.doneIn(s, jan)); assertNull(Leisure.doneIn(s, jan.plusMonths(1)))
    }

    @Test fun damagedStateIsSkippedNotLost() {
        val good = """{"t":"Bună","d":"D","c":"","m":"","ts":5,"zz":[1]}"""; val film = """{"id":"a","k":"film","n":"Dune","dn":false,"zz":1}"""
        val s = obj("""{"saved":[null,5,"x",[1],{},{"d":"fără titlu"},{"t":{"x":1}},$good],"tl":[null,5,{"id":"b","k":"film"},{"id":"c","n":""},{"n":"fără id"},$film],"ch":{"on":true,"m":{"ciudat":7,"":null,"2026-12":{"t":{}},"2026-13":{"t":"x"},"2026-11":{"t":"bun"}}},"xyz":1}""")
        assertEquals(listOf(Idea("Bună", "D")), Leisure.saved(s)); assertEquals(listOf("Dune"), Leisure.listed(s).map { it.n })
        val kept = Leisure.challengeDone(Leisure.listDone(Leisure.listAdd(Leisure.save(s, Idea("Nouă", "D"), 9), "loc", "Brașov") { "n" }, "a", true, today), "Ceva", today)
        assertEquals(s["saved"]!!.jsonArray, JsonArray(kept["saved"]!!.jsonArray.drop(1))); assertEquals(s["tl"]!!.jsonArray.size + 1, kept["tl"]!!.jsonArray.size)
        assertEquals(s["tl"]!!.jsonArray.take(5), kept["tl"]!!.jsonArray.drop(1).take(5)); assertTrue(kept["ch"]!!.jsonObject["m"]!!.jsonObject.entries.containsAll(s["ch"]!!.jsonObject["m"]!!.jsonObject.entries))
        assertEquals(listOf("Nouă"), Leisure.saved(Leisure.unsave(kept, Idea("Bună", "D"))).map { it.t })
        // un obiect în locul listei: ce e bun în el se vede și rămâne după salvare
        val asMap = obj("""{"saved":{"0":$good,"1":null},"tl":{"7":$film}}""")
        assertEquals(listOf("Nouă", "Bună"), Leisure.saved(Leisure.save(asMap, Idea("Nouă", "D"), 9)).map { it.t }); assertEquals(listOf("Nou", "Dune"), Leisure.listed(Leisure.listAdd(asMap, "film", "Nou") { "n" }).map { it.n })
        assertEquals("fără ce nu e obiect, la care site-ul s-ar opri", 2, Leisure.save(asMap, Idea("Nouă", "D"), 9)["saved"]!!.jsonArray.size)
        // stricatele nu ocupă locul celor 60, iar lunile cu chei ciudate nu împing afară lunile bune
        val junk = obj("""{"saved":[${List(80) { "null" }.joinToString(",")}],"ch":{"on":true,"m":{${(1..40).joinToString(",") { "\"z$it\":1" }},"2026-11":{"t":"bun"}}}}""")
        assertEquals(1, Leisure.saved(Leisure.save(junk, Idea("Nouă", "D"), 9)).size); assertEquals("bun", Leisure.doneIn(Leisure.challengeDone(junk, "x", today), YearMonth.of(2026, 11)))
        for (bad in listOf("null", "5", "\"x\"", "true", "{}", "[]", "[[]]", """{"m":5,"on":true}""", """{"m":[1]}""")) {
            val b = obj("""{"saved":$bad,"tl":$bad,"ch":$bad}""")
            assertEquals(bad, 0, Leisure.saved(b).size + Leisure.listed(b).size + Leisure.streak(b, jan)); assertNull(Leisure.doneIn(b, jan))
            assertEquals(bad, 1, Leisure.saved(Leisure.save(b, Idea("T", "D"), 1)).size); assertEquals(bad, 1, Leisure.listed(Leisure.listAdd(b, "film", "T") { "n" }).size)
            assertEquals(bad, 1, Leisure.streak(Leisure.challengeDone(b, "x", today), jan)); assertTrue(bad, Leisure.challengeOn(Leisure.challengeSet(b, true))); assertFalse(bad, Leisure.challengeOn(Leisure.challengeSet(b, false)))
            Leisure.unsave(b, Idea("T", "D")); assertSame(b, Leisure.listDone(b, "a", true, today)); assertSame(b, Leisure.listDelete(b, "a")); Leisure.listAsk(b, "film"); Leisure.offers(obj("""{"try_lists":[{"name":"N","items":["a"]}]}"""), b)
        }
    }

    @Test fun putBackRestoresWhatWasTaken() {
        val s = obj("""{"saved":[null,{"t":"A","d":"a","ts":1,"ai":1},{"t":"B","d":"b"}],"tl":[{"id":"x","k":"film","n":"Dune","zz":1},{"id":"y","k":"film","n":"Arrival"}]}""")
        for ((k, gone) in listOf("saved" to Leisure.save(s, Idea("A", ""), 9), "saved" to Leisure.save(s, Idea("B", ""), 9), "tl" to Leisure.listDelete(s, "x"), "tl" to Leisure.listDelete(s, "y"))) {
            assertEquals(k, s, Leisure.putBack(k, s, gone, gone)); assertSame("a doua apăsare", s, Leisure.putBack(k, s, gone, s)); assertSame(gone, Leisure.putBack(k, gone, gone, gone))
        }
        val two = obj("""{"saved":[{"t":"A","d":"1"},{"t":"A","d":"2"}]}"""); val one = Leisure.unsave(two, Idea("A", "2")); assertEquals("același titlu", two, Leisure.putBack("saved", two, one, one)); assertSame(two, Leisure.putBack("saved", two, one, two))
        // între timp a apărut altceva sau s-a golit lista: nimic nu se suprascrie
        val gone = Leisure.listDelete(s, "y"); assertEquals(listOf("Nou", "Arrival", "Dune"), Leisure.listed(Leisure.putBack("tl", s, gone, Leisure.listAdd(gone, "film", "Nou") { "n" })).map { it.n }); assertEquals(listOf("Arrival"), Leisure.listed(Leisure.putBack("tl", s, gone, obj("{}"))).map { it.n })
    }

    @Test fun findLooksInIdeasAndLists() {
        val s = obj("""{"saved":[{"t":"Drumeție de o zi","d":"Un traseu"},{"t":"Puzzle","d":"Seară cu țuică"}],"tl":[{"id":"a","k":"film","n":"Țara mea","dn":true},${(1..9).joinToString { """{"id":"m$it","k":"loc","n":"Muzeu $it"}""" }}]}""")
        fun found(q: String) = Leisure.find(s, q).let { (i, l) -> i.map { it.t } + l.map { it.n } }
        assertEquals(listOf("Drumeție de o zi"), found(" DRUMETIE ")); assertEquals(listOf("Puzzle"), found("țuic")); assertEquals(listOf("Țara mea"), found("tara")); assertEquals(8, found("muz").size)
        for (q in listOf("", " m ", "ț")) assertEquals(q, 0, found(q).size); assertEquals(0, found("hike").size); assertEquals(listOf("Drumeție de o zi"), Leisure.find(s, "hike", Leisure::en).first.map { it.t })
    }

    @Test fun everyVisibleTextHasEnglish() {
        val en = web["en"]!!.jsonObject
        val visible = Leisure.categories.flatMap { c -> listOf(c.n) + c.situations.map { it.second } + Leisure.ideas(Ask(c.k), null, emptyList(), Random(1)).flatMap { listOf(it.t, it.d, it.c) } } + Leisure.filters.flatMap { listOf(it.n) + it.values } + Leisure.budgets + Leisure.lists.map { it.second } +
            fx["now"]!!.jsonArray.flatMap { c -> Leisure.suggestions(LocalDateTime.parse(str(c.jsonArray[0]))).map { it.first } + str(c.jsonArray[1]) } + cases("tags").flatMap { strs(it["out"]) } + (2025..2030).flatMap { y -> Breaks.next(LocalDate.of(y, 1, 1)).flatMap { it.names } }
        val missing = visible.toSet().filter { it.isNotEmpty() && !Regex("~[0-9]+ lei").matches(it) && it !in en }
        assertEquals(emptyList<String>(), missing)
        assertEquals("Ten minutes for me", Leisure.en("Zece minute pentru mine")); assertEquals("Epiphany", Leisure.en("Boboteaza")); assertEquals("scris de om", Leisure.en("scris de om")); assertEquals("2 kids aged 4 and 7", Leisure.en("2 copii de 4 și 7 ani"))
    }

    private fun ask(e: JsonElement?) = askOf(e)
}

/** `[cat,sit,who,time,wx,en,bud,det]`, cum scrie oracolul alegerile. */
internal fun askOf(e: JsonElement?): Ask = e!!.jsonArray.map { it.jsonPrimitive.content }.let { Ask(it[0], it[1], it[2].ifEmpty { null }, it[3].ifEmpty { null }, it[4].ifEmpty { null }, it[5].ifEmpty { null }, it[6], it[7]) }
