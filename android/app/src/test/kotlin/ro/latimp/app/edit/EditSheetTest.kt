package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.core.ItemRules
import ro.latimp.core.LtState
import ro.latimp.core.Saved

private val TODAY = LocalDate.of(2026, 12, 16)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class EditSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Out { var saved: JsonObject? = null; var dismissed = false }

    private fun state(cars: String = "[]", items: String = "[]") = LtState.parse("""{"items":$items,"cars":$cars}""")
    private fun withD(d: JsonObject, date: String) = JsonObject(d + ("d" to JsonPrimitive(date)))

    private fun show(draft: JsonObject, st: JsonObject = state(), editing: Boolean = false, onDelete: (() -> Unit)? = null): Out {
        val o = Out(); var n = 0
        rule.setContent { LtTheme { EditSheet(st, draft, editing, TODAY, { f -> f(st)?.also { o.saved = it } }, onDelete, { o.dismissed = true }, newId = { "u${++n}" }) } }
        return o
    }

    private fun type(tag: String, text: String) { rule.onNodeWithTag(tag).performScrollTo().performTextInput(text) }
    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick() }
    private fun items(o: Out) = o.saved!!["items"]!!.jsonArray

    @Test fun subscriptionFieldsShown() {
        show(ItemRules.draftNew("sub", null, TODAY))
        listOf("Termen nou", "Abonamente", "Facturi", "Auto", "Casă", "Sănătate", "Documente", "Taxe", "Personal", "Nume", "Preț (lei)",
            "Se plătește", "Următoarea plată", "Notă (opțional)", "Fără memento-uri pentru acest termen", "Salvează", "Renunță")
            .forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithTag("f_c").assertTextContains("Lunar")
        rule.onNodeWithTag("f_d").assertTextContains("2027-01-15")
        rule.onNodeWithText("Special").assertDoesNotExist()
        rule.onNodeWithText("Șterge").assertDoesNotExist()
    }

    @Test fun switchingGroupKeepsName() {
        show(ItemRules.draftNew("sub", null, TODAY))
        type("f_n", "Ana")
        tap("Facturi")
        rule.onNodeWithText("Ce factură?").assertExists()
        rule.onNodeWithTag("f_n").assertTextContains("Ana")
        tap("Auto")  // site: setG("auto") golește numele
        rule.onNodeWithText("Ana").assertDoesNotExist()
        rule.onNodeWithText("Ce expiră?").assertExists()
    }

    @Test fun invalidPriceShowsSiteMessage() {
        val o = show(ItemRules.draftNew("sub", null, TODAY))
        type("f_n", "Netflix")  // prețul gol: același mesaj ca site-ul
        tap("Salvează")
        rule.onNodeWithText("Completează numele și prețul").assertExists()
        assertNull(o.saved); assertFalse(o.dismissed)
    }

    // `roll` la salvare: o dată trecută devine următoarea la ce se repetă singur, cu ziua scrisă păstrată; restul rămâne cum e.
    @Test fun pastDatesMoveToTheNextOne() {
        fun saved(g: String, t: String?, d: String, vararg more: Pair<String, String>): List<String> {
            val o = Out(); val draft = JsonObject(withD(ItemRules.draftNew(g, t, TODAY), d) + more.associate { (k, v) -> k to JsonPrimitive(v) })
            current = { EditSheet(state(), draft, false, TODAY, { f -> f(state())?.also { o.saved = it } }, null, { o.dismissed = true }, newId = { "u1" }) }; rule.waitForIdle()
            tap("Salvează"); rule.waitForIdle(); return items(o).single().jsonObject.let { x -> listOf("d", "ad").map { (x[it] as? JsonPrimitive)?.content ?: "-" } }
        }
        rule.setContent { LtTheme { current() } }
        assertEquals(listOf("2027-05-17", "17"), saved("per", "zi", "1990-05-17", "n" to "Ana")); assertEquals(listOf("2027-02-28", "29"), saved("per", "zi", "1992-02-29", "n" to "Dan"))
        assertEquals(listOf("2026-12-31", "31"), saved("sub", null, "2026-10-31", "n" to "Sala", "p" to "150"))
        assertEquals(listOf("2026-10-31", "31"), saved("fac", "cur", "2026-10-31")); assertEquals(listOf("2026-10-31", "-"), saved("auto", "rca", "2026-10-31", "n" to "Logan"))
    }
    private var current by mutableStateOf<@Composable () -> Unit>({ })

    @Test fun newCarChipCreatesCar() {
        val o = show(withD(ItemRules.draftNew("auto", null, TODAY), "2027-02-01"), state(cars = """[{"id":"c1","n":"Dacia"}]"""))
        rule.onNodeWithText("Dacia").assertExists()
        tap("+ Mașină nouă")
        type("f_n", "B 123 ABC")
        tap("Salvează")
        val cars = o.saved!!["cars"]!!.jsonArray
        assertEquals(2, cars.size)
        val item = items(o).single().jsonObject
        assertEquals(cars[1].jsonObject["id"], item["car"])
        assertEquals(JsonPrimitive("B 123 ABC"), item["n"])
        assertTrue(o.dismissed)
    }

    @Test fun specialToggleShownExceptForSubscriptions() {
        show(ItemRules.draftNew("sub", null, TODAY))
        rule.onNodeWithTag("f_sp").assertDoesNotExist()
        tap("Personal"); rule.onNodeWithTag("f_sp").assertIsOn()  // zi de naștere: implicit special
        tap("Auto"); rule.onNodeWithTag("f_sp").assertIsOff()
        tap("Abonamente"); rule.onNodeWithTag("f_sp").assertDoesNotExist()
    }

    @Test fun savedItemHasSiteShape() {
        val d0 = withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05"); val st = state()
        val o = show(d0, st)
        type("f_n", "Netflix"); type("f_p", "40")
        tap("Salvează")
        val want = (ItemRules.save(st, JsonObject(d0 + ("n" to JsonPrimitive("Netflix")) + ("p" to JsonPrimitive("40"))), TODAY) { "u1" } as Saved.Ok).state
        assertEquals(want, o.saved)
    }

    @Test fun editKeepsUnknownKeysAndHidesGroups() {
        val st = state(items = """[{"id":"a2","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":"2026-12-23","ad":23,"att":[{"id":"z","n":"x","t":"pdf"}],"snz":"2026-12-20","hist":[1]}]""")
        val before = st["items"]!!.jsonArray[0].jsonObject
        val o = show(ItemRules.draftEdit(st, "a2")!!, st, editing = true, onDelete = {})
        rule.onNodeWithText("Editează").assertExists()
        rule.onNodeWithText("Facturi").assertDoesNotExist()
        rule.onNodeWithText("Șterge").assertExists()
        rule.onNodeWithTag("f_n").performScrollTo().performTextReplacement("Spotify Duo")
        tap("Salvează")
        val after = items(o).single().jsonObject
        listOf("att", "snz", "hist").forEach { assertEquals(before[it], after[it]) }
        assertEquals(JsonPrimitive("Spotify Duo"), after["n"])
        assertEquals(JsonPrimitive("a2"), after["id"])
    }

    @Test fun ronPriceStaysEditable() {
        val st = state(items = """[{"id":"e2","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-23","cu":"RON"}]""")
        val o = show(ItemRules.draftEdit(st, "e2")!!, st, editing = true)
        rule.onNodeWithTag("f_p").performScrollTo().performTextReplacement("45")
        tap("Salvează")
        assertEquals(JsonPrimitive(45), items(o).single().jsonObject["p"])
    }

    @Test @Config(qualifiers = "en") fun trialEndErrorIsTranslated() {
        show(JsonObject(withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05") + mapOf("n" to JsonPrimitive("X"), "p" to JsonPrimitive("5"), "tr" to JsonPrimitive("x"))))
        tap("Save")
        rule.onNodeWithText("Pick the date the trial ends").assertExists()
    }

    // Deviere: site-ul aruncă o excepție; foaia rămâne, cu ce s-a scris, și spune de ce nu se salvează.
    @Test fun editedItemGoneKeepsSheetAndSaysSo() {
        val o = show(JsonObject(withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05") + mapOf("id" to JsonPrimitive("ghost"), "n" to JsonPrimitive("X"), "p" to JsonPrimitive("5"))), editing = true)
        tap("Salvează")
        rule.onNodeWithText("Termenul nu mai e în agendă, deci nu se poate salva.").assertExists(); assertFalse(o.dismissed); assertNull(o.saved)
    }

    @Test fun sheetFollowsNewDraft() {
        val st = state(items = """[{"id":"a","g":"sub","t":"sub","n":"Unu","p":1,"c":"m","d":"2026-12-23"},{"id":"b","g":"sub","t":"sub","n":"Doi","p":2,"c":"m","d":"2026-12-24"}]""")
        val dr = mutableStateOf(ItemRules.draftEdit(st, "a")!!)
        val o = Out()
        rule.setContent { LtTheme { EditSheet(st, dr.value, true, TODAY, { f -> f(st)?.also { o.saved = it } }, null, { o.dismissed = true }) } }
        rule.runOnIdle { dr.value = ItemRules.draftEdit(st, "b")!! }
        rule.onNodeWithTag("f_n").performScrollTo().assertTextContains("Doi")
        tap("Salvează")
        assertEquals(JsonPrimitive("b"), items(o).last().jsonObject["id"])
        assertEquals(JsonPrimitive("Doi"), items(o).last().jsonObject["n"])
    }

    @Test fun cardMonthBecomesLastDay() {
        val o = show(ItemRules.draftNew("doc", "cb", TODAY))
        type("f_m", "05/2027")
        tap("Salvează")
        assertEquals(JsonPrimitive("2027-05-31"), items(o).single().jsonObject["d"])
    }

    @Test fun datePickerKeepsDate() {
        show(ItemRules.draftNew("sub", null, TODAY))
        rule.onNodeWithTag("f_d").performScrollTo().performClick()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithTag("f_d").assertTextContains("2027-01-15")
    }

    @Test fun typePillsMatchFinalSiteLists() {
        assertEquals(listOf("cur", "gaz", "apa", "net", "tel", "chi", "int", "idx", "xf"), Draft.types("fac"))
        assertEquals(listOf("cen", "igz", "rgz", "pad", "asl", "cos", "acd", "fil", "xc"), Draft.types("casa"))
        assertEquals(listOf("itp", "rca", "rov", "cas", "ulei", "rev", "alt"), Draft.types("auto"))
        show(ItemRules.draftNew("fac", null, TODAY))
        rule.onNodeWithText("Autocitire contor").assertExists()
        tap("Casă")
        rule.onNodeWithText("Revizie instalație gaz").assertExists()
    }

    @Test fun priceFieldKeepsOnlyOneDecimalNumber() {
        assertEquals("12.5", decimalOnly("12,5"))
        assertEquals("1.23", decimalOnly("1.2.3"))
        assertEquals("12", decimalOnly("12abc"))
        assertEquals("", decimalOnly("abc"))
    }
}
