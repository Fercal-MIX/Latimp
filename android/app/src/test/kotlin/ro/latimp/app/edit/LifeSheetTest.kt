package ro.latimp.app.edit

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import java.time.LocalDate
import kotlinx.serialization.json.jsonArray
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
import ro.latimp.core.LifeEvents

/** „Eveniment de viață” din meniul „+” (`lifeOpen`, `lifeAdd`, q9w). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class LifeSheetTest : FirstHarness() {
    private fun life(add: String = "Adaugă un termen") { rule.onNodeWithContentDescription(add).performClick(); settle(); rule.onNodeWithTag("add_life").performClick(); settle() }
    private fun row(i: Int) = rule.onNodeWithTag("life_row_$i")
    private fun tax() = LocalDate.of(today.year + 1, 3, 31)

    @Test fun lifeEventAddsPlan() {
        start(ONE); life(); assertTrue(shown("Ce se schimbă în viața ta?")); rule.onNodeWithTag("life_car").assertIsSelected()
        for ((i, n) in listOf("RCA", "Rovinietă", "ITP", "Revizie", "Impozit mașină").withIndex()) { row(i).assertTextContains(n); row(i).assertIsOn() }
        row(0).assertTextContains("se repetă", substring = true); row(4).assertTextContains("31 mar. ${tax().year}", substring = true) // anul se spune când nu e cel de acum
        rule.onNodeWithTag("life_go").assertTextContains("Adaugă 5 termene")
        click("life_row_3"); row(3).assertIsOff(); rule.onNodeWithTag("life_go").assertTextContains("Adaugă 4 termene")
        assertEquals(1, items().size)
        twice("life_go"); assertFalse(has("life_go")); island("4 termene adăugate din planul „Mașină nouă”")
        assertEquals(listOf("prog", "rca", "rov", "itp", "imp"), items().map { it.s("t") }); assertEquals("${tax()}", items().last().s("d")); assertEquals(1, cars().size)
        // aceeași foaie, din nou: rămâne doar ce lipsește
        life(); for (i in listOf(0, 1, 2, 4)) row(i).assertIsNotEnabled(); row(3).assertIsOn(); rule.onNodeWithTag("life_go").assertTextContains("Adaugă un termen")
        click("life_go"); assertEquals(6, items().size); assertEquals(1, cars().size); island("Un termen adăugat din planul „Mașină nouă”")
    }

    @Test fun lifeEventDisablesExisting() {
        start("$ONE," + """{"id":"r1","g":"auto","t":"rca","n":"Logan","car":"k1","d":"2099-01-10","rep":12}""", ""","cars":[{"id":"k1","n":"Logan"}]"""); life()
        row(0).assertTextContains("RCA · Logan").assertTextContains("există deja în agendă"); row(0).assertIsNotEnabled(); row(0).assertIsOff(); row(1).assertTextContains("Rovinietă · Logan").assertIsEnabled()
        for (i in 1..4) click("life_row_$i"); rule.onNodeWithTag("life_go").assertIsNotEnabled(); assertEquals(2, items().size)
    }

    @Test fun lifeEventKeepsChoicesOnRotation() {
        start(ONE, pin = true); life(); click("life_wed"); assertTrue(shown("Data nunții")); val d = today.plusDays(300); pick("life_date", d); click("life_row_1"); rotate()
        fun kept() { rule.onNodeWithTag("life_wed").assertIsSelected(); rule.onNodeWithTag("life_date").assertTextContains("$d"); row(1).assertIsOff(); row(0).assertIsOn(); rule.onNodeWithTag("life_go").assertTextContains("Adaugă 3 termene") }
        kept(); leaveAndReturn(); assertTrue(has("lock")); assertFalse(has("life_go")); assertFalse(shown("Invitațiile")); unlock(); kept()
        click("life_trip"); assertTrue(shown("Data plecării")); rule.onNodeWithTag("life_date").assertTextContains("${today.plusDays(60)}"); row(1).assertIsOn() // alt eveniment pornește de la capăt
        back(); assertFalse(has("life_go")); assertEquals(1, items().size)
        life(); rule.onNodeWithTag("life_car").assertIsSelected() // și foaia redeschisă
    }

    // O nuntă apropiată are pași care trebuiau făcuți deja: rămân cu data lor, cu anul la vedere când e altul.
    @Test fun nearWeddingKeepsPastSteps() {
        start(ONE); life(); click("life_wed"); pick("life_date", today.plusDays(20)); click("life_row_0"); click("life_go"); assertEquals("${today.minusDays(160)}", items()[1].s("d"))
    }

    // Un plan nou nu începe cu „Ceva a expirat”: pașii trecuți așteaptă nebifați. Altă dată îi socotește din nou, dar ce a atins omul rămâne.
    @Test fun pastStepsStartUnticked() {
        fun on(vararg want: Boolean) { want.forEachIndexed { i, y -> if (y) row(i).assertIsOn() else row(i).assertIsOff() } }
        fun go(t: String) = rule.onNodeWithTag("life_go").assertTextContains(t)
        start(ONE); life(); click("life_wed"); on(false, false, true, true); go("Adaugă 2 termene")
        for (i in 0..1) row(i).assertTextContains("data a trecut", substring = true).assertIsEnabled()
        assertEquals("doar pașii trecuți o spun", 2, rule.onAllNodesWithText("data a trecut", substring = true).fetchSemanticsNodes().size)
        click("life_row_0"); click("life_row_3"); on(true, false, true, false); go("Adaugă 2 termene")
        pick("life_date", today.plusDays(300)); on(true, true, true, false); go("Adaugă 3 termene"); assertFalse(shown("data a trecut"))
        pick("life_date", today.plusDays(60)); on(true, false, true, false); go("Adaugă 2 termene")
        click("life_go"); assertEquals(listOf("${today.minusDays(120)}", "${today.plusDays(30)}"), items().drop(1).map { it.s("d") })
    }

    // Întrebarea vine și când primele termene sunt mai multe odată; vorbește despre cel mai apropiat pentru care mai vine un memento, nu despre pașii trecuți.
    @Test fun questionFollowsALifeEventOnAnEmptyAgenda() {
        start(asked = false); life(); click("life_wed"); pick("life_date", today.plusDays(40)); click("life_row_0"); click("life_row_1"); click("life_go"); assertEquals(4, items().size)
        assertTrue(asked()); assertFalse(shown("A expirat pe")); assertTrue(shown("cu 7 zile înainte de „Actele la starea civilă”"))
    }

    // „Eveniment de viață” stă înaintea lui „Din mesaj sau e-mail” și „Altceva”, ca pe site; opțiunile sunt butoane de ales unul.
    @Test fun menuOrderAndRoles() {
        start(ONE); rule.onNodeWithContentDescription("Adaugă un termen").performClick(); settle()
        val top = listOf("zi", "life", "inbox", "alt").map { rule.onNodeWithTag("add_$it").fetchSemanticsNode().boundsInRoot.top }; assertEquals(top.sorted(), top); assertEquals(4, top.toSet().size)
        rule.onNodeWithTag("add_life").performClick(); settle()
        assertEquals(Role.RadioButton, rule.onNodeWithTag("life_job").fetchSemanticsNode().config[SemanticsProperties.Role]); assertEquals(Role.Checkbox, row(0).fetchSemanticsNode().config[SemanticsProperties.Role])
    }

    // Numele din foaie sunt cele din tabelul site-ului, deci site-ul recunoaște ce s-a adăugat aici.
    @Test fun romanianNamesAreTheSitesOwn() {
        start(ONE); life()
        for (k in LifeEvents.Kind.entries) { click("life_$k"); LifeEvents.rows(state(), k, LifeEvents.defaultDate(k, today), today).forEach { row(it.i).assertTextContains(it.name) } }
    }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTexts() {
        start(ONE); life("Add a due date")
        for (t in listOf("What's changing in your life?", "Pick the event and LaTimp makes the plan. You just confirm.", "New car", "Moving", "Baby", "Wedding", "Trip", "New job", "Road tax", "Car tax", "Add 5 dates")) assertTrue(t, shown(t))
        for (k in LifeEvents.Kind.entries) { click("life_$k"); LifeEvents.rows(state(), k, today, today).forEach { r -> if (r.name !in setOf("RCA", "ITP")) assertFalse("${r.name} netradus", rule.onAllNodesWithText(r.name).fetchSemanticsNodes(false).isNotEmpty()) } }
        click("life_wed"); row(0).assertTextContains("date has passed", substring = true); click("life_baby"); assertTrue(shown("Birth certificate")); click("life_go"); island("4 dates added from the “Baby” plan"); assertTrue("Certificat de naștere" in items().map { it.s("n") }) // în agendă rămân numele site-ului
        life("Add a due date"); click("life_baby"); for (i in 0..3) row(i).assertIsNotEnabled(); assertTrue(shown("already in your agenda")); back()
        RuntimeEnvironment.setQualifiers("ro-w360dp-h2400dp"); rotate(); life(); click("life_baby"); for (i in 0..3) row(i).assertIsNotEnabled(); rule.onNodeWithTag("life_go").assertIsNotEnabled()
        assertEquals(5, state()["items"]!!.jsonArray.size)
    }
}
