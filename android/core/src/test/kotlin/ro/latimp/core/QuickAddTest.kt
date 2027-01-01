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

    @Test fun quickAddMatchesWebOracle() {
        val wrong = cases.filter { it["cur"] is JsonObject }.mapNotNull { c ->
            val today = LocalDate.parse(str(c["today"])); val f = QuickAdd.parse(str(c["text"]), today); val got = QuickAdd.draft(f, today)
            if (plain(got) == plain(c["cur"]!!.jsonObject) && (f.d == null) == (c["toast"] !is JsonNull)) null else "${c["today"]} ${str(c["text"])}\n  site: ${c["cur"]}\n  aici: $got"
        }
        assertEquals("${wrong.size} din ${cases.size}:\n${wrong.take(15).joinToString("\n")}", 0, wrong.size)
    }

    // Aceleași reguli, scrise de mână: mai multe sume și date, fără diacritice și cu sedilă, 29 februarie, „in 2 luni” pe 31.
    @Test fun hardTexts() {
        val newYear = LocalDate.of(2027, 1, 1)
        fun check(text: String, g: String, t: String, n: String, d: String?, p: Double?, today: LocalDate = newYear) = assertEquals(text, QuickAdd.Found(g, t, n, d?.let(LocalDate::parse), p), QuickAdd.parse(text, today))
        check("RCA 12 martie 450 lei", "auto", "rca", "", "2027-03-12", 450.0)
        check("plătit 100 lei, rest 250 lei pe 15 ianuarie", "per", "alt", "Plătit , rest 250 lei pe", "2027-01-15", 100.0)
        check("5.6 și 7 august", "per", "alt", "5.6 și", "2027-08-07", null)
        for (s in listOf("pașaport", "paşaport", "pasaport", "PAŞAPORT")) check("$s Ana 9 septembrie 2031", "doc", "pas", "Ana", "2031-09-09", null)
        check("Vizita 29 februarie", "per", "alt", "Vizita", "2028-02-29", null); check("Vizita 29 feb 2027", "per", "alt", "Vizita", null, null)
        check("Vizita 29 februarie", "per", "alt", "Vizita", "2028-02-29", null, LocalDate.of(2028, 2, 29)); check("Vizita 29 februarie", "per", "alt", "Vizita", "2032-02-29", null, LocalDate.of(2028, 3, 1))
        check("Vizita in 2 luni", "per", "alt", "Vizita", "2027-02-28", null, LocalDate.of(2026, 12, 31)); check("Vizita în 1 lună", "per", "alt", "Vizita", "2027-02-28", null, LocalDate.of(2027, 1, 31))
        check("Vizita peste 1 an", "per", "alt", "Vizita", "2029-03-01", null, LocalDate.of(2028, 2, 29))
    }
}
