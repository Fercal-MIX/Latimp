package ro.latimp.core

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** O idee, în română, cum se salvează: titlu, text, cost („gratis”, „~30 lei” sau gol) și ce se caută pe hartă (gol = fără hartă). */
data class Idea(val t: String, val d: String, val c: String = "", val m: String = "")

/** Ce a ales omul (`CAT`, `SIT`, `FLT`, `BUD`, `DET` pe site), cu valorile românești din [Leisure.filters] și [Leisure.budgets]; `null` = nealeas. */
data class Ask(val cat: String = "home", val sit: String = "h1", val who: String? = null, val time: String? = null, val wx: String? = null, val energy: String? = null, val bud: String = Leisure.ANY_BUDGET, val det: String = "")

/**
 * „Timp liber”: ideile (q4a1, q4a2, q7c, q8d), salvatele, listele „de încercat” și provocarea lunii (q4c, q5e, q7c). Verificat cu `leisure-cases.json`, generat din codul site-ului.
 * Textele vin din `leisure.json`, tot din site, în română; [en] le traduce la afișare. [content] e `content` din panou: text nesigur, tăiat la lungimile site-ului.
 * O funcție care nu are ce schimba întoarce chiar starea primită. Ce e stricat în stare se sare la citire și rămâne la scriere.
 * Diferențe voite: ideile arătate se ocolesc la o nouă întrebare (pe site lista se golește înainte), iar de atunci bugetul, durata și vremea se aplică pe toată lista, nu pe cele șase trase, un titlu nu apare de două ori într-un set, iar o idee salvată nu ia etichete din alegerile de acum.
 */
object Leisure {
    const val ANY_BUDGET = "Orice buget"
    const val SAVED_MAX = 60
    const val LIST_MAX = 300
    private const val MONTHS_MAX = 60

    class Category(val k: String, val n: String, val situations: List<Pair<String, String>>, internal val ideas: List<Idea>)
    class Filter(val k: String, val n: String, val values: List<String>)
    data class Challenge(val title: String, val text: String, val steps: List<String>)
    class Listed(val id: String, val k: String, val n: String, val done: Boolean)

    private val web by lazy { Json.parseToJsonElement(Leisure::class.java.getResource("/web/leisure.json")!!.readText()) as JsonObject }
    private val none = JsonObject(emptyMap())
    private fun arr(e: JsonElement?) = (e as? JsonArray).orEmpty()
    private fun strs(e: JsonElement?) = arr(e).mapNotNull(ItemRules::text)
    private fun pairs(k: String) = arr(web[k]).map { strs(it) }.map { it[0] to it[1] }

    val categories: List<Category> by lazy {
        arr(web["cats"]).map { it as JsonObject }.map { c -> Category(ItemRules.text(c["k"])!!, ItemRules.text(c["n"])!!, arr(c["s"]).map { strs(it) }.map { it[0] to it[1] },
            arr(c["f"]).map { strs(it) }.map { Idea(it[0], it[1], it[2], it.getOrElse(3) { "" }) }) }
    }
    /** `FW`: who, time, wx, en (cheile lui [Ask.who], [Ask.time], [Ask.wx], [Ask.energy]). */
    val filters: List<Filter> by lazy { arr(web["fw"]).map { it as JsonArray }.map { Filter(ItemRules.text(it[0])!!, ItemRules.text(it[1])!!, strs(it[2])) } }
    val budgets: List<String> by lazy { strs(web["buds"]) }
    /** `TLK`: film, carte, rest, loc, alt, cu numele lor. */
    val lists: List<Pair<String, String>> by lazy { pairs("tlk") }

    /** Traducerea site-ului pentru un text din aplicație; textul însuși dacă nu are (prețuri, texte din panou, ce a scris omul). */
    fun en(ro: String): String = ItemRules.text((web["en"] as JsonObject)[ro]) ?: ro

    // ---- întrebarea ----
    fun dayTitle(now: LocalDateTime): String = strs(web["day"])[if (now.hour < 12) 0 else if (now.hour < 18) 1 else 2]

