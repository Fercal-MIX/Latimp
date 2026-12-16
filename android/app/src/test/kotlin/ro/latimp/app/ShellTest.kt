package ro.latimp.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShellTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun tabsSwitchAndBackReturnsToAgenda() {
        var exited = false
        rule.setContent { LtTheme { Shell { exited = true } } }
        rule.onNodeWithTag("tab_free").performClick()
        // eticheta barei + titlul filei
        rule.onAllNodesWithText("Timp liber", useUnmergedTree = true).assertCountEquals(2)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithTag("tab_agenda").assertIsSelected()
        assertFalse(exited)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        assertTrue(exited)
    }

    @Test fun selectedTabSurvivesRecreation() {
        val t = StateRestorationTester(rule)
        t.setContent { LtTheme { Shell {} } }
        rule.onNodeWithTag("tab_more").performClick()
        t.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag("tab_more").assertIsSelected()
    }
}
