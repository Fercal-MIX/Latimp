package ro.latimp.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.json.*

/**
 * Banii pe abonamente și facturi, portați din `q8j` (categorii, `abPack`), `q9v` (Estimări, `moneySum`), `q3c` (`moneyCard`), `q5e` (`budSet`) și `q8a` (`fcData`).
 * `today` e parametru. Sumele lipsă sau scrise ca text ies 0, nu NaN (site-ul ar scrie „NaN lei”).
 */
object Money {
    private fun s(x: JsonObject, k: String) = (x[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun n(x: JsonObject, k: String) = Agenda.numOr0(x[k])
    private fun live(x: JsonObject) = !Agenda.isEx(x)

    /** `String(x||"")` din site, pentru numele unui termen. */
    private fun jsStr(e: JsonElement?): String {
        val p = e as? JsonPrimitive ?: return ""
        return if (p is JsonNull) "" else if (p.isString) p.content else if (Agenda.truthy(p)) p.content else ""
    }

    // JS `\b` e doar ASCII; `\b` din Java ar socoti și diacriticele litere (`ămax` ar înceta să fie „max”).
    private fun w(p: String) = Regex(p.replace(Regex("""\\b(?=[a-z0-9])"""), "(?<![A-Za-z0-9_])").replace("\\b", "(?![A-Za-z0-9_])"), RegexOption.IGNORE_CASE)

    private class Ab(val k: String, val n: String, val re: Regex?)
    // ordinea contează: prima regulă care se potrivește câștigă (`ABC` din q8j, apoi „Estimări” din q9v)
    private val ABC = listOf(
        Ab("str", "Streaming", w("""netflix|hbo|\bmax\b|disney|prime video|amazon prime|voyo|skyshowtime|apple tv|antena play|youtube premium|crunchyroll|paramount""")),
        Ab("muz", "Muzică și cărți", w("""spotify|deezer|tidal|apple music|youtube music|audible|storytel|bookbeat|kindle""")),
        Ab("clo", "Cloud și aplicații", w("""icloud|google one|dropbox|onedrive|microsoft|office|\b365\b|adobe|chatgpt|openai|claude|canva|notion|1password|bitwarden|vpn|duolingo|github|figma|evernote""")),
        Ab("tel", "Telefon și internet", w("""orange|vodafone|digi|telekom|\brcs\b|\bupc\b|internet|telefon|mobil""")),
        Ab("spo", "Sport și sănătate", w("""sal[aă]|fitness|gym|world class|stay fit|7card|esx|yoga|bazin|pilates|medical|regina maria|medlife|sanador""")),
        Ab("joc", "Jocuri", w("""playstation|ps plus|xbox|game pass|nintendo|steam|ea play|ubisoft""")),
        Ab("pre", "Presă", w("""ziar|gazeta|news|times|revista|libertatea|g4media|recorder|digi24|substack""")),
        Ab("fac", "Facturi", null), Ab("alt", "Altele", null), Ab("est", "Estimări", null),
    )
    private val KEYS = ABC.map { it.k }.toSet()

    /** `abCatOf`: facturile la „fac”, categoria salvată (alta decât „fac”), apoi regulile pe nume, altfel „alt”. */
    fun catOf(x: JsonObject): String {
        if (s(x, "g") == "fac") return "fac"
        val c = s(x, "cat")
        if (c != null && c in KEYS && c != "fac") return c
        val name = jsStr(x["n"])
        return ABC.firstOrNull { it.re?.containsMatchIn(name) == true }?.k ?: "alt"
    }

    /** `abMo`: cât costă pe lună; anualul se împarte la 12. */
    fun monthly(x: JsonObject): Double {
        val p = n(x, "p")
        return if (!(p > 0)) 0.0 else if (s(x, "g") == "sub" && s(x, "c") == "y") p / 12 else p
    }

    data class Pay(val id: String, val name: String, val v: Double, val yearly: Boolean, val d: String)
    data class Cat(val k: String, val pays: List<Pay>, val v: Double)

    /** `abData` (cu „Estimări” din q9v): categoriile și plățile lor, descrescător după sumă. [names] e `TYN`. */
    fun cats(items: List<JsonObject>, names: Map<String, String>): List<Cat> {
        val by = LinkedHashMap<String, MutableList<Pay>>(); val sums = HashMap<String, Double>()
        for (x in items) {
            val g = s(x, "g")
            if (!live(x) || (g != "sub" && g != "fac") || !(monthly(x) > 0)) continue
            val k = catOf(x); val v = monthly(x); val nm = jsStr(x["n"])
            val name = if (g == "fac") (names[s(x, "t")] ?: "Factură") + (if (nm.isNotEmpty()) " · $nm" else "") else nm
            by.getOrPut(k) { mutableListOf() }.add(Pay(s(x, "id") ?: "", name, v, s(x, "c") == "y", s(x, "d") ?: ""))
            sums[k] = (sums[k] ?: 0.0) + v
        }
        val l = by.map { (k, p) -> Cat(k, p.sortedByDescending { it.v }, sums[k]!!) }.toMutableList()
        val est = items.filter { live(it) && Agenda.amount(it) > 0 && s(it, "g") != "sub" && s(it, "g") != "fac" && n(it, "rep") > 0 }
        if (est.isNotEmpty()) {
            val p = est.map { Pay(s(it, "id") ?: "", Agenda.title(it, names), Agenda.amount(it) / n(it, "rep"), false, s(it, "d") ?: "") }.sortedByDescending { it.v }
            // un abonament pus de om la „Estimări” stă în același grup; site-ul ar face două
            val own = l.firstOrNull { it.k == "est" }?.also { l.remove(it) }?.pays.orEmpty(); val all = (p + own).sortedByDescending { it.v }
            l.add(Cat("est", all, all.fold(0.0) { a, b -> a + b.v }))
        }
        return l.sortedByDescending { it.v }
    }

    data class Sum(val sub: Double, val fac: Double, val est: Double) { val t get() = sub + fac + est }

    /** `moneySum` (q9v): abonamente, facturi și estimări (plățile rare, împărțite pe luni), pe lună. */
    fun sum(items: List<JsonObject>): Sum {
        val pos = items.filter { live(it) && Agenda.amount(it) > 0 }
        fun g(x: JsonObject) = s(x, "g")
        return Sum(
            pos.filter { g(it) == "sub" }.fold(0.0) { a, x -> a + monthly(x) },
            pos.filter { g(it) == "fac" }.fold(0.0) { a, x -> a + monthly(x) },
            pos.filter { g(it) != "sub" && g(it) != "fac" && n(it, "rep") > 0 }.fold(0.0) { a, x -> a + Agenda.amount(x) / n(x, "rep") },
        )
    }

    /** [changes]: abonamentul, prețul de dinainte, prețul de acum. */
    data class Total(val subs: Double, val bills: List<Pair<String, Double>>, val total: Double, val changes: List<Triple<JsonObject, Double, Double>>)

    /**
     * Datele din `moneyCard` („Pe lună, în total”); `null` fără abonamente și fără facturi cu sumă.
     * shortcut: cardul se arată oricui, ca pe site sub lansarea gratuită; `can("monthly_total")` din configurația serverului vine la etapa 6.
     */
    fun total(items: List<JsonObject>, today: LocalDate): Total? {
        val subs = items.filter { live(it) && s(it, "g") == "sub" }
        val bills = items.filter { live(it) && s(it, "g") == "fac" && Agenda.amount(it) > 0 }
        if (subs.isEmpty() && bills.isEmpty()) return null
        val ms = subs.fold(0.0) { a, x -> a + Agenda.monthly(x) }
        val by = LinkedHashMap<String, Double>()
        bills.forEach { by[s(it, "t") ?: ""] = (by[s(it, "t") ?: ""] ?: 0.0) + Agenda.amount(it) }
        val changes = subs.mapNotNull { x ->
            val l = (x["ph"] as? JsonArray)?.lastOrNull() as? JsonObject ?: return@mapNotNull null
            val d = s(l, "d")
            if (!Agenda.okDate(d) || ChronoUnit.DAYS.between(Agenda.pd(d!!), today) > 365 || n(l, "p") == n(x, "p")) null
            else Triple(x, n(l, "p"), n(x, "p"))
        }
        return Total(ms, by.toList(), ms + by.values.sum(), changes)
    }

    private val NUM = Regex("""[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?""")

    /** `budSet`: bugetul rotunjit; gol, negativ, text sau ≥ 10.000.000 dă 0. Restul cheilor din [bud] rămân. */
    fun budSet(bud: JsonObject?, key: String, raw: String): JsonObject {
        val m = LinkedHashMap<String, JsonElement>()
        m["inc"] = JsonPrimitive(0); m["fun"] = JsonPrimitive(0); bud?.let { m.putAll(it) }
        val t = raw.trim()
        val v = if (t.isEmpty()) 0.0 else if (NUM.matches(t)) t.toDouble() else Double.NaN
        val r = floor(v + 0.5) // Math.round
        m[key] = JsonPrimitive(if (r > 0 && r < 1e7) r.toLong() else 0L)
        return JsonObject(m)
    }

    /** Luna grea din `fcOpen` (q8a): cu o treime peste medie. */
    fun heavy(v: Double, avg: Double) = v > avg * 1.3

    data class Month(val d: LocalDate, val v: Double, val items: List<Pair<JsonObject, Double>>)

    /** `fcData`: plățile cunoscute pe următoarele 12 luni, totalul și media. Lunile grele: [heavy]. */
    fun forecast(items: List<JsonObject>, today: LocalDate): Triple<List<Month>, Double, Double> {
        val m0 = today.withDayOfMonth(1)
        val vs = DoubleArray(12); val its = List(12) { mutableListOf<Pair<JsonObject, Double>>() }
        fun put(d: LocalDate, v: Double, x: JsonObject) {
            val i = (d.year - m0.year) * 12 + d.monthValue - m0.monthValue
            if (i in 0..11 && v > 0) { vs[i] += v; its[i].add(x to v) }
        }
        for (x in items) {
            val ds = s(x, "d"); val p = Agenda.amount(x)
            if (!live(x) || !Agenda.okDate(ds) || !(p > 0)) continue
            val ad = n(x, "ad").toInt(); val g = s(x, "g")
            val st = if (g == "sub") (if (s(x, "c") == "y") 12.0 else 1.0) else if (g == "fac") 1.0 else n(x, "rep")
            var d = Agenda.pd(ds!!)
            for (k in 0..12) {
                put(d, p, x)
                if (st == 0.0 || abs(st) > 3e6) break // fără repetare sau dincolo de ce poate arăta o dată
                d = Agenda.addMonths(d, st.toInt(), ad)
            }
        }
        val months = (0..11).map { Month(Agenda.addMonths(m0, it, 1), vs[it], its[it]) }
        val tot = months.fold(0.0) { a, m -> a + m.v }
        return Triple(months, tot, tot / 12)
    }

    data class Bubble(val x: Double, val y: Double, val r: Double)

    /** `abPack`: așază cercurile de raze [radii] în jurul lui (cx, cy), fără suprapuneri, în cercul de rază [lim]; deterministă, 260 de iterații. */
    fun pack(radii: List<Double>, cx: Double, cy: Double, lim: Double): List<Bubble> {
        if (radii.isEmpty()) return emptyList()
        val px = DoubleArray(radii.size) { cx + cos(it * 2.4) * 8 * sqrt(it.toDouble()) }
        val py = DoubleArray(radii.size) { cy + sin(it * 2.4) * 8 * sqrt(it.toDouble()) }
        val pr = radii.toDoubleArray()
        for (it in 0 until 260) {
            if (it < 140) for (a in px.indices) { px[a] += (cx - px[a]) * .03; py[a] += (cy - py[a]) * .03 }
            for (i in px.indices) for (j in i + 1 until px.size) {
                val dx = px[j] - px[i]; val dy = py[j] - py[i]; val d = hypot(dx, dy).let { if (it == 0.0) .01 else it }; val m = pr[i] + pr[j] + 4
                if (d < m) { val k = (m - d) / 2 / d; px[i] -= dx * k; py[i] -= dy * k; px[j] += dx * k; py[j] += dy * k }
            }
        }
        val rr = px.indices.maxOf { hypot(px[it] - cx, py[it] - cy) + pr[it] }
        val k = if (rr > lim) lim / rr else 1.0
        return px.indices.map { Bubble(if (k == 1.0) px[it] else cx + (px[it] - cx) * k, if (k == 1.0) py[it] else cy + (py[it] - cy) * k, pr[it] * k) }
    }
}