    private fun suggested(e: JsonElement): Pair<String, Ask> {
        val o = (e as JsonArray)[1] as JsonObject; fun f(k: String) = ItemRules.text(o[k])
        return ItemRules.text(e[0])!! to Ask(f("cat")!!, f("sit")!!, f("who"), f("time"), f("wx"), f("en"), f("bud") ?: ANY_BUDGET, f("det") ?: "")
    }

    /** „Sugestii pentru tine”: una sau două din `nowSug`, după lună, zi și oră, apoi trei exemple. Atinsă, sugestia înlocuiește toată întrebarea (`useSug`). */
    fun suggestions(now: LocalDateTime): List<Pair<String, Ask>> {
        val weekend = now.dayOfWeek >= DayOfWeek.SATURDAY
        val fits = listOf(now.monthValue >= 11, now.monthValue in 6..8, weekend && now.hour < 14, !weekend && now.hour >= 17, weekend && now.hour >= 17, true)
        return (arr(web["now"]).filterIndexed { i, _ -> fits[i] }.take(2) + arr(web["exs"])).map(::suggested)
    }

    /** `setCat`: categoria [k], cu prima ei situație; filtrele și detaliile rămân. */
    fun inCategory(a: Ask, k: String): Ask = a.copy(cat = k, sit = categories.first { it.k == k }.situations[0].first)

    /** `surprise`: orice situație, în afară de „Ce spun”; din [a] rămâne doar bugetul. */
    fun surprise(a: Ask, r: Random): Ask = categories.take(4).random(r).let { Ask(it.k, it.situations.random(r).first, bud = a.bud) }

    private val CHEAPER = listOf(ANY_BUDGET, "Sub 150 lei", "Sub 50 lei", "Gratis")
    private val SHORTER = listOf("Weekend", "O zi", "O seară", "1 oră")
    private fun next(l: List<String>, v: String?) = l[minOf(l.lastIndex, maxOf(0, l.indexOf(v)) + 1)]

    /** „Nu e ce cauți?”: [how] = cheap, short, in, rain. */
    fun refine(a: Ask, how: String): Ask = when (how) {
        "cheap" -> a.copy(bud = next(CHEAPER, a.bud))
        "short" -> a.copy(time = next(SHORTER, a.time))
        "in" -> (if (a.cat == "home" || a.cat == "me") a else inCategory(a, "home")).let { it.copy(wx = it.wx ?: "Ploaie") }
        "rain" -> (if (a.cat == "out") inCategory(a, "home") else a).copy(wx = "Ploaie")
        else -> a
    }

    // ---- ideile ----
    private val JUNK = Regex("[^\\p{L}\\p{N}\\-${ItemRules.WS}]")
    private val SPACES = Inbox.rx("""\s+""")
    private val MARKS = Regex("[\\u0300-\\u036f]")
    /** `cleanQ`. */
    private fun query(s: String) = ItemRules.jsTrim(s.replace(JUNK, "").replace(SPACES, " ")).take(50)

    /** `cntFb`: ideile din panou, cu cheia categoriei (gol = oricare). Un rând e „categorie | titlu | text | cost”; fără o categorie cunoscută, primul câmp e titlul. */
    internal fun panel(content: JsonObject?): List<Pair<String, Idea>> = arr(content?.get("fallback_ideas")).mapNotNull { e ->
        fun key(s: String) = ItemRules.text((web["keys"] as JsonObject)[s])
        val (k, f) = when {
            e is JsonPrimitive && e.isString -> {
                val p = e.content.split('|').map(ItemRules::jsTrim)
                val k = if (p.size > 1) key(Normalizer.normalize(p[0].lowercase(), Normalizer.Form.NFD).replace(MARKS, "")) else null
                k to (if (k == null) p else p.drop(1)).take(3)
            }
            e is JsonObject -> {
                fun first(vararg n: String) = n.firstNotNullOfOrNull { ItemRules.text(e[it])?.takeIf { _ -> Agenda.truthy(e[it]) } } ?: ""
                key(first("k", "cat").lowercase()) to listOf(first("t", "title", "name"), first("d", "text", "desc"), first("c", "cost"), first("m"))
            }
            else -> return@mapNotNull null
        }
        fun at(i: Int) = f.getOrElse(i) { "" }
        if (at(0).isEmpty()) null else (k ?: "") to Idea(at(0).take(80), at(1).take(240), at(2).take(24), query(at(3)))
    }

