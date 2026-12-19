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
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertTrue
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
 {"id":"m1","g":"auto","t":"itp","n":"Mașină","car":"c1","d":"2027-01-17","rep":24},
 {"id":"m2","g":"casa","t":"alt","n":"Țiglă","note":"itp la gaze","d":"2027-02-17"},
 {"id":"e0","g":"sub","t":"sub","n":"Exemplu Netflix","p":1,"c":"m","d":"2027-03-01","ex":1}],
 "cars":[{"id":"c1","n":"Mașină"}],"nt":{"d":7}}"""

/** Căutarea (q5f `srOpen`/`srRun`/`srGo`, q9w `jumpTo`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class SearchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    private fun start() {
        val store = StateStore(folder.root); store.save(LtState.parse(SEED))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        val app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }) { app.commit(it) } } }
    }
    private fun open() { rule.onNodeWithTag("tb_search").performClick(); rule.waitForIdle() }
    private fun type(q: String) { rule.onNodeWithTag("sr_q").performTextReplacement(q); rule.waitForIdle() }

    @Test fun searchOpensWithFocus() {
        start(); open()
        rule.onNodeWithTag("sr_q").assertIsFocused()
        rule.onNodeWithText("Termene, persoane, idei, liste").assertExists()
        rule.onNodeWithText("Caută").assertExists()
    }

    @Test fun searchShowsTwoLetterHint() {
        start(); open()
        rule.onNodeWithText("Scrie cel puțin două litere.").assertDoesNotExist() // site: rezultatul se umple doar la scriere
        type("d")
        rule.onNodeWithText("Scrie cel puțin două litere.").assertExists()
        rule.onAllNodesWithTag("sr_i1").assertCountEquals(0)
    }

    @Test fun searchFindsWithoutDiacritics() {
        start(); open()
        type("masina") // „Mașină”
        rule.onNodeWithTag("sr_m1").assertExists().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Termene").assertExists()
        rule.onNodeWithTag("sr_m1").assertTextContains("Auto · 17 ian.", substring = true)
        rule.onNodeWithTag("sr_m1").assertTextContains("ITP · Mașină", substring = true)
    }

    @Test fun searchIsCaseInsensitiveOnNotesAndTypesAndSkipsExamples() {
        start(); open()
        type("ITP") // tipul „ITP” (m1) și nota „itp la gaze” (m2)
        rule.onNodeWithTag("sr_m1").assertExists(); rule.onNodeWithTag("sr_m2").assertExists()
        rule.onNodeWithTag("sr_m2").assertTextContains("Casă · 17 feb.", substring = true)
        rule.onNodeWithTag("sr_a1").assertDoesNotExist()
        type("lix") // „Netflix”, nu și exemplul
        rule.onAllNodesWithTag("sr_e0").assertCountEquals(0)
    }

    @Test fun searchNoResultsMessage() {
        start(); open()
        type("zzz")
        rule.onNodeWithText("Nimic găsit pentru „zzz”.").assertExists()
    }

    @Test fun searchResultsAreLiveRegion() {
        start(); open(); type("net")
        rule.onNodeWithTag("sr_results").assert(SemanticsMatcher("liveRegion") { it.config.getOrNull(SemanticsProperties.LiveRegion) != null })
    }

    @Test fun searchResultClosesSheet() {
        start(); open(); type("netflix")
        rule.onNodeWithTag("sr_a1").performClick(); rule.waitForIdle()
        rule.onAllNodesWithTag("sr_q").assertCountEquals(0)
    }

    @Test fun searchResultResetsView() {
        start()
        rule.onNodeWithTag("tb_filters").performClick(); rule.onNodeWithTag("nav_f_auto").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tb_month").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tb_filters").assertTextContains("Auto", substring = true)
        open(); type("netflix")
        rule.onNodeWithTag("sr_a1").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre")
        rule.onNodeWithTag("tb_list").assert(SemanticsMatcher("selected") { it.config.getOrNull(SemanticsProperties.Selected) == true })
        rule.onNodeWithTag("card_a1").assertExists()
    }

    @Test @Config(sdk = [35], qualifiers = "ro-w360dp-h800dp")
    fun searchResultCentresCard() { // aceeași `centre` ca la „Ce urmează” (clipirea e acolo verificată); aici: cardul de jos vine în mijlocul ecranului
        val many = (1..14).joinToString(",") { """{"id":"m$it","g":"sub","t":"sub","n":"Abon $it","p":10,"c":"m","d":"2027-01-${(it + 5).toString().padStart(2, '0')}"}""" }
        val store = StateStore(folder.root); store.save(LtState.parse("""{"items":[$many],"cars":[]}"""))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        val app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }) { app.commit(it) } } }
        rule.onNodeWithTag("card_m10").assertIsNotDisplayed()
        open(); type("abon 10")
        rule.onNodeWithTag("sr_m10").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("card_m10").assertIsDisplayed()
        val b = rule.onNodeWithTag("card_m10").getUnclippedBoundsInRoot()
        val mid = (b.top + b.bottom).value / 2
        assertTrue("card centrat, nu sub bară: $mid", mid in 250f..550f)
    }

    @Test @Config(sdk = [35], qualifiers = "ro-w360dp-h800dp")
    fun jumpDoesNotReplayOnTabReturn() { // site: jumpTo rulează o dată; la revenirea pe Agendă nu mai derulează
        val many = (1..14).joinToString(",") { """{"id":"m$it","g":"sub","t":"sub","n":"Abon $it","p":10,"c":"m","d":"2027-01-${(it + 5).toString().padStart(2, '0')}"}""" }
        val store = StateStore(folder.root); store.save(LtState.parse("""{"items":[$many],"cars":[]}"""))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        val app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }) { app.commit(it) } } }
        open(); type("abon 10")
        rule.onNodeWithTag("sr_m10").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("card_m10").assertIsDisplayed()
        rule.onNodeWithTag("tab_free").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tab_agenda").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("card_m10").assertIsNotDisplayed() // lista a reintrat de sus, nu a fost derulată din nou
    }

    @Test fun searchFieldHasSiteLabel() {
        start(); open()
        rule.onNodeWithTag("sr_q").assert(SemanticsMatcher("desc") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Caută în aplicație") == true })
    }
}
