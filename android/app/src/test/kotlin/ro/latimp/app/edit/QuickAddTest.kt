package ro.latimp.app.edit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ro.latimp.app.first.FirstHarness
import ro.latimp.app.first.ONE

private const val TWO_CARS = ""","cars":[{"id":"k1","n":"Logan"},{"id":"k2","n":"Duster"}]"""
private const val CAR = ""","cars":[{"id":"k1","n":"Logan"}]"""

/** Rândul „Adaugă din text” din „Termen nou” (`qaBox`, `qaGo`, q3c). Anii sunt scriși în text, ca rezultatul să nu țină de ziua în care rulează testul. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3000dp")
internal class QuickAddTest : FirstHarness() {
    private fun press(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }
    /** Pastila din formular; și cardurile de dedesubt scriu „Auto”. */
    private fun pill(t: String) { rule.onNode(hasText(t) and isSelectable()).performScrollTo().performClick(); settle() }
    private fun newItem(add: String = "Adaugă un termen") { rule.onNodeWithContentDescription(add).performClick(); settle(); rule.onNodeWithTag("add_zi").performClick(); settle(); assertTrue(has("f_d")) }
    private fun fill(t: String) { type("qa_t", t); click("qa_go") }
    private fun top(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

    @Test fun boxOnlyOnNewItem() {
        start(ONE); click("more_p1"); rule.onNodeWithTag("more_edit").performClick(); settle(); assertTrue(has("f_d")); assertFalse(has("qa_t")); assertFalse(has("qa_go")); press("Renunță")
        newItem(); assertTrue(has("qa_t")); assertFalse(shown("Completat din text"))
        assertTrue("deasupra grupurilor", top("qa_t") < rule.onNodeWithText("Abonamente").fetchSemanticsNode().boundsInRoot.top)
        rule.onNodeWithTag("qa_go").assertHeightIsAtLeast(48.dp)
        assertEquals(listOf("Adaugă rapid din text"), rule.onNodeWithTag("qa_t").fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
        type("qa_t", "x".repeat(130)); assertEquals(120, typed("qa_t")!!.length)
    }

    @Test fun fillsTheFormAndSaysCheck() {
        start(ONE, CAR); newItem(); fill("RCA 12 martie 2099 450 lei")
        assertTrue(shown("Completat din text")); assertTrue(shown("Verifică fiecare câmp înainte să salvezi.")); assertFalse(has("qa_t")); assertFalse(shown("N-am găsit data"))
        rule.onNodeWithText("Auto").assertIsSelected(); rule.onNodeWithText("RCA").assertIsSelected(); rule.onNodeWithText("Logan").assertIsSelected(); rule.onNodeWithTag("f_d").assertTextContains("2099-03-12"); assertEquals("450", typed("f_cost"))
        assertEquals("nimic în agendă până la „Salvează”", 1, items().size); press("Salvează")
        val x = items().last(); assertEquals(listOf("auto", "rca", "Logan", "k1", "2099-03-12", "12", "450"), listOf("g", "t", "n", "car", "d", "rep", "p").map { x.s(it) }); assertFalse("fromText" in x)
    }

    // Costul scris intră în istoric și în costul mașinii abia la „Am reînnoit”, ca pe site.
    @Test fun costReachesHistoryAndCarYear() {
        start(ONE, CAR); newItem(); fill("RCA 12 martie 2099 1.500,50 lei"); press("Salvează"); val id = items().last().s("id"); filter("auto"); assertFalse(has("car_cost_k1"))
        click("more_$id"); rule.onNodeWithTag("more_renewed").performClick(); settle(); rule.onNodeWithTag("car_cost_k1").assertTextContains("dintr-o plată notată", substring = true); assertEquals("2100-03-12", items().last().s("d"))
        val paid = items().last()["hist"]!!.jsonArray.single().jsonObject; assertEquals(listOf("2099-03-12", "1500.5"), listOf(paid.s("d"), paid.s("p")))
    }
    @Test fun costIsOnEveryCarItemAndCanBeCleared() {
        start("""{"id":"r1","g":"auto","t":"ulei","n":"Logan","car":"k1","d":"2099-03-20","rep":12,"p":300}""", CAR)
        fun edit() { click("more_r1"); rule.onNodeWithTag("more_edit").performClick(); settle() }
        edit(); assertTrue(shown("Cost (lei, opțional)")); assertEquals("300", typed("f_cost")); type("f_cost", "350,5"); press("Salvează"); assertEquals("350.5", items().single().s("p"))
        edit(); type("f_cost", ""); press("Salvează"); assertEquals(JsonNull, items().single()["p"])
        edit(); assertEquals("", typed("f_cost")); press("Renunță"); newItem(); assertFalse("doar la mașină", has("f_cost"))
    }

    // Diferență voită față de `qaGo`, care ia prima mașină: textul fără mașină o lasă pe cea aleasă. Nota scrisă rămâne și ea.
    @Test fun fillKeepsTheChosenCarAndTheNote() {
        start(ONE, TWO_CARS); fun forDuster() { newItem(); pill("Auto"); pill("Duster") }
        forDuster(); type("f_note", "Asigurătorul"); fill("RCA 12 martie 2099 450 lei"); assertEquals("Asigurătorul", typed("f_note")); press("Salvează")
        assertEquals(listOf("rca", "k2", "Duster", "Asigurătorul"), listOf("t", "car", "n", "note").map { items().last().s(it) })
        forDuster(); fill("ITP Logan 12 martie 2099"); press("Salvează"); assertEquals("mașina din text", listOf("itp", "k1"), listOf("t", "car").map { items().last().s(it) })
        newItem(); pill("Auto"); press("+ Mașină nouă"); type("f_n", "Astra"); fill("RCA 12 martie 2099"); assertEquals("Astra", typed("f_n")); press("Salvează"); assertEquals(listOf("Logan", "Duster", "Astra"), cars().map { it.s("n") })
    }
    @Test fun amountsNeverMakeACar() {
        start(ONE, CAR)
        for (t in listOf("1.500 lei", "450 de lei")) { newItem(); fill("RCA 12 martie 2099 $t"); press("Salvează"); assertEquals(t, "k1", items().last().s("car")) }
        assertEquals(1, cars().size); assertEquals(listOf("1500", "450"), items().takeLast(2).map { it.s("p") })
    }
    // Resturile din text nu fac mașini: cu două în agendă, tot două rămân. Ce nu e nume trece în nota goală; cea scrisă de om rămâne a lui.
    @Test fun ordinaryTextsNeverAddACar() {
        start(ONE, TWO_CARS)
        fun add(t: String, note: String = ""): List<String?> { newItem(); if (note.isNotEmpty()) type("f_note", note); fill(t); press("Salvează"); assertEquals(t, listOf("Logan", "Duster"), cars().map { it.s("n") }); return listOf("t", "n", "p", "note").map { items().last().s(it) } }
        assertEquals(listOf("rov", "Logan", "250", ""), add("Rovinieta 12 martie 250 lei")); assertEquals(listOf("rev", "Duster", "600", ""), add("Revizie Duster 5 mai 600 lei")); assertEquals(listOf("rca", "Logan", "450", ""), add("RCA pe 12 martie 450 lei"))
        assertEquals(listOf("rca", "Duster", "1500", ""), add("RCA Duster pe 12 martie 1 500 lei")); assertEquals(listOf("rca", "Logan", null, ""), add("RCA expiră pe 12 martie").map { it?.takeIf { v -> v != "null" } }); assertEquals(listOf("cas", "Duster", "900", ""), add("Casco Duster 12 martie 900 lei"))
        assertEquals("2000 euro", add("RCA 12 martie 2000 euro")[3]); assertEquals("450", add("RCA 12 martie 450")[3]); assertEquals("Asigurătorul", add("RCA 12 martie 450", "Asigurătorul")[3])
        assertEquals(listOf("cen", ""), add("Revizie centrală 5 mai").take(2))
    }
    @Test fun carNamedWithDigitsIsFound() {
        start(ONE, ""","cars":[{"id":"k1","n":"Logan"},{"id":"k2","n":"208"}]"""); newItem(); fill("RCA 208 12 martie 2099"); press("Salvează"); assertEquals(listOf("k2", ""), listOf("car", "note").map { items().last().s(it) }); assertEquals(2, cars().size)
    }

    // Rândul scris și necitit nu se pierde la „Salvează”: întâi completează, abia a doua apăsare salvează. O atingere dublă nu sare peste verificare.
    @Test fun saveReadsTheTypedLineFirst() {
        start(ONE, CAR); newItem(); type("qa_t", "RCA 12 martie 2099 450 lei")
        val tap = rule.onNodeWithText("Salvează").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!; rule.runOnUiThread { tap(); tap() }; settle()
        assertTrue(shown("Completat din text")); assertEquals("450", typed("f_cost")); assertFalse(shown("Completează numele")); assertEquals(1, items().size)
        click("f_note"); press("Salvează"); assertEquals(listOf("rca", "k1", "2099-03-12", "450"), listOf("t", "car", "d", "p").map { items().last().s(it) }); assertEquals(2, items().size)
        newItem(); type("qa_t", "   "); type("f_n", "Ana"); rule.onNodeWithText("Salvează").performScrollTo().performClick(); settle(); assertFalse("un rând gol nu e text", shown("Scrie ce vrei să adaugi"))
    }
    // Ce a completat omul cu mâna nu se înlocuiește la „Salvează”; rândul necitit trece în notă, dacă e goală. Doar „Completează” are voie să înlocuiască.
    @Test fun saveNeverReplacesWhatWasTyped() {
        start(ONE, CAR)
        fun byHand(note: String) { newItem(); type("qa_t", "RCA 12 martie 2099 450 lei"); press("Documente"); press("Card bancar"); type("f_m", "01/2098"); type("f_n", "BT"); if (note.isNotEmpty()) type("f_note", note); press("Salvează") }
        byHand(""); assertEquals(listOf("cb", "BT", "2098-01-31", "RCA 12 martie 2099 450 lei"), listOf("t", "n", "d", "note").map { items().last().s(it) }); assertEquals(2, items().size)
        byHand("a mea"); assertEquals(listOf("cb", "BT", "2098-01-31", "a mea"), listOf("t", "n", "d", "note").map { items().last().s(it) }); assertEquals(3, items().size)
        newItem(); type("qa_t", "RCA 12 martie 2099 450 lei"); type("f_n", "Ana"); press("Salvează"); assertTrue(shown("Alege o dată validă")); assertEquals("Ana", typed("f_n")); assertEquals("", typed("f_note")); assertEquals("RCA 12 martie 2099 450 lei", typed("qa_t"))
        click("qa_go"); assertEquals("450", typed("f_cost")); assertEquals(3, items().size)
    }
    @Test fun largeAmountIsReadable() { start(ONE); newItem(); fill("Enel 12345678,5 lei 5 mai 2099"); assertEquals("12345678.5", typed("f_p")) }

    // Ce era în formular se înlocuiește cu ce s-a citit, ca pe site; avertizarea rămâne și după ce se alege alt tip.
    @Test fun billKeepsNameAndPrice() {
        start(ONE); newItem(); type("f_n", "altceva"); fill("Enel casă 45,5 lei 5 februarie 2099")
        rule.onNodeWithText("Facturi").assertIsSelected(); assertEquals("Casă", typed("f_n")); assertEquals("45.5", typed("f_p")); rule.onNodeWithTag("f_d").assertTextContains("2099-02-05")
        press("Gaz"); assertTrue(shown("Completat din text")); assertFalse(has("qa_t")); press("Salvează")
        val x = items().last(); assertEquals(listOf("fac", "gaz", "Casă", "45.5", "2099-02-05"), listOf("g", "t", "n", "p", "d").map { x.s(it) })
    }

    // Cardul are doar luna și anul: cele citite iau locul celor scrise înainte, iar data salvată e sfârșitul lunii.
    @Test fun cardTakesTheMonth() {
        start(ONE); newItem(); press("Documente"); press("Card bancar"); type("f_m", "01/2098"); fill("card BT 05.06.2099"); assertEquals("06/2099", typed("f_m")); assertEquals("BT", typed("f_n"))
        press("Salvează"); assertEquals("2099-06-30", items().last().s("d"))
    }

    // `f_m` la un card deja în agendă: orice salvare duce data la sfârșitul lunii; cel care e deja acolo nu se schimbă.
    @Test fun savedCardMovesToMonthEnd() {
        fun card(id: String, d: String, ad: Int) = """{"id":"$id","g":"doc","t":"cb","n":"$id","d":"$d","rep":0,"auto":false,"ad":$ad,"note":"","sh":false,"p":null}"""
        start(card("c1", "2099-05-15", 15) + "," + card("c2", "2099-05-31", 31)); val before = items()
        for (id in listOf("c1", "c2")) { click("more_$id"); rule.onNodeWithTag("more_edit").performClick(); settle(); assertEquals("05/2099", typed("f_m")); press("Salvează") }
        assertEquals(listOf("2099-05-31" to "31", "2099-05-31" to "31"), items().map { it.s("d") to it.s("ad") }); assertEquals(before[1], items()[1])
    }

    @Test fun missingDateSaysSo() {
        start(ONE); newItem(); fill("netflix 55,99 lei"); assertTrue(shown("N-am găsit data. Alege-o în formular.")); assertTrue(shown("Completat din text"))
        assertEquals("Netflix", typed("f_n")); assertEquals("55.99", typed("f_p")); rule.onNodeWithTag("f_d").assertTextContains("AAAA-LL-ZZ"); rule.onNodeWithText("Abonamente").assertIsSelected()
        rule.mainClock.advanceTimeBy(5000); press("Salvează"); assertTrue(shown("Alege o dată validă")); assertEquals(1, items().size)
    }

    @Test fun emptyTextSaysSo() {
        start(ONE); newItem(); type("f_n", "Ana"); fill("   "); assertTrue(shown("Scrie ce vrei să adaugi")); assertTrue(has("qa_t")); assertFalse(shown("Completat din text")); assertEquals("Ana", typed("f_n"))
    }

    @Test fun typedTextSurvivesRotationAndLock() {
        start(ONE, pin = true); newItem(); type("qa_t", "Textneterminat"); RuntimeEnvironment.setQualifiers("+land"); settle(); assertEquals("Textneterminat", typed("qa_t"))
        RuntimeEnvironment.setQualifiers("+port"); settle() // culcat, tastele PIN-ului n-ar încăpea pe ecranul de test
        press("Facturi"); assertEquals("Textneterminat", typed("qa_t"))
        leaveAndReturn(); assertTrue(has("lock")); assertFalse(has("qa_t")); unlock(); assertEquals("Textneterminat", typed("qa_t"))
        assertEquals(emptyList<Any>(), filesWith("Textneterminat")); assertFalse("Textneterminat" in saved())
    }
    @Test fun cancelForgetsTheText() {
        start(ONE); newItem(); type("qa_t", "Textneterminat"); press("Renunță"); newItem(); assertEquals("", typed("qa_t"))
    }

    @Test fun keyboardDoneFills() {
        start(ONE); newItem(); type("qa_t", "dentist Ana 20 februarie 2099"); done("qa_t")
        rule.onNodeWithText("Sănătate").assertIsSelected(); rule.onNodeWithText("Personal").assertIsNotSelected(); assertEquals("Ana", typed("f_n")); rule.onNodeWithTag("f_d").assertTextContains("2099-02-20")
    }

    @Test fun doubleTapFillsOnce() {
        start(ONE); newItem(); type("qa_t", "dentist Ana 20 februarie 2099"); twice("qa_go"); assertEquals("Ana", typed("f_n")); assertFalse(shown("Scrie ce vrei să adaugi"))
    }

    @Test @Config(qualifiers = "en-w360dp-h3000dp") fun englishTexts() {
        start(ONE); newItem("Add a due date"); rule.onNodeWithTag("qa_go").assertTextContains("Fill in")
        assertEquals(listOf("Quick add from text"), rule.onNodeWithTag("qa_t").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]); assertTrue(shown("E.g.: Netflix 45 lei 25.03"))
        click("qa_go"); assertTrue(shown("Write what you want to add")); rule.mainClock.advanceTimeBy(5000)
        fill("dentist Ana"); for (t in listOf("Filled in from text", "Check each field before saving.", "Couldn't find the date. Pick it in the form.")) assertTrue(t, shown(t))
    }
    // Datele și cuvintele englezești vin la etapa 7; până atunci exemplul trebuie să meargă cu regulile de azi.
    @Test @Config(qualifiers = "en-w360dp-h3000dp") fun englishExampleWorks() {
        start(ONE); newItem("Add a due date"); fill("Netflix 45 lei 25.03"); assertFalse(shown("Couldn't find the date")); assertEquals("Netflix", typed("f_n")); assertEquals("45", typed("f_p")); rule.onNodeWithTag("f_d").assertTextContains("-03-25", substring = true)
    }
}
