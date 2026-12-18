package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Before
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
 {"id":"a2","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":"2026-12-23","att":[{"id":"z"}],"snz":"2026-12-20"},
 {"id":"a3","g":"sub","t":"sub","n":"Cloud","p":9,"c":"y","d":"2026-12-30"}],"cars":[]}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class DeleteUndoTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var store: StateStore
    private lateinit var app: AppState

    @Before fun setUp() {
        store = StateStore(folder.root); store.save(LtState.parse(SEED))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap()) // preluarea terminată: se poate scrie
        app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0) { app.commit(it) } } }
    }

    private fun disk(): JsonObject = JsonObject(StateStore(folder.root).load() - "at")
    private fun ids(s: JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }

    private fun openEditor() {
        rule.onNodeWithTag("more_a2").performScrollTo().performClick()
        rule.onNodeWithTag("more_edit").performClick()
    }

    private fun deleteTwice() { openEditor(); rule.onNodeWithText("Șterge").performScrollTo().performClick(); rule.onNodeWithText("Apasă din nou ca să ștergi").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(300) }

    @Test fun deleteNeedsSecondTap() {
        val before = disk()
        openEditor()
        rule.onNodeWithText("Șterge").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi").assertExists()
        rule.mainClock.advanceTimeBy(1000)
        assertEquals(before, disk())
        rule.onNodeWithTag("card_a2").assertExists()
    }

    @Test fun undoRestoresSamePosition() {
        val before = disk()
        deleteTwice()
        rule.onNodeWithText("Termen șters").assertExists()
        assertEquals(listOf("a1", "a3"), ids(disk()))
        rule.onNodeWithText("Anulează").performClick()
        rule.mainClock.advanceTimeBy(6000)
        assertEquals(listOf("a1", "a2", "a3"), ids(app.state.value))
        assertEquals(before, disk()) // aceleași chei, inclusiv cele necunoscute (att, snz)
    }

    @Test fun deleteCommitsAfterTimeout() {
        deleteTwice()
        rule.mainClock.advanceTimeBy(6000)
        rule.onNodeWithText("Termen șters").assertDoesNotExist()
        assertEquals(listOf("a1", "a3"), ids(disk()))
        assertEquals(listOf("a1", "a3"), ids(app.state.value))
    }
}
