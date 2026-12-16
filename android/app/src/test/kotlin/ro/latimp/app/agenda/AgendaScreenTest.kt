package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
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
    @Test fun heroExpired() {
        show(items = """[{"id":"e","g":"auto","t":"itp","n":"Dacia","d":"2026-12-13"}]""")
        rule.onNodeWithTag("hero").assertTextContains("A expirat ceva")
        val cfg = rule.onNodeWithTag("hero").fetchSemanticsNode().config.toString()
        org.junit.Assert.assertTrue(cfg, cfg.contains("ITP"))
        rule.onNodeWithTag("hero").assertTextContains("de 3 zile")
    }
    @Test fun heroDueToday() {
        show(items = """[{"id":"t","g":"per","t":"prog","n":"Dentist","d":"2026-12-16"}]""")
        rule.onNodeWithTag("hero").assertTextContains("Azi").assertTextContains("Dentist").assertTextContains("Termenul e azi")
    }
    @Test fun tags() {
        show(extra = """{"id":"x","g":"sub","n":"Demo","p":5,"c":"m","d":"2027-03-01","ex":true}""")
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
    @Test fun emptyAgenda() { show(items = "[]"); rule.onNodeWithText("Nimic programat").assertExists() }
}
