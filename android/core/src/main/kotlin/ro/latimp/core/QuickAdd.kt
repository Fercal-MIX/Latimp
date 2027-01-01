package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** „Adaugă din text”: `qaParse`, `qaDate`, `QK` și `qaGo` (q3c). Verificat cu `quick-cases.json`, generat din codul site-ului. Se citește pe telefon, nu se trimite nicăieri.
 * Diferențe voite, fiecare cu testul ei: o sumă nu e niciodată dată sau an, „de lei”, miile cu punct, virgulă sau spațiu, anii care nu pot fi, instalația de gaz,
 * casco și revizia centralei, iar în nume nu rămân bucăți din cuvântul tipului sau legătura dinaintea datei și a sumei („Ta pe” din „Rovinieta pe 12 martie”). */
object QuickAdd {
    /** `d` e `null` când data lipsește sau nu există în calendar, `p` când nu e nicio sumă; `note` = ce nu poate fi numele unei mașini. */
    data class Found(val g: String, val t: String, val n: String, val d: LocalDate?, val p: Double?, val note: String = "")

    private const val MAX = 120
    private fun k(re: String, g: String, t: String) = Triple(Inbox.rx(re), g, t)
    /** `QK`: primul cuvânt găsit, în ordinea aceasta, dă grupul și tipul. */
    private val QK = listOf(
        k("""reviz[a-z]* instalati(a|e|ei) (de )?gaz""", "casa", "rgz"), k("""reviz[a-z]* (la )?central""", "casa", "cen"), // înainte de „revizie”, care e a mașinii
        k("""\brca\b""", "auto", "rca"), k("""\bcasco\b""", "auto", "cas"), k("""\bitp\b""", "auto", "itp"), k("""rovinie""", "auto", "rov"), k("""schimb(ul)? de ulei|\bulei\b""", "auto", "ulei"), k("""\breviz""", "auto", "rev"),
        k("""abonament (mobil|telefon)|\bvodafone\b|\btelekom\b""", "fac", "tel"), k("""\bcurent|\benel\b|electrica|\be\.?on\b|hidroelectrica|\bppc\b""", "fac", "cur"), k("""instalati(a|e|ei) de gaz""", "casa", "igz"), k("""\bgaz(ul)?\b|\bengie\b""", "fac", "gaz"),
        k("""\bapa\b|apa nova""", "fac", "apa"), k("""internet|\bdigi\b|\brcs\b|\btv\b""", "fac", "net"), k("""\bchiri""", "fac", "chi"), k("""intretinere""", "fac", "int"),
        k("""netflix|spotify|\bhbo\b|\bmax\b|disney|youtube|icloud|google one|prime video|\bsala\b|abonament""", "sub", "sub"),
        k("""central""", "casa", "cen"), k("""\bpad\b""", "casa", "pad"), k("""cos(ul)? de fum""", "casa", "cos"), k("""aer conditionat""", "casa", "acd"),
        k("""\bimpozit""", "fis", "imp"), k("""declaratia unica""", "fis", "du"),
        k("""pasaport""", "doc", "pas"), k("""buletin|carte(a)? de identitate""", "doc", "ci"), k("""\bpermis""", "doc", "pc"), k("""\bcard(ul)?\b""", "doc", "cb"),
        k("""dentist|stomatolog""", "san", "den"), k("""\banalize""", "san", "anl"), k("""oftalmolog""", "san", "ofl"), k("""\bvaccin""", "san", "vac"), k("""deparazit""", "san", "dep"), k("""veterinar""", "san", "vet"),
        k("""onomastic""", "per", "onom"), k("""ziua (lui|ei)\b|\bziua\b|zi de nastere|\bla multi ani\b""", "per", "zi"), k("""aniversar""", "per", "anv"), k("""concert|spectacol|\bmeci\b|festival""", "per", "ev"), k("""programare|\bdoctor""", "per", "prog"),
    )
    /** Miile în grupe de trei, dar nu lipite de o dată: „12.03.450 lei” și „12.03 450 lei” sunt 450. Cu spațiu, prima grupă are cel mult două cifre: „Peugeot 208 450 lei” e 450. */
    private const val NUM = """((?<![0-9.,:/-])(?<! ora )[1-9]\d?(?: \d{3})+(?:[.,]\d{1,2})?|(?<![0-9.,])[1-9]\d{0,2}(?:(?:\.\d{3})+(?:,\d{1,2})?|(?:,\d{3})+(?:\.\d{1,2})?)|\d+(?:[.,]\d{1,2})?)"""
    private val PRICE = Inbox.rx("""$NUM ?(?:de )?(?:lei|ron)\b""")
    private val AMOUNT = Inbox.rx("""$NUM ?(?:de )?(?:(?:lei|ron|euro|eur|dolari|dolar|usd|lire|gbp|franci|chf)\b|[€$£](?!\d))|[€$£] ?$NUM""") // „2028 $50”: semnul e al lui 50
    private val THOUSANDS = Inbox.rx("""[.,]\d{3}""")
    private val YEARS = 1900..2100
    private val DAYS = listOf("poimaine" to 2L, "maine" to 1L, "azi" to 0L).map { (w, n) -> Inbox.rx("\\b$w\\b") to n }
    private val AFTER = Inbox.rx("""\b(peste|in) (\d{1,3}) (zile|zi|saptamani|saptamana|luni|luna|ani|an)\b""")
    private val WRITTEN = Inbox.rx("""\b(\d{1,2}) ?(ianuarie|februarie|martie|aprilie|mai|iunie|iulie|august|septembrie|octombrie|noiembrie|decembrie|ian|feb|mar|apr|iun|iul|aug|sept|sep|oct|noi|nov|dec)\.?(?: (\d{4}))?\b""")
    private val DIGITS = Inbox.rx("""\b(\d{1,2})[./-](\d{1,2})(?:[./-](\d{4}|\d{2}))?\b""")
    private val SPACES = Inbox.rx("""\s+""")
    private val LEAD = Inbox.rx("""^([Pp][Ee]|[Ll][Aa]|[Dd][Ee]|[Pp][Ee][Nn][Tt][Rr][Uu]|[Ll][Uu][Ii]|[Ee][Ii])\s+""") // `/i` din JavaScript ține aici doar de ASCII, iar pe Android nu

