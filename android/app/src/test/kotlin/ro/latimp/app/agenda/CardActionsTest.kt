package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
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
import ro.latimp.core.Agenda
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private const val SEED = """{"items":[
 {"id":"d1","g":"per","t":"prog","n":"Dentist","d":"2026-12-17"},
 {"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","p":230,"d":"2026-12-20"},
 {"id":"c1","g":"casa","t":"cos","n":"Apartament","d":"2027-03-01"},
 {"id":"a1","g":"auto","t":"ulei","n":"Dacia","d":"2027-05-01","rep":12},
 {"id":"a2","g":"auto","t":"rev","n":"Dacia","d":"2026-12-30","rep":0},
 {"id":"z1","g":"per","t":"zi","n":"Ana","d":"2026-12-27","rep":12,"auto":true},
 {"id":"r1","g":"auto","t":"itp","n":"Dacia","d":"2026-12-20","rep":24},
 {"id":"x1","g":"sub","t":"sub","n":"Demo","p":5,"c":"m","d":"2027-03-01","ex":1}],"cars":[],"nt":{"d":7}}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp") // bara plutește peste conținut (performScrollTo duce cardul la marginea ecranului, sub bară): ecran destul de înalt ca nimic să nu aibă nevoie de derulare
class CardActionsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState
    private var saves = 0
    private var now = 1_000L

    private fun start(canWrite: Boolean = true) {
        val store = object : StateStore(folder.root) { override fun save(s: JsonObject) { saves++; super.save(s) } }
        store.save(LtState.parse(SEED)); saves = 0
        val li = LegacyImport(folder.root, store); if (canWrite) li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, canWrite, 0, onUpdate = { f -> app.update(f) }, clock = { now }) { app.commit(it) } } }
    }

    private fun item(id: String) = app.state.value["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == id }
    private fun due(id: String) = item(id)["d"]!!.jsonPrimitive.content
    private fun x(json: String) = LtState.parse("""{"items":[$json]}""")["items"]!!.jsonArray[0].jsonObject
    private fun btns(json: String, maxT: Int = 7) = cardButtons(x(json), TODAY, maxT).let { it.primary to it.menu }

    @Test fun primaryButtonPerGroup() {
        start()
        mapOf("d1" to "Gata", "n1" to "Detalii", "f1" to "Am plătit", "c1" to "Am făcut", "a1" to "Am reînnoit", "r1" to "Rezolvă", "z1" to "Editează")
            .forEach { (id, label) -> rule.onNodeWithTag("act_$id").performScrollTo().assertTextEquals(label) }
    }

    @Test fun moreMenuOrderMatchesSite() {
        assertEquals(Btn.DONE to listOf(Btn.SNOOZE, Btn.EDIT), btns("""{"id":"d","g":"per","t":"prog","d":"2026-12-17"}"""))
        assertEquals(Btn.DETAILS to listOf(Btn.CANCEL_HOW, Btn.MARK), btns("""{"id":"s","g":"sub","t":"sub","d":"2026-12-21"}"""))
        assertEquals(Btn.DETAILS to listOf(Btn.MARK), btns("""{"id":"s","g":"sub","t":"sub","d":"2026-12-21","ex":1}"""))
        // Rezolvă, Amână, butonul grupului, Editează (q9w pune Rezolvă și Amână în față)
        assertEquals(Btn.SOLVE to listOf(Btn.SNOOZE, Btn.RENEWED, Btn.EDIT), btns("""{"id":"r","g":"auto","t":"itp","d":"2026-12-20","rep":24}"""))
        assertEquals(Btn.PAID to listOf(Btn.EDIT), btns("""{"id":"f","g":"fac","t":"cur","d":"2027-02-20"}"""))
        assertEquals(Btn.CELEBRATE to listOf(Btn.SNOOZE, Btn.EDIT), btns("""{"id":"z","g":"per","t":"zi","n":"","d":"2026-12-17","auto":true}"""))
        // „Idei de cadou” și „Fișa” nu apar (etapa 5): rămâne Editează, fără „⋯”
        assertEquals(Btn.EDIT to emptyList<Btn>(), btns("""{"id":"z","g":"per","t":"zi","n":"Ana","d":"2026-12-27","auto":true}"""))
    }

    @Test fun moreMenuItemsInUi() {
        start()
        rule.onNodeWithTag("more_r1").performScrollTo().performClick()
        listOf("snooze" to "Amână", "renewed" to "Am reînnoit", "edit" to "Editează").forEach { (tag, label) -> rule.onNodeWithTag("more_$tag").assertTextEquals(label) }
        rule.onAllNodesWithTag("more_z1").assertCountEquals(0)
    }

    @Test fun paidAdvancesDateAndShowsSiteMessage() {
        start()
        rule.onNodeWithTag("act_f1").performScrollTo().performClick()
        assertEquals("2027-01-20", due("f1"))
        rule.onNodeWithText("Următorul termen: 20 ian.").assertExists()
        assertEquals(1, saves)
    }

    @Test fun perWithoutAutoIsRemovedWithSiteMessage() {
        start()
        rule.onNodeWithTag("act_d1").performScrollTo().performClick()
        rule.onAllNodesWithTag("card_d1").assertCountEquals(0)
        rule.onNodeWithText("Gata, l-am scos din agendă").assertExists()
        assertEquals(1, saves)
    }

    @Test fun renewWithoutRepOpensEdit() {
        start()
        rule.onNodeWithTag("act_a2").performScrollTo().performClick()
        rule.onNodeWithText("Salvează").assertExists()
        assertEquals("2026-12-30", due("a2"))
        assertEquals(1, app.state.value["hab"]!!.jsonArray.size) // hab se scrie și când se deschide editarea, ca pe site
    }

    // Garanția „o singură dată” stă în butonul cardului, nu în `update`: a doua atingere în 600 ms e ignorată.
    @Test fun doubleTapIgnored() {
        start()
        fun tap() = rule.onNodeWithTag("act_f1").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) // Snackbar-ul acoperă cardul: fără atingere reală
        now = 1_000; tap()
        now = 1_300; tap()
        assertEquals("2027-01-20", due("f1")); assertEquals(1, saves)
        now = 1_700; tap() // 700 ms după prima: o atingere nouă
        assertEquals("2027-02-20", due("f1")); assertEquals(2, saves)
    }

    @Test fun actionsDisabledWhileImporting() {
        start(canWrite = false)
        rule.onNodeWithTag("act_f1").performScrollTo().assertIsNotEnabled()
        assertEquals(0, saves)
    }

    @Test fun officialLinkShownOnItp() {
        start()
        rule.onNodeWithText("RAR: stații ITP").performScrollTo().assertExists()
    }
}
