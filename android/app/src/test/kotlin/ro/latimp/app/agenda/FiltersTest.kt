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
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import java.time.LocalDate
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
private const val SEED = """{"items":[
 {"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"},
 {"id":"a2","g":"sub","t":"sub","n":"Spotify","p":26,"c":"m","d":"2026-12-23"},
 {"id":"a3","g":"sub","t":"sub","n":"iCloud","p":120,"c":"y","d":"2027-01-05"},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","p":230,"d":"2026-12-28"},
 {"id":"p1","g":"per","t":"zi","n":"Ana","d":"2026-12-27","rep":12,"auto":true},
 {"id":"i1","g":"auto","t":"itp","n":"Dacia","car":"c1","d":"2027-01-14","rep":24},
 {"id":"i2","g":"auto","t":"rca","n":"Dacia","car":"c1","d":"2027-02-14","rep":12}],
 "cars":[{"id":"c1","n":"Dacia"},{"id":"c2","n":"B 123 ABC"}],"nt":{"d":7}}"""

/** Bara de unelte, „Ce urmează” sus și vederea fiecărui filtru (q3a `agenda`, q9v `navHarvest`, q3a `autoView`, q3c `emptyX`, q5i `ledgerPage`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp") // bara plutește peste conținut: ecran destul de înalt ca nimic să nu aibă nevoie de derulare (ca în celelalte teste ale Agendei)
class FiltersTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState
    private var saves = 0

    private fun start(seed: String = SEED) {
        val store = object : StateStore(folder.root) { override fun save(s: JsonObject) { saves++; super.save(s) } }
        store.save(LtState.parse(seed)); saves = 0
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY); saves = 0
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true, 0, onUpdate = { f -> app.update(f) }) { app.commit(it) } } }
    }

    private fun disk(): JsonObject = StateStore(folder.root).load()
    private fun ids(s: JsonObject, k: String = "items") = s[k]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
    private fun filter(g: String) { rule.onNodeWithTag("tb_filters").performClick(); rule.onNodeWithTag("nav_f_$g").performClick(); rule.waitForIdle() }
    private fun top(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top
    private fun cards() = rule.onAllNodes(SemanticsMatcher("card_*") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("card_") == true })

    @Test fun heroThenUpcomingThenToolbar() {
        start()
        rule.onNodeWithText("Ce urmează").assertExists()
        val title = top("agenda_title"); val sub = top("agenda_subtitle"); val hero = top("hero"); val next = top("next_strip"); val tb = top("tb_filters"); val first = top("card_a1")
        assertTrue("titlu, subtitlu, apoi erou: $title < $sub < $hero", title < sub && sub < hero)
        assertTrue("erou, apoi Ce urmează: $hero < $next", hero < next)
        assertTrue("Ce urmează, apoi bara de unelte: $next < $tb", next < tb)
        assertTrue("bara de unelte, apoi lista: $tb < $first", tb < first)
        // primul termen (Netflix, 5 zile) e în erou; „Ce urmează” pornește de la al doilea
        rule.onAllNodesWithTag("next").assertCountEquals(6) // 7 viitoare, fără primul
        rule.onNodeWithTag("tb_search").assertExists(); rule.onNodeWithTag("tb_list").assertExists(); rule.onNodeWithTag("tb_month").assertExists()
        rule.onNodeWithTag("tb_search").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        rule.onNodeWithTag("tb_list").assertHeightIsAtLeast(48.dp); rule.onNodeWithTag("tb_month").assertHeightIsAtLeast(48.dp); rule.onNodeWithTag("tb_filters").assertHeightIsAtLeast(48.dp)
    }

    @Test @Config(sdk = [35], qualifiers = "ro-w360dp-h800dp")
    fun upcomingTapScrollsAndFlashes() {
        val many = (1..14).joinToString(",") { """{"id":"m$it","g":"sub","t":"sub","n":"Abon $it","p":10,"c":"m","d":"2027-01-${(it + 5).toString().padStart(2, '0')}"}""" }
        start("""{"items":[$many],"cars":[]}""")
        val target = "card_m10" // al 10-lea din listă, adică ultimul din „Ce urmează” (primul e în erou)
        rule.onNodeWithTag(target).assertIsNotDisplayed()
        rule.mainClock.autoAdvance = false // „fulgerul” durează sub o secundă: ceasul îl pornim noi
        rule.onAllNodesWithTag("next")[8].performSemanticsAction(SemanticsActions.OnClick) // cartonașul e în afara ecranului, pe orizontală
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithTag(target).assertIsDisplayed()
        rule.onNodeWithTag(target).assert(SemanticsMatcher.expectValue(CardFlash, true))
        rule.mainClock.advanceTimeBy(1200)
        rule.onNodeWithTag(target).assert(SemanticsMatcher.expectValue(CardFlash, false))
    }

    @Test fun filterButtonShowsActiveGroup() {
        start()
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre")
        rule.onNodeWithTag("tb_filters").performClick()
        rule.onNodeWithTag("nav_menu").assertExists() // același meniu al Agendei ca la atingerea filei active
        rule.onNodeWithTag("nav_f_sub").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre · Abonamente")
        filter("all")
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre")
    }

    @Test fun filterSubShowsMonthlyTotalHero() {
        start()
        filter("sub")
        // 40 + 26 + 120/12 = 76 pe lună
        rule.onNodeWithTag("hero").assertTextEquals("Plătești acum", "76 lei/lună", "912 lei pe an, în 3 abonamente")
        rule.onNodeWithText("Economisești", substring = true).assertDoesNotExist()
        rule.onAllNodesWithTag("card_f1").assertCountEquals(0)
        cards().assertCountEquals(3)
        rule.onNodeWithText("Pe lună, în total").assertExists() // cardurile de bani de la Abonamente (MoneyCardsTest)
    }

    @Test fun savingsCardShowsMarkedSubscriptions() {
        start(SEED.replace(""""id":"a1","g":"sub"""", """"id":"a1","k":true,"g":"sub""""))
        rule.onNodeWithTag("save_card").assertTextEquals("Economisești 40 lei pe lună", "480 lei pe an, dacă anulezi ce ai marcat.")
        filter("fac")
        rule.onNodeWithTag("save_card").assertDoesNotExist()
    }

    @Test fun filterAutoGroupsByCar() {
        start()
        filter("auto")
        rule.onNodeWithTag("car_head_c1").assertTextContains("Dacia"); rule.onNodeWithTag("car_head_c2").assertTextContains("B 123 ABC")
        rule.onNodeWithTag("card_i1").assertExists(); rule.onNodeWithTag("card_i2").assertExists()
        rule.onNodeWithTag("car_empty_c2").assertTextContains("Nu are termene încă.")
        rule.onNodeWithTag("car_empty_c1").assertDoesNotExist()
        rule.onNodeWithText("Ianuarie 2027").assertDoesNotExist() // `ledger(l, …, false)`: fără antete de lună
        rule.onNodeWithText("Kilometri").assertDoesNotExist() // `can("car_km")` fals pe planul gratuit
        rule.onNodeWithTag("car_add").assertTextEquals("Adaugă mașină")
        // ordinea: mașina, cardurile ei, apoi cealaltă mașină
        assertTrue(top("car_head_c1") < top("card_i1")); assertTrue(top("card_i2") < top("car_head_c2")); assertTrue(top("car_head_c2") < top("car_add"))
        rule.onNodeWithTag("car_edit_c1").assertHeightIsAtLeast(48.dp); rule.onNodeWithTag("car_add_term_c2").assertHeightIsAtLeast(48.dp)
    }

    @Test fun addTermForCarOpensNewSheetOnThatCar() {
        start()
        filter("auto")
        rule.onNodeWithTag("car_add_term_c2").performClick()
        rule.onNodeWithText("Termen nou").assertExists()
        rule.onNode(hasText("B 123 ABC") and isSelected()).assertExists() // `cur.car = id` (q3a addForCar)
    }

    @Test fun carSheetDeleteTwoStepRemovesCarItems() {
        start()
        filter("auto")
        rule.onNodeWithTag("car_edit_c1").performClick()
        rule.onNodeWithText("Editează mașina").assertExists()
        rule.onNodeWithText("Șterge mașina").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi mașina și cele 2 termene").assertExists()
        assertEquals(0, saves) // prima atingere nu scrie nimic
        assertEquals(listOf("c1", "c2"), ids(disk(), "cars"))
        rule.onNodeWithText("Apasă din nou ca să ștergi mașina și cele 2 termene").performClick()
        rule.waitForIdle()
        assertEquals(listOf("c2"), ids(disk(), "cars"))
        assertEquals(listOf("a1", "a2", "a3", "f1", "p1"), ids(disk())) // termenele mașinii pleacă odată cu ea
        rule.onNodeWithText("Mașina a fost ștearsă").assertExists()
        rule.onNodeWithText("Editează mașina").assertDoesNotExist()
        rule.onNodeWithTag("car_head_c1").assertDoesNotExist()
    }

    @Test fun carWithoutItemsDeletesWithShortLabel() {
        start()
        filter("auto")
        rule.onNodeWithTag("car_edit_c2").performClick()
        rule.onNodeWithText("Șterge mașina").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi mașina").assertExists()
    }

    @Test fun carSheetSavesRenameAndNewCar() {
        start()
        filter("auto")
        rule.onNodeWithTag("car_edit_c1").performClick()
        rule.onNodeWithTag("car_name").performTextReplacement("Logan")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(listOf("Logan", "B 123 ABC"), disk()["cars"]!!.jsonArray.map { it.jsonObject["n"]!!.jsonPrimitive.content })
        assertEquals("Logan", disk()["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == "i1" }["n"]!!.jsonPrimitive.content)
        rule.onNodeWithText("Salvat").assertExists()
        rule.onNodeWithTag("car_add").performClick()
        rule.onNodeWithText("Mașină nouă").assertExists()
        rule.onNodeWithTag("car_name").performTextReplacement("Duster")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(3, disk()["cars"]!!.jsonArray.size)
        rule.onNodeWithText("Duster").assertExists()
    }

    @Test fun carSheetRefusesEmptyAndDuplicateNames() {
        start()
        filter("auto")
        rule.onNodeWithTag("car_add").performClick()
        rule.onNodeWithText("Salvează").performScrollTo().performClick()
        rule.onNodeWithText("Completează numărul sau numele").assertExists()
        rule.onNodeWithTag("car_name").performTextReplacement("b123abc")
        rule.onNodeWithText("Salvează").performScrollTo().performClick()
        rule.onNodeWithText("Ai deja o mașină cu acest nume").assertExists()
        assertEquals(0, saves)
        assertEquals(2, disk()["cars"]!!.jsonArray.size)
    }

    @Test fun carButtonsAreDisabledWhileImportPending() {
        rule.setContent { LtTheme { Shell(LtState.parse(SEED), TODAY, false) } }
        filter("auto")
        rule.onNodeWithTag("car_edit_c1").assertIsNotEnabled().performClick()
        rule.onNodeWithTag("car_add").assertIsNotEnabled().performClick()
        rule.onNodeWithText("Mașină nouă").assertDoesNotExist(); rule.onNodeWithText("Editează mașina").assertDoesNotExist()
        rule.onNodeWithTag("car_add_term_c2").assertIsNotEnabled()
    }

    @Test fun emptyFilterAfterDeleteShowsSiteEmptyState() {
        start()
        filter("fac")
        rule.onNodeWithTag("card_f1").assertExists()
        rule.onNodeWithTag("act_f1").performScrollTo(); rule.onNodeWithTag("more_f1").performClick(); rule.onNodeWithTag("more_edit").performClick()
        rule.onNodeWithText("Șterge").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi").performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        rule.onNodeWithTag("card_f1").assertDoesNotExist()
        rule.onNodeWithTag("empty_card").assertTextContains("Nimic aici încă").assertTextContains("Curent, gaz, internet, chirie: scadența și suma, cu „Am plătit”.")
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre · Facturi") // filtrul rămâne, nu se blochează
        rule.onNodeWithTag("hero").assertTextContains("Nimic programat")
        rule.onNodeWithTag("tb_filters").performClick() // numărătoarea s-a actualizat: „Facturi” fără număr
        rule.onNodeWithTag("nav_f_fac").assertTextEquals("Facturi")
        rule.onNodeWithTag("nav_f_all").assertTextContains("6")
    }

    @Test fun emptyGroupsUseTheirSiteTexts() {
        start()
        val h = mapOf("casa" to "Verificarea centralei, asigurarea PAD, coșul de fum, filtrele.", "san" to "Stomatolog, analize, vaccinul și deparazitarea animalului.",
            "doc" to "Buletin, pașaport, permis, card bancar: când expiră.", "fis" to "Impozitul local și declarația unică, cu termenele obișnuite.")
        h.forEach { (g, t) -> filter(g); rule.onNodeWithTag("empty_card").assertTextContains("Nimic aici încă").assertTextContains(t) }
    }

    @Test fun emptyNonPaidGroupHasGenericCard() {
        start("""{"items":[{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}],"cars":[]}""")
        filter("per")
        rule.onNodeWithTag("empty_card").assertTextEquals("Nimic aici încă", "Adaugă un termen sau o plată ca să nu mai uiți.")
        filter("auto") // fără mașini: aceeași stare goală, nu vederea pe mașini
        rule.onNodeWithTag("empty_card").assertTextContains("Nimic aici încă"); rule.onNodeWithTag("car_add").assertDoesNotExist()
    }

    @Test fun fisPackAddsUsualTaxDeadlines() {
        start("""{"items":[{"id":"a1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}],"cars":[]}""")
        filter("fis")
        rule.onNodeWithText("Adaugă termenele fiscale obișnuite").performClick(); rule.waitForIdle()
        assertEquals(listOf("imp", "du", "imp2"), disk()["items"]!!.jsonArray.map { it.jsonObject }.filter { it["g"]!!.jsonPrimitive.content == "fis" }.map { it["t"]!!.jsonPrimitive.content })
        rule.onNodeWithText("Am adăugat 3 termene fiscale").assertExists()
        rule.onAllNodesWithTag("empty_card").assertCountEquals(0)
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre · Taxe")
    }

    private val stripOf = { items: String -> start("""{"items":[$items],"cars":[]}""") }
    private fun sub(id: String, n: String, d: String, extra: String = "") = """{"id":"$id","g":"sub","t":"sub","n":"$n","p":10,"c":"m","d":"$d"$extra}"""

    @Test fun upcomingHiddenWithSingleItem() { // q9v: „Ce urmează” numai cu cel puțin 2 termene viitoare; altfel nu apare nimic, nu se repetă termenul din erou
        stripOf(sub("a1", "Netflix", "2026-12-20"))
        rule.onNodeWithTag("hero").assertExists(); rule.onAllNodesWithTag("next_strip").assertCountEquals(0); rule.onAllNodesWithTag("next").assertCountEquals(0)
    }

    @Test fun upcomingHiddenWhenFirstIsToday() { // primul e azi (left == 0): site-ul nu inserează nimic
        stripOf(sub("a1", "Netflix", "2026-12-16") + "," + sub("a2", "Spotify", "2026-12-20"))
        rule.onAllNodesWithTag("hero").assertCountEquals(0) // „Azi” e în insulă (q9y + q9i), nu în pagină
        rule.onAllNodesWithTag("next_strip").assertCountEquals(0)
    }

    @Test fun upcomingTapJumpsToFirstNonExampleWithThatDate() { // `nxGo`: S.items.find(i => i.d == ds && !i.ex)
        stripOf(sub("a1", "Hero", "2026-12-20") + "," + sub("e0", "Exemplu", "2027-01-20", ",\"ex\":1") + "," + sub("x1", "Alfa", "2027-01-20") + "," + sub("x2", "Beta", "2027-01-20"))
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("next").filter(hasText("Beta"))[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("card_x1").assert(SemanticsMatcher.expectValue(CardFlash, true))
        rule.onNodeWithTag("card_x2").assert(SemanticsMatcher.expectValue(CardFlash, false))
        rule.onNodeWithTag("card_e0").assert(SemanticsMatcher.expectValue(CardFlash, false))
    }

    @Test fun examplesCardClearsOnlyExamples() {
        stripOf(sub("a1", "Netflix", "2026-12-20") + "," + sub("e0", "Exemplu", "2027-01-20", ",\"ex\":1"))
        rule.onNodeWithTag("ex_card").assertExists()
        rule.onNodeWithText("Exemplele sunt marcate.").assertExists()
        rule.onNodeWithTag("ex_clear").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(listOf("a1"), ids(disk()))
        rule.onAllNodesWithTag("ex_card").assertCountEquals(0)
        rule.onNodeWithText("Exemplele au fost șterse").assertExists()
    }

    @Test fun examplesCardAfterListOrEmptyCard() { // q3a: după lista (sau cardul „Nimic aici încă”), ca ultimul bloc al paginii
        stripOf(sub("a1", "Netflix", "2026-12-20") + "," + sub("e0", "Exemplu", "2027-01-20", ",\"ex\":1"))
        val lastCard = cards().fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
        assertTrue("cardul Exemple vine după ultimul termen", rule.onNodeWithTag("ex_card").fetchSemanticsNode().boundsInRoot.top >= lastCard)
        filter("fac") // niciun termen la Facturi: cardul „Nimic aici încă”, apoi Exemple
        assertTrue("după cardul gol", rule.onNodeWithTag("ex_card").fetchSemanticsNode().boundsInRoot.top >= rule.onNodeWithTag("empty_card").fetchSemanticsNode().boundsInRoot.bottom)
    }

    @Test fun noExamplesNoCard() { start(); rule.onAllNodesWithTag("ex_card").assertCountEquals(0) }

    @Test fun carSavedMessageNotShownWhenWriteRefused() {
        rule.setContent { LtTheme { Shell(LtState.parse(SEED), TODAY, true, 0, onUpdate = { null }) } }
        filter("auto")
        rule.onNodeWithTag("car_add").performClick()
        rule.onNodeWithTag("car_name").performTextReplacement("Duster")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Salvat").assertCountEquals(0)
    }

    private fun more() { rule.onNodeWithTag("ledger_more").performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() }

    @Test fun ledgerPagesAt60() {
        val many = (1..130).joinToString(",") { """{"id":"m$it","g":"sub","t":"sub","n":"Abon $it","p":10,"c":"m","d":"${2027 + it / 28}-${(it % 12 + 1).toString().padStart(2, '0')}-${(it % 27 + 1).toString().padStart(2, '0')}"}""" }
        start("""{"items":[$many],"cars":[]}""")
        cards().assertCountEquals(60)
        rule.onNodeWithTag("ledger_more").assertTextEquals("Arată încă 60 din 70")
        more() // performScrollTo lasă butonul sub bara plutitoare: atingerea ar nimeri-o pe ea, de aceea acțiunea semantică
        cards().assertCountEquals(120)
        rule.onNodeWithTag("ledger_more").assertTextEquals("Arată încă 10 din 10")
        more()
        cards().assertCountEquals(130)
        rule.onAllNodesWithTag("ledger_more").assertCountEquals(0)
    }

    @Test fun exactly60ItemsHaveNoMoreButton() {
        val s = (1..60).joinToString(",") { """{"id":"m$it","g":"sub","t":"sub","n":"Abon $it","p":10,"c":"m","d":"2027-01-${(it % 27 + 1).toString().padStart(2, '0')}"}""" }
        start("""{"items":[$s],"cars":[]}""")
        cards().assertCountEquals(60); rule.onAllNodesWithTag("ledger_more").assertCountEquals(0)
    }

    @Test fun filterSurvivesRotation() {
        val t = StateRestorationTester(rule)
        val store = StateStore(folder.root); store.save(LtState.parse(SEED))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        t.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, TODAY, true) } }
        filter("auto")
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre · Auto")
        rule.onNodeWithTag("tb_month").performClick(); rule.waitForIdle()
        t.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre · Auto")
        rule.onNodeWithTag("tb_month").assert(isSelected())
        assertEquals(listOf("c1", "c2"), ids(disk(), "cars")) // starea vederii nu se scrie în buzunar.v2
        assertTrue(!disk().containsKey("fil") && !disk().containsKey("calv"))
    }

    @Test fun viewSegmentSwitchesCalvAndMarksSelection() {
        start()
        rule.onNodeWithTag("tb_list").assert(isSelected())
        rule.onNodeWithTag("tb_month").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tb_month").assert(isSelected())
        rule.onNodeWithTag("tb_list").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("tb_list").assert(isSelected())
    }

    @Test fun searchButtonIsPresentAndHarmless() {
        start()
        rule.onNodeWithTag("tb_search").assertIsEnabled().performClick() // deschide foaia „Caută” (SearchTest); pagina rămâne dedesubt
        rule.onNodeWithTag("hero").assertExists()
    }
}

/** Foaia „Următoarele 12 luni”: etichetele lunilor vin din `MON` al site-ului („nov”, nu „noi” din „noiembrie”). */
class MonthAbbrTest {
    @org.junit.Test fun romanianUsesSiteArray() {
        val ro = java.util.Locale.forLanguageTag("ro-RO")
        val got = (1..12).map { monthAbbr(java.time.LocalDate.of(2026, it, 1), ro) }
        org.junit.Assert.assertEquals(listOf("ian", "feb", "mar", "apr", "mai", "iun", "iul", "aug", "sep", "oct", "nov", "dec"), got)
    }
    @org.junit.Test fun englishIsThreeLettersLowercase() {
        org.junit.Assert.assertEquals("nov", monthAbbr(java.time.LocalDate.of(2026, 11, 1), java.util.Locale.ENGLISH))
    }
}