    private val OUTDOOR by lazy { Inbox.rx(ItemRules.text(web["out"])!!) }
    private val INDOOR by lazy { Inbox.rx(ItemRules.text(web["in"])!!) }
    private val ROOF = Regex("muzeu|cinema|teatru|cafenea")
    private val FREE = Regex("gratis|gratuit|(^|[^0-9])0 lei")
    private val NUMBER = Regex("[0-9]+")
    private fun words(i: Idea) = "${i.t} ${i.d}".lowercase()

    /** `ideaWhere`: „out”, „in” sau gol; fără cuvinte care să spună, contează categoria. */
    private fun where(i: Idea, cat: String?): String { val t = words(i); return if (OUTDOOR.containsMatchIn(t) && !ROOF.containsMatchIn(t)) "out" else if (INDOOR.containsMatchIn(t)) "in" else when (cat) { "out" -> "out"; "home" -> "in"; else -> "" } }
    private fun price(c: String): Double? = c.lowercase().let { if (FREE.containsMatchIn(it)) 0.0 else NUMBER.find(it)?.value?.toDouble() }
    private fun duration(i: Idea): String { val t = words(i); fun has(vararg w: String) = w.any { it in t }
        return if (has("weekend", "cazare", "două zile")) "weekend" else if (has("o zi", "toată ziua", "tren", "drumeție", "excursie")) "o zi" else if (has("seară", "seara", "cină")) "o seară" else if (has("minute", "o oră", "1 oră", "scurt")) "sub o oră" else "" }

    /** Etichetele de sub idee; [a] = întrebarea la care a răspuns, `null` la cele salvate. */
    fun tags(i: Idea, a: Ask?): List<String> {
        if (a?.cat == "say") return emptyList()
        val w = where(i, a?.cat); val p = price(i.c)
        return listOfNotNull(if (w == "out") "afară" else if (w == "in") "în casă" else null, p?.let { if (it == 0.0) "gratis" else if (it <= 50) "sub 50 lei" else if (it <= 150) "sub 150 lei" else "peste 150 lei" },
            duration(i).ifEmpty { null }, if (w == "out" && (a?.wx == "Ploaie" || a?.wx == "Frig")) "verifică vremea" else null).filter { it != i.c.lowercase() }
    }

    /**
     * `fallback`: trei idei din aplicație sau cel mult șase din panou, amestecate. Bugetul, durata și vremea scot idei doar cât rămân măcar două.
     * [shown]: titlurile arătate până acum, în ordine; se ocolesc cât mai sunt trei noi, apoi revin întâi cele văzute de mult.
     */
    fun ideas(a: Ask, content: JsonObject?, shown: List<String>, r: Random): List<Idea> {
        val own = categories.first { it.k == a.cat }.ideas
        if (a.cat == "say") return own
        fun <T> List<T>.only(min: Int, f: (T) -> Boolean) = filter(f).takeIf { it.size >= min } ?: this
        fun fit(l0: List<Idea>): List<Idea> {
            var l = l0
            mapOf("Gratis" to 0, "Sub 50 lei" to 50, "Sub 150 lei" to 150)[a.bud]?.let { max -> l = l.only(2) { i -> price(i.c)?.let { it <= max } == true } }
            if (a.time == "1 oră" || a.time == "O seară") l = l.only(2) { duration(it) != "o zi" && duration(it) != "weekend" }
            if (a.wx == "Ploaie" || a.wx == "Frig") l = l.only(2) { where(it, a.cat) != "out" }
            return l
        }
        var l = panel(content).filter { it.first.isEmpty() || it.first == a.cat }.map { it.second }.distinctBy { it.t }.ifEmpty { return fit(own) }
        if (a.bud == "Gratis") l = l.only(3) { "gratis" in it.c.lowercase() }
        // prima întrebare alege ca site-ul: întâi trage șase, apoi filtrează
        if (shown.isEmpty()) return fit(l.shuffled(r).take(6))
        val f = fit(l); val next = f.only(3) { it.t !in shown }.shuffled(r)
        return if (f.size <= 6) next.sortedBy { it.t in shown } else next.sortedBy { shown.lastIndexOf(it.t) }.take(6) // puține: încap toate; întâi cele noi, restul amestecate, altfel ar veni mereu în aceeași ordine
    }

