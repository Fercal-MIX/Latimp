package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Oracolul `quick-cases.json` vine din `qaGo` și `qaParse` ale site-ului. Grupul, tipul, data și prețul trebuie să fie ca pe site, în afară de cazurile din `declared`.
 * Numele site-ului sunt uneori resturi de cuvinte („Ta” din „Rovinieta”), deci cele care diferă stau în `quick-names.json`: [textul, numele de pe site, numele de aici, ce trece în notă].
 * Lista se citește cu ochii înainte de commit. Refacerea: `gradle -p android :core:test --tests '*QuickAddTest'` scrie lista de acum în `android/core/build/quick-names.json` când nu mai e aceeași;
 * se copiază peste `android/core/src/test/resources/quick-names.json`, iar `git diff` arată numele schimbate.
 */
class QuickAddTest {
    private val cases = Json.parseToJsonElement(javaClass.getResource("/web/quick-cases.json")!!.readText()).jsonArray.map { it.jsonObject }
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content

    private val names = javaClass.getResource("/quick-names.json")!!.readText()

    /** `auto: false` e totuna cu lipsa lui: `ItemRules.save` îl calculează din nou. Numele și nota se compară separat. */
    private fun plain(o: JsonObject) = JsonObject(o.filterNot { (k, v) -> k == "n" || k == "note" || k == "auto" && v == JsonPrimitive(false) })

    private fun found(g: String, t: String, n: String, d: String?, p: Double?, note: String = "") = QuickAdd.Found(g, t, n, d?.let(LocalDate::parse), p, note)

