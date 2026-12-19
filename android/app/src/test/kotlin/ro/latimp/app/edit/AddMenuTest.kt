package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private val WITH_ITEM = LtState.parse("""{"items":[{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}],"cars":[]}""")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp") // bara plutește peste conținut (performScrollTo duce cardul la marginea ecranului, sub bară): ecran destul de înalt ca nimic să nu aibă nevoie de derulare
class AddMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(canWrite: Boolean = true) = rule.setContent { LtTheme { Shell(WITH_ITEM, TODAY, canWrite) } }

    @Test fun plusMenuHasFiveSiteOptions() {
        show()
        rule.onNodeWithContentDescription("Adaugă un termen").assertIsEnabled().performClick()
        listOf("Abonament", "Factură", "Mașină", "Zi de naștere", "Altceva").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("Eveniment de viață").assertDoesNotExist()
        rule.onNodeWithText("Din mesaj sau e-mail").assertDoesNotExist()
    }

    @Test fun plusPickOpensNewSheet() {
        show()
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.onNodeWithTag("add_fac").performClick()
        rule.onNodeWithText("Termen nou").assertExists()
    }

    @Test fun plusDisabledWhileImportPending() {
        show(canWrite = false)
        rule.onNodeWithContentDescription("Adaugă un termen").assertIsNotEnabled().performClick()
        rule.onNodeWithText("Abonament").assertDoesNotExist()
        rule.onNodeWithText("Se încarcă…").assertExists()
    }

    @Test fun moreMenuEditOpensSheet() { // abonamentul n-are „Editează” pe card: Detalii → „Editează” din foaia Detalii
        show()
        rule.onNodeWithTag("act_a1").performScrollTo().performClick() // cardul e sub marginea ecranului mic al testului
        rule.onNodeWithTag("det_edit").performClick()
        rule.onNodeWithTag("f_note").assertExists()
    }

    @Test fun moreMenuEditOpensSheetForNonSubscription() { // „⋯” → „Editează” la un termen obișnuit
        rule.setContent { LtTheme { Shell(LtState.parse("""{"items":[{"id":"p1","g":"per","t":"prog","n":"Dentist","d":"2026-12-17"}],"cars":[]}"""), TODAY, true) } }
        rule.onNodeWithTag("more_p1").performScrollTo().performClick()
        rule.onNodeWithTag("more_edit").performClick()
        rule.onNodeWithTag("f_note").assertExists()
    }

    @Test fun moreMenuEditDisabledWhileImportPending() {
        show(canWrite = false)
        rule.onNodeWithTag("act_a1").performScrollTo().performClick() // cardul e sub marginea ecranului mic al testului
        rule.onNodeWithTag("f_note").assertDoesNotExist()
    }
}
