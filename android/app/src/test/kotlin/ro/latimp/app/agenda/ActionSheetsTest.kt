package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.R
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.Actions
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private val NOW = LocalDateTime.of(2026, 12, 16, 10, 0)
private const val SEED = """{"items":[
 {"id":"d1","g":"per","t":"prog","n":"Dentist","d":"2026-12-17"},
 {"id":"s1","g":"per","t":"prog","n":"Dentar","d":"2026-12-18","snz":"2026-12-17T07:00:00.000Z"},
 {"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"h1","g":"sub","t":"sub","n":"Hulu","p":40,"c":"m","d":"2026-12-22","ph":[{"d":"2026-12-01","p":34}]},
 {"id":"e1","g":"sub","t":"sub","n":"Figma","p":40,"pa":8,"cu":"EUR","c":"m","d":"2026-12-23"},
 {"id":"o1","g":"sub","t":"sub","n":"Altceva","p":5,"c":"m","d":"2026-12-24"},
 {"id":"r1","g":"auto","t":"itp","n":"Dacia","d":"2026-12-20","rep":24}],"cars":[],"nt":{"d":7}}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp") // bara plutește peste conținut (performScrollTo duce cardul la marginea ecranului, sub bară): ecran destul de înalt ca nimic să nu aibă nevoie de derulare
class ActionSheetsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState
    private var saves = 0
    private var updates = 0
    private var commits = 0
    private val zone = ZoneId.systemDefault()
    private var now = NOW.atZone(zone).toInstant().toEpochMilli()

    private fun start() {
        val store = object : StateStore(folder.root) { override fun save(s: JsonObject) { saves++; super.save(s) } }
        store.save(LtState.parse(SEED)); saves = 0
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        val fx = LtState.parse("""{"at":"2026-12-15","src":"BCE","EUR":5}""")
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> updates++; app.update(f) }, clock = { now }, fx = fx) { commits++; app.commit(it) } } }
    }

    private fun item(id: String) = app.state.value["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == id }
    private fun chk(id: String) = (item(id)["chk"]?.jsonArray ?: emptyList()).map { it.jsonPrimitive.content.toInt() }
    private fun text(t: String, sub: Boolean = false) = rule.onNodeWithText(t, substring = sub)
    private fun opts() = Actions.snoozeOptions(app.state.value, "d1", NOW, zone)

    private fun openSnooze() { rule.onNodeWithTag("more_d1").performScrollTo().performClick(); rule.onNodeWithTag("more_snooze").performClick() }

    @Test fun snoozeSheetListsSiteOptions() {
        start(); openSnooze()
        text("Amână Dentist").assertExists()
        assertEquals(listOf("Peste 3 ore", "Mâine, 09:00"), opts().map { it.label }) // 17 dec.: „Cu o zi înainte” e deja trecut, obiceiul (sâmbătă) e după termen
        text("Peste 3 ore").assertExists(); text("Mâine, 09:00").assertExists()
        rule.onNodeWithTag("snz_opt_0").assertTextContains("16 dec", substring = true); rule.onNodeWithTag("snz_opt_1").assertTextContains("17 dec", substring = true)
        text("Renunță").assertExists()
    }

    @Test fun snoozeWritesThroughUpdate() {
        start(); openSnooze()
        text("Mâine, 09:00").performClick()
        val x = item("d1")
        assertEquals(opts()[1].until, x["snz"]!!.jsonPrimitive.content)
        assertEquals("1", x["snc"]!!.jsonPrimitive.content)
        assertEquals(1, updates); assertEquals(0, commits); assertEquals(1, saves)
        text("Amână Dentist").assertDoesNotExist() // foaia s-a închis
        rule.onNode(androidx.compose.ui.test.hasText("Îți amintesc: mâine, 09:00") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("island")), useUnmergedTree = true).assertExists() // mesajul simplu apare în insula de sus
    }

    @Test fun snoozeDismissWritesNothing() {
        start(); openSnooze()
        text("Renunță").performClick()
        assertEquals(0, saves); text("Amână Dentist").assertDoesNotExist()
    }

    @Test fun snoozedLabelFollowsInjectedClock() { // `snzOn`: amânat până la o clipă din viitor, după ceasul injectat (cel real e deja după 17 dec. 2026)
        start()
        rule.onNodeWithTag("more_s1").performScrollTo().performClick()
        text("Amânat").assertExists()
    }

    @Test fun solveChecklistTogglesAndPersists() {
        start()
        rule.onNodeWithTag("act_r1").performScrollTo().performClick()
        text("Ce riști").assertExists(); text("Ce pregătești").assertExists(); text("Cum rezolvi").assertExists()
        text("Pregătire pentru reînnoire: 0%").assertExists()
        text("Ce pregătești").performClick()
        rule.onNodeWithTag("rz_chk_0").assertIsOff().performClick().assertIsOn()
        assertEquals(listOf(0), chk("r1")); text("Pregătire pentru reînnoire: 33%").assertExists()
        rule.onNodeWithTag("rz_chk_1").performClick()
        assertEquals(listOf(0, 1), chk("r1")); text("Pregătire pentru reînnoire: 67%").assertExists()
        rule.onNodeWithTag("rz_chk_0").performClick()
        assertEquals(listOf(1), chk("r1"))
        assertEquals(3, updates); assertEquals(3, saves); assertEquals(0, commits)
        assertEquals(listOf(1), (StateStore(folder.root).load()["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == "r1" }["chk"]!!.jsonArray).map { it.jsonPrimitive.content.toInt() })
    }

    @Test fun solveShowsRisksAndSteps() {
        start()
        rule.onNodeWithTag("act_r1").performScrollTo().performClick()
        text("Fără ITP valabil riști amendă", true).assertExists()
        text("Cum rezolvi").performClick()
        text("Alege o stație ITP autorizată RAR și programează-te.", true).assertExists() // pașii sunt numerotați
        rule.onAllNodesWithText("RAR: stații ITP").assertCountEquals(2) // linkul cardului și cel din foaie
    }

    @Test fun solveDoneRenewsOnce() {
        start()
        rule.onNodeWithTag("act_r1").performScrollTo().performClick()
        rule.onNodeWithTag("rz_done").performClick()
        assertEquals("2028-12-20", item("r1")["d"]!!.jsonPrimitive.content)
        assertEquals(1, item("r1")["hist"]!!.jsonArray.size)
        text("Ce riști").assertDoesNotExist()
    }

    @Test fun solveSnoozeOpensSnoozeSheet() {
        start()
        rule.onNodeWithTag("act_r1").performScrollTo().performClick()
        rule.onNodeWithTag("rz_snooze").performClick()
        text("Amână ITP · Dacia").assertExists()
    }

    @Test fun priceChangeIsATagOnTheCard() { // `phTag` (q3c): pe card, nu într-o foaie
        start()
        rule.onNodeWithTag("card_h1").assertTextContains("s-a scumpit cu 6 lei")
        rule.onNode(androidx.compose.ui.test.hasTestTag("card_n1") and androidx.compose.ui.test.hasText("s-a scumpit", substring = true)).assertDoesNotExist()
        assertEquals(0, saves)
    }

    @Test fun detailsOpensEditSheetWithCachedFxLine() { // pe site „Detalii” = `editItem`; linia valutară e nota câmpului de preț
        start()
        rule.onNodeWithTag("act_e1").performScrollTo().performClick()
        rule.onNodeWithTag("f_note").assertExists()
        text("8 EUR ≈ 40 lei (curs BCE din 15 dec", true).assertExists()
    }

    @Test fun detailsButtonOpensEditSheetNotAPanel() {
        start()
        rule.onNodeWithTag("act_n1").performScrollTo().performClick()
        rule.onNodeWithTag("f_note").assertExists()
        rule.onNodeWithTag("det_edit").assertDoesNotExist()
        rule.onNodeWithTag("det_price").assertDoesNotExist()
    }

    @Test fun cancelGuideOpensForKnownProvider() {
        start()
        rule.onNodeWithTag("more_n1").performScrollTo().performClick()
        rule.onNodeWithTag("more_cancel").performClick()
        text("Cum anulezi Netflix").assertExists()
        text("Intră pe site-ul oficial, în contul tău.", true).assertExists()
        text("netflix.com").assertExists()
        text("Marchează de anulat").performClick()
        assertEquals("true", item("n1")["k"]!!.jsonPrimitive.content)
        assertEquals(1, updates)
    }

    @Test fun cancelGuideFallsBackForUnknownProvider() {
        start()
        rule.onNodeWithTag("more_o1").performScrollTo().performClick() // „⋯” → „Cum anulez”, ca pe site
        rule.onNodeWithTag("more_cancel").performClick()
        text("Cum anulezi Altceva").assertExists()
        text("Deschide secțiunea despre abonament sau plată.", true).assertExists()
        text("netflix.com").assertDoesNotExist()
    }

    @Test fun cancelStepsInResourcesMatchSiteData() { // copiate de mână în resurse: cele ro trebuie să fie ale site-ului
        val ids = listOf(R.string.cx_1_1, R.string.cx_1_2, R.string.cx_1_3, R.string.cx_2_1, R.string.cx_2_2, R.string.cx_2_3, R.string.cx_3_1, R.string.cx_3_2, R.string.cx_3_3, R.string.cx_4_1, R.string.cx_4_2, R.string.cx_4_3)
        val web = (1..4).flatMap { g -> ro.latimp.core.Config.cancelGuide(when (g) { 1 -> "Netflix"; 2 -> "YouTube Premium"; 3 -> "Prime Video"; else -> "Digi" }).steps }
        assertEquals(web, ids.map { rule.activity.getString(it) })
    }
}
