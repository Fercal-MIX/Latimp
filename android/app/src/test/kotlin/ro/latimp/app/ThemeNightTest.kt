package ro.latimp.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.agenda.moreBtn
import ro.latimp.app.ui.LtDark
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

/** Tema întunecată: textul fără culoare proprie ia culoarea temei, nu negrul implicit din Compose. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w400dp-h2400dp-night")
class ThemeNightTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun SemanticsNodeInteraction.color(): Color {
        val l = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(l)
        return l.single().layoutInput.style.color
    }
    private fun contrast(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)
    private fun readable(what: String, text: Color, bg: Color) = assertTrue("$what: $text pe $bg, contrast ${contrast(text, bg)}", contrast(text, bg) >= 4.5f)

    @Test fun plainTextIsNotBlack() {
        rule.setContent { LtTheme { Text("simplu") } }
        assertEquals(LtDark.onBackground, rule.onNodeWithText("simplu").color())
    }

    // Butoanele din Mai mult: textul lor e alb; pe site fundalul lor aproape negru se pierde în foaia întunecată.
    @Test fun moreButtonStandsOutFromTheSheet() {
        var button = Color.Unspecified; rule.setContent { LtTheme { button = (moreBtn() as SolidColor).value } }; rule.waitForIdle()
        readable("butonul", Color.White, button); assertTrue("$button pe foaie: ${contrast(button, LtDark.surfaceContainer)}", contrast(button, LtDark.surfaceContainer) >= 2.5f)
    }

    @Test fun agendaTextsAreReadable() {
        val s = LtState.parse("""{"items":[{"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-24"}],"cars":[]}""")
        rule.setContent { LtTheme { Shell(s, LocalDate.of(2026, 12, 22)) } }
        readable("titlul Agendei", rule.onNodeWithTag("agenda_title", useUnmergedTree = true).color(), LtDark.background)
        readable("Filtre", rule.onNodeWithText("Filtre", useUnmergedTree = true).color(), LtDark.surfaceVariant)
        val titles = rule.onAllNodesWithText("Netflix", useUnmergedTree = true)
        val n = titles.fetchSemanticsNodes().size
        assertTrue("niciun card", n > 0)
        for (i in 0 until n) readable("titlul cardului $i", titles[i].color(), LtDark.surfaceVariant)
    }
}
