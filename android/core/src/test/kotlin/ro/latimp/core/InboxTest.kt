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
