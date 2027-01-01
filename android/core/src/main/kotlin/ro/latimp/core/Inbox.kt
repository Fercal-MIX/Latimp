package ro.latimp.core

import java.time.LocalDate
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Citirea unui mesaj partajat: `ltParse` cu `ltDate`, `ltAmount`, `LKW` și `LSUB` (q9x). Verificat cu `inbox-cases.json`, generat din codul site-ului.
 * În JavaScript `\b`, `\d` și `/i` țin doar de ASCII, iar în Java și pe Android nu (și nici la fel între ele), deci clasele sunt scrise explicit,
 * iar `/i` înseamnă textul trecut prin [fold]. Textul e ostil: fără repetări una într-alta.
 */
object Inbox {
    /** Cât se citește dintr-un mesaj. */
    const val MAX = 4000
    private const val W = "[A-Za-z0-9_]"
    private const val WS = ItemRules.WS

    internal fun rx(js: String) = Regex(js.replace("\\b", "(?:(?<=$W)(?!$W)|(?<!$W)(?=$W))").replace("\\d", "[0-9]").replace("\\s", "[$WS]"))

    private val LKW = listOf(
        Triple("""\b(enel|e-?on|electrica|ppc|hidroelectrica|energie electric|curent electric|cez)\b""", "fac", "cur"), Triple("""\b(engie|gaz natural|distrigaz|gaz)\b""", "fac", "gaz"),
        Triple("""\b(apa nova|apavital|compania de ap|ap[aă] canal|apă|apa)\b""", "fac", "apa"), Triple("""\b(digi|rcs|rds|orange|vodafone|telekom|internet|cablu|tv)\b""", "fac", "net"),
        Triple("""\b(chiri[ae])\b""", "fac", "chi"), Triple("""\b(între[tț]inere|asocia[tț]ia de proprietari)\b""", "fac", "int"),
        Triple("""\b(rca)\b""", "auto", "rca"), Triple("""\b(itp|inspec[tț]ia tehnic)""", "auto", "itp"), Triple("""\b(rovinie?t)""", "auto", "rov"),
        Triple("""\b(pa[sș]aport)""", "doc", "pas"), Triple("""\b(buletin|carte(a)? de identitate)\b""", "doc", "ci"), Triple("""\b(permis(ul)? de conducere)\b""", "doc", "pc"),
        Triple("""\b(impozit)\b""", "fis", "imp"), Triple("""\b(declara[tț]ia unic)""", "fis", "du"), Triple("""\b(pad|asigurarea locuin)""", "casa", "pad"),
        Triple("""\b(stomatolog|dentist)\b""", "san", "den"), Triple("""\b(analize)\b""", "san", "anl"),
        Triple("""\b(zi(ua)? de na[sș]tere|aniversar)""", "per", "zi"),
    ).map { (re, g, t) -> Triple(rx(re), g, t) }
    private val LSUB = rx("""\b(netflix|spotify|hbo|max|disney\+?|youtube premium|apple (music|tv|one)|icloud|google one|amazon prime|prime video|voyo|skyshowtime|chatgpt|microsoft 365|xbox|playstation|canva|dropbox|deezer|audible|storytel)\b""")
    private val YEARLY = rx("""\b(anual|pe an|yearly|annual)\b""")
    private val BRAND = rx("""\b(enel|e-?on|electrica|ppc|hidroelectrica|engie|digi|rcs|orange|vodafone|telekom|apa nova|apavital)\b""")
    // pe textul neschimbat: numele începe cu literă mare
    private val BIRTHDAY = rx("""\b[Zz]iua\s+(?:lui\s+|ei\s+)?([A-ZĂÂÎȘȚ][a-zăâîșț]+)""")
    private val NOT_BIRTHDAY = rx("""\bziua\s+(de|în|in|cu)\b""")
    private val WHOSE = rx("""\b(?:lui|ei|pentru)\s+([A-ZĂÂÎȘȚ][a-zăâîșț]+)""")
    private val URL = Regex("https?://[^$WS]+")
    private val INITIAL = Regex("(?<!$W)[a-z]")

