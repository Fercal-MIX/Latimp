package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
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
private val NOW = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
private const val SEED = """{"items":[
 {"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"k1","g":"sub","t":"sub","n":"Hulu","p":40,"c":"m","d":"2026-12-22","k":true},
 {"id":"t1","g":"sub","t":"sub","n":"ProbaTrei","p":10,"c":"m","d":"2027-01-10","tr":"2026-12-19"},
 {"id":"t2","g":"sub","t":"sub","n":"ProbaVeche","p":10,"c":"m","d":"2027-01-11","tr":"2026-12-10"},
 {"id":"e1","g":"sub","t":"sub","n":"Figma","p":17,"pa":3.5,"cu":"EUR","c":"m","d":"2027-01-12"},
 {"id":"c1","g":"doc","t":"ci","n":"Buletin","d":"2027-03-01","old":1},
 {"id":"m1","g":"per","t":"prog","n":"Fara","d":"2027-03-02","mu":true},
 {"id":"r1","g":"auto","t":"itp","n":"Dacia","d":"2026-12-20","rep":24},
 {"id":"z1","g":"per","t":"zi","n":"Ana","d":"2026-12-17","rep":12,"auto":true}],"cars":[],"nt":{"d":7}}"""

/** Etichetele și steaua de pe card (q3c, q8a, q8i, q9w), „rules” din copia salvată, linkurile externe și zilele în engleză. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp") // bara plutește peste conținut (performScrollTo duce cardul la marginea ecranului, sub bară): ecran destul de înalt ca nimic să nu aibă nevoie de derulare
class CardTagsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState

    private fun start(seed: String = SEED, rules: JsonObject? = null, uri: UriHandler? = null) {
        val store = StateStore(folder.root); store.save(LtState.parse(seed))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme {
            val s by app.state.collectAsState()
            val shell = @androidx.compose.runtime.Composable { Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }, clock = { NOW }, rules = rules) { app.commit(it) } }
            if (uri == null) shell() else CompositionLocalProvider(LocalUriHandler provides uri) { shell() }
        } }
    }

    private fun item(id: String) = app.state.value["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == id }
    private fun tag(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    @Test fun toCancelTagAfterMarking() {
        start()
        rule.onAllNodesWithText("de anulat", useUnmergedTree = true).assertCountEquals(1) // doar k1
        rule.onNodeWithTag("more_n1").performScrollTo().performClick(); rule.onNodeWithTag("more_mark").performClick()
        assertEquals("true", item("n1")["k"]!!.jsonPrimitive.content)
        rule.onAllNodesWithText("de anulat", useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun tagsFromSiteCardCode() {
        start()
        tag("de anulat").assertExists()              // k1 (singurul)
        tag("probă: încă 3 zile").assertExists()     // t1
        tag("proba s-a terminat").assertExists()     // t2
        tag("3,5 EUR").assertExists()                // e1
        tag("buletin vechi").assertExists()          // c1
        tag("fără memento").assertExists()           // m1
        tag("Pregătește").assertExists()             // r1: ITP în fereastra ghidului
    }

    @Test fun celebrateWritesSpdAndStarAppears() {
        start()
        rule.onNodeWithTag("title_z1", useUnmergedTree = true).assertTextEquals("Ana")
        rule.onNodeWithTag("act_z1").performScrollTo().assertTextEquals("Am sărbătorit").performClick()
        assertEquals("2026-12-17", item("z1")["spd"]!!.jsonPrimitive.content)
        rule.onNodeWithText("La mulți ani! Steaua rămâne până la anul").assertExists()
        rule.onNodeWithTag("title_z1", useUnmergedTree = true).assertTextEquals("Ana ★")
    }

    @Test fun linkTapWithoutHandlerDoesNotCrash() {
        start(rules = LtState.parse("""{"links":{"itp":[["Link de proba","https://exemplu.ro/x"]]}}"""), uri = object : UriHandler { override fun openUri(uri: String) = throw IllegalArgumentException("Can't open $uri") })
        rule.onNodeWithText("Link de proba").performScrollTo().performClick()
    }

    @Test fun cachedRulesOverrideDefaultLinks() {
        start(rules = LtState.parse("""{"links":{"itp":[["Link de proba","https://exemplu.ro/x"]]}}"""))
        rule.onNodeWithText("Link de proba").assertExists()
        rule.onNodeWithText("RAR: stații ITP").assertDoesNotExist()
    }

    @Test fun cachedFxOverridesDefaultInEditNote() {
        start(rules = LtState.parse("""{"fx":{"EUR":7}}"""))
        rule.onNodeWithTag("act_e1").performScrollTo().performClick()
        rule.onNodeWithTag("det_edit").performClick()
        rule.onNodeWithTag("f_p").performScrollTo().performTextReplacement("4")
        rule.onNodeWithText("4 EUR ≈ 28 lei", substring = true).assertExists()
    }

    @Test fun officialLinkTouchTargetIs48dp() {
        start(rules = LtState.parse("""{"links":{"itp":[["Link de proba","https://exemplu.ro/x"]]}}"""))
        rule.onNodeWithText("Link de proba").performScrollTo().assertHeightIsAtLeast(48.dp)
    }
}
