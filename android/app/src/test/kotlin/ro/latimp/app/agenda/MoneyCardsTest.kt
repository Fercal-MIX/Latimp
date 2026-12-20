package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
private const val ITEMS = """
 {"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21","ph":[{"d":"2026-11-01","p":35}]},
 {"id":"s1","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":"2026-12-23"},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","p":230,"d":"2026-12-28"},
 {"id":"f2","g":"fac","t":"gaz","n":"Engie","p":80,"d":"2026-12-29"},
 {"id":"r1","g":"auto","t":"rca","n":"Dacia","p":900,"d":"2027-02-14","rep":12}"""
private const val SEED = """{"items":[$ITEMS],"cars":[]}"""

/** „Pe lună, în total”, „Bugetul lunii” și „Următoarele 12 luni” (q3c `moneyCard`, q5e `budCard`, q8a `fcOpen`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class MoneyCardsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState
    private var saves = 0

    private fun start(seed: String = SEED, canWrite: Boolean = true) {
        val store = object : StateStore(folder.root) { override fun save(s: JsonObject) { saves++; super.save(s) } }
        store.save(LtState.parse(seed)); saves = 0
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY); saves = 0
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, canWrite, 0, onUpdate = { f -> app.update(f) }) { app.commit(it) } } }
    }

    private fun filter(g: String) { rule.onNodeWithTag("tb_filters").performClick(); rule.onNodeWithTag("nav_f_$g").performClick(); rule.waitForIdle() }
    private fun bud() = app.state.value["bud"] as? JsonObject

    @Test fun moneyCardsOnlyOnSubAndBills() {
        start()
        for (g in listOf("all", "auto")) { filter(g); rule.onAllNodesWithTag("money_card").assertCountEquals(0); rule.onAllNodesWithTag("bud_card").assertCountEquals(0) }
        for (g in listOf("sub", "fac")) { filter(g); rule.onNodeWithTag("money_card").assertExists(); rule.onNodeWithTag("bud_card").assertExists() }
    }

    @Test fun totalShowsBillsByTypeAndYear() {
        start(); filter("fac")
        rule.onNodeWithText("Pe lună, în total").assertExists()
        rule.onNodeWithText("Abonamente").assertExists(); rule.onNodeWithText("Curent").assertExists(); rule.onNodeWithText("Gaz").assertExists()
        rule.onNodeWithTag("money_total").assertTextContains("376 lei") // 40 + 26 + 230 + 80
        rule.onNodeWithText("Cam 4.512 lei pe an.", substring = true).assertExists()
    }

    @Test fun priceChangesListed() {
        start(); filter("sub")
        rule.onNodeWithText("Prețuri schimbate în ultimul an").assertExists()
        rule.onNodeWithText("35 → 40 lei").assertExists()
    }

    @Test fun budgetWritesOnConfirmOnly() {
        start(); filter("sub")
        rule.onNodeWithTag("bud_fun").performTextReplacement("1"); rule.onNodeWithTag("bud_fun").performTextReplacement("120.6")
        assertEquals("nicio scriere cât se tastează", 0, saves); assertNull(bud())
        rule.onNodeWithTag("bud_fun").performImeAction(); rule.waitForIdle()
        assertEquals("o singură scriere la Gata", 1, saves)
        assertEquals("121", bud()!!["fun"]!!.jsonPrimitive.content) // `budSet`: rotunjit
        assertEquals("0", bud()!!["inc"]!!.jsonPrimitive.content)
        rule.onNodeWithTag("bud_fun").assertTextContains("121")
    }

    @Test fun budgetFieldsAreDisabledWhileWritesAreOff() {
        start(canWrite = false); filter("sub")
        rule.onNodeWithTag("bud_inc").assertIsNotEnabled(); rule.onNodeWithTag("bud_fun").assertIsNotEnabled()
    }

    @Test fun budgetFieldsAreEnabledWhenWritesAreOn() {
        start(); filter("sub")
        rule.onNodeWithTag("bud_inc").assertIsEnabled()
    }

    @Test fun budgetWarnsWhenOverspent() {
        start("""{"items":[$ITEMS],"cars":[],"bud":{"inc":400,"fun":100}}""")
        filter("sub")
        rule.onNodeWithTag("bud_left").assertTextContains("24 lei") // 400 - 376
        rule.onNodeWithText("Pentru ieșiri, pe weekend").assertExists()
        rule.onNodeWithText("cam 25 lei").assertExists()
        rule.onNodeWithText("Bugetul pentru ieșiri depășește ce rămâne după plăți.").assertExists()
    }

    @Test fun forecastShowsHeavyMonthsAndPutAside() {
        start(); filter("sub")
        rule.onNodeWithTag("money_forecast").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("fc_chart").assertExists()
        rule.onAllNodesWithTag("fc_bar_heavy").assertCountEquals(1) // februarie: 1.276 lei, restul 376
        rule.onAllNodesWithTag("fc_bar").assertCountEquals(11)
        rule.onNodeWithText("Pune deoparte cam 451 lei pe lună").assertExists() // 5.412 / 12
        rule.onNodeWithText("Total pe 12 luni: 5.412 lei.", substring = true).assertExists()
        rule.onNodeWithText("Lunile grele").assertExists()
        rule.onNodeWithText("februarie 2027: 1.276 lei").assertExists()
        rule.onNodeWithText("Dacia 900 lei", substring = true).assertExists()
        rule.onNodeWithTag("fc_close").performClick(); rule.waitForIdle()
        rule.onAllNodesWithTag("fc_chart").assertCountEquals(0)
    }
}