    private val NEAR_DATE = rx("""scaden|p[aâ]n[aă] (la|pe|în)|expir|valabil|termen|data limit|due""")
    private val DMY = rx("""\b(\d{1,2})[./-](\d{1,2})[./-](\d{2,4})\b""")
    private val YMD = rx("""\b(\d{4})-(\d{2})-(\d{2})\b""")
    internal val MONTHS = listOf("ian", "feb", "mar", "apr", "mai", "iun", "iul", "aug", "sep", "oct", "noi", "dec")
    private val WRITTEN = rx("""\b(\d{1,2})\s+(${MONTHS.joinToString("|")})[a-zăâîșț]*\.?(\s+(\d{4}))?""")

    private val NEAR_AMOUNT = rx("""total|de plat|sum[aă]|valoare|pre[tț]|cost""")
    // Site-ul reia căutarea de la fiecare cifră, deci „111.111.111…” ia timp pătratic. Aici se sar începuturile care dau ceva doar dacă ar fi dat și unul de mai devreme
    // (mijlocul unui număr, un grup de trei cifre din interiorul lui): același rezultat, timp liniar.
    private val AMOUNT = rx("""((?:(?<=\d)\d{3}|(?<=\d[.$WS])\d{1,2}|(?<!\d)(?<!\d[.$WS])\d{1,3})(?:[.$WS]\d{3})*(?:[.,]\d{1,2})?|(?<!\d)\d+(?:[.,]\d{1,2})?)\s*(lei|ron)\b""")
    private val DECIMALS = rx("""[.,]\d{1,2}\z""")
    private val THOUSANDS = rx("""[.,](?=\d{3}\b)""")

    /** Literele mici ale lui `/i` din JavaScript: ASCII și cele cinci românești din expresii; aceeași lungime, deci aceleași poziții. */
    private fun fold(s: String) = String(CharArray(s.length) { i -> s[i].let { if (it in 'A'..'Z' || it in "ĂÂÎȘȚ") it.lowercaseChar() else it } })
    private fun capitals(s: String) = s.replace(INITIAL) { it.value.uppercase() }
    /** Găsirea cea mai apropiată de cuvântul-cheie; fără el, prima. */
    private fun <T> pick(found: List<Pair<Int, T>>, near: MatchResult?): T? =
        (if (near == null) found.firstOrNull() else found.minByOrNull { abs(it.first - near.range.first) })?.second

    /** `ltDate`: data ca `fmt` (anul fără zerouri în față) sau "". */
    private fun date(low: String, today: LocalDate): String {
        fun day(y: Int, m: String, d: String) = runCatching { LocalDate.of(if (y < 100) y + 1900 else y, m.toInt(), d.toInt()) }.getOrNull() // anii 0..99, ca în `new Date`
        val found = mutableListOf<Pair<Int, LocalDate>>()
        for (m in DMY.findAll(low)) { val (d, mo, y) = m.destructured; day(y.toInt().let { if (it < 100) it + 2000 else it }, mo, d)?.let { found += m.range.first to it } }
        for (m in YMD.findAll(low)) { val (y, mo, d) = m.destructured; day(y.toInt(), mo, d)?.let { found += m.range.first to it } }
        for (m in WRITTEN.findAll(low)) {
            val (d, name, _, y) = m.destructured; val mo = "${MONTHS.indexOf(name) + 1}"
            var r = day(if (y.isEmpty()) today.year else y.toInt(), mo, d)
            if (r != null && y.isEmpty() && r < today.minusDays(15)) r = day(today.year + 1, mo, d)
            r?.let { found += m.range.first to it }
        }
        return pick(found, NEAR_DATE.find(low))?.toString()?.trimStart('0') ?: ""
    }

