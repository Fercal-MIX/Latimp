package ro.latimp.app.free

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

private val SAT = LocalDate.of(2027, 1, 2)
private const val RCA = """{"id":"r1","g":"auto","t":"rca","n":"B 12 ABC","d":"2027-01-02"}"""
private const val BILL = """{"id":"b1","g":"fac","t":"cur","n":"Enel","d":"2027-01-06"}"""
private const val DENT = """{"id":"d1","g":"per","t":"prog","n":"Dentist","d":"2027-01-07"}"""

/** Cardul weekendului, minivacanțele și foaia zilelor libere, într-o zi aleasă (q4c, q5e, q5h). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3600dp")
class WeekendTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var cur: MutableState<JsonObject>
    private var now = 0L

    private fun show(items: String = "", today: LocalDate = SAT, more: String = "", d: Int = 7) {
        now = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        cur = mutableStateOf(LtState.parse("""{"items":[$items],"cars":[],"nt":{"d":$d}$more}"""))
        rule.setContent { LtTheme { Shell(cur.value, today, true, onUpdate = { f -> f(cur.value)?.also { cur.value = it } }, clock = { now }) } }
    }
    private fun free() { rule.onNodeWithTag("tab_free").performClick(); rule.waitForIdle() }
    private fun click(tag: String) { now += 1000; rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes(false).isNotEmpty()
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    private fun details() = rule.onNodeWithTag("free_det").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    @Test fun weekendCardSaysWhatIsInAgenda() {
        show("$RCA,$BILL,$DENT", more = ""","bud":{"inc":0,"fun":300}"""); free()
        for (t in listOf("Weekendul tău, sâm., 2 ian. – dum., 3 ian.", "Ai deja în agendă: sâmbătă: RCA · B 12 ABC.", "Buget de ieșiri: cam 75 lei pe weekend.", "Cum e vremea?", "Minivacanță: Boboteaza, Sfântul Ioan",
            "mie., 6 ian. – joi, 7 ian.: 2 zile libere, sau 5 cu o zi de concediu (vin., 8 ian.)", "În zilele libere ai: Curent · Enel (6 ian.).")) assertTrue(t, shown(t))
        assertFalse("ce e personal nu e de rezolvat", shown("Dentist")); assertFalse("nota veche a site-ului", shown("Prognoza automată"))
    }
    @Test fun emptyWeekendFarFromABreak() {
        show(today = LocalDate.of(2027, 2, 10)); free(); assertTrue(shown("Nu ai nimic în agendă în weekend.")); assertTrue(shown("sâm., 13 feb. – dum., 14 feb.")); for (t in listOf("Buget de ieșiri", "Minivacanță")) assertFalse(t, shown(t)); assertTrue(has("hol_open"))
    }
    // Duminica e încă weekendul acesta, iar luni începe următorul; 31 decembrie privește în anul nou.
    @Test fun sundayIsStillThisWeekend() { show(RCA, today = SAT.plusDays(1)); free(); assertTrue(shown("sâm., 2 ian. – dum., 3 ian.")); assertTrue(shown("sâmbătă: RCA")) }
    @Test fun lastDayOfTheYear() { show(RCA, today = LocalDate.of(2026, 12, 31)); free(); assertTrue(shown("sâm., 2 ian. – dum., 3 ian.")); assertTrue(shown("Minivacanță: Anul Nou, A doua zi de Anul Nou")) }

    @Test fun weekendIdeasFillTheRequest() {
        show("$RCA,$BILL", more = ""","bud":{"inc":0,"fun":300}"""); free()
        click("we_wx_1"); rule.onNodeWithTag("we_wx_1").assertIsSelected(); click("we_wx_1"); rule.onNodeWithTag("we_wx_1").assertIsNotSelected(); click("we_wx_1"); click("we_ideas")
        assertEquals("În weekend am deja: sâmbătă: RCA · B 12 ABC. Vremea: ploaie.", details()); assertTrue(has("idea_0"))
        rule.onNodeWithTag("flt_time_2").assertIsSelected(); rule.onNodeWithTag("flt_wx_1").assertIsSelected(); rule.onNodeWithTag("free_bud").assertTextContains("Sub 150 lei")
        click("br_ideas"); assertEquals("Avem 2 zile libere, mie., 6 ian. – joi, 7 ian. Vrem o mică vacanță sau ieșiri.", details()); rule.onNodeWithTag("flt_time_3").assertIsSelected()
    }
    // 1 iunie 2027 e marți: lunea de punte a trecut deja.
    @Test fun oneDayBreakInPlainWords() {
        show(today = LocalDate.of(2027, 6, 1)); free(); assertTrue(shown("mar., 1 iun.: 1 zi liberă")); assertFalse(shown("cu o zi de concediu")); click("br_ideas"); assertEquals("Avem o zi liberă, mar., 1 iun. Vrem o mică vacanță sau ieșiri.", details())
    }
    @Test fun breakInProgress() {
        show(BILL, today = LocalDate.of(2027, 1, 7)); assertFalse("a început deja", has("br_warn")); free(); assertTrue(shown("mie., 6 ian. – joi, 7 ian.: 2 zile libere, sau 5 cu o zi de concediu (vin., 8 ian.)"))
    }
    // Pe site, din „Ce spun” ar veni formulări de refuz, nu idei de weekend.
    @Test fun weekendIdeasAreNeverWordings() { show(); free(); click("cat_say"); click("we_ideas"); rule.onNodeWithTag("cat_out").assertIsSelected(); assertTrue(shown("Idei · ")); assertFalse(shown("Formulări")) }

    @Test fun holidaySheetShowsYears() {
        show(); free(); click("hol_open")
        for (t in listOf("Zile libere și minivacanțe", "Boboteaza, Sfântul Ioan", "mie., 6 ian. – joi, 7 ian. 2027: 2 zile libere", "joi, 6 ian. – dum., 9 ian. 2028", "sâm., 30 dec. 2028 – mar., 2 ian. 2029", "mar., 1 iun. 2027: 1 zi liberă, sau 4 cu o zi de concediu", "până la sfârșitul lui 2029")) assertTrue(t, shown(t))
        click("hol_close"); assertFalse(has("hol_close"))
    }

    @Test fun islandAndAgendaSayTheBreak() {
        show("$RCA,$BILL"); assertFalse("cu ceva urgent, doar în insulă", has("br_warn"))
        rule.onNodeWithTag("island").performClick(); rule.waitForIdle()
        rule.onNode(hasText("Minivacanță mie., 6 ian. – joi, 7 ian.: ai Curent · Enel (6 ian.). Rezolvă înainte.") and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).assertExists()
    }
    @Test fun agendaCardWhenNothingIsUrgent() {
        show(BILL, d = 1); assertTrue(has("br_warn")); assertTrue(shown("Minivacanță: mie., 6 ian. – joi, 7 ian.")); assertTrue(shown("În zilele libere ai: Curent · Enel (6 ian.). Rezolvă înainte, ca să ai pauza liberă."))
    }
    // Oricâte ar fi în minivacanță, butoanele insulei rămân pe ecran, iar cuvintele întregi.
    private fun manyInTheBreak() { show((1..9).joinToString { """{"id":"b$it","g":"fac","t":"xf","n":"Factura lungă numărul $it","d":"2027-01-06"}""" } + ",$RCA"); rule.onNodeWithTag("island").performClick(); rule.waitForIdle(); rule.onNodeWithTag("island_open").assertIsDisplayed() }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h640dp") fun longBreakKeepsTheIslandButtons() { manyInTheBreak(); assertTrue(shown("și încă 7")) }
    private fun words(tag: String, text: String) {
        for (n in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and hasText(text, substring = true) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes().also { assertTrue(it.isNotEmpty()) }) {
            val l = mutableListOf<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(l); val t = l.single().layoutInput.text.text
            for (i in 0 until l.single().lineCount - 1) l.single().getLineEnd(i).let { assertTrue("$t, rândul $i: rupt la $it", t[it - 1].isWhitespace() || t[it - 1] == '-' || t.getOrNull(it)?.isWhitespace() != false) }
        }
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h3600dp") fun breakFitsWithHugeText() { RuntimeEnvironment.setFontScale(2f); show("$RCA,$BILL"); rule.onNodeWithTag("island").performClick(); rule.waitForIdle(); words("island_big", "Minivacanță") }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h3600dp") fun breakCardFitsWithHugeText() { RuntimeEnvironment.setFontScale(2f); show(BILL, d = 1); words("br_warn", "zilele libere"); words("br_warn", "Minivacanță") }

    @Test fun noWarningWithoutItemsInTheBreak() { show(DENT, d = 1); assertFalse(has("br_warn")) }

    @Test @Config(qualifiers = "en-w360dp-h3600dp") fun englishTexts() {
        show("$RCA,$BILL", more = ""","bud":{"inc":0,"fun":300}"""); free()
        for (t in listOf("Your weekend, ", "Already in your agenda: Saturday: ", "Outings budget: about 75 lei per weekend.", "What's the weather like?", "Long weekend: Epiphany, St John's Day", ": 2 days off, or 5 with one day of leave (", "On your days off you have: ")) assertTrue(t, shown(t))
        click("we_wx_1"); click("we_ideas"); details()!!.let { assertTrue(it, it.startsWith("This weekend I already have: Saturday: ") && it.endsWith(". Weather: rain.")) }; click("br_ideas"); details()!!.let { assertTrue(it, it.startsWith("We have 2 days off, ")) }
        for (c in "ăâîșț") assertFalse("$c", shown("$c"))
    }
}
