package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Oracolul `quick-cases.json` vine din `qaGo` și `qaParse` ale site-ului. */
class QuickAddTest {
    private val cases = Json.parseToJsonElement(javaClass.getResource("/web/quick-cases.json")!!.readText()).jsonArray.map { it.jsonObject }
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content

    /** `auto: false` e totuna cu lipsa lui: `ItemRules.save` îl calculează din nou. */
    private fun plain(o: JsonObject) = JsonObject(o.filterNot { (k, v) -> k == "auto" && v == JsonPrimitive(false) })

    private fun found(g: String, t: String, n: String, d: String?, p: Double?) = QuickAdd.Found(g, t, n, d?.let(LocalDate::parse), p)

    /**
     * Diferențele voite față de site, pe textul exact, cu rezultatul scris de mână (azi = 2027-01-01): o sumă nu e dată sau an, miile cu punct sau virgulă, anul doar între 1900 și 2100,
     * „instalația de gaz” nu e factură. Un caz nou care diferă pică testul.
     */
    private val declared = mapOf(
        "Casco 12 martie 1200 lei" to found("per", "alt", "Casco", "2027-03-12", 1200.0),
        "RCA 12 martie 2500 lei" to found("auto", "rca", "", "2027-03-12", 2500.0),
        "Bon 5 mai 1500 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.0),
        // anii
        "12 martie 0050" to found("per", "alt", "", "2027-03-12", null), "Vizita 12 martie 0050" to found("per", "alt", "Vizita", "2027-03-12", null), "RCA 12 martie 0050 450 lei" to found("auto", "rca", "", "2027-03-12", 450.0),
        "12 martie 0999" to found("per", "alt", "", "2027-03-12", null), "Vizita 12 martie 0999" to found("per", "alt", "Vizita", "2027-03-12", null), "RCA 12 martie 0999 450 lei" to found("auto", "rca", "", "2027-03-12", 450.0),
        "12 martie 0999  curent  ." to found("fac", "cur", "", "2027-03-12", null),
        // miile
        "1.500 lei" to found("per", "alt", "", null, 1500.0), "Bon 1.500 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 1500.0), "Bon 5 mai 1.500 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.0),
        "1.500,50 lei" to found("per", "alt", "", null, 1500.5), "Bon 1.500,50 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 1500.5), "Bon 5 mai 1.500,50 lei" to found("per", "alt", "Bon", "2027-05-05", 1500.5),
        "45,505 lei" to found("per", "alt", "", null, 45505.0), "Bon 45,505 lei 5 mai" to found("per", "alt", "Bon", "2027-05-05", 45505.0), "Bon 5 mai 45,505 lei" to found("per", "alt", "Bon", "2027-05-05", 45505.0),
        "45,505 lei 12 march" to found("per", "alt", "12 march", null, 45505.0),
        "31 aprilie 12,5 1.500,50 lei întreținere oftalmolog rca" to found("auto", "rca", "12,5 întreținere oftalmolog", null, 1500.5),
        "5.6 și 7 august 29 feb 2028 1.500,50 lei ziua ei festival 12/03/2027 12 march" to found("per", "zi", "5.6 și 29 feb 2028 festival 12/03/2027 1", "2027-08-07", 1500.5),
        // instalația de gaz
        "festival  :  .  in 1 an  instalația de gaz  12 martie 0999  ," to found("casa", "igz", "Festival : . 12 martie 0999", "2028-01-01", null),
        "12 octombrie instalația de gaz permis Ștefan 31 aprilie" to found("casa", "igz", "Permis Ștefan 31 aprilie", "2027-10-12", null),
        "Ana instalația de gaz 5 mai 40 lei" to found("casa", "igz", "Ana", "2027-05-05", 40.0), "Ana instalatie de gaz 5 mai 40 lei" to found("casa", "igz", "Ana", "2027-05-05", 40.0),
        "(instalația de gaz!) Ana" to found("casa", "igz", "(!) Ana", null, null), "(instalatie de gaz!) Ana" to found("casa", "igz", "(!) Ana", null, null),
        "xinstalația de gaz" to found("casa", "igz", "X", null, null), "xinstalatie de gaz" to found("casa", "igz", "X", null, null), "ăinstalația de gaz" to found("casa", "igz", "Ă", null, null), "ăinstalatie de gaz" to found("casa", "igz", "Ă", null, null),
    ) + listOf("instalația de gaz", "INSTALAȚIA DE GAZ", "instalaţia de gaz", "instalatia de gaz", "instalatie de gaz", "INSTALATIE DE GAZ").associateWith { found("casa", "igz", "", null, null) }

    @Test fun quickAddMatchesWebOracle() {
        val seen = mutableSetOf<String>()
        val wrong = cases.filter { it["cur"] is JsonObject }.mapNotNull { c ->
            val text = str(c["text"]); val today = LocalDate.parse(str(c["today"])); val f = QuickAdd.parse(text, today); val got = QuickAdd.draft(f, today)
            val same = plain(got) == plain(c["cur"]!!.jsonObject) && (f.d == null) == (c["toast"] !is JsonNull)
            val want = declared[text]?.also { seen += text }
            if (if (want == null) same else !same && f == want) null else "${c["today"]} $text\n  site: ${c["cur"]}\n  aici: $got\n  voit: $want"
        }
        assertEquals("${wrong.size} din ${cases.size}:\n${wrong.take(15).joinToString("\n")}", 0, wrong.size)
        assertEquals("diferențe declarate fără caz", emptySet<String>(), declared.keys - seen)
    }

    // Aceleași reguli, scrise de mână: mai multe sume și date, fără diacritice și cu sedilă, 29 februarie, „in 2 luni” pe 31.
    @Test fun hardTexts() {
        val newYear = LocalDate.of(2027, 1, 1)
        fun check(text: String, g: String, t: String, n: String, d: String?, p: Double?, today: LocalDate = newYear) = assertEquals(text, found(g, t, n, d, p), QuickAdd.parse(text, today))
        check("RCA 12 martie 450 lei", "auto", "rca", "", "2027-03-12", 450.0)
        check("plătit 100 lei, rest 250 lei pe 15 ianuarie", "per", "alt", "Plătit , rest 250 lei pe", "2027-01-15", 100.0)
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
        check("Casco 12 martie 1200", "alt", "Casco", "2027-03-12"); check("Casco 12 martie 2101", "alt", "Casco", "2027-03-12"); check("Casco 12 martie 2100", "alt", "Casco", "2100-03-12"); check("ziua Anei 12 martie 1900", "zi", "Anei", "1900-03-12")
        for (y in listOf("2207", "1899", "0050")) check("Casco 12.03.$y", "alt", "Casco", null)
        // anul din două cifre: cu peste 50 de ani înainte, la o zi de naștere e secolul trecut, altfel nu e sigur
        check("ziua Anei 5.5.90", "zi", "Anei", "1990-05-05"); check("ziua Anei 5.5.78", "zi", "Anei", "1978-05-05"); check("ziua Anei 5.5.77", "zi", "Anei", "2077-05-05"); check("Casco 5.5.90", "alt", "Casco", null); check("Casco 5.5.28", "alt", "Casco", "2028-05-05")
    }

    @Test fun gasInstallationIsNotABill() {
        fun check(text: String, t: String, n: String) = assertEquals(text, found("casa", t, n, "2027-05-05", null), QuickAdd.parse(text, LocalDate.of(2027, 1, 1)))
        check("instalația de gaz 5 mai", "igz", ""); check("verificarea instalației de gaz 5 mai", "igz", "Verificarea"); check("Revizia instalației de gaz 5 mai", "rgz", ""); check("revizie instalaţie gaz 5 mai", "rgz", "")
        assertEquals("gaz", QuickAdd.parse("factura gaz 5 mai", LocalDate.of(2027, 1, 1)).t); assertEquals("rev", QuickAdd.parse("revizia 5 mai", LocalDate.of(2027, 1, 1)).t)
    }
}
