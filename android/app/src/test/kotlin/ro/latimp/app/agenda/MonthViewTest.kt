package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.junit.Assert.assertEquals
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
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private const val SEED = """{"items":[
 {"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"h1","g":"per","t":"prog","n":"Dentist","d":"2026-12-25"},
 {"id":"h2","g":"per","t":"prog","n":"Frizer","d":"2026-12-25"},
 {"id":"m1","g":"auto","t":"itp","n":"Mașină","car":"c1","d":"2027-01-17","rep":24}],
 "cars":[{"id":"c1","n":"Mașină"}],"nt":{"d":7}}"""

/** Calendarul (q5e `calView`/`calAdd`, q8k `nxHtml`/`nxGo`/`calFx`, q9v `nxGo`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class MonthViewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    private lateinit var store: StateStore
    private fun start() {
        store = StateStore(folder.root); store.save(LtState.parse(SEED))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        val app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }) } }
        tap("tb_month")
    }
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() }
    private fun desc(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()

    @Test fun calendarShowsGridAndLegend() {
        start()
        rule.onNodeWithTag("cal_title").assertTextEquals("Decembrie 2026")
        (1..31).forEach { rule.onNodeWithTag("cday_2026-12-%02d".format(it)).assertExists() }
        rule.onNodeWithTag("cday_2027-01-01").assertDoesNotExist()
        rule.onNodeWithTag("cal_prev").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        rule.onNodeWithTag("cday_2026-12-16").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Punct: termen. Cifră colorată: zi liberă legală.").assertExists()
        rule.onNodeWithTag("cal_title").assertIsDisplayed()
        rule.onNodeWithTag("cal_dow").assertTextEquals("L", "M", "M", "J", "V", "S", "D")
    }

    @Test fun dayTapShowsItsCards() {
        start()
        rule.onNodeWithTag("card_a1").assertDoesNotExist()
        tap("cday_2026-12-21")
        rule.onNodeWithTag("cal_day_title").assertTextEquals("21 dec.")
        rule.onNodeWithTag("card_a1").assertExists()
        rule.onNodeWithTag("card_h1").assertDoesNotExist()
        rule.onNodeWithTag("cal_add_day").assertExists(); rule.onNodeWithTag("cal_today").assertExists(); rule.onNodeWithTag("cal_close").assertExists()
        tap("cday_2026-12-21") // a doua atingere pe aceeași zi o închide (`CDAY==ds?"":ds`)
        rule.onNodeWithTag("cal_day_title").assertDoesNotExist()
        tap("cday_2026-12-25")
        rule.onNodeWithTag("cal_day_title").assertTextEquals("25 dec. · Crăciunul")
        rule.onNodeWithTag("card_h1").assertExists(); rule.onNodeWithTag("card_h2").assertExists()
        tap("cal_close")
        rule.onNodeWithTag("cal_day_title").assertDoesNotExist()
    }

    @Test fun emptyDayAddPrefillsDate() {
        start()
        tap("cday_2026-12-18")
        rule.onNodeWithText("Nimic în ziua asta.").assertExists()
        tap("cal_empty_add")
        rule.onNodeWithTag("f_d").assertTextContains("2026-12-18")
        rule.onNodeWithText("Termen nou").assertExists()
    }

    @Test fun addOnThisDayPrefillsDate() {
        start()
        tap("cday_2026-12-21")
        tap("cal_add_day")
        rule.onNodeWithTag("f_d").assertTextContains("2026-12-21")
    }

    @Test fun addOnDayUsesActiveFilterGroup() { // `editItem` (q3c): grupul filtrului activ când e din GORD, nu mereu abonament
        start()
        rule.onNodeWithTag("tb_filters").performClick(); rule.onNodeWithTag("nav_f_fac").performClick(); rule.waitForIdle()
        tap("cday_2026-12-18")
        tap("cal_empty_add")
        rule.onNodeWithTag("f_d").assertTextContains("2026-12-18")
        rule.onNodeWithTag("f_cat").assertDoesNotExist() // doar abonamentul are categorie; Facturi are „Ce factură”
    }

    @Test fun cancelNewFromDayWritesNothing() {
        start()
        val before = store.load()
        tap("cday_2026-12-21"); tap("cal_add_day")
        rule.onNodeWithTag("f_d").assertTextContains("2026-12-21")
        rule.onNodeWithText("Renunță").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
        rule.onNodeWithTag("f_d").assertDoesNotExist()
        assertEquals(before, store.load())
    }

    @Test fun upcomingStripOpensDay() {
        start()
        rule.onAllNodesWithTag("next").assertCountEquals(4) // în calendar „Ce urmează” rămâne întreg, cu primul termen (cel din erou) cu tot
        rule.onAllNodesWithTag("next")[3].performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() // Mașină, 17 ian. 2027
        rule.onNodeWithTag("cal_title").assertTextEquals("Ianuarie 2027")
        rule.onNodeWithTag("cal_day_title").assertTextEquals("17 ian.")
        rule.onNodeWithTag("card_m1").assertExists()
    }

    @Test fun swipeChangesMonth() {
        start()
        rule.onNodeWithTag("cal_grid").performTouchInput { swipeLeft() }
        rule.waitUntil(5000) { runCatching { rule.onNodeWithTag("cal_title").assertTextEquals("Ianuarie 2027") }.isSuccess }
        rule.onNodeWithTag("cday_2027-01-17").assertExists()
        tap("cal_prev"); rule.waitForIdle()
        rule.onNodeWithTag("cal_title").assertTextEquals("Decembrie 2026")
    }

    @Test fun holidayDayHasDescription() {
        start()
        assertEquals("25 dec., 2 termene, Crăciunul", desc("cday_2026-12-25"))
        assertEquals("21 dec., 1 termen", desc("cday_2026-12-21"))
        assertEquals("18 dec.", desc("cday_2026-12-18"))
        assertEquals("26 dec., A doua zi de Crăciun", desc("cday_2026-12-26"))
    }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishMonthNameAndDescriptions() {
        start()
        rule.onNodeWithTag("cal_title").assertTextEquals("December 2026")
        assertEquals("Dec 25, 2 due dates, Christmas Day", desc("cday_2026-12-25"))
        assertEquals("Dec 21, 1 due date", desc("cday_2026-12-21"))
        rule.onNodeWithTag("cday_2026-12-25").performClick(); rule.waitForIdle(); rule.onNodeWithTag("cal_day_title").assertTextEquals("Dec 25 · Christmas Day")
        rule.onNodeWithText("Dot: due date. Coloured number: public holiday.").assertExists()
    }

    @Test fun todayButtonReturnsToCurrentMonth() {
        start()
        tap("cal_next")
        rule.onNodeWithTag("cal_title").assertTextEquals("Ianuarie 2027")
        tap("cday_2027-01-17")
        tap("cal_today")
        rule.onNodeWithTag("cal_title").assertTextEquals("Decembrie 2026")
        rule.onNodeWithTag("cal_day_title").assertTextEquals("16 dec.")
    }

    @Test fun changingSegmentClearsDay() {
        start()
        tap("cday_2026-12-21")
        tap("tb_list"); tap("tb_month")
        rule.onNodeWithTag("cal_day_title").assertDoesNotExist()
    }
}
