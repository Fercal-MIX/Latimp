package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.core.Agenda
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private const val ITEMS = """[
 {"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"a2","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":"2026-12-23"},
 {"id":"a3","g":"auto","t":"itp","n":"Dacia","d":"2027-01-14","rep":24},
 {"id":"a4","g":"per","t":"zi","n":"Ana","d":"2026-12-27","rep":12,"auto":true},
 {"id":"a5","g":"sub","t":"sub","n":"iCloud","p":120,"c":"y","d":"2026-12-14"},
 {"id":"a6","g":"per","t":"prog","n":"Dentist","d":"2026-12-17"},
 {"id":"a7","g":"auto","t":"rca","n":"Dacia","d":"2027-02-14","rep":12}]"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class AgendaScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(items: String = ITEMS, extra: String = "") {
        val all = if (extra.isEmpty()) items else items.trimEnd().removeSuffix("]") + "," + extra + "]"
        val state = Agenda.roll(LtState.parse("""{"items":$all,"nt":{"d":7}}"""), TODAY)
        rule.setContent { LtTheme { AgendaScreen(state, TODAY) } }
    }

    @Test fun heroShowsNextDeadline() { show(); rule.onNodeWithTag("hero").assertTextContains("Dentist").assertTextContains("1").assertTextContains("zi") }
    @Test fun upNextFollowsHero() { show(); rule.onAllNodesWithTag("next").onFirst().assertTextContains("Netflix") }
    @Test fun monthHeadersAndYear() { show(); rule.onNodeWithText("Decembrie").assertExists(); rule.onNodeWithText("Ianuarie 2027").assertExists() }
    @Test fun subscriptionPriceAndStatus() { show(); rule.onNodeWithTag("card_a1").assertTextContains("40 lei/lună").assertTextContains("se reînnoiește în 5 zile") }
    @Test fun agendaShowsWithInvalidItem() {
        show(extra = """{"id":"z","g":"sub","n":"Rupt","d":"2026-02-30"}""")
        rule.onNodeWithTag("hero").assertTextContains("Dentist")
        rule.onNodeWithText("Rupt").assertDoesNotExist()
        rule.onNodeWithTag("card_a1").assertExists()
    }
    // Fără `id`, „Editează” ar adăuga un duplicat (și „Șterge” n-ar face nimic): „⋯” nu apare.
    @Test fun itemWithoutIdHasNoMoreMenu() {
        show(items = """[{"g":"sub","t":"sub","n":"FaraId","p":5,"c":"m","d":"2026-12-20"}]""")
        rule.onNodeWithTag("card_0").assertExists()
        rule.onAllNodesWithTag("more_0").assertCountEquals(0)
    }
    // q9y + q9i: cât insula poartă alerta, eroul „Atenție”/„Azi” nu se desenează; amânatul rămâne în erou (`a` îl păstrează), dar nu poartă alerta (q9w:95)
    private val SNZ = "\",\"snz\":\"2099-01-01T00:00:00Z\""
    @Test fun heroExpiredShowsWhenSnoozed() {
        show(items = """[{"id":"e","g":"auto","t":"itp","n":"Dacia","d":"2026-12-13$SNZ}]""")
        rule.onNodeWithTag("hero").assertTextEquals("Atenție", "A expirat ceva", "ITP · Dacia, de 3 zile")
    }
    @Test fun heroDueTodayShowsWhenSnoozed() {
        show(items = """[{"id":"t","g":"per","t":"prog","n":"Dentist","d":"2026-12-16$SNZ}]""")
        rule.onNodeWithTag("hero").assertTextEquals("Azi", "Dentist", "Termenul e azi")
    }
    @Test fun heroHiddenWhenIslandCarriesAlert() {
        show(items = """[{"id":"e","g":"auto","t":"itp","n":"Dacia","d":"2026-12-13"},{"id":"f","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-30"}]""")
        rule.onAllNodesWithTag("hero").assertCountEquals(0)
        rule.onNodeWithTag("tb_filters").assertExists()
    }
    @Test fun heroDueTodayHiddenWhenIslandCarriesAlert() {
        show(items = """[{"id":"t","g":"per","t":"prog","n":"Dentist","d":"2026-12-16"}]""")
        rule.onAllNodesWithTag("hero").assertCountEquals(0)
    }
    @Test fun heroShownWhenTopItemIsFuture() { // 5 zile: inel în erou, insula tace (maxT 7, dar primul termen nu e azi sau trecut)
        show(items = """[{"id":"f","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}]""")
        rule.onNodeWithTag("hero").assertTextContains("Netflix")
    }
    @Test fun subHeroShownEvenWithExpiredItem() {
        val state = Agenda.roll(LtState.parse("""{"items":[{"id":"e","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-13"}],"nt":{"d":7}}"""), TODAY)
        rule.setContent { LtTheme { AgendaScreen(state, TODAY, nav = AgendaNav(fil = "sub")) } }
        rule.onNodeWithTag("hero").assertTextContains("Plătești acum")
    }
    @Test fun agendaHasTitleAndSubtitle() {
        show()
        rule.onNodeWithTag("agenda_title").assertTextEquals("Agendă").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        rule.onNodeWithTag("agenda_subtitle").assertTextEquals("Termene, plăți și zile importante")
        assertTrue(rule.onNodeWithTag("agenda_title").getUnclippedBoundsInRoot().top < rule.onNodeWithTag("hero").getUnclippedBoundsInRoot().top)
    }
    @Test fun tags() {
        show(extra = """{"id":"x","g":"sub","n":"Demo","p":5,"c":"m","d":"2027-03-01","ex":1}""")
        rule.onNodeWithTag("card_x").assertTextContains("exemplu")
        rule.onNodeWithTag("card_a3").assertTextContains("Auto")
        rule.onNodeWithTag("card_a6").assertTextContains("Programare")
    }
    @Test fun upNextDropsHero() {
        show()
        // 7 elemente cu zile >= 0; primul (Dentist) e în inel, deci rămân 6
        rule.onAllNodesWithTag("next").assertCountEquals(6)
        rule.onAllNodesWithTag("next").onFirst().assertTextContains("Netflix")
        rule.onAllNodes(hasTestTag("next") and hasText("Dentist", substring = true)).assertCountEquals(0)
    }
    @Test fun emptyAgenda() { show(items = "[]"); rule.onNodeWithText("Adaugă primul tău termen").assertExists(); rule.onAllNodesWithTag("hero").assertCountEquals(0) }

    @Test fun exampleWithBooleanTrueStillTagged() {
        show(extra = """{"id":"x","g":"sub","n":"Demo","p":5,"c":"m","d":"2027-03-01","ex":true}""")
        rule.onNodeWithTag("card_x").assertTextContains("exemplu")
    }
    // Exemplul (ex:1) nu intră la „Ce urmează”, chiar dacă e aproape.
    @Test fun exampleIsNotUpNext() {
        show(extra = """{"id":"x","g":"sub","n":"Demo","p":5,"c":"m","d":"2026-12-19","ex":1}""")
        rule.onAllNodesWithTag("next").assertCountEquals(6)
        rule.onAllNodes(hasTestTag("next") and hasText("Demo", substring = true)).assertCountEquals(0)
    }
    // Grupurile din q3c: titlu din TYN final, eticheta grupului (GN), preț „X lei”, verbele din `stat()`.
    @Test fun overdueBill() {
        show(extra = """{"id":"f1","g":"fac","t":"cur","n":"Enel","p":230,"d":"2026-12-10"}""")
        rule.onNodeWithTag("card_f1").assertTextContains("Curent · Enel").assertTextContains("230 lei").assertTextContains("Facturi").assertTextContains("întârziat de 6 zile")
    }
    @Test fun upcomingBillAndTaxVerbs() {
        show(extra = """{"id":"f2","g":"fac","t":"xf","n":"Salubritate","p":0,"d":"2026-12-18"},
            {"id":"t3","g":"fis","t":"imp2","n":"","d":"2026-12-23","p":"150"}""")
        rule.onNodeWithTag("card_f2").assertTextContains("Salubritate").assertTextContains("scadentă în 2 zile")
        rule.onNodeWithTag("card_t3").assertTextContains("Impozit local, rata a doua").assertTextContains("150 lei").assertTextContains("Taxe").assertTextContains("de plătit în 7 zile")
    }
    @Test fun documentHomeAndHealthVerbs() {
        show(extra = """{"id":"d1","g":"doc","t":"pas","n":"Ana","d":"2026-12-20"},{"id":"d2","g":"doc","t":"ci","d":"2026-12-14"},
            {"id":"c1","g":"casa","t":"cen","n":"Apartament","d":"2026-12-17"},{"id":"s1","g":"san","t":"den","n":"Ana","d":"2026-12-12"},
            {"id":"o1","g":"per","t":"onom","n":"Maria","d":"2026-12-16"}""")
        rule.onNodeWithTag("card_d1").assertTextContains("Pașaport · Ana").assertTextContains("Documente").assertTextContains("expiră în 4 zile")
        rule.onNodeWithTag("card_d2").assertTextContains("expirat de 2 zile")
        rule.onNodeWithTag("card_c1").assertTextContains("Verificare centrală · Apartament").assertTextContains("Casă").assertTextContains("programat mâine")
        rule.onNodeWithTag("card_s1").assertTextContains("expirat de 4 zile")
        rule.onNodeWithTag("card_o1").assertTextContains("Onomastică").assertTextContains("are loc azi")
    }
}
