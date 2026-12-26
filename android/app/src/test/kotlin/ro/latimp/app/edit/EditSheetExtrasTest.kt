package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

/** Task 5 (2b2): moneda, proba, categoria și furnizorii din foaia de editare, față de `ItemRules.save` pe draftul pe care l-ar fi construit `grab` pe site. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class EditSheetExtrasTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Out { var saved: JsonObject? = null }

    private fun state(items: String = "[]") = LtState.parse("""{"items":$items,"cars":[]}""")
    private fun p(n: Number) = JsonPrimitive(n)
    private fun s(v: String) = JsonPrimitive(v)

    private fun show(draft: JsonObject, st: JsonObject = state(), editing: Boolean = false, fx: JsonObject? = null): Out {
        val o = Out(); var n = 0
        rule.setContent { LtTheme { EditSheet(st, draft, editing, TODAY, { f -> f(st)?.also { o.saved = it } }, null, {}, newId = { "u${++n}" }, fx = fx) } }
        return o
    }

    private fun type(tag: String, text: String) { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(text) }
    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick() }
    private fun afterToast() { rule.mainClock.advanceTimeBy(5_000) }  // mesajul (Snackbar) acoperă butonul „Salvează” cât e afișat
    private fun pick(text: String) { rule.onNodeWithText(text).performClick() }  // elementele meniului sunt într-o fereastră separată: fără derulare
    private fun tapTag(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick() }
    private fun items(o: Out) = o.saved!!["items"]!!.jsonArray
    private fun site(st: JsonObject, draft: JsonObject, newId: String = "u1") = (ItemRules.save(st, draft, TODAY) { newId } as Saved.Ok).state
    private fun withD(d: JsonObject, date: String) = JsonObject(d + ("d" to s(date)))
    private fun tiles() = rule.onAllNodes(SemanticsMatcher("svc tile") { (it.config.getOrNull(SemanticsProperties.TestTag) ?: "").startsWith("svc_") })

    private val EUR_ITEM = """[{"id":"e1","g":"sub","t":"sub","n":"Figma","p":15,"c":"m","d":"2026-12-23","cu":"EUR","pa":3,"ph":[{"d":"2026-11-01","p":14}]}]"""

    // ---- moneda ----

    @Test fun foreignPriceEditConverts() {
        val st = state(EUR_ITEM)
        val dr = ItemRules.draftEdit(st, "e1")!!
        val o = show(dr, st, editing = true)
        rule.onNodeWithText("Preț (EUR)").assertExists()
        rule.onNodeWithTag("f_p").performScrollTo().assertTextContains("3")
        type("f_p", "4")
        tap("Salvează")
        // grab de pe site: cu = select, pa = round2(4), p = round2(4 * curs implicit 5), tr = "" (nebifat), mu = false, c = select
        val grabbed = JsonObject(dr + mapOf("c" to s("m"), "cu" to s("EUR"), "pa" to p(4), "p" to p(20), "tr" to s(""), "mu" to JsonPrimitive(false)))
        assertEquals(site(st, grabbed), o.saved)
        val x = items(o).single().jsonObject
        assertEquals(p(20), x["p"]); assertEquals(p(4), x["pa"]); assertEquals(s("EUR"), x["cu"])
        val ph = x["ph"]!!.jsonArray
        assertEquals(2, ph.size)  // exact o intrare nouă: prețul în lei de dinainte
        assertEquals(JsonObject(mapOf("d" to s("2026-12-16"), "p" to p(15))), ph.last())
    }

    @Test fun foreignEditUsesCachedRate() {
        val st = state(EUR_ITEM)
        val o = show(ItemRules.draftEdit(st, "e1")!!, st, editing = true, fx = JsonObject(mapOf("EUR" to p(4.9))))
        type("f_p", "4")
        tap("Salvează")
        assertEquals(p(19.6), items(o).single().jsonObject["p"])
    }

    @Test fun unchangedForeignEditAddsNoHistory() {
        val st = state(EUR_ITEM)
        val o = show(ItemRules.draftEdit(st, "e1")!!, st, editing = true)  // 3 EUR × 5 = 15: la fel ca p
        tap("Salvează")
        assertEquals(1, items(o).single().jsonObject["ph"]!!.jsonArray.size)
    }

    @Test fun newSubscriptionInEuro() {
        val o = show(withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05"))
        type("f_n", "Figma"); type("f_p", "10")
        rule.onNodeWithText("Preț (lei)").assertExists()
        tapTag("f_cu"); pick("EUR")
        rule.onNodeWithText("Preț (EUR)").assertExists()
        rule.onNodeWithText("10 EUR ≈ 50 lei. Prețul în lei se actualizează după curs.").assertExists()
        tap("Salvează")
        val x = items(o).single().jsonObject
        assertEquals(s("EUR"), x["cu"]); assertEquals(p(10), x["pa"]); assertEquals(p(50), x["p"])
    }

    @Test fun backToLeiDropsForeignFields() {
        val st = state(EUR_ITEM)
        val o = show(ItemRules.draftEdit(st, "e1")!!, st, editing = true)
        tapTag("f_cu"); pick("lei")
        type("f_p", "17")
        tap("Salvează")
        val x = items(o).single().jsonObject
        assertEquals(p(17), x["p"]); assertNull(x["pa"]); assertNull(x["cu"])
        assertEquals(2, x["ph"]!!.jsonArray.size)
    }

    @Test fun noRateKeepsLeiPrice() {
        // grab: fără curs (fxRate = 0) p = suma tastată, nu o conversie; pa e suma rotunjită
        val d = JsonObject(withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05") + mapOf("cu" to s("EUR"), "pa" to s("7.456"), "n" to s("X")))
        val g = Draft.grab(d, { 0.0 })
        assertEquals(p(7.46), g["pa"]); assertEquals(p(7.456), g["p"])
    }

    @Test fun untouchedForeignSaveKeepsStoredPriceWhateverTheRate() {
        // `p` a fost calculat cu alt curs (14,91 = 3 × 4,97); Kotlin vede 5, dar o ediție neatinsă nu are voie să-l mute sau să scrie în `ph`
        val st = state("""[{"id":"e1","g":"sub","t":"sub","n":"Figma","p":14.91,"c":"m","d":"2026-12-23","cu":"EUR","pa":3,"ph":[{"d":"2026-11-01","p":14}]}]""")
        val before = st["items"]!!.jsonArray[0].jsonObject
        val o = show(ItemRules.draftEdit(st, "e1")!!, st, editing = true, fx = LtState.parse("""{"at":"2026-12-15","EUR":5}"""))
        tap("Salvează")
        val after = items(o).single().jsonObject
        listOf("cu", "pa", "p", "ph").forEach { assertEquals(it, before[it], after[it]) }
    }

    private val CAD_ITEM = """[{"id":"k1","g":"sub","t":"sub","n":"Vechi","p":99,"c":"m","d":"2026-12-23","cu":"CAD","pa":3,"ph":[{"d":"2026-11-01","p":90}]}]"""

    @Test fun unknownCurrencyUntouchedSaveKeepsData() {
        val st = state(CAD_ITEM)
        val before = st["items"]!!.jsonArray[0].jsonObject
        val o = show(ItemRules.draftEdit(st, "k1")!!, st, editing = true)
        rule.onNodeWithText("Preț (CAD)").assertExists()
        tap("Salvează")
        val after = items(o).single().jsonObject
        listOf("cu", "pa", "p", "ph").forEach { assertEquals(it, before[it], after[it]) }
    }

    @Test fun unknownCurrencyPriceEditKeepsCurrency() {
        val st = state(CAD_ITEM)
        val o = show(ItemRules.draftEdit(st, "k1")!!, st, editing = true)
        type("f_p", "4")
        tap("Salvează")
        val x = items(o).single().jsonObject
        assertEquals(s("CAD"), x["cu"]); assertEquals(p(4), x["pa"]); assertEquals(p(4), x["p"])  // fără curs: p = suma, ca pe site
        val ph = x["ph"]!!.jsonArray
        assertEquals(2, ph.size)
        assertEquals(JsonObject(mapOf("d" to s("2026-12-16"), "p" to p(99))), ph.last())
    }

    @Test @Config(qualifiers = "en") fun currencyStringsInEnglish() {
        show(ItemRules.draftEdit(state(EUR_ITEM), "e1")!!, state(EUR_ITEM), editing = true)
        rule.onNodeWithText("Currency").assertExists()
        rule.onNodeWithText("Price (EUR)").assertExists()
        rule.onNodeWithText("3 EUR ≈ 15 lei. The lei price follows the exchange rate.").assertExists()
    }

    // ---- proba ----

    @Test fun trialToggleShowsEndDate() {
        val o = show(withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05"))
        rule.onNodeWithTag("f_tr").assertDoesNotExist()
        rule.onNodeWithText("E în perioada de probă gratuită").assertExists()
        rule.onNodeWithTag("f_trk").performScrollTo().assertHeightIsAtLeast(48.dp).assertIsOff()
        tapTag("f_trk")
        rule.onNodeWithTag("f_trk").assertIsOn()
        rule.onNodeWithText("Proba se termină la").assertExists()
        rule.onNodeWithTag("f_tr").performScrollTo().assertTextContains("2026-12-23")  // azi + 7, ca trTg
        rule.onNodeWithText("Te anunț cu 2 zile și cu o zi înainte, ca să decizi dacă rămâi sau anulezi.").assertExists()
        type("f_n", "Disney+"); type("f_p", "30")
        tap("Salvează")
        assertEquals(s("2026-12-23"), items(o).single().jsonObject["tr"])
    }

    @Test fun trialUntickedClearsDate() {
        val st = state("""[{"id":"t1","g":"sub","t":"sub","n":"Max","p":30,"c":"m","d":"2026-12-23","tr":"2026-12-20"}]""")
        val o = show(ItemRules.draftEdit(st, "t1")!!, st, editing = true)
        rule.onNodeWithTag("f_trk").performScrollTo().assertIsOn()
        rule.onNodeWithTag("f_tr").assertTextContains("2026-12-20")
        tapTag("f_trk")
        rule.onNodeWithTag("f_tr").assertDoesNotExist()
        tap("Salvează")
        assertNull(items(o).single().jsonObject["tr"])
    }

    // ---- categoria ----

    @Test fun categorySaved() {
        val o = show(withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05"))
        rule.onNodeWithTag("f_cat").performScrollTo().assertTextContains("Automat (Altele)")
        type("f_n", "Netflix"); type("f_p", "40")
        rule.onNodeWithTag("f_cat").assertTextContains("Automat (Streaming)")
        tapTag("f_cat")
        listOf("Streaming", "Muzică și cărți", "Cloud și aplicații", "Telefon și internet", "Sport și sănătate", "Jocuri", "Presă", "Altele").forEach { rule.onNodeWithText(it).assertExists() }
        pick("Cloud și aplicații")
        tap("Salvează")
        assertEquals(s("clo"), items(o).single().jsonObject["cat"])
    }

    @Test fun categoryAutoRemovesChoice() {
        val st = state("""[{"id":"c1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-23","cat":"joc"}]""")
        val o = show(ItemRules.draftEdit(st, "c1")!!, st, editing = true)
        rule.onNodeWithTag("f_cat").performScrollTo().assertTextContains("Jocuri")
        tapTag("f_cat"); pick("Automat (Streaming)")
        tap("Salvează")
        assertNull(items(o).single().jsonObject["cat"])
    }

    // `ABC` primește „Estimări” în q9v, deci site-ul o oferă și la un abonament: editarea nu are voie să o șteargă.
    @Test fun categoryChosenOnTheSiteStays() {
        val st = state("""[{"id":"c1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-23","cat":"est"}]""")
        val o = show(ItemRules.draftEdit(st, "c1")!!, st, editing = true)
        rule.onNodeWithTag("f_cat").performScrollTo().assertTextContains("Estimări")
        type("f_p", "41"); tap("Salvează")
        assertEquals(s("est"), items(o).single().jsonObject["cat"])
    }

    @Test @Config(qualifiers = "en") fun categoryStringsInEnglish() {
        show(ItemRules.draftNew("sub", null, TODAY))
        rule.onNodeWithText("Category").assertExists()
        rule.onNodeWithTag("f_cat").performScrollTo().assertTextContains("Automatic (Other)")
        tapTag("f_cat")
        listOf("Streaming", "Music and books", "Cloud and apps", "Phone and internet", "Sports and health", "Games", "News", "Other").forEach { rule.onNodeWithText(it).assertExists() }
    }

    // ---- furnizorii ----

    @Test fun providerPickFillsDraftLikeSite() {
        val d0 = withD(ItemRules.draftNew("sub", null, TODAY), "2027-01-05")
        val o = show(d0)
        rule.onNodeWithText("Sau alege din listă").assertExists()
        tapTag("svc_0")  // Netflix
        rule.onNodeWithTag("f_n").performScrollTo().assertTextContains("Netflix")
        rule.onNodeWithText("Completează prețul și data plății").assertExists()
        afterToast()
        type("f_p", "40")
        tap("Salvează")
        // svcPick: g, t, n, e (📦 dacă lipsea), svc = indexul
        val picked = JsonObject(d0 + mapOf("g" to s("sub"), "t" to s("sub"), "n" to s("Netflix"), "e" to s("📦"), "svc" to p(0), "p" to s("40")))
        assertEquals(site(state(), picked), o.saved)
    }

    @Test fun billProviderSetsTypeAndMonthlyRepeat() {
        val d0 = withD(ItemRules.draftNew("fac", null, TODAY), "2027-01-05")
        val o = show(d0)
        tapTag("svc_12")  // Digi
        rule.onNodeWithText("Completează scadența").assertExists()
        afterToast()
        rule.onNodeWithTag("f_n").performScrollTo().assertTextContains("Digi")
        tap("Salvează")
        val picked = JsonObject(d0 + mapOf("g" to s("fac"), "t" to s("tel"), "n" to s("Digi"), "rep" to p(1)))
        assertEquals(site(state(), picked), o.saved)
        assertEquals(s("tel"), items(o).single().jsonObject["t"])
    }

    @Test fun showAllProviders() {
        show(ItemRules.draftNew("sub", null, TODAY))
        tiles().assertCountEquals(6)
        tap("Toate (12)")
        tiles().assertCountEquals(12)
        rule.onNodeWithText("Toate (12)").assertDoesNotExist()
        rule.onNodeWithText("Duolingo").assertExists()
    }

    @Test fun billGroupHasItsOwnProviders() {
        show(ItemRules.draftNew("fac", null, TODAY))
        tiles().assertCountEquals(6)
        tap("Toate (8)")
        tiles().assertCountEquals(8)
        rule.onNodeWithText("Apa Nova").assertExists()
    }

    @Test fun providerTilesAreBigEnoughToTap() {
        show(ItemRules.draftNew("sub", null, TODAY))
        rule.onNodeWithTag("svc_0").performScrollTo().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("f_cu").performScrollTo().assertHeightIsAtLeast(48.dp)
    }

    @Test fun providersHiddenWhenEditing() {
        val st = state(EUR_ITEM)
        show(ItemRules.draftEdit(st, "e1")!!, st, editing = true)
        rule.onNodeWithText("Sau alege din listă").assertDoesNotExist()
        assertFalse(tiles().fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun quickAddFromTextStaysHidden() {
        // site: qaBox cere can("quick_add"), deci utilizatorul gratuit nu îl vede (shortcut: etapa 6)
        show(ItemRules.draftNew("sub", null, TODAY))
        rule.onNodeWithTag("qa_t").assertDoesNotExist()
    }
}
