package ro.latimp.app.money

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ro.latimp.app.ui.LtTheme
import ro.latimp.core.LtState
import ro.latimp.core.Money

/** Textul se vede întreg, fără tăieturi, la fontul de sistem mărit (1,3). Cu măsurarea nativă a textului: cea din modul vechi nu dă lățimi reale. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class FontScaleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026, 12, 16)
    private fun state(items: String) = LtState.parse("""{"items":[$items],"cars":[]}""")
    private fun big(content: @Composable () -> Unit) = rule.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f)) { LtTheme { content() } }
    }
    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val l = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(l)
        return l.single()
    }
    // `hasVisualOverflow` dă fals pozitiv în Robolectric (pe „0 lei” de 42 din 84 px): se măsoară direct, rânduri tăiate cu „…” și lățimea față de ce i s-a dat
    private fun TextLayoutResult.cut() = (0 until lineCount).any { isLineEllipsized(it) } || size.width > layoutInput.constraints.maxWidth
    private fun TextLayoutResult.info() = "w=${size.width} h=${size.height} lines=$lineCount ow=$didOverflowWidth oh=$didOverflowHeight in=${layoutInput.constraints} text=${layoutInput.text.text}"

    @Test fun totalRowKeepsPerYearTextWholeWithOpenCategory() {
        val s = state("""{"id":"o1","g":"sub","t":"sub","n":"Orange","p":1100,"c":"m","d":"2026-12-24"},{"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}""")
        big { MoneyScreen(s, "tel", {}, {}, {}, still = true) }
        rule.waitForIdle()
        rule.onNodeWithTag("ab_total").assertTextEquals("1.100 lei")
        rule.onNodeWithTag("ab_total_sub").assertTextEquals("pe lună, 13.200 lei pe an")
        val sub = rule.onNodeWithTag("ab_total_sub").layout()
        assertFalse("textul „pe lună, … pe an” e tăiat: ${sub.info()}", sub.cut())
        assertEquals("trece pe rândul următor, nu se strânge", 1, sub.lineCount)
    }

    @Test fun moneyBlockValuesAreNotClipped() {
        val s = state("""{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":12345,"c":"m","d":"2026-12-24"},{"id":"f1","g":"fac","t":"cur","n":"Enel","p":23456,"d":"2026-12-28"}""")
        big { MoneyBlock(Money.sum((s["items"] as JsonArray).map { it as JsonObject }), {}, still = true) }
        rule.waitForIdle()
        val cells = rule.onAllNodesWithTag("money_cell", useUnmergedTree = true)
        assertEquals(3, cells.fetchSemanticsNodes().size)
        for (i in 0 until 3) cells[i].layout().let { assertFalse("căsuța $i e tăiată: ${it.info()}", it.cut()) }
    }

    @Test fun forecastMonthLabelsAreNotClipped() {
        val s = state("""{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-24"}""")
        big { ForecastSheet(s, today) {} }
        rule.waitForIdle()
        val months = rule.onAllNodesWithTag("fc_month", useUnmergedTree = true)
        assertEquals(12, months.fetchSemanticsNodes().size)
        for (i in 0 until 12) months[i].layout().let { assertFalse("luna $i e tăiată: ${it.info()}", it.cut()); assertEquals(1, it.lineCount) }
    }
}
