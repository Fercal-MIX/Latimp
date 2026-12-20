package ro.latimp.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private fun item(id: String, g: String, d: String) = """{"id":"$id","g":"$g","t":"${if (g == "auto") "itp" else "sub"}","n":"N$id","p":10,"c":"m","d":"$d"}"""
private val THREE = LtState.parse("""{"items":[${item("a1", "sub", "2026-12-21")},${item("a2", "sub", "2027-01-05")},${item("a3", "auto", "2027-02-10")}],"cars":[]}""")
private val EIGHT = LtState.parse("""{"items":[${(1..8).joinToString(",") { item("b$it", "sub", "2027-0${it}-10") }}],"cars":[]}""")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h800dp")
class NavBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(state: kotlinx.serialization.json.JsonObject = THREE) = rule.setContent { LtTheme { Shell(state, TODAY) } }
    private fun level(n: Int) = rule.onNodeWithTag("page").assert(SemanticsMatcher.expectValue(BackdropLevel, n))
    private fun openAgendaMenu() { rule.onNodeWithTag("tab_agenda").performClick(); rule.onNodeWithTag("nav_menu").assertExists() }

    @Test @Config(sdk = [35], qualifiers = "ro-w800dp-h900dp")
    fun bottomBarIsFloatingPillMax420() {
        show()
        val bar = rule.onNodeWithTag("navbar")
        bar.assertWidthIsEqualTo(420.dp).assertLeftPositionInRootIsEqualTo(190.dp)
        assertTrue("bara plutește, nu e lipită de marginea de jos", bar.getUnclippedBoundsInRoot().bottom < 900.dp)
    }

    @Test fun selectedTabPillMoves() {
        show()
        fun gap(tab: String) = (rule.onNodeWithTag("tab_pill").getUnclippedBoundsInRoot().left - rule.onNodeWithTag(tab).getUnclippedBoundsInRoot().left).value
        assertTrue(Math.abs(gap("tab_agenda")) <= 1f) // 1 dp: lățimea filei se rotunjește la pixel
        rule.onNodeWithTag("tab_free").performClick()
        rule.waitForIdle()
        assertTrue(Math.abs(gap("tab_free")) <= 1f)
    }

    @Test fun fabUnderOpenAgendaMenu() { // q8i/q8l: `.afab` și `.nmenu` au z-index 12, meniul vine mai târziu în pagină și acoperă „+”
        show()
        openAgendaMenu()
        val fab = rule.onNodeWithContentDescription("Adaugă un termen")
        val menu = rule.onNodeWithTag("nav_menu").fetchSemanticsNode().boundsInRoot
        val c = fab.fetchSemanticsNode().boundsInRoot.center
        assertTrue("meniul acoperă „+”: $menu ⊃ $c", menu.contains(c))
        fab.performTouchInput { click(center) }
        rule.waitForIdle()
        rule.onNodeWithTag("add_alt").assertDoesNotExist() // atingerea a nimerit meniul, nu „+”
    }

    @Test fun activeTabOpensMenu() {
        show()
        rule.onNodeWithTag("nav_menu").assertDoesNotExist()
        openAgendaMenu()
        rule.onNodeWithTag("tab_agenda").performClick() // o nouă atingere pe filă îl închide
        rule.waitForIdle(); rule.onNodeWithTag("nav_menu").assertDoesNotExist()
        openAgendaMenu()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() } // înapoi (Escape) îl închide
        rule.waitForIdle(); rule.onNodeWithTag("nav_menu").assertDoesNotExist()
        rule.onNodeWithTag("tab_agenda").assertIsSelected()
        // Timp liber și Mai mult: meniurile vin la etapele 5 și 7, deci atingerea filei active nu face nimic
        rule.onNodeWithTag("tab_free").performClick(); rule.onNodeWithTag("tab_free").performClick()
        rule.waitForIdle(); rule.onNodeWithTag("nav_menu").assertDoesNotExist()
    }

    @Test fun agendaMenuListsFiltersWithCounts() {
        show()
        openAgendaMenu()
        rule.onNodeWithTag("nav_f_all").assertTextEquals("Toate", "3")
        rule.onNodeWithTag("nav_f_sub").assertTextEquals("Abonamente", "2")
        rule.onNodeWithTag("nav_f_auto").assertTextEquals("Auto", "1")
        rule.onNodeWithTag("nav_f_casa").assertTextEquals("Casă") // fără numărătoare când e 0, ca pe site
        rule.onNodeWithTag("nav_f_all").assertIsSelected()
        rule.onNodeWithTag("nav_menu_filter").assertTextEquals("Toate")
        rule.onNodeWithText("Ce vezi").assertExists(); rule.onNodeWithText("Cum arată").assertExists()
        rule.onNodeWithText("Statistici pe categorii").assertDoesNotExist() // shortcut: 2d
    }

    @Test fun agendaMenuSwitchesView() {
        show()
        openAgendaMenu()
        rule.onNodeWithTag("nav_v_list").assertIsSelected()
        rule.onNodeWithTag("nav_v_month").performClick()
        rule.waitForIdle(); rule.onNodeWithTag("nav_menu").assertDoesNotExist() // alegerea închide meniul
        openAgendaMenu()
        rule.onNodeWithTag("nav_v_month").assertIsSelected(); rule.onNodeWithTag("nav_v_list").assertIsNotSelected()
        rule.onNodeWithTag("nav_f_sub").performClick()
        rule.waitForIdle()
        openAgendaMenu()
        rule.onNodeWithTag("nav_f_sub").assertIsSelected(); rule.onNodeWithTag("nav_f_all").assertIsNotSelected()
        rule.onNodeWithTag("nav_menu_filter").assertTextEquals("Abonamente")
    }

    @Test fun viewStateSurvivesRecreation() {
        val t = StateRestorationTester(rule)
        t.setContent { LtTheme { Shell(THREE, TODAY) } }
        openAgendaMenu(); rule.onNodeWithTag("nav_f_auto").performClick(); rule.waitForIdle()
        t.emulateSavedInstanceStateRestore()
        openAgendaMenu()
        rule.onNodeWithTag("nav_f_auto").assertIsSelected()
    }

    @Test fun otherTabClosesMenuAndSwitches() {
        show()
        openAgendaMenu()
        rule.onNodeWithTag("tab_free").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nav_menu").assertDoesNotExist()
        rule.onNodeWithTag("tab_free").assertIsSelected()
        rule.onNodeWithTag("tab_title").assertTextEquals("Timp liber")
    }

    @Test fun lastCardNotUnderBar() {
        show(EIGHT)
        rule.onNodeWithTag("agenda_scroll").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100000f) }
        rule.waitForIdle()
        val card = rule.onNodeWithTag("card_b8").getUnclippedBoundsInRoot()
        val bar = rule.onNodeWithTag("navbar").getUnclippedBoundsInRoot()
        assertTrue("ultimul card (${card.bottom}) e sub bară (${bar.top})", card.bottom <= bar.top)
    }

    @Test fun sheetOpensBackdrop() {
        show()
        level(0)
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.onNodeWithTag("add_fac").performClick()
        rule.onNodeWithText("Termen nou").assertExists()
        level(6)
    }

    @Test fun menuOpensBackdrop() {
        show()
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        level(18)
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.waitForIdle(); level(0)
        openAgendaMenu(); level(18)
        rule.onNodeWithTag("tab_agenda").performClick()
        rule.waitForIdle(); level(0)
    }

    @Test @Config(sdk = [30])
    fun noBlurBelowApi31DoesNotCrash() {
        show()
        openAgendaMenu(); level(18)
        rule.onNodeWithTag("tab_agenda").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.onNodeWithTag("add_fac").performClick()
        rule.onNodeWithText("Termen nou").assertExists()
        level(6)
    }

    @Test fun tabTargetsAre48dp() {
        show()
        listOf("tab_agenda", "tab_free", "tab_more").forEach { rule.onNodeWithTag(it).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp) }
        openAgendaMenu()
        listOf("nav_f_all", "nav_f_casa", "nav_v_list", "nav_v_month").forEach { rule.onNodeWithTag(it).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp) }
    }
}