    private val LINK = Inbox.rx("""(?:\b(?:expira|scade|scadent|scadenta|valabil|valabila|pana|pe|la|in|din|de|data|cu) )+$""")
    private val FILLER = Inbox.rx("""(?:[\d\s€$£.,;:/()-]|\b(?:de|lei|ron|euro|eur|dolari|dolar|usd|lire|gbp|franci|chf|masin[a-z]*|costa?|pret|schimb|si|rca|itp|casco)\b)+""")

    /** Ca `new Date(y,m,d)`: ziua care nu există în lună trece în luna următoare. */
    private fun roll(y: Int, m: Int, d: Int): LocalDate = LocalDate.of(y, m, 1).plusDays(d - 1L)

    /** `mk` din `qaDate`: fără an, prima dată de azi înainte; `null` dacă nu există în calendar. */
    private fun day(d: Int, m: Int, year: Int?, today: LocalDate): LocalDate? {
        if (m !in 1..12 || d !in 1..31) return null
        if (year == null) {
            if (m == 2 && d == 29) return generateSequence(today.year) { it + 1 }.map { roll(it, 2, 29) }.first { it.monthValue == 2 && it >= today }
            return roll(today.year, m, d).takeIf { it.monthValue == m }?.let { if (it < today) it.plusYears(1) else it }
        }
        return roll(year, m, d).takeIf { it.monthValue == m }
    }

    private fun value(v: String): Double = v.replace(" ", "").let { n -> THOUSANDS.find(n)?.let { n.replace(it.value.take(1), "") } ?: n }.replace(',', '.').toDouble()