    /**
     * Diferențele voite față de site, pe textul exact, cu rezultatul scris de mână (azi = 2027-01-01): o sumă nu e dată sau an, miile cu punct sau virgulă, anul doar între 1900 și 2100,
     * „instalația de gaz” nu e factură. Casco e un tip al mașinii. Un caz nou care diferă pică testul.
     */
    private val declared = mapOf(
        "Casco 12 martie 1200 lei" to found("auto", "cas", "", "2027-03-12", 1200.0),
        "RCA 12 martie 2500 lei" to found("auto", "rca", "", "2027-03-12", 2500.0),
        "Bon 5 mai 1500 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.0),
        // anii
        "12 martie 0050" to found("per", "alt", "", "2027-03-12", null), "Vizita 12 martie 0050" to found("per", "alt", "Vizita", "2027-03-12", null), "RCA 12 martie 0050 450 lei" to found("auto", "rca", "", "2027-03-12", 450.0),
        "12 martie 0999" to found("per", "alt", "", "2027-03-12", null), "Vizita 12 martie 0999" to found("per", "alt", "Vizita", "2027-03-12", null), "RCA 12 martie 0999 450 lei" to found("auto", "rca", "", "2027-03-12", 450.0),
        "12 martie 0999  curent  ." to found("fac", "cur", "", "2027-03-12", null),
        // miile
        "1.500 lei" to found("per", "alt", "", null, 1500.0), "Bon 1.500 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 1500.0), "Bon 5 mai 1.500 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.0),
        "1.500,50 lei" to found("per", "alt", "", null, 1500.5), "Bon 1.500,50 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 1500.5), "Bon 5 mai 1.500,50 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.5),
        "1 500 lei" to found("per", "alt", "", null, 1500.0), "Bon 1 500 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 1500.0), "Bon 5 mai 1 500 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.0),
        "RCA 12 martie 27 450 lei" to found("auto", "rca", "", "2027-03-12", 27450.0), // două cifre după lună nu sunt an nici pe site, deci sunt mii
        "45,505 lei" to found("per", "alt", "", null, 45505.0), "Bon 45,505 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 45505.0), "Bon 5 mai 45,505 lei" to found("per", "alt", "Bon", "2027-05-05", 45505.0),
        "45,505 lei 12 march" to found("per", "alt", "12 march", null, 45505.0),
        "31 aprilie 12,5 1.500,50 lei întreținere oftalmolog rca" to found("auto", "rca", "12,5 întreținere oftalmolog", null, 1500.5),
        "5.6 și 7 august 29 feb 2028 1.500,50 lei ziua ei festival 12/03/2027 12 march" to found("per", "zi", "5.6 și 29 feb 2028 festival 12/03/2027 1", "2027-08-07", 1500.5),
        // instalația de gaz
        "festival  :  .  in 1 an  instalația de gaz  12 martie 0999  ," to found("casa", "igz", "Festival : . 12 martie 0999", "2028-01-01", null),
        "12 octombrie instalația de gaz permis Ștefan 31 aprilie" to found("casa", "igz", "Permis Ștefan 31 aprilie", "2027-10-12", null),
        "Ana instalația de gaz 5 mai 40 lei" to found("casa", "igz", "Ana", "2027-05-05", 40.0), "Ana instalatie de gaz 5 mai 40 lei" to found("casa", "igz", "Ana", "2027-05-05", 40.0),
        "(instalația de gaz!) Ana" to found("casa", "igz", "(!) Ana", null, null), "(instalatie de gaz!) Ana" to found("casa", "igz", "(!) Ana", null, null),
        
    ) + listOf("xinstalația de gaz", "xinstalatie de gaz", "ăinstalația de gaz", "ăinstalatie de gaz", "instalația de gaz", "INSTALAȚIA DE GAZ", "instalaţia de gaz", "instalatia de gaz", "instalatie de gaz", "INSTALATIE DE GAZ").associateWith { found("casa", "igz", "", null, null) }

    @Test fun quickAddMatchesWebOracle() {
        val seen = mutableSetOf<String>(); val renamed = linkedMapOf<String, JsonArray>()
        val wrong = cases.filter { it["cur"] is JsonObject }.mapNotNull { c ->
            val text = str(c["text"]); val today = LocalDate.parse(str(c["today"])); val f = QuickAdd.parse(text, today); val got = QuickAdd.draft(f, today)
            val same = plain(got) == plain(c["cur"]!!.jsonObject) && (f.d == null) == (c["toast"] !is JsonNull)
            val want = declared[text]?.also { seen += text }
            if (want == null && f.n != str(c["cur"]!!.jsonObject["n"])) renamed += text to JsonArray(listOf(c["text"]!!, c["cur"]!!.jsonObject["n"]!!) + listOfNotNull(f.n, f.note.ifEmpty { null }).map(::JsonPrimitive))
            if (if (want == null) same else !same && f == want) null else "${c["today"]} $text\n  site: ${c["cur"]}\n  aici: $got\n  voit: $want"
        }
        assertEquals("${wrong.size} din ${cases.size}:\n${wrong.take(15).joinToString("\n")}", 0, wrong.size)
        assertEquals("diferențe declarate fără caz", emptySet<String>(), declared.keys - seen)
        val now = renamed.values.joinToString(",\n", "[\n", "\n]\n")
        if (now != names) java.io.File("build").apply { mkdirs() }.resolve("quick-names.json").writeText(now)
        assertEquals("numele din text s-au schimbat: citește build/quick-names.json", names, now)
    }

    // Aceleași reguli, scrise de mână: mai multe sume și date, fără diacritice și cu sedilă, 29 februarie, „in 2 luni” pe 31.
    @Test fun hardTexts() {
        val newYear = LocalDate.of(2027, 1, 1)
        fun check(text: String, g: String, t: String, n: String, d: String?, p: Double?, today: LocalDate = newYear) = assertEquals(text, found(g, t, n, d, p), QuickAdd.parse(text, today))
        check("RCA 12 martie 450 lei", "auto", "rca", "", "2027-03-12", 450.0)
        check("plătit 100 lei, rest 250 lei pe 15 ianuarie", "per", "alt", "Plătit , rest 250 lei", "2027-01-15", 100.0)
        check("5.6 și 7 august", "per", "alt", "5.6 și", "2027-08-07", null)
        for (s in listOf("pașaport", "paşaport", "pasaport", "PAŞAPORT")) check("$s Ana 9 septembrie 2031", "doc", "pas", "Ana", "2031-09-09", null)
        check("Vizita 29 februarie", "per", "alt", "Vizita", "2028-02-29", null); check("Vizita 29 feb 2027", "per", "alt", "Vizita", null, null)
        check("Vizita 29 februarie", "per", "alt", "Vizita", "2028-02-29", null, LocalDate.of(2028, 2, 29)); check("Vizita 29 februarie", "per", "alt", "Vizita", "2032-02-29", null, LocalDate.of(2028, 3, 1))
        check("Vizita in 2 luni", "per", "alt", "Vizita", "2027-02-28", null, LocalDate.of(2026, 12, 31)); check("Vizita în 1 lună", "per", "alt", "Vizita", "2027-02-28", null, LocalDate.of(2027, 1, 31))
        check("Vizita peste 1 an", "per", "alt", "Vizita", "2029-03-01", null, LocalDate.of(2028, 2, 29))
    }

    // Ce site-ul citește greș fără să spună: sume luate drept dată sau an, „de lei”, miile, valuta.
    @Test fun amountsAreNotDates() {
        fun check(text: String, g: String, t: String, n: String, d: String?, p: Double?) = assertEquals(text, found(g, t, n, d, p), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        check("Pâine 5.12 lei", "per", "alt", "Pâine", null, 5.12)
        check("Netflix 10.12 lei 5.3", "sub", "sub", "Netflix", "2027-03-05", 10.12)
        check("Digi 40.10 lei 12.03", "fac", "net", "", "2027-03-12", 40.1)
        check("avans 200 lei, rest 12 martie 1200 lei", "per", "alt", "Avans , rest 1200 lei", "2027-03-12", 200.0)
        for (a in listOf("1200 lei", "1200 de lei", "1.200 lei", "1,200 lei", "1.200,00 de lei", "1200 ron", "1200lei")) { check("RCA 12 martie $a", "auto", "rca", "", "2027-03-12", 1200.0); check("RCA $a 12 martie", "auto", "rca", "", "2027-03-12", 1200.0) }
        check("RCA 12 martie 450 de lei", "auto", "rca", "", "2027-03-12", 450.0)
        check("RCA 1.234.567,89 lei", "auto", "rca", "", null, 1234567.89); check("RCA 45.50 lei", "auto", "rca", "", null, 45.5)
        // data cu puncte, lipită de sumă, nu dă mii
        for (s in listOf("RCA 12.03.450 lei", "RCA 12.03 450 lei", "RCA 12.03,450 lei", "RCA 12/03 450 lei", "RCA 12.03.2027 450 lei")) check(s, "auto", "rca", "", "2027-03-12", 450.0)
        check("RCA 12.03.1200 lei", "auto", "rca", "", "2027-03-12", 1200.0)
        // valuta: niciodată an sau dată, nici preț în lei; rămâne în nume
        for (a in listOf("2000 euro", "2000 EUR", "2000 de euro", "2000 €", "2000€", "€2000", "2000 usd", "10.12 dolari", "$10.12")) check("Vizita 12 martie $a", "per", "alt", "Vizita $a", "2027-03-12", null)
        check("Vizita 10.12 euro 5.3", "per", "alt", "Vizita 10.12 euro", "2027-03-05", null)
    }

    @Test fun yearsThatCannotBe() {
        fun check(text: String, t: String, n: String, d: String?) = assertEquals(text, found("per", t, n, d, null), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        check("Bon 12 martie 1200", "alt", "Bon", "2027-03-12"); check("Bon 12 martie 2101", "alt", "Bon", "2027-03-12"); check("Bon 12 martie 2100", "alt", "Bon", "2100-03-12"); check("ziua Anei 12 martie 1900", "zi", "Anei", "1900-03-12")
        for (y in listOf("2207", "1899", "0050")) check("Bon 12.03.$y", "alt", "Bon", null)
        // anul din două cifre: cu peste 50 de ani înainte, la o zi de naștere e secolul trecut, altfel nu e sigur
        check("ziua Anei 5.5.90", "zi", "Anei", "1990-05-05"); check("ziua Anei 5.5.78", "zi", "Anei", "1978-05-05"); check("ziua Anei 5.5.77", "zi", "Anei", "2077-05-05"); check("Bon 5.5.90", "alt", "Bon", null); check("Bon 5.5.28", "alt", "Bon", "2028-05-05")
    }

    // Cuvântul întreg care a dat tipul și legătura dinaintea datei sau a sumei nu rămân în nume: pe Auto ar face o mașină falsă.
    @Test fun ordinaryPhrasesLeaveNoRest() {
        fun check(text: String, g: String, t: String, n: String, d: String?, p: Double? = null, note: String = "") = assertEquals(text, found(g, t, n, d, p, note), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        check("Rovinieta 12 martie 250 lei", "auto", "rov", "", "2027-03-12", 250.0); check("Rovinieta pe 12 martie", "auto", "rov", "", "2027-03-12")
        check("Revizie Logan 5 mai 600 lei", "auto", "rev", "Logan", "2027-05-05", 600.0); check("RCA Logan pe 12 martie", "auto", "rca", "Logan", "2027-03-12")
        check("RCA pe 12 martie 450 lei", "auto", "rca", "", "2027-03-12", 450.0)
        for (w in listOf("expiră pe", "expira", "scade pe", "scadent la", "scadența", "valabilă până la", "valabil până pe", "din", "de", "expiră în data de", "până în")) { check("RCA $w 12 martie", "auto", "rca", "", "2027-03-12"); check("RCA Logan, $w 12.03", "auto", "rca", "Logan", "2027-03-12") }
        check("ITP Logan expiră peste 2 luni", "auto", "itp", "Logan", "2027-03-01"); check("ITP Logan expiră mâine", "auto", "itp", "Logan", "2027-01-02")
        check("RCA Logan pe 12 martie cu 450 lei", "auto", "rca", "Logan", "2027-03-12", 450.0); check("Chirie de 1200 lei pe 5 februarie", "fac", "chi", "", "2027-02-05", 1200.0)
        check("Chirie 1200 lei 5 februarie", "fac", "chi", "", "2027-02-05", 1200.0); check("Onomastica Mariei 15 august", "per", "onom", "Mariei", "2027-08-15")
        for (s in listOf("Revizie centrală", "Revizia la centrală", "revizia centralei")) check("$s 5 mai", "casa", "cen", "", "2027-05-05")
        check("Ziua Luizei 5 mai", "per", "zi", "Luizei", "2027-05-05"); check("Ziua Eizei 5 mai", "per", "zi", "Eizei", "2027-05-05"); check("ziua lui Andrei pe 5 mai", "per", "zi", "Andrei", "2027-05-05")
        check("Netflix pe 3 ianuarie 55,99 lei", "sub", "sub", "Netflix", "2027-01-03", 55.99)
        check("Casco Logan 12 martie 900 lei", "auto", "cas", "Logan", "2027-03-12", 900.0); check("Cascorul 12 martie", "per", "alt", "Cascorul", "2027-03-12")
    }

    // Un rest doar din cifre, valută sau „mașină”, „cost”, „preț”, „schimb” nu e numele unei mașini: trece în notă, să nu se piardă. O mașină pe care omul a numit-o chiar așa rămâne a lui.
    @Test fun amountsAndFillersAreNotCars() {
        fun check(text: String, t: String, d: String?, p: Double?, note: String, n: String = "", cars: String = "[]") = assertEquals(text, found("auto", t, n, d, p, note), QuickAdd.parse(text, LocalDate.of(2027, 1, 1), Json.parseToJsonElement(cars).jsonArray))
        check("RCA 12 martie 2000 euro", "rca", "2027-03-12", null, "2000 euro"); check("RCA 12 martie 2000€", "rca", "2027-03-12", null, "2000€"); check("RCA 12 martie 450", "rca", "2027-03-12", null, "450"); check("RCA 12 martie 28", "rca", "2027-03-12", null, "28")
        check("RCA mașină 12 martie preț 450 lei", "rca", "2027-03-12", 450.0, "Mașină preț"); check("Schimb ulei 5 mai", "ulei", "2027-05-05", null, "Schimb"); check("Revizia mașinii 5 mai", "rev", "2027-05-05", null, "Mașinii"); check("RCA și casco 12 martie", "rca", "2027-03-12", null, "Și casco"); check("ITP cost 12 martie", "itp", "2027-03-12", null, "Cost")
        check("RCA 208 12 martie", "rca", "2027-03-12", null, "", "208", """[{"id":"k1","n":"208"}]"""); check("RCA 208 12 martie", "rca", "2027-03-12", null, "208", "", """[{"id":"k1","n":"Logan"}]""")
        check("RCA B 123 ABC 12 martie", "rca", "2027-03-12", null, "", "B 123 ABC"); check("RCA Seat 600 12 martie", "rca", "2027-03-12", null, "", "Seat 600")
        assertEquals("doar la mașină", found("fac", "cur", "450", "2027-03-12", null), QuickAdd.parse("Enel 12 martie 450", LocalDate.of(2027, 1, 1)))
        assertEquals("2000 euro", str(QuickAdd.draft(QuickAdd.parse("RCA 12 martie 2000 euro", LocalDate.of(2027, 1, 1)), LocalDate.of(2027, 1, 1))["note"]))
    }

    @Test fun spacedThousands() {
        fun check(text: String, d: String?, p: Double?) = assertEquals(text, found("auto", "rca", "", d, p), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        for (a in listOf("1 500 lei", "1 500 de lei", "1\u00a0500 lei", "1 500,00 lei", "1 500 ron")) { check("RCA $a 12 martie", "2027-03-12", 1500.0); check("RCA 12 martie $a", "2027-03-12", 1500.0) }
        check("RCA 1 234 567,89 lei", null, 1234567.89); check("RCA 12 martie 2027 1 500 lei", "2027-03-12", 1500.0)
        // trei cifre înainte sunt mai des modelul mașinii decât sute de mii
        assertEquals(found("auto", "rca", "Peugeot 208", "2027-03-12", 450.0), QuickAdd.parse("RCA Peugeot 208 450 lei 12 martie", LocalDate.of(2027, 1, 1))); check("RCA 27 450 lei", null, 27450.0)
        // lipită de o dată sau de un an, cifra de dinainte e a datei
        for (s in listOf("12.03", "12/3", "12-3", "12.03.27", "12/03/27", "12.03.2027", "12 martie 2027")) check("RCA $s 450 lei", "2027-03-12", 450.0)
        for (s in listOf("12.11", "12/11", "12-11")) check("RCA $s 450 lei", "2027-11-12", 450.0)
    }
    @Test fun currencyAfterAYearKeepsIt() {
        fun check(text: String, n: String, d: String?) = assertEquals(text, found("per", "alt", n, d, null), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        check("Vizita 12 martie 2028 $50", "Vizita $50", "2028-03-12"); check("Vizita 12.03.2028 €50", "Vizita €50", "2028-03-12"); check("Vizita 12 martie 2028$", "Vizita 2028$", "2027-03-12")
    }

    @Test fun gasInstallationIsNotABill() {
        fun check(text: String, t: String, n: String) = assertEquals(text, found("casa", t, n, "2027-05-05", null), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        check("instalația de gaz 5 mai", "igz", ""); check("verificarea instalației de gaz 5 mai", "igz", "Verificarea"); check("Revizia instalației de gaz 5 mai", "rgz", ""); check("revizie instalaţie gaz 5 mai", "rgz", "")
        assertEquals("gaz", QuickAdd.parse("factura gaz 5 mai", LocalDate.of(2027, 1, 1)).t); assertEquals("rev", QuickAdd.parse("revizia 5 mai", LocalDate.of(2027, 1, 1)).t)
    }
}
