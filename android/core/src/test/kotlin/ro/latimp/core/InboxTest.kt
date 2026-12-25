package ro.latimp.core

import java.time.LocalDate
import kotlin.system.measureTimeMillis
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Oracolul `inbox-cases.json` vine din `ltParse` al site-ului. */
class InboxTest {
    private val cases = Json.parseToJsonElement(javaClass.getResource("/web/inbox-cases.json")!!.readText()).jsonArray.map { it.jsonObject }
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content

    @Test fun parseMatchesWebOracle() {
        val wrong = cases.mapNotNull { c ->
            val got = Inbox.parse(str(c["text"]), LocalDate.parse(str(c["today"])))
            if (got == c["out"]) null else "${c["today"]} ${str(c["text"]).take(120)}\n  site: ${c["out"]}\n  aici: $got"
        }
        assertEquals("${wrong.size} din ${cases.size}:\n${wrong.take(15).joinToString("\n")}", 0, wrong.size)
    }

    // Diferență voită față de site, care îl păstrează (de aceea nu e în oracol): serverul nu primește NUL în stare și agenda nu s-ar mai salva în cont.
    @Test fun nulIsDropped() {
        val today = LocalDate.of(2026, 12, 16)
        val clean = Inbox.parse("Vizita la notar\nhttps://a.ro/x 15.12.2027", today)
        assertEquals("Vizita la notar", str(clean["n"])); assertEquals("https://a.ro/x", str(clean["note"]))
        for (t in listOf("Vizita la notar\nhttps://a.ro/x 15.12.2027\u0000", "Vizita\u0000 la notar\u0000\nhttps://a.ro/\u0000x 15.12.\u00002027")) assertEquals(clean, Inbox.parse(t, today))
        assertEquals("Vizita", str(Inbox.parse("Vizita\u0000", today)["n"]))
    }

    // `ex` ca în JavaScript: 0 și false nu sunt exemple. Restul agendei rămâne neatins.
    @Test fun addDropsOnlyExamples() {
        val today = LocalDate.of(2026, 12, 16)
        fun items(s: JsonObject) = s["items"]!!.jsonArray
        val kept = """{"id":"a","g":"per","t":"prog","n":"Dentist","d":"2027-03-20","x":[1]},{"id":"b","g":"per","t":"alt","n":"B","d":"rea","ex":0},{"id":"c","g":"sub","t":"sub","n":"C","p":5,"c":"m","d":"2027-01-02","ex":false},7,null"""
        val state = Json.parseToJsonElement("""{"at":3,"cars":[],"alt":{"k":1},"items":[$kept,{"id":"d","g":"sub","t":"sub","n":"D","d":"2027-01-02","ex":1},{"id":"e","g":"per","t":"alt","n":"E","d":"2027-01-02","ex":true}]}""").jsonObject
        val out = Inbox.add(state, Inbox.parse("Vizita la notar 15.12.2027", today), "nou", today)
        assertEquals(Json.parseToJsonElement("[$kept]").jsonArray.toList(), items(out).dropLast(1))
        assertEquals(state - "items", out - "items")
        assertEquals(Json.parseToJsonElement("""{"id":"nou","g":"per","t":"alt","n":"Vizita la notar 15.12.2027","d":"2027-12-15","rep":0,"note":""}"""), items(out).last())
        assertEquals("nou", str(items(Inbox.add(JsonObject(emptyMap()), Inbox.parse("Vizita 15.12.2027", today), "nou", today)).single().jsonObject["id"])) // stare fără termene
    }

    // Textul vine din orice aplicație: cele mai rele repetări și un text uriaș se citesc repede (un telefon e de zeci de ori mai lent decât mașina asta).
    @Test fun hostileTextIsFast() {
        val today = LocalDate.of(2026, 12, 16)
        val bits = listOf("9", "111.", "111 ", "1,", "1 ", "1.1.", "12.12.12", "2026-12-", "1 mai ", "1 decembrie", "ziua ", "ziua lui ", "Ziua", "ei ", "https://", "lei", "1lei ", "de plat", "p\u00e2n\u0103 ", "apple ", "e-", "rovini", "\u0103", " ", "\n", "\u00a0")
        val texts = bits.flatMap { b -> listOf(b.repeat(4000), "1" + b.repeat(4000), "ziua lui " + b.repeat(4000), b.repeat(3990 / b.length) + "1 lei") } + "1".repeat(5_000_000)
        Inbox.parse(str(cases[6]["text"]), today) // expresiile se compilează o dată
        val slow = texts.map { x -> x.take(20) to measureTimeMillis { Inbox.parse(x, today) } }.filter { it.second >= 500 }
        assertEquals("prea lente (ms)", emptyList<Pair<String, Long>>(), slow)
    }
}