    private fun date(today: LocalDate, birthday: Boolean, take: (Regex) -> MatchResult?): LocalDate? {
        for ((re, n) in DAYS) if (take(re) != null) return today.plusDays(n)
        take(AFTER)?.let { m ->
            val n = m.groupValues[2].toInt(); val u = m.groupValues[3]
            return when {
                u.startsWith("zi") -> today.plusDays(n.toLong())
                u.startsWith("sapt") -> today.plusDays(7L * n)
                u.startsWith("lun") -> Agenda.addMonths(today, n, 0)
                else -> roll(today.year + n, today.monthValue, today.dayOfMonth)
            }
        }
        take(WRITTEN)?.let { m -> val (d, name, y) = m.destructured; return day(d.toInt(), Inbox.MONTHS.indexOf(name.take(3).let { if (it == "nov") "noi" else it }) + 1, y.toIntOrNull()?.takeIf { it in YEARS }, today) }
        take(DIGITS)?.let { m ->
            val (d, mo, y) = m.destructured
            val year = when {
                y.isEmpty() -> null
                y.length == 4 -> y.toInt().takeIf { it in YEARS } ?: return null
                2000 + y.toInt() <= today.year + 50 -> 2000 + y.toInt()
                birthday -> 1900 + y.toInt()
                else -> return null
            }
            return day(d.toInt(), mo.toInt(), year, today)
        }
        return null
    }

    /** `qaParse`: numele e ce rămâne din text după sumă, dată și cuvântul care a dat tipul (la abonamente cuvântul e chiar numele). [cars]: mașinile din agendă, una poate avea numele doar din cifre. */
    fun parse(raw: String, today: LocalDate, cars: List<JsonElement> = emptyList()): Found {
        val o = ItemRules.jsTrim(raw.replace(SPACES, " ")).take(MAX); val s = AgendaView.dia(o)
        val used = BooleanArray(maxOf(o.length, s.length))
        fun take(re: Regex, from: String = s) = re.find(from)?.also { m -> ((LINK.find(s.take(m.range.first)) ?: m).range.first..m.range.last).forEach { used[it] = true } }
        fun word(re: Regex) = re.find(s)?.also { m -> // și restul cuvântului: regulile sunt rădăcini
            var a = m.range.first; var b = m.range.last
            while (a > 0 && s[a - 1] in 'a'..'z') a--
            while (b < s.lastIndex && s[b + 1] in 'a'..'z') b++
            used.fill(true, a, b + 1)
        }
        val p = take(PRICE)?.let { value(it.groupValues[1]) }
        val (_, g, t) = QK.firstOrNull { (re, g, _) -> (if (g == "sub") re.find(s) else word(re)) != null } ?: Triple(null, "per", "alt")
        val dates = s.replace(AMOUNT) { " ".repeat(it.value.length) } // aceeași lungime: numele se taie după poziții
        val d = date(today, t == "zi") { take(it, dates) }
        val left = o.filterIndexed { i, _ -> !used[i] }.replace(SPACES, " ").trim { it in ItemRules.WS || it in ",.;:–-" }
        val n = ItemRules.jsTrim(left.replaceFirst(LEAD, "")).take(40).let { it.take(1).uppercase() + it.drop(1) }
        return if (g == "auto" && FILLER.matches(AgendaView.dia(n)) && ItemRules.findCar(cars, n) == null) Found(g, t, "", d, p, n) else Found(g, t, n, d, p)
    }

    /** Ciorna din `qaGo`: formularul nou al tipului, cu ce s-a citit peste el. `fromText` ascunde rândul și arată avertizarea; `ItemRules.save` nu îl scrie. */
    fun draft(f: Found, today: LocalDate): JsonObject = JsonObject(ItemRules.draftNew(f.g, f.t, today) + mapOf(
        "n" to JsonPrimitive(f.n), "d" to JsonPrimitive(f.d?.toString() ?: ""), "p" to (f.p?.let(ItemRules::num) ?: JsonPrimitive("")), "note" to JsonPrimitive(f.note), "fromText" to JsonPrimitive(1)))
}
