package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextReplacement
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
import ro.latimp.app.agenda.CarSheet
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.app.ui.reduceMotion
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
    private lateinit var app: AppState
    private class Flaky(dir: java.io.File) : StateStore(dir) {
        var fail = false
        override fun save(s: JsonObject) { if (fail) throw java.io.IOException("disc plin") else super.save(s) }
    }
    private lateinit var store: Flaky

    private fun start(seed: String = SEED) {
        store = Flaky(folder.root); store.save(LtState.parse(seed))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap()) // preluarea terminată: se poate scrie
        app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); val f by app.saveFailed.collectAsState(); Shell(s, TODAY, true, f, onUpdate = { app.update(it) }) } }
    }

    /** Mesajele simple (aici, eșecul scrierii) apar în insula de sus, nu într-un Snackbar; doar „Anulează” rămâne Snackbar. */
    private fun inIsland(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true)

    private fun disk(): JsonObject = JsonObject(StateStore(folder.root).load() - "at")
    private fun nameOf(s: JsonObject, id: String) = s["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == id }["n"]!!.jsonPrimitive.content
    private fun ids(s: JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }

    private fun openEditor() {
        rule.onNodeWithTag("act_a2").performScrollTo().performClick() // Detalii = foaia de editare
    }

    private fun deleteTwice() { openEditor(); rule.onNodeWithText("Șterge").performScrollTo().performClick(); rule.onNodeWithText("Apasă din nou ca să ștergi").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(300) }

    /** Starea desenată rămâne cea de la pornire: ca o atingere prelucrată înainte de redesenarea de după `adopt`. */
    private fun startFrozen() {
        store = Flaky(folder.root); store.save(LtState.parse(SEED))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        val drawn = app.state.value
        rule.setContent { LtTheme { Shell(drawn, TODAY, true, 0, onUpdate = { app.update(it) }) } }
    }
    private fun arriveFromAccount() = rule.runOnIdle {
        val s = app.state.value
        app.adopt(JsonObject(s + ("items" to kotlinx.serialization.json.JsonArray(s["items"]!!.jsonArray + LtState.parse("""{"id":"nou","g":"fac","n":"Nou","d":"2026-12-28"}""")))))
    }

    @Test fun saveKeepsItemsThatJustArrived() {
        startFrozen(); openEditor()
        rule.onNodeWithTag("f_n").performScrollTo().performTextReplacement("Spotify Duo")
        arriveFromAccount()
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(setOf("a1", "a2", "a3", "nou"), ids(app.state.value).toSet()); assertEquals("Spotify Duo", nameOf(app.state.value, "a2"))
    }

    @Test fun deleteKeepsItemsThatJustArrived() {
        startFrozen(); openEditor()
        rule.onNodeWithText("Șterge").performScrollTo().performClick()
        arriveFromAccount()
        rule.onNodeWithText("Apasă din nou ca să ștergi").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(300)
        assertEquals(listOf("a1", "a3", "nou"), ids(app.state.value))
    }

    @Test fun undoKeepsItemsThatJustArrived() {
        startFrozen(); deleteTwice(); arriveFromAccount()
        rule.onNodeWithText("Anulează").performClick(); rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf("a1", "a2", "a3", "nou"), ids(app.state.value))
    }

    @Test fun deleteNeedsSecondTap() {
        start()
        val before = disk()
        openEditor()
        rule.onNodeWithText("Șterge").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi").assertExists()
        rule.mainClock.advanceTimeBy(1000)
        assertEquals(before, disk())
        rule.onNodeWithTag("card_a2").assertExists()
    }

    /** Două atingeri prelucrate înainte de redesenare: a doua găsește încă foaia deschisă. */
    private fun doubleTap(label: String) {
        val click = rule.onNodeWithText(label).performScrollTo().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        rule.runOnIdle { click(); click() }
        rule.waitForIdle()
    }
    private fun names(k: String) = app.state.value[k]!!.jsonArray.map { it.jsonObject["n"]!!.jsonPrimitive.content }

    @Test fun doubleTapOnSaveAddsOneItem() {
        start()
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.onNodeWithTag("add_sub").performClick()
        rule.onNodeWithTag("f_n").performScrollTo().performTextReplacement("Disney")
        doubleTap("Salvează") // fără preț: mesaj, foaia rămâne
        assertEquals(3, names("items").size)
        rule.onNodeWithTag("f_p").performScrollTo().performTextReplacement("30") // greșeala nu blochează încercarea următoare
        doubleTap("Salvează")
        assertEquals(listOf("Netflix", "Spotify", "Cloud", "Disney"), names("items"))
        assertEquals(4, ids(disk()).size)
    }

    @Test fun doubleTapOnNewCarAddsOneCar() {
        store = Flaky(folder.root); val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        val drawn = app.state.value
        rule.setContent { LtTheme { CarSheet(drawn, null, { app.update(it) }, {}, {}) } }
        rule.onNodeWithTag("car_name").performTextReplacement("Dacia")
        doubleTap("Salvează")
        assertEquals(listOf("Dacia"), names("cars"))
    }

    @Test fun undoRestoresSamePosition() {
        start()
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
        start()
        deleteTwice()
        assertEquals(listOf("a1", "a3"), ids(disk())) // deja pe disc în fereastra de anulare
        rule.onNodeWithText("Anulează").assertExists()
        rule.mainClock.advanceTimeBy(6000)
        rule.onNodeWithText("Termen șters").assertDoesNotExist()
        rule.onNodeWithText("Anulează").assertDoesNotExist()
        assertEquals(listOf("a1", "a3"), ids(disk()))
        assertEquals(listOf("a1", "a3"), ids(app.state.value))
    }

    @Test fun undoAppliesToLatestState() {
        start()
        deleteTwice()
        rule.onNodeWithTag("act_a3").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) // sub Snackbar: fără atingere reală; Detalii = foaia de editare
        rule.onNodeWithTag("f_n").performScrollTo().performTextReplacement("Cloud Pro")
        rule.onNodeWithText("Salvează").performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Anulează").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf("a1", "a2", "a3"), ids(disk()))
        assertEquals("Cloud Pro", nameOf(disk(), "a3"))
    }

    @Test fun saveFailureKeepsUndoThenShowsMessage() {
        start()
        store.fail = true
        deleteTwice()
        rule.onNodeWithText("Anulează").assertExists() // eșecul nu o ascunde
        rule.onNodeWithText("Nu am putut salva copia. Încerc la următoarea modificare.").assertDoesNotExist()
        rule.onNodeWithText("Anulează").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf("a1", "a2", "a3"), ids(app.state.value)) // restaurat în memorie
        inIsland("Nu am putut salva copia. Încerc la următoarea modificare.").assertExists() // după fereastra de anulare
    }

    @Test fun overlappingDeletesKeepLastUndoUntilItsWindowEnds() {
        start()
        store.fail = true
        deleteTwice() // a2
        rule.onNodeWithTag("act_a3").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("Șterge").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi").performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(500)
        val fail = "Nu am putut salva copia. Încerc la următoarea modificare."
        rule.onNodeWithText("Anulează").assertExists()
        rule.mainClock.advanceTimeBy(4000)
        rule.onNodeWithText("Anulează").assertExists() // fereastra lui a3 încă deschisă
        rule.onNodeWithText(fail).assertDoesNotExist()
        rule.mainClock.advanceTimeBy(1500)
        inIsland(fail).assertExists()
    }

    @Test fun failureMessageAfterUndoWindowWithoutUndo() {
        start()
        store.fail = true
        deleteTwice()
        rule.mainClock.advanceTimeBy(5500)
        inIsland("Nu am putut salva copia. Încerc la următoarea modificare.").assertExists()
    }

    // Sincronizarea cu ceasul manual nu merge cu foaia deschisă, deci regula se verifică direct; Shell o folosește la fiecare ștergere.
    @Test fun reduceMotionFollowsAppSettingAndSystemScale() {
        start()
        val ctx = rule.activity
        assertEquals(false, reduceMotion(LtState.parse("""{"items":[]}"""), ctx))
        assertEquals(false, reduceMotion(LtState.parse("""{"items":[],"ui":{"motion":"on"}}"""), ctx))
        assertEquals(true, reduceMotion(LtState.parse("""{"items":[],"ui":{"motion":"off"}}"""), ctx))
        android.provider.Settings.Global.putFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertEquals(true, reduceMotion(LtState.parse("""{"items":[]}"""), ctx))
    }
}