    private val LINK = Regex("https://[^\"'<>${ItemRules.WS}]+")

    /** `evL`: „Evenimente reale”, nume și adresă; ale panoului dacă are lista, altfel ale aplicației. */
    fun events(content: JsonObject?): List<Pair<String, String>> = ((content?.get("rules") as? JsonObject)?.get("events") as? JsonArray ?: arr(web["events"]))
        .mapNotNull { e -> val n = ItemRules.text(arr(e).getOrNull(0)); val u = ItemRules.text(arr(e).getOrNull(1)); if (n.isNullOrEmpty() || u == null || !LINK.matches(u)) null else n to u }.take(5)

    // ---- salvate ----
    /** O listă din stare; dacă a ajuns obiect, obiectele din el, ca să nu se piardă la următoarea salvare. */
    private fun raw(e: JsonElement?): List<JsonElement> = e as? JsonArray ?: (e as? JsonObject)?.values?.filterIsInstance<JsonObject>() ?: emptyList()
    private fun idea(e: JsonElement): Idea? {
        val (t, d, c, m) = listOf("t", "d", "c", "m").map { ItemRules.text((e as? JsonObject)?.get(it)) ?: "" }
        return if (t.isEmpty()) null else Idea(t, d, c, m)
    }
    private fun JsonObject.with(k: String, l: List<JsonElement>) = JsonObject(this + (k to JsonArray(l)))

    fun saved(s: JsonObject): List<Idea> = raw(s["saved"]).mapNotNull(::idea)

    /** `saveIdea`: o pune prima sau, dacă titlul e deja salvat, o scoate. Aceeași stare = sunt deja [SAVED_MAX].
     * E comutator, ca pe site: două apăsări repezi salvează și scot, deci ecranul trebuie să o oprească pe a doua. */
    fun save(s: JsonObject, i: Idea, now: Long): JsonObject {
        val l = raw(s["saved"]); val at = l.indexOfFirst { idea(it)?.t == i.t }
        if (at >= 0) return s.with("saved", l.filterIndexed { k, _ -> k != at })
        if (saved(s).size >= SAVED_MAX) return s
        return s.with("saved", listOf(JsonObject(mapOf("t" to i.t, "d" to i.d, "c" to i.c, "m" to i.m).mapValues { JsonPrimitive(it.value) } + ("ts" to JsonPrimitive(now)))) + l)
    }

    /** `unsave`, după idee, nu după loc: a doua apăsare nu șterge alta. */
    fun unsave(s: JsonObject, i: Idea): JsonObject { val l = raw(s["saved"]); val at = l.indexOfFirst { idea(it) == i }; return if (at < 0) s else s.with("saved", l.filterIndexed { k, _ -> k != at }) }

    /** „Anulează”: ce a scos [after] din lista [k] (`saved` sau `tl`) a lui [before] revine în [now], pe locul lui, cu tot ce avea. Aceeași stare = nu lipsește nimic sau a revenit altfel. */
    fun putBack(k: String, before: JsonObject, after: JsonObject, now: JsonObject): JsonObject {
        val old = raw(before[k]); val left = raw(after[k]); val l = raw(now[k])
        val at = old.indices.firstOrNull { old[it] != left.getOrNull(it) } ?: return now
        fun key(e: JsonElement) = (e as? JsonObject)?.get(if (k == "tl") "id" else "t")
        fun List<JsonElement>.same() = count { key(it) == key(old[at]) } // nu „există”: o stare veche poate avea două idei cu același titlu
        return if (l.same() >= old.same()) now else now.with(k, l.toMutableList().also { it.add(minOf(at, l.size), old[at]) })
    }

