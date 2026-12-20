package ro.latimp.app.money

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.ItemRules
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private const val ITEMS = """
 {"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"h1","g":"sub","t":"sub","n":"HBO Max","p":20,"c":"m","d":"2026-12-22"},
 {"id":"s1","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":"2026-12-23"},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","p":230,"d":"2026-12-28"}"""
private const val SEED = """{"items":[$ITEMS],"cars":[]}"""
private const val NO_SUMS = """{"items":[{"id":"x1","g":"sub","t":"sub","n":"Fără sumă","p":"","c":"m","d":"2026-12-21"}],"cars":[]}"""

/** „Banii mei” (q8j `abView` + q9v `moneyBlock`): blocul din Mai mult, ecranul cu bule și Înapoi. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class MoneyScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState

    private fun start(seed: String = SEED) {
        val store = StateStore(folder.root); store.save(LtState.parse(seed))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }) { app.commit(it) } } }
    }

    private fun openMoney() { rule.onNodeWithTag("tab_more").performClick(); rule.onNodeWithTag("money_block").performClick(); rule.waitForIdle() }
    private fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    @Test fun moreTabShowsMoneyBlock() {
        start()
        rule.onNodeWithTag("tab_more").performClick()
        rule.onNodeWithTag("money_block_total", useUnmergedTree = true).assertTextEquals("316 lei") // 40 + 20 + 26 + 230
        rule.onNodeWithTag("money_block").assertExists()
    }

    @Test fun moreTabBlockWithoutSums() {
        start(NO_SUMS)
        rule.onNodeWithTag("tab_more").performClick()
        rule.onNodeWithTag("money_block_empty", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("money_block_total", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun bubbleTapOpensCategory() {
        start(); openMoney()
        rule.onNodeWithTag("ab_title").assertTextEquals("Banii mei")
        rule.onNodeWithTag("bubble_str").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ab_title").assertTextEquals("Streaming")
        rule.onNodeWithTag("ab_subtitle").assertTextEquals("2 plăți · 19% din total") // 60 din 316
        rule.onNodeWithTag("ab_total").assertTextEquals("60 lei")
        rule.onNodeWithTag("ab_pay_n1").assertExists(); rule.onNodeWithTag("ab_pay_h1").assertExists()
        rule.onNodeWithTag("bubble_str:n1").assertExists()
    }

    @Test fun singlePaymentCategoryOpens() {
        start(); openMoney()
        rule.onNodeWithTag("bubble_muz").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ab_title").assertTextEquals("Muzică și cărți")
        rule.onNodeWithTag("ab_subtitle").assertTextEquals("1 plată · 8% din total")
        rule.onNodeWithTag("bubble_muz:s1").assertExists()
    }

    @Test fun paymentRowOpensEditSheet() {
        start(); openMoney()
        rule.onNodeWithTag("ab_row_str").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ab_pay_n1").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("f_n").assertTextContains("Netflix")
    }

    @Test fun openCategoryVanishesReturnsToAll() {
        start(); openMoney()
        rule.onNodeWithTag("bubble_muz").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ab_title").assertTextEquals("Muzică și cărți")
        rule.runOnIdle { app.commit(ItemRules.remove(app.state.value, "s1").first) } // ultima plată a categoriei
        rule.waitForIdle()
        rule.onNodeWithTag("ab_title").assertTextEquals("Banii mei")
        rule.onAllNodesWithTag("ab_row_muz").assertCountEquals(0)
        rule.onNodeWithTag("ab_row_str").assertExists()
    }

    @Test fun backLeavesCategoryFirst() {
        start(); openMoney()
        rule.onNodeWithTag("bubble_str").performClick(); rule.waitForIdle()
        back(); rule.onNodeWithTag("ab_title").assertTextEquals("Banii mei") // din categorie la toate
        back(); rule.onAllNodesWithTag("ab_title").assertCountEquals(0); rule.onNodeWithTag("money_block").assertExists() // din Banii mei la Mai mult
        rule.onNodeWithTag("tab_more").assertIsSelected()
        back(); rule.onNodeWithTag("tab_agenda").assertIsSelected() // apoi comportamentul de până acum
    }

    @Test fun subtitleIsTheSitesTextInEachState() {
        start(NO_SUMS); openMoney()
        rule.onNodeWithTag("ab_subtitle").assertTextEquals("Cât plătești pe lună, pe categorii") // abView: fără bule, q9v nu schimbă nimic
    }

    @Test fun subtitleAfterClosingCategoryIsTheOneFromAbText() {
        start(); openMoney()
        rule.onNodeWithTag("ab_subtitle").assertTextEquals("Cât te costă pe lună, pe categorii") // q9v, la prima afișare
        rule.onNodeWithTag("bubble_str").performClick(); rule.waitForIdle()
        back()
        rule.onNodeWithTag("ab_subtitle").assertTextEquals("Cât plătești pe lună, pe categorii") // `abText` din q8j îl pune înapoi, q9v schimbă doar titlul
    }

    @Test fun emptyStateAddsSubscription() {
        start(NO_SUMS); openMoney()
        rule.onNodeWithTag("ab_empty").assertExists()
        rule.onNodeWithTag("ab_empty_add").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tab_agenda").assertIsSelected()
        rule.onNodeWithTag("f_n").assertExists() // foaia de abonament nou
    }

    @Test fun reduceMotionSnapsBubbles() {
        start("""{"items":[$ITEMS],"cars":[],"ui":{"motion":"off"}}"""); openMoney()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("bubble_str").performSemanticsAction(SemanticsActions.OnClick) // fără ceas automat, atingerea reală n-ar ajunge
        rule.waitForIdle() // fără ceas automat, waitForIdle doar golește coada (notificările de stare), nu mișcă ceasul
        repeat(4) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag("ab_title").assertTextEquals("Streaming")
        rule.mainClock.advanceTimeBy(200) // o treime din 600 ms: cu numărătoarea ar fi pe la 140
        rule.onNodeWithTag("ab_total").assertTextEquals("60 lei") // fără numărătoare de 600 ms
        rule.onNodeWithTag("bubble_str:n1").assertExists() // plățile apar pe loc, nu cresc din bula categoriei
    }

    @Test fun leavingMoreOrRetappingResetsMoneyView() {
        start(); openMoney()
        rule.onNodeWithTag("bubble_str").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tab_more").performClick(); rule.waitForIdle() // atingere pe fila activă
        rule.onNodeWithTag("money_block").assertExists(); rule.onAllNodesWithTag("ab_title").assertCountEquals(0)
        rule.onNodeWithTag("money_block").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ab_title").assertTextEquals("Banii mei")
        rule.onNodeWithTag("tab_agenda").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tab_more").performClick(); rule.waitForIdle() // după „Adaugă un abonament” te întorci la bloc, nu la ecranul gol
        rule.onNodeWithTag("money_block").assertExists(); rule.onAllNodesWithTag("ab_title").assertCountEquals(0)
    }

    @Test fun editSheetTakesBackBeforeCategory() {
        start(); openMoney()
        rule.onNodeWithTag("ab_row_str").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ab_pay_n1").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("f_n").assertExists()
        back(); rule.mainClock.advanceTimeBy(500)
        rule.onAllNodesWithTag("f_n").assertCountEquals(0) // întâi se închide foaia
        rule.onNodeWithTag("ab_title").assertTextEquals("Streaming") // categoria rămâne deschisă
    }

    @Test fun bubblesDescribedForTalkBackAndHiddenOnesAreNot() {
        start(); openMoney()
        rule.onNodeWithTag("bubble_str").assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Streaming, 60 lei pe lună")))
        rule.onNodeWithTag("bubble_str").assertHasClickAction()
        rule.onNodeWithTag("bubble_str").performClick(); rule.waitForIdle()
        rule.onAllNodesWithTag("bubble_str").assertCountEquals(0) // categoria deschisă s-a strâns în membrană: fără focus și fără atingere
        rule.onNodeWithTag("bubble_str:n1").assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Netflix, 40 lei pe lună")))
        rule.onNodeWithTag("bubble_muz").assertHasClickAction() // celelalte categorii rămân bule mici pe margine
    }
}
