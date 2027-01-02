package ro.latimp.app.ui

import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.first.FirstHarness
import ro.latimp.app.first.ONE
import ro.latimp.core.LtState

/** Miercuri. */
private val TODAY = LocalDate.of(2026, 12, 16)
private const val WEEK = """{"id":"z1","g":"per","t":"zi","n":"Ana","d":"2026-12-18","rep":12,"auto":true},
 {"id":"i1","g":"auto","t":"itp","n":"Logan","car":"k1","d":"2026-12-18","rep":24,"hist":[{"d":"2024-12-18","p":150},{"d":"2026-03-01","p":180}]},
 {"id":"f1","g":"fac","t":"cur","n":"Enel","d":"2026-12-20","p":120,"rep":1},{"id":"s1","g":"sub","t":"sub","n":"Netflix","p":50,"c":"m","d":"2026-12-17"},
 {"id":"m1","g":"san","t":"med","n":"","d":"2026-12-21","rep":12},{"id":"b1","g":"doc","t":"cb","n":"Card BT","d":"2026-12-22","rep":0},{"id":"d1","g":"per","t":"prog","n":"Dentist","d":"2026-12-23"}"""

/** „Săptămâna ta” (`wkCard`, `wkShow`, q5c, q9w) și costul mașinii (`carCost`, q5e), cu ziua dată de test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3600dp")
class RecapScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private lateinit var app: AppState
    private var today by mutableStateOf(TODAY)
    private var time = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun start(items: String = WEEK, wk: Boolean = true) {
        val store = StateStore(folder.root); store.save(LtState.parse("""{"items":[$items],"cars":[{"id":"k1","n":"Logan"}],"prof":{"hide":true},"nt":{"d":7,"h":"09:00","ask":"x","wk":$wk}}"""))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap()); app = AppState(store, li); app.load(TODAY)
        rule.setContent { LtTheme { val s by app.state.collectAsState(); Shell(s, today, true, 0, onUpdate = { f -> app.update(f) }, clock = { time }) } }
    }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes(false).isNotEmpty()
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    private fun tap(tag: String) { time += 1000; rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    /** Butoanele care nu stau într-o pagină derulabilă. */
    private fun press(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun filter(g: String) { tap("tb_filters"); press("nav_f_$g") }
    private fun top(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
    private fun said(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

    @Test fun weekCardFollowsTheSwitch() {
        start(wk = false); assertFalse(has("wk_card")); filter("auto"); assertFalse(has("wk_card")); filter("all")
        rule.runOnIdle { app.update { s -> JsonObject(s + ("nt" to JsonObject((s["nt"] as JsonObject) + ("wk" to JsonPrimitive(true))))) } }; rule.waitForIdle()
        for (t in listOf("Săptămâna ta", "6 termene în următoarele 7 zile, 50 lei de plătit pe abonamente.", "și încă 1", "Cea mai plină zi: vineri.")) assertTrue(t, shown(t))
        val rows = (0..4).map { rule.onNodeWithTag("wk_row_$it") }; assertFalse(has("wk_row_5"))
        for ((r, t) in rows.zip(listOf("Netflix" to "17 dec.", "Ana" to "18 dec.", "ITP · Logan" to "18 dec.", "Curent · Enel" to "20 dec.", "Control medical" to "21 dec."))) r.assertTextContains(t.first).assertTextContains(t.second)
        rule.onNodeWithTag("wk_n").assertTextEquals("6", "termene"); rule.onNodeWithTag("wk_pay").assertTextEquals("170", "lei de plătit"); rule.onNodeWithTag("wk_birthdays").assertTextEquals("1", "zi de naștere")
        // locul de pe site: sub bara de unelte, deasupra listei; în orice filtru și în calendar
        assertTrue(top("tb_filters") < top("wk_card") && top("wk_card") < top("card_s1"))
        for (g in listOf("auto", "sub", "fac")) { filter(g); assertTrue(g, has("wk_card")) }
        tap("tb_month"); assertTrue(has("wk_card"))
    }

    @Test fun barsAreDescribed() {
        start(); assertEquals("Termene pe zile: joi 1, vineri 2, duminică 1, luni 1, marți 1", said("wk_bars")); assertEquals("Ascunde rezumatul săptămânii", said("wk_close"))
        rule.onNodeWithTag("wk_close").assertHeightIsAtLeast(48.dp); rule.onNodeWithTag("wk_go_i1").assertHeightIsAtLeast(48.dp)
    }

    @Test fun quietWeek() {
        // săptămâna e azi și încă șase zile, la fel în propoziție, în listă, în bare și în cifre
        start("""{"id":"d1","g":"sub","t":"sub","n":"Sala","p":50,"c":"m","d":"2026-12-23"}"""); assertTrue(shown("Niciun termen în următoarele 7 zile.")); for (t in listOf("wk_row_0", "wk_bars", "wk_n")) assertFalse(t, has(t))
        rule.runOnIdle { today = TODAY.plusDays(1) }; rule.waitForIdle(); assertTrue(shown("Un termen în următoarele 7 zile, 50 lei de plătit pe abonamente.")); rule.onNodeWithTag("wk_n").assertTextEquals("1", "termen"); rule.onNodeWithTag("wk_pay").assertTextEquals("50", "lei de plătit")
        rule.runOnIdle { today = LocalDate.of(2026, 12, 23) }; rule.waitForIdle(); rule.onNodeWithTag("wk_row_0").assertTextContains("azi"); assertFalse("o singură zi plină nu se laudă", shown("Cea mai plină zi"))
        assertFalse(has("wk_go_d1"))
    }

    @Test fun manyDatesSpeakRomanian() {
        start((1..24).joinToString(",") { """{"id":"d$it","g":"per","t":"zi","n":"Om $it","d":"2026-12-19","rep":12,"auto":true}""" })
        assertTrue(shown("24 de termene în următoarele 7 zile.")); rule.onNodeWithTag("wk_n").assertTextEquals("24", "de termene"); rule.onNodeWithTag("wk_birthdays").assertTextEquals("24", "de zile de naștere"); assertTrue(shown("și încă 19"))
    }

    @Test fun closedWeekReturnsNextMonday() {
        start(); tap("wk_close"); assertFalse(has("wk_card")); assertEquals("2026-12-14", app.state.value["wkd"]!!.jsonPrimitive.content)
        for ((d, there) in listOf(LocalDate.of(2026, 12, 20) to false, LocalDate.of(2026, 12, 21) to true, LocalDate.of(2026, 12, 31) to true)) { rule.runOnIdle { today = d }; rule.waitForIdle(); assertEquals("$d", there, has("wk_card")) }
        tap("wk_close"); rule.runOnIdle { today = LocalDate.of(2027, 1, 3) }; rule.waitForIdle(); assertFalse("aceeași săptămână, peste Anul Nou", has("wk_card"))
        rule.runOnIdle { today = LocalDate.of(2027, 1, 4) }; rule.waitForIdle(); assertTrue(has("wk_card"))
    }

    @Test fun weekButtonsOpenSolveOrJump() {
        start(); filter("auto"); assertFalse(has("card_f1"))
        rule.onNodeWithTag("wk_go_i1").assertTextEquals("Rezolvă: ITP · Logan"); rule.onNodeWithTag("wk_go_f1").assertTextEquals("Curent · Enel"); assertFalse("cel mult două", has("wk_go_b1"))
        tap("wk_go_i1"); assertTrue(has("rz_tab_1")); tap("rz_snooze"); assertFalse(has("rz_tab_1")); rule.onNodeWithTag("wk_card").assertExists()
    }

    @Test @Config(qualifiers = "ro-w360dp-h800dp") fun weekJumpBringsTheCard() {
        start(); filter("auto"); rule.onNodeWithTag("wk_go_f1").performSemanticsAction(SemanticsActions.OnClick); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNodeWithTag("tb_filters").assertTextEquals("Filtre"); rule.onNodeWithTag("card_f1").assertIsDisplayed(); rule.onNodeWithTag("agenda_title").assertIsNotDisplayed()
    }

    @Test fun weekPreviewFromNotifications() {
        start(wk = false); press("tab_more"); tap("ntf_open"); assertFalse(has("ntf_week_look")); tap("nt_wk"); rule.onNodeWithTag("ntf_week_look").assertTextContains("Vezi cum arată").assertHeightIsAtLeast(48.dp)
        tap("ntf_week_look"); assertTrue(shown("Apare luni în Agendă, până îl închizi.")); assertTrue(has("wk_bars")); assertFalse("doar foaia", has("wk_close")); tap("wk_done"); assertFalse(has("wk_bars"))
        tap("ntf_week_look"); tap("wk_go_i1"); assertFalse(has("wk_bars")); assertTrue(has("rz_tab_1"))
    }
    @Test @Config(qualifiers = "ro-w360dp-h800dp") fun weekPreviewJumpsToTheAgenda() {
        fun act(tag: String) { rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() } // derulat, butonul ar sta sub bara plutitoare
        start(); act("wk_close"); press("tab_more"); act("ntf_open"); act("ntf_week_look"); act("wk_go_f1"); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        assertFalse(has("wk_bars")); rule.onNodeWithTag("card_f1").assertIsDisplayed(); rule.onNodeWithTag("agenda_title").assertIsNotDisplayed()
    }

    @Test fun carYearCost() {
        start(); assertFalse(shown("Ultimele 12 luni")); filter("auto"); rule.onNodeWithTag("car_cost_k1").assertTextEquals("Ultimele 12 luni: 180 lei, dintr-o plată notată."); assertTrue(top("car_head_k1") < top("car_cost_k1") && top("car_cost_k1") < top("card_i1"))
        fun hist(h: String) { rule.runOnIdle { app.update { JsonObject(it + ("items" to LtState.parse("""{"items":[{"id":"i1","g":"auto","t":"itp","n":"Logan","car":"k1","d":"2026-12-18","hist":[$h]}]}""")["items"]!!)) } }; rule.waitForIdle() }
        hist("""{"d":"2026-03-01","p":1180},{"d":"2026-04-01","p":70}"""); rule.onNodeWithTag("car_cost_k1").assertTextEquals("Ultimele 12 luni: 1.250 lei, din 2 plăți notate."); hist("""{"d":"2024-03-01","p":80}"""); assertFalse(has("car_cost_k1"))
    }

    @Test @Config(qualifiers = "en-w360dp-h3600dp") fun englishTexts() {
        start()
        for (t in listOf("Your week", "6 dates in the next 7 days, 50 lei to pay for subscriptions.", "and 1 more", "Busiest day: Friday.", "Solve: ITP · Logan", "Electricity · Enel")) assertTrue(t, shown(t))
        assertEquals("Dates by day: Thursday 1, Friday 2, Sunday 1, Monday 1, Tuesday 1", said("wk_bars")); rule.onNodeWithTag("wk_n").assertTextEquals("6", "dates"); rule.onNodeWithTag("wk_pay").assertTextEquals("170", "lei to pay"); rule.onNodeWithTag("wk_birthdays").assertTextEquals("1", "birthday")
        filter("auto"); assertTrue(shown("Last 12 months: 180 lei, from 1 recorded payment."))
        press("tab_more"); tap("ntf_open"); tap("ntf_week_look"); for (t in listOf("See preview", "Shows up on Monday in Agenda, until you close it.", "Close")) assertTrue(t, shown(t))
        for (c in "ăâîșț") assertFalse("$c", shown("$c"))
    }

    /** Cuvintele din [tag] nu se rup la jumătate. */
    private fun wholeWords(vararg tags: String) {
        for (tag in tags) assertTrue(tag, has(tag)); for (tag in tags) for (n in rule.onAllNodes(SemanticsMatcher("text") { SemanticsProperties.Text in it.config } and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()) {
            val l = mutableListOf<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action!!(l); val t = l.single().layoutInput.text.text
            for (i in 0 until l.single().lineCount - 1) l.single().getLineEnd(i).let { assertTrue("$t, rândul $i: rupt la $it", t[it - 1].isWhitespace() || t.getOrNull(it)?.isWhitespace() != false) }
        }
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h3600dp") fun figuresFitOnASmallPhone() { start(); wholeWords("wk_n", "wk_pay", "wk_birthdays") }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun figuresFitWithLargeText() { RuntimeEnvironment.setFontScale(1.6f); start(); wholeWords("wk_n", "wk_pay", "wk_birthdays") }
    private val big = WEEK.replace("\"p\":120", "\"p\":12295") + """,{"id":"z2","g":"per","t":"zi","n":"Dan","d":"2026-12-19","rep":12,"auto":true}"""
    private fun bigFigures(scale: Float, birthdays: String) { RuntimeEnvironment.setFontScale(scale); start(big); rule.onNodeWithTag("wk_birthdays").assertTextEquals("2", birthdays); wholeWords("wk_n", "wk_pay", "wk_birthdays") }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun bigSumFitsWithLargeText() = bigFigures(1.3f, "zile de naștere")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "en-w320dp-h3600dp") fun bigSumFitsInEnglish() = bigFigures(1.15f, "birthdays")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "en-w320dp-h3600dp") fun bigSumFitsOnASmallPhone() = bigFigures(1f, "birthdays")
}

/** „Anul tău” (`yrShow`, `yrCopy`, q5f) și rezumatele sub blocare, în aplicația întreagă. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class YearSheetTest : FirstHarness() {
    private val y = today.year
    private val done = """{"id":"s1","g":"sub","t":"sub","n":"Sala","p":50,"c":"m","d":"2099-01-10","k":true,"hist":[{"d":"$y-01-01","p":50},{"d":"$y-01-02"},{"d":"${y - 1}-12-31","p":50}]}"""
    private val site = ""","ch":{"m":{"$y-02":{"t":"Olărit"},"$y-05":{"t":"Drumeție"},"${y - 1}-05":{"t":"Schi"}}},"tl":[{"k":"loc","n":"Bran","dn":true}],"saved":[{"t":"Picnic","ts":${System.currentTimeMillis()}}],"ppl":{"ana":{"given":[{"y":$y,"t":"Carte"},{"y":$y,"t":"Vază"}]}}"""
    private fun openYear() { rule.onNodeWithTag("tab_more").performClick(); settle(); click("year_open") }
    private fun figure(tag: String, n: String, label: String) { rule.onNodeWithTag(tag).assertTextEquals(n, label) }
    private fun copied() = ctx.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()

    @Test fun yearCountsAndCopies() {
        start(done, site); rule.onNodeWithTag("tab_more").performClick(); settle(); rule.onNodeWithTag("year_open").assertTextContains("Anul tău în LaTimp").assertHeightIsAtLeast(48.dp); click("year_open")
        assertTrue(shown("Anul tău în LaTimp, $y"))
        figure("yr_done", "2", "termene rezolvate"); figure("yr_save", "600 lei", "economie pe an, din abonamentele de anulat"); figure("yr_new", "2", "lucruri noi încercate")
        figure("yr_lists", "1", "bifat din listele de încercat"); figure("yr_ideas", "1", "idee salvată"); figure("yr_gifts", "2", "cadouri notate"); assertTrue(shown("Lucruri noi: Olărit, Drumeție."))
        click("yr_copy"); assertEquals("Anul meu în LaTimp, $y: 2 termene rezolvate, 2 lucruri noi încercate, 1 bifat din listele de încercat, 600 lei economisiți pe an.", copied()); assertTrue(shown("Rezumat copiat"))
        assertTrue(shown("Se numără din ce ai bifat în aplicație anul acesta.")); click("yr_close"); assertFalse(has("yr_copy"))
    }

    // Cadourile se arată doar când agenda, adusă de pe site, le are deja.
    @Test fun yearHidesWhatHasNoSourceHere() {
        start(ONE); openYear(); figure("yr_done", "0", "termene rezolvate"); figure("yr_save", "0 lei", "de economisit: marchează abonamentele pe care nu le folosești")
        figure("yr_new", "0", "lucruri noi încercate"); figure("yr_lists", "0", "bifate din listele de încercat"); figure("yr_ideas", "0", "idei salvate"); assertFalse(has("yr_gifts")); assertFalse(shown("Lucruri noi")); click("yr_copy"); assertEquals("Anul meu în LaTimp, $y: 0 termene rezolvate, 0 lucruri noi încercate, 0 bifate din listele de încercat.", copied())
    }

    private fun weekOn() { rule.runOnUiThread { core.app.update { JsonObject(it + ("nt" to JsonObject((it["nt"] as JsonObject) + ("wk" to JsonPrimitive(true))))) } }; settle() }
    @Test fun hiddenWhileLocked() {
        start("""$done,{"id":"w1","g":"per","t":"prog","n":"Dentist","d":"${today.plusDays(2)}"}""", site, pin = true); weekOn(); for (t in listOf("wk_card", "wk_row_0", "wk_bars")) assertTrue(t, has(t)); leaveAndReturn(); assertTrue(has("lock")); for (t in listOf("wk_card", "wk_row_0", "wk_bars")) assertFalse(t, has(t)); unlock(); assertTrue(has("wk_card"))
        openYear(); leaveAndReturn(); assertTrue(has("lock")); assertFalse(has("yr_done")); assertFalse(shown("Olărit")); unlock(); assertFalse(has("yr_done"))
        click("ntf_open"); click("ntf_week_look"); assertTrue(has("wk_done")); leaveAndReturn(); assertFalse(has("wk_done")); unlock(); assertFalse(has("wk_done"))
    }

    // Ecranul gol cere un singur lucru: primul termen.
    @Test fun emptyAgendaHasNoWeek() { start(); weekOn(); assertTrue(has("first_card")); assertFalse(has("wk_card")) }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTexts() {
        start(done, ""","ch":{"m":{"$y-02":{"t":"Pottery"}}}"""); openYear(); assertTrue(shown("Your year in LaTimp, $y"))
        figure("yr_done", "2", "dates handled"); figure("yr_save", "600 lei", "saved per year, from subscriptions to cancel"); figure("yr_new", "1", "new thing tried"); assertTrue(shown("New things: Pottery.")); assertTrue(shown("Counted from what you ticked in the app this year."))
        click("yr_copy"); assertEquals("My year in LaTimp, $y: 2 dates handled, 1 new thing tried, 0 ticked from your lists to try, 600 lei saved per year.", copied()); assertTrue(shown("Summary copied"))
        for (c in "ăâîșț") assertFalse("$c", shown("$c"))
    }
}
