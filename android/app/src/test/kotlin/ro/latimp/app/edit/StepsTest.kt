package ro.latimp.app.edit

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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
import ro.latimp.core.LtState

private const val CAR = ""","cars":[{"id":"k1","n":"Logan"}]"""

/** Pașii și istoricul din formular și eticheta de pe card (`stepBox`, `stepTag`, q5f; `histBox`, q5e). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3000dp")
internal class StepsTest : FirstHarness() {
    private fun itp(ss: String = "", more: String = "") = """{"id":"r1","g":"auto","t":"itp","n":"Logan","car":"k1","d":"2099-03-20","rep":24$more${if (ss.isEmpty()) "" else ""","ss":[$ss]"""}}"""
    private fun step(t: String, done: Boolean = false) = """{"t":"$t","dn":$done}"""
    private fun edit(id: String = "r1") { click("more_$id"); rule.onNodeWithTag("more_edit").performClick(); settle() }
    private fun press(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }
    /** Pașii scriși în agendă: „+” = bifat. */
    private fun steps() = (items().single()["ss"] as? JsonArray).orEmpty().map { it.jsonObject }.map { (if (it.s("dn") == "true") "+" else "") + it.s("t") }
    private fun note() = items().single().s("note").orEmpty()
    private fun fromCloud(items: String) = core.app.update { JsonObject(it + ("items" to LtState.parse("""{"items":[$items]}""")["items"]!!)) }

    // Review Focus 5: pasul se scrie pe loc, restul formularului doar la „Salvează”, iar salvarea nu aduce înapoi pașii de la deschidere.
    @Test fun stepsSaveAtOnceAndKeepDraft() {
        start(itp(step("Plata")), CAR); edit(); type("f_note", "Talonul e în mașină")
        type("step_new", "  Sună la stație "); click("step_add"); assertEquals(listOf("Plata", "Sună la stație"), steps()); assertEquals("", typed("step_new")); assertEquals("", note())
        type("step_new", "Benzină"); done("step_new"); click("step_1"); rule.onNodeWithTag("step_1").assertIsOn(); rule.onNodeWithTag("step_0").assertIsOff()
        click("step_del_0"); assertEquals(listOf("+Sună la stație", "Benzină"), steps())
        assertEquals("Talonul e în mașină", typed("f_note")); assertEquals("", note())
        press("Salvează"); assertEquals("Talonul e în mașină", note()); assertEquals(listOf("+Sună la stație", "Benzină"), steps())
        edit(); type("f_note", "altceva"); click("step_1"); press("Renunță"); assertEquals("Talonul e în mașină", note()); assertEquals(listOf("+Sună la stație", "+Benzină"), steps())
    }

    // Ce e scris în „Pas nou” intră și fără „Adaugă”, dar numai odată cu termenul.
    @Test fun saveAddsTheTypedStep() {
        start(itp(step("Plata")), CAR); edit(); type("f_note", "notat"); type("step_new", " Benzină "); press("Salvează"); assertFalse(has("f_note")); assertEquals("notat", note()); assertEquals(listOf("Plata", "Benzină"), steps())
        edit(); type("step_new", "Renunțat"); press("Renunță"); assertEquals(listOf("Plata", "Benzină"), steps()); edit(); assertEquals("", typed("step_new")); press("Salvează"); assertEquals(2, steps().size)
    }
    @Test fun refusedSaveKeepsTheTypedStep() {
        start(ONE); edit("p1"); type("f_n", ""); type("step_new", "Analize"); press("Salvează"); assertTrue(shown("Completează un nume")); assertEquals(0, steps().size); assertEquals("Analize", typed("step_new"))
        rule.mainClock.advanceTimeBy(5000); type("f_n", "Medic"); press("Salvează"); assertFalse(has("f_n")); assertEquals("Medic", items().single().s("n")); assertEquals(listOf("Analize"), steps())
    }
    @Test fun typedStepIsNotLostWhenTheListFills() {
        start(itp((1..11).joinToString(",") { step("Pas $it") }), CAR); edit(); type("f_note", "notat"); type("step_new", "Fără loc"); click("step_sug_0"); assertEquals(12, steps().size)
        assertEquals("textul rămâne la vedere", "Fără loc", typed("step_new")); click("step_add"); assertEquals("Fără loc", typed("step_new")); assertTrue(shown("Pasul scris nu mai are loc.")); rule.mainClock.advanceTimeBy(5000)
        press("Salvează"); assertEquals("Fără loc", typed("step_new")); assertTrue(shown("Pasul scris nu mai are loc.")); assertEquals("", note()); assertEquals("Programare la stație", steps().last()); rule.mainClock.advanceTimeBy(5000)
        click("step_del_0"); press("Salvează"); assertFalse(has("f_note")); assertEquals("notat", note()); assertEquals(listOf("Programare la stație", "Fără loc"), steps().takeLast(2)); assertEquals(12, steps().size)
    }

    @Test fun doubleTapChangesOneStep() {
        start(itp(step("Unu") + "," + step("Doi") + "," + step("Trei")), CAR); edit()
        twice("step_del_0"); assertEquals(listOf("Doi", "Trei"), steps()); twice("step_sug_0"); assertEquals(listOf("Doi", "Trei", "Programare la stație"), steps())
        type("step_new", "Cinci"); twice("step_add"); assertEquals(4, steps().size); assertFalse("a doua atingere nu se plânge", shown("Scrie pasul"))
    }

    // Lista se poate schimba din cont între desenare și atingere: nu se bifează și nu se scoate alt pas.
    @Test fun cloudChangeUnderTheFinger() {
        start(itp(step("Unu") + "," + step("Doi")), CAR); edit(); type("f_note", "notat")
        fun tapAfter(tag: String, items: String) { val tap = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!; rule.runOnUiThread { fromCloud(items); tap() }; settle() }
        tapAfter("step_0", itp(step("Zero") + "," + step("Doi"))); assertEquals(listOf("Zero", "Doi"), steps())
        tapAfter("step_del_1", itp(step("Zero"))); assertEquals(listOf("Zero"), steps()); rule.onNodeWithTag("step_0").assertTextContains("Zero"); assertEquals("notat", typed("f_note"))
        press("Salvează"); assertEquals(listOf("Zero"), steps()); assertEquals("notat", note())
    }

    @Test fun itemGoneWhileTheFormIsOpen() {
        start(itp(step("Unu")), CAR); edit(); type("f_note", "notat"); type("step_new", "Doi")
        val add = rule.onNodeWithTag("step_add").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        rule.runOnUiThread { fromCloud(""); add() }; settle()
        assertEquals(0, items().size); assertFalse(has("step_new")); assertFalse(shown("Istoric"))
        press("Salvează"); assertEquals("termenul șters nu revine", 0, items().size); assertTrue(shown("Termenul nu mai e în agendă, deci nu se poate salva.")); assertEquals("notat", typed("f_note"))
    }

    @Test fun suggestedStepsByType() {
        start(itp(), CAR); edit()
        for ((i, t) in listOf("+ Programare la stație", "+ Talonul și cartea mașinii", "+ Plata").withIndex()) rule.onNodeWithTag("step_sug_$i").assertTextEquals(t).assertHeightIsAtLeast(48.dp)
        click("step_sug_1"); assertEquals(listOf("Talonul și cartea mașinii"), steps()); rule.onNodeWithTag("step_sug_1").assertTextEquals("+ Plata"); assertFalse(has("step_sug_2"))
        press("RCA"); rule.onNodeWithTag("step_sug_1").assertTextEquals("+ Plata") // tipul salvat, nu cel ales acum
    }

    // Pașii și istoricul țin de un termen care există.
    @Test fun newItemHasNoSteps() {
        start(ONE); edit("p1"); assertTrue(has("step_new")); assertFalse("o programare n-are propuneri", has("step_sug_0")); press("Renunță")
        rule.onNodeWithContentDescription("Adaugă un termen").performClick(); settle(); rule.onNodeWithTag("add_zi").performClick(); settle(); assertTrue(has("f_n")); assertFalse(has("step_new")); assertFalse(shown("Istoric"))
    }

    @Test fun emptyStepIsRefused() {
        start(itp(), CAR); edit(); type("step_new", "   "); click("step_add"); assertTrue(shown("Scrie pasul")); assertEquals(0, steps().size)
    }

    @Test fun twelveStepsAtMost() {
        start(itp((1..11).joinToString(",") { step("Pas $it") }), CAR); edit(); type("step_new", "Al doisprezecelea"); click("step_add"); assertEquals(12, steps().size)
        assertFalse(has("step_new")); assertFalse(has("step_sug_0")); assertTrue(shown("Un termen poate avea cel mult 12 pași."))
        click("step_del_0"); assertTrue(has("step_new")); assertTrue(has("step_sug_0"))
    }

    @Test fun stepsAreClearForTalkBack() {
        start(itp(step("Plata", true)), CAR); edit()
        rule.onNodeWithTag("step_0").assertTextContains("Plata").assertHeightIsAtLeast(48.dp).assertIsOn(); assertEquals(Role.Checkbox, rule.onNodeWithTag("step_0").fetchSemanticsNode().config[SemanticsProperties.Role])
        rule.onNodeWithTag("step_del_0").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp); assertEquals(listOf("Scoate pasul: Plata"), rule.onNodeWithTag("step_del_0").fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
        assertEquals(listOf("Pas nou"), rule.onNodeWithTag("step_new").fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
    }

    @Test fun typedStepSurvivesRotationAndLock() {
        start(itp(), CAR, pin = true); edit(); type("step_new", "Pasneterminat"); RuntimeEnvironment.setQualifiers("+land"); settle(); assertEquals("Pasneterminat", typed("step_new"))
        RuntimeEnvironment.setQualifiers("+port"); settle() // culcat, tastele PIN-ului n-ar încăpea pe ecranul de test
        leaveAndReturn(); assertTrue(has("lock")); assertFalse(has("step_new")); assertFalse(shown("Programare la stație")); unlock(); assertEquals("Pasneterminat", typed("step_new"))
        assertFalse("Pasneterminat" in saved()); assertEquals(0, steps().size)
    }

    private fun onCard(id: String, t: String) = rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("card_$id")), useUnmergedTree = true)
    @Test fun stepsTagOnCard() {
        start(itp(step("Unu", true) + "," + step("Doi", true) + "," + step("Trei")) + ",$ONE", CAR)
        onCard("r1", "2/3 pași").assertExists(); rule.onNode(hasText("pași", substring = true) and hasAnyAncestor(hasTestTag("card_p1")), useUnmergedTree = true).assertDoesNotExist()
        edit(); click("step_2"); press("Renunță"); onCard("r1", "3/3 pași").assertExists()
    }

    @Test fun historyShowsLastTen() {
        val past = (2009..2020).joinToString(",") { """{"d":"$it-06-15","p":${it - 1900}}""" } + ""","altceva",{"d":"2021-03-01","p":"180.4","km":84200},{"d":"2022-04-02"}"""
        start(itp(more = ""","hist":[$past]"""), CAR); edit()
        rule.onNodeWithTag("hist_0").assertTextContains("2 apr. 2022").assertTextContains("–"); rule.onNodeWithTag("hist_1").assertTextContains("1 mar. 2021").assertTextContains("180 lei · 84.200 km")
        rule.onNodeWithTag("hist_9").assertTextContains("15 iun. 2013").assertTextContains("113 lei"); assertFalse(has("hist_10"))
    }
    @Test fun historySaysWhenItIsEmpty() {
        start(itp(), CAR); edit(); assertTrue(shown("Istoric")); assertTrue(shown("După primul „Am reînnoit”, aici apar datele și sumele de până acum."))
    }
    // „Gata” scoate o programare, iar un act fără repetare cere altă dată: niciunul nu lasă istoric, deci nu se promite.
    @Test fun historyIsNotPromisedWhereNoneIsKept() {
        start(ONE); edit("p1"); assertFalse(shown("Istoric")); press("Renunță")
        fun open(x: String) { rule.runOnUiThread { fromCloud(x) }; settle(); edit("x1") }
        open("""{"id":"x1","g":"doc","t":"pas","n":"Ana","d":"2099-03-20","rep":0}"""); assertFalse(shown("Istoric")); press("Renunță")
        open("""{"id":"x1","g":"doc","t":"pas","n":"Ana","d":"2099-03-20","rep":0,"hist":[{"d":"2021-03-01"}]}"""); assertTrue(shown("Istoric")); press("Renunță")
        open("""{"id":"x1","g":"fac","t":"cur","n":"Enel","d":"2099-03-20","rep":1}"""); assertTrue(shown("După primul „Am plătit”"))
    }

    @Test @Config(qualifiers = "en-w360dp-h3000dp") fun englishTexts() {
        start(itp(step("Talonul și cartea mașinii", true), ""","hist":[{"d":"2021-03-01","p":1180,"km":84200}]"""), CAR); onCard("r1", "1/1 steps").assertExists(); edit()
        for (t in listOf("Steps", "Registration documents", "+ Book at the station", "+ Payment", "New step", "Add", "History", "1,180 lei · 84,200 km")) assertTrue(t, shown(t))
        for (c in "ăâîșț") assertFalse("$c", shown("$c"))
        click("step_sug_1"); assertEquals("în agendă, textul site-ului", listOf("+Talonul și cartea mașinii", "Plata"), steps()); rule.onNodeWithTag("step_1").assertTextContains("Payment")
        click("step_add"); assertTrue(shown("Write the step"))
    }
}