    /** `ltAmount`: suma în lei, cu două zecimale; `null` dacă nu e niciuna. */
    private fun amount(low: String): Double? = pick(AMOUNT.findAll(low).mapNotNull { m ->
        val v = m.groupValues[1].filterNot { it in WS }
        val n = (if (DECIMALS.containsMatchIn(v)) v.replace(THOUSANDS, "").replaceFirst(",", ".") else v.filter { it in '0'..'9' }).toDoubleOrNull()
        n?.takeIf { it > 0 && it < 1e6 }?.let { m.range.first to it }
    }.toList(), NEAR_AMOUNT.find(low))?.let { ItemRules.round(it * 100) / 100 }

    /** `ltParse`: propunerea de termen din [raw] (cel mult 4000 de caractere). `d` și `p` sunt "" când lipsesc; ca pe site, `d` poate fi o dată pe care [Agenda.okDate] o refuză (anul 126). NUL se scoate (site-ul îl păstrează): serverul îl refuză în stare, deci un singur termen cu el ar opri copia întregii agende. */
    fun parse(raw: String, today: LocalDate): JsonObject {
        val s = raw.replace("\u0000", "").take(MAX); val low = fold(s)
        var g = "per"; var t = "alt"; var n = ""; var rep = 0; var d = date(low, today)
        val more = mutableMapOf<String, JsonPrimitive>()
        val sub = LSUB.find(low)
        val birthday = BIRTHDAY.find(s)?.takeUnless { NOT_BIRTHDAY.containsMatchIn(fold(it.value)) }
        if (sub != null) {
            g = "sub"; t = "sub"; n = capitals(s.substring(sub.range))
            more["e"] = JsonPrimitive("📦"); more["c"] = JsonPrimitive(if (YEARLY.containsMatchIn(low)) "y" else "m")
            if (d.isEmpty()) d = today.plusDays(30).toString()
        } else {
            if (birthday != null) t = "zi" else LKW.firstOrNull { it.first.containsMatchIn(low) }?.let { g = it.second; t = it.third }
            when {
                g == "fac" -> n = BRAND.find(low)?.let { capitals(s.substring(it.range)) } ?: ""
                g == "auto" -> rep = if (t == "itp") 24 else 12
                g != "per" -> rep = ItemRules.XT[g]?.firstOrNull { it.first == t }?.second ?: 0
                t == "alt" -> n = s.split("\n").map(ItemRules::jsTrim).firstOrNull { it.length > 2 && !it.startsWith("http:") && !it.startsWith("https:") } ?: ""
                else -> { rep = 12; more["auto"] = JsonPrimitive(true); n = (birthday ?: WHOSE.find(s))?.groupValues?.get(1) ?: "" }
            }
        }
        return JsonObject(mapOf(
            "g" to JsonPrimitive(g), "t" to JsonPrimitive(t), "n" to JsonPrimitive(n.take(60)), "d" to JsonPrimitive(d), "p" to (amount(low)?.let(ItemRules::num) ?: JsonPrimitive("")),
            "rep" to JsonPrimitive(rep), "note" to JsonPrimitive(URL.find(s)?.value?.take(300) ?: ""),
        ) + more)
    }

    /**
     * `inboxSave`: propunerea [o] devine termen (fără sumă goală), iar exemplele ies. Apoi `roll`, ca la desenarea de pe site: un termen auto primește mașina, o dată trecută care se repetă merge înainte.
     * shortcut: `inboxSave` are și limita FREE_ITEMS și gate("cat_extra"); aici sunt deschise, ca în `ItemRules.save`; etapa 6.
     */
    fun add(state: JsonObject, o: JsonObject, id: String, today: LocalDate): JsonObject {
        val x = JsonObject(mapOf("id" to JsonPrimitive(id)) + o.filterNot { (k, v) -> k == "p" && v == JsonPrimitive("") })
        val items = (state["items"] as? JsonArray).orEmpty().filterNot { it is JsonObject && Agenda.isEx(it) }
        return Agenda.roll(JsonObject(state + ("items" to JsonArray(items + x))), today)
    }
}
