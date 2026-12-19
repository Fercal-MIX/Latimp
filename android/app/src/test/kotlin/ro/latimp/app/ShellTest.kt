package ro.latimp.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import java.time.LocalDate
import ro.latimp.core.LtState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class ShellTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun tabsSwitchAndBackReturnsToAgenda() {
        rule.setContent { LtTheme { Shell(LtState.fresh(), LocalDate.of(2026, 12, 16)) } }
        rule.onNodeWithTag("tab_free").performClick()
        rule.onNodeWithTag("tab_title").assertTextEquals("Timp liber")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithTag("tab_agenda").assertIsSelected()
        // la rădăcină nu rămâne niciun callback: înapoi e al sistemului (închidere, predictive back)
        rule.activityRule.scenario.onActivity { assertFalse(it.onBackPressedDispatcher.hasEnabledCallbacks()) }
    }

    @Test fun selectedTabSurvivesRecreation() {
        val t = StateRestorationTester(rule)
        t.setContent { LtTheme { Shell(LtState.fresh(), LocalDate.of(2026, 12, 16)) } }
        rule.onNodeWithTag("tab_more").performClick()
        t.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag("tab_more").assertIsSelected()
    }

    @Test fun tabRowIsSelectableGroup() {
        rule.setContent { LtTheme { Shell(LtState.fresh(), LocalDate.of(2026, 12, 16)) } }
        // bara de unelte a Agendei are și ea un grup (Listă/Calendar): îl căutăm pe cel care conține filele
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and hasAnyDescendant(hasTestTag("tab_agenda"))).assertExists()
    }
}