    /**
     * Conectarea: ce e în [other] se adaugă la ce e în [first]; la același titlu, id, lună sau persoană rămâne ce e în [first]. Întoarce doar cheile unite.
     * Mașinile vin la fel: și ele se pot scrie înainte de primul termen. Fără limitele de la [save] și [listAdd]: nimic nu se taie pe ascuns, doar următoarea adăugare e refuzată.
     */
    fun joined(first: JsonObject, other: JsonObject): JsonObject = JsonObject(buildMap {
        for ((k, key) in listOf("saved" to "t", "tl" to "id", "cars" to "id")) {
            fun of(e: JsonElement) = ItemRules.text((e as? JsonObject)?.get(key))
            val l = raw(first[k]); val have = l.mapNotNull(::of).toSet()
            put(k, JsonArray(l + raw(other[k]).filter { e -> of(e)?.let { it !in have } == true }))
        }
        if (other["ch"] is JsonObject) put("ch", JsonObject(ch(other) + ch(first) + mapOf("on" to JsonPrimitive(challengeOn(first) || challengeOn(other)), "m" to JsonObject(months(other) + months(first)))))
        else first["ch"]?.let { put("ch", it) }
        put("ppl", JsonObject((other["ppl"] as? JsonObject ?: none) + (first["ppl"] as? JsonObject ?: none)))
    })

    /** Grupurile „Idei salvate” și „Liste de încercat” din `srRun`: cel mult 8 fiecare, de la două litere. [tr] = textul de pe ecran, ca în engleză să se găsească ce se vede. */
    fun find(s: JsonObject, q: String, tr: (String) -> String = { it }): Pair<List<Idea>, List<Listed>> {
        val n = AgendaView.dia(ItemRules.jsTrim(q)); if (n.length < 2) return emptyList<Idea>() to emptyList()
        fun has(vararg t: String) = t.any { n in AgendaView.dia(it) || n in AgendaView.dia(tr(it)) }
        return saved(s).filter { has(it.t, it.d) }.take(8) to listed(s).filter { has(it.n) }.take(8)
    }

    /** `toAgenda`: ciorna formularului, peste o săptămână; nu salvează nimic. */
    fun toDraft(i: Idea, today: LocalDate): JsonObject = JsonObject(mapOf("g" to JsonPrimitive("per"), "t" to JsonPrimitive("ev"), "n" to JsonPrimitive(i.t.take(60)), "d" to JsonPrimitive("${today.plusDays(7)}"), "rep" to JsonPrimitive(0), "auto" to JsonPrimitive(false), "note" to JsonPrimitive("")))

    // ---- listele „de încercat” ----
    private fun listed(e: JsonElement): Listed? { val o = e as? JsonObject ?: return null
        return Listed(ItemRules.text(o["id"]) ?: return null, ItemRules.text(o["k"]) ?: "", ItemRules.text(o["n"])?.ifEmpty { null } ?: return null, Agenda.truthy(o["dn"])) }

    /** Toate listele, în ordinea din stare; ecranul arată întâi ce nu e bifat, apoi cel mult 20 bifate. */
    fun listed(s: JsonObject): List<Listed> = raw(s["tl"]).mapNotNull(::listed)

    /** `tlAdd` și `tlPick`. Aceeași stare = text gol sau listă plină ([LIST_MAX]). */
    fun listAdd(s: JsonObject, k: String, name: String, newId: () -> String = ItemRules::uid): JsonObject {
        val n = ItemRules.jsTrim(name).take(80)
        if (n.isEmpty() || listed(s).size >= LIST_MAX) return s
        return s.with("tl", listOf(JsonObject(mapOf("id" to JsonPrimitive(newId()), "k" to JsonPrimitive(k), "n" to JsonPrimitive(n), "dn" to JsonPrimitive(false)))) + raw(s["tl"]))
    }

    /** `tlDone` (q5e): bifarea trece și la provocarea lunii, dacă e pornită și luna e goală (atunci se schimbă `ch`). Debifarea nu scoate luna. */
    fun listDone(s: JsonObject, id: String, done: Boolean, today: LocalDate): JsonObject {
        val l = raw(s["tl"]); val at = l.indexOfFirst { listed(it)?.id == id }; val x = l.getOrNull(at)?.let(::listed) ?: return s
        if (x.done == done) return s
        val new = s.with("tl", l.toMutableList().also { it[at] = JsonObject(it[at] as JsonObject + ("dn" to JsonPrimitive(done))) })
        return if (done && challengeOn(s) && doneIn(s, YearMonth.from(today)) == null) tick(new, x.n, today) else new
    }

    fun listDelete(s: JsonObject, id: String): JsonObject { val l = raw(s["tl"]); val left = l.filter { listed(it)?.id != id }; return if (left.size == l.size) s else s.with("tl", left) }

