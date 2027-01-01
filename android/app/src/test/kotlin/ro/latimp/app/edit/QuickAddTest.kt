package ro.latimp.app.edit

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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

private const val CAR = ""","cars":[{"id":"k1","n":"Logan"}]"""

/** Rândul „Adaugă din text” din „Termen nou” (`qaBox`, `qaGo`, q3c). Anii sunt scriși în text, ca rezultatul să nu țină de ziua în care rulează testul. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3000dp")
internal class QuickAddTest : FirstHarness() {
    private fun press(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }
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
        rule.onNodeWithText("Auto").assertIsSelected(); rule.onNodeWithText("RCA").assertIsSelected(); rule.onNodeWithText("Logan").assertIsSelected(); rule.onNodeWithTag("f_d").assertTextContains("2099-03-12")
        assertEquals("nimic în agendă până la „Salvează”", 1, items().size); press("Salvează")
        val x = items().last(); assertEquals(listOf("auto", "rca", "Logan", "k1", "2099-03-12", "12"), listOf("g", "t", "n", "car", "d", "rep").map { x.s(it) }); assertFalse("fromText" in x)
    }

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
        assertEquals(listOf("Quick add from text"), rule.onNodeWithTag("qa_t").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]); assertTrue(shown("E.g.: insurance 12 March 450 lei"))
        click("qa_go"); assertTrue(shown("Write what you want to add")); rule.mainClock.advanceTimeBy(5000)
        fill("dentist Ana"); for (t in listOf("Filled in from text", "Check each field before saving.", "Couldn't find the date. Pick it in the form.")) assertTrue(t, shown(t))
    }
}