    /** `tlIdeas`: textul pentru Detalii, din primele cinci nebifate ale listei [k]; [en] = în engleză, cum îl vede omul în câmp. */
    fun listAsk(s: JsonObject, k: String, en: Boolean = false): String = ((if (en) "I want something from my list: " else "Vreau ceva din lista mea: ") + listed(s).filter { it.k == k && !it.done }.take(5).joinToString(", ") { it.n } + ".").take(200)

    /** „Propuneri pentru liste” din panou: numele și ce nu e deja în vreo listă. */
    fun offers(content: JsonObject?, s: JsonObject): List<Pair<String, List<String>>> {
        val have = listed(s).map { it.n.lowercase() }.toSet()
        return arr(content?.get("try_lists")).mapNotNull { l -> val n = ItemRules.text((l as? JsonObject)?.get("name")); val items = arr((l as? JsonObject)?.get("items")); if (n.isNullOrEmpty() || items.isEmpty()) null else n.take(60) to items.mapNotNull(ItemRules::text) }.take(6)
            .map { (n, items) -> n to items.map { it.take(80) }.filter { it.isNotEmpty() && it.lowercase() !in have }.take(12) }.filter { it.second.isNotEmpty() }
    }

    // ---- provocarea lunii ----
    private val MONTH = Regex("[0-9]{4}-[0-9]{2}")
    private fun ch(s: JsonObject) = s["ch"] as? JsonObject ?: none
    private fun months(s: JsonObject) = ch(s)["m"] as? JsonObject ?: none

    /** `cntCh`: provocarea din panou, doar în luna ei. */
    fun challenge(content: JsonObject?, month: YearMonth): Challenge? {
        val c = content?.get("challenge") as? JsonObject ?: return null; fun f(k: String) = ItemRules.text(c[k]) ?: ""
        return if (f("month") != "$month" || (f("title") + f("text")).isEmpty()) null else Challenge(f("title").take(60), f("text").take(200), strs(c["steps"]).take(5).map { it.take(100) })
    }

    fun challengeOn(s: JsonObject): Boolean = Agenda.truthy(ch(s)["on"])

    /** Ce s-a făcut în luna [month]; `null` dacă nu e bifată. */
    fun doneIn(s: JsonObject, month: YearMonth): String? = months(s)["$month"]?.takeIf(Agenda::truthy)?.let { ItemRules.text((it as? JsonObject)?.get("t")) ?: "" }

    fun challengeSet(s: JsonObject, on: Boolean): JsonObject = if (challengeOn(s) == on) s else JsonObject(s + ("ch" to JsonObject(mapOf("m" to none) + ch(s) + ("on" to JsonPrimitive(on)))))

    private fun setMonths(s: JsonObject, m: Map<String, JsonElement>) = JsonObject(s + ("ch" to JsonObject(mapOf("on" to JsonPrimitive(true)) + ch(s) + ("m" to JsonObject(m)))))
    private fun tick(s: JsonObject, t: String, today: LocalDate): JsonObject {
        val m = months(s) + ("${YearMonth.from(today)}" to JsonObject(mapOf("t" to JsonPrimitive(t), "d" to JsonPrimitive("$today"))))
        return setMonths(s, m - m.keys.filter(MONTH::matches).sorted().dropLast(MONTHS_MAX).toSet())
    }

    /** `chSave`: bifează luna de azi cu [text] sau, cu `null`, scoate bifa. Un text gol nu schimbă nimic. */
    fun challengeDone(s: JsonObject, text: String?, today: LocalDate): JsonObject =
        if (text == null) "${YearMonth.from(today)}".let { if (it in months(s)) setMonths(s, months(s) - it) else s } else ItemRules.jsTrim(text).take(80).ifEmpty { null }?.let { tick(s, it, today) } ?: s

    /** `chStreak`: luni la rând până la [month]; dacă ea nu e încă bifată, până la cea dinainte. */
    fun streak(s: JsonObject, month: YearMonth): Int =
        generateSequence(if (doneIn(s, month) != null) month else month.minusMonths(1)) { it.minusMonths(1) }.take(240).takeWhile { doneIn(s, it) != null }.count()
}
