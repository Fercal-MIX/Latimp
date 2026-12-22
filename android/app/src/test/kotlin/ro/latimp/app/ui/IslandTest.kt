package ro.latimp.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.agenda.CardFlash
import ro.latimp.app.cloud.CloudSync
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private fun at(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 16, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private const val FAR = """{"id":"f1","g":"sub","t":"sub","n":"Departe","p":1,"c":"m","d":"2027-06-01"}"""
private const val ENEL = """{"id":"e1","g":"fac","t":"cur","n":"Enel","p":230,"d":"2026-12-13"}"""   // expirat de 3 zile
private const val DENT = """{"id":"d1","g":"per","t":"prog","n":"Dentist","d":"2026-12-17"}"""       // mâine
private const val NFLX = """{"id":"n1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2026-12-21"}""" // în 5 zile
private fun state(vararg items: String, extra: String = "") = """{"items":[${items.joinToString(",")}],"cars":[],"nt":{"d":7}$extra}"""
private val CALM = state(FAR)
private val EXPIRED = state(ENEL, DENT, NFLX, FAR)
private val SOON = state(DENT, NFLX, FAR)

/** Insula vie de sus (q9i) și insigna filei Agendă (q2 `setB`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class IslandTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var cur: MutableState<JsonObject>
    private val fails = mutableIntStateOf(0)
    private var now = at(12)

    /** [manual]: ceasul de test nu merge singur de la început, ca temporizatoarele să se numere din clipa 0. */
    private fun show(json: String, manual: Boolean = false) {
        if (manual) rule.mainClock.autoAdvance = false
        cur = mutableStateOf(LtState.parse(json))
        rule.setContent { LtTheme { androidx.compose.runtime.CompositionLocalProvider(LocalIslandBlinkHook provides true) { Shell(cur.value, TODAY, true, fails.intValue, onUpdate = { f -> f(cur.value)?.also { cur.value = it } }, clock = { now }) { cur.value = it } } } }
    }
    private val island get() = rule.onNodeWithTag("island")
    /** Cu ceasul oprit, o scriere de stare dintr-un temporizator ajunge în desen abia după ce bucla principală se golește și mai trece un cadru: de aceea două cadre în plus (48 ms). */
    private fun adv(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle(); rule.mainClock.advanceTimeBy(48); rule.waitForIdle() }
    private fun inIsland(t: String) = rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true)
    private fun bigOpen() = shape("big")
    private fun bigClosed() = island.assert(SemanticsMatcher("nu e panoul mare") { it.config.getOrNull(IslandShape) != "big" })
    private fun fail(n: Int = 1) { rule.runOnIdle { fails.intValue = n } }
    private fun shape(s: String) = island.assert(SemanticsMatcher.expectValue(IslandShape, s))
    private fun mood(m: String) = island.assert(SemanticsMatcher.expectValue(IslandMood, m))
    private fun due(id: String) = cur.value["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == id }["d"]!!.jsonPrimitive.content
    private fun payEnel() { rule.onNodeWithTag("act_e1").performSemanticsAction(SemanticsActions.OnClick) } // „Am plătit” de pe card

    @Test fun islandIdleWithoutUrgent() {
        show(CALM)
        island.assertContentDescriptionEquals("Nimic de rezolvat").assertHeightIsAtLeast(48.dp)
        shape("idle"); mood("idle")
        rule.onNodeWithTag("badge_agenda", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun islandRedWhenExpired() {
        show(EXPIRED)
        island.assertContentDescriptionEquals("A expirat ceva. Atinge pentru detalii")
        shape("alert"); mood("red")
    }

    @Test fun islandYellowWhenSoon() {
        show(SOON)
        island.assertContentDescriptionEquals("De rezolvat curând. Atinge pentru detalii")
        shape("alert"); mood("yel")
    }

    @Test @Config(sdk = [35], qualifiers = "en-w360dp-h2400dp")
    fun islandDescriptionsAreEnglish() {
        show(EXPIRED)
        island.assertContentDescriptionEquals("Something has expired. Tap for details")
        rule.runOnIdle { cur.value = LtState.parse(SOON) }
        island.assertContentDescriptionEquals("Coming up. Tap for details")
        rule.runOnIdle { cur.value = LtState.parse(CALM) }
        island.assertContentDescriptionEquals("Nothing to do")
    }

    @Test fun islandCompactWhileSheetOpen() {
        show(EXPIRED)
        shape("alert")
        rule.onNodeWithTag("act_n1").performSemanticsAction(SemanticsActions.OnClick) // Detalii = foaia de editare
        rule.waitForIdle()
        shape("cmp"); mood("red")
        island.assertContentDescriptionEquals("A expirat ceva. Atinge pentru detalii")
        rule.onNodeWithText("Salvează").performScrollTo().performClick() // închide foaia; site-ul confirmă cu „Salvat”
        rule.waitForIdle()
        shape("note"); inIsland("Salvat").assertExists()
        rule.mainClock.advanceTimeBy(4000); rule.waitForIdle()
        shape("alert")
    }

    @Test fun bigPanelListsUrgentAndOpens() {
        show(EXPIRED)
        bigClosed()
        island.performClick()
        bigOpen()
        inIsland("Atenție").assertExists(); inIsland("A expirat ceva").assertExists()
        rule.onNodeWithTag("island_row_e1").assertTextContains("Enel", substring = true).assertTextContains("expirat de 3 zile", substring = true)
        rule.onNodeWithTag("island_row_d1").assertTextContains("mâine", substring = true)
        rule.onNodeWithTag("island_row_n1").assertTextContains("în 5 zile", substring = true)
        rule.onNodeWithTag("island_row_f1").assertDoesNotExist()
        rule.onNodeWithTag("island_done").assertTextEquals("Am plătit").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("island_open").assertTextEquals("Deschide").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag("island_scrim").assertExists()
    }

    @Test fun bigPanelSoonHeadingAndMoreRows() {
        show(state((1..6).joinToString(",") { """{"id":"s$it","g":"per","t":"prog","n":"Prog $it","d":"2026-12-${16 + it}"}""" }))
        island.performClick()
        inIsland("Curând").assertExists(); inIsland("De rezolvat curând").assertExists()
        rule.onNodeWithTag("island_row_s4").assertExists(); rule.onNodeWithTag("island_row_s5").assertDoesNotExist()
        inIsland("și încă 2").assertExists()
        rule.onNodeWithTag("island_done").assertDoesNotExist() // nimic expirat
    }

    @Test fun bigPanelOpenJumpsToCardAndFlashes() {
        show(EXPIRED)
        rule.mainClock.autoAdvance = false
        island.performClick(); adv(50)
        rule.onNodeWithTag("island_open").performSemanticsAction(SemanticsActions.OnClick)
        // „fulgerul” durează 900 ms: îl prindem pe parcurs, din 50 în 50 ms
        val flashed = (1..16).any { rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); rule.onNodeWithTag("card_e1").fetchSemanticsNode().config.getOrNull(CardFlash) == true }
        assertTrue("cardul trebuia să clipească", flashed)
        bigClosed(); rule.onNodeWithTag("island_scrim").assertDoesNotExist()
    }

    @Test fun bigPanelOpenKeepsFilterAndDoesNothingForUnrenderedCard() { // `ltiGo` (q9i:137): nu schimbă filtrul; cardul din alt grup nu e desenat, deci nimic
        show(EXPIRED)
        rule.onNodeWithTag("tb_filters").performClick(); rule.onNodeWithTag("nav_f_per").performClick(); rule.waitForIdle()
        island.performClick(); rule.waitForIdle()
        rule.onNodeWithTag("island_open").performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
        rule.onNodeWithTag("tb_filters").assertTextContains("Personal", substring = true)
        rule.onAllNodesWithTag("card_e1").assertCountEquals(0)
    }

    @Test fun bigPanelDoneRenewsOnce() {
        show(EXPIRED)
        island.performClick()
        rule.onNodeWithTag("island_done").performClick()
        rule.waitForIdle()
        assertEquals("2027-01-13", due("e1")) // o singură reînnoire
        bigClosed()
        payEnel() // aceeași atingere în 600 ms, de pe card: garda comună o ignoră
        rule.waitForIdle()
        assertEquals("2027-01-13", due("e1"))
        assertEquals(1, cur.value["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == "e1" }["hist"]!!.jsonArray.size)
    }

    @Test fun bigPanelHasNoDoneForSubscriptionsOrNonExpired() {
        show(state("""{"id":"s1","g":"sub","t":"sub","n":"Iscad","p":5,"c":"m","d":"2026-12-14"}""", DENT)) // primul e abonament expirat
        island.performClick()
        rule.onNodeWithTag("island_open").assertExists(); rule.onNodeWithTag("island_done").assertDoesNotExist()
    }

    @Test fun bigPanelClosesWhenNothingUrgent() {
        show(state(ENEL, FAR))
        island.performClick()
        bigOpen()
        rule.runOnIdle { cur.value = LtState.parse(CALM) } // ultimul termen urgent s-a rezolvat cât panoul era deschis
        rule.waitForIdle()
        bigClosed(); rule.onNodeWithTag("island_scrim").assertDoesNotExist()
        island.assertContentDescriptionEquals("Nimic de rezolvat"); shape("idle")
        rule.runOnIdle { cur.value = LtState.parse(state(ENEL, FAR)) } // reapare ca pastilă, nu ca panou deschis
        bigClosed(); shape("alert")
    }

    @Test fun scrimAndSecondTapCloseBigPanel() {
        show(EXPIRED)
        island.performClick(); rule.onNodeWithTag("island_scrim").performClick()
        bigClosed()
        island.performClick(); bigOpen()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        bigClosed()
    }

    @Test fun messagesGoThroughIsland() {
        show(SOON.replace(DENT, ENEL))
        rule.mainClock.autoAdvance = false
        payEnel()
        adv(100)
        rule.onNode(hasText("Următorul termen: 13 ian.") and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).assertExists()
        shape("note"); mood("inf")
        island.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        adv(3300)
        rule.onNodeWithText("Următorul termen: 13 ian.").assertDoesNotExist()
        shape("alert") // înapoi la pastila de alertă
    }

    // `ltiBusy`/`ltiDone` și mesajul de la prea multe cereri
    @Test fun syncMessagesGoThroughIsland() {
        val events = MutableSharedFlow<CloudSync.Event>(extraBufferCapacity = 4)
        fun send(e: CloudSync.Event) { rule.runOnIdle { events.tryEmit(e) }; adv(100) }
        rule.setContent { LtTheme { Shell(LtState.parse(CALM), TODAY, true, 0, clock = { now }, syncEvents = events) } }
        rule.waitForIdle(); rule.mainClock.autoAdvance = false
        send(CloudSync.Event.Saving); inIsland("Se salvează…").assertExists(); mood("busy")
        adv(10_000); inIsland("Se salvează…").assertExists() // cât ține trimiterea
        send(CloudSync.Event.Saved); inIsland("Salvat").assertExists(); mood("ok")
        adv(2300); shape("idle")
        send(CloudSync.Event.Saving); send(CloudSync.Event.Ended); shape("idle") // eșec: fără mesaj
        send(CloudSync.Event.Busy); inIsland("Sunt multe cereri acum. Salvăm automat peste un minut.").assertExists(); mood("wait")
        adv(3300); shape("idle")
    }

    @Test fun errorLastsLongerAndKeepsRedFace() {
        show(CALM)
        rule.mainClock.autoAdvance = false
        fail()
        adv(100)
        rule.onNodeWithText("Nu am putut salva copia. Încerc la următoarea modificare.").assertExists()
        shape("note"); mood("er")
        adv(3300)
        rule.onNodeWithText("Nu am putut salva copia. Încerc la următoarea modificare.").assertExists() // 5,2 s, nu 3,2 s
        adv(2000)
        rule.onNodeWithText("Nu am putut salva copia. Încerc la următoarea modificare.").assertDoesNotExist()
        shape("idle")
    }

    @Test fun errorNotCoveredByInfo() {
        show(state(ENEL, FAR))
        rule.mainClock.autoAdvance = false
        fail()
        adv(100)
        payEnel() // mesaj obișnuit cât eroarea e pe ecran
        adv(100)
        mood("er")
        rule.onNodeWithText("Următorul termen: 13 ian.").assertDoesNotExist()
        adv(5200)
        rule.onNodeWithText("Următorul termen: 13 ian.").assertExists() // așteptase la rând
        mood("inf")
        adv(3300)
        rule.onNodeWithText("Următorul termen: 13 ian.").assertDoesNotExist()
    }

    @Test @Config(sdk = [35], qualifiers = "en-w360dp-h2400dp")
    fun messageKindUsesRomanianText() { // textul afișat e englezesc, clasificarea e a site-ului, pe textul românesc
        show(CALM)
        rule.mainClock.autoAdvance = false
        fail()
        adv(100)
        mood("er")
    }

    @Test fun tapPinsMessageAndSwipeUpDismisses() {
        show(state(ENEL, FAR))
        rule.mainClock.autoAdvance = false
        payEnel()
        adv(100)
        island.performClick() // fixat: nu mai dispare singur
        adv(10_000)
        rule.onNodeWithText("Următorul termen: 13 ian.").assertExists()
        island.performClick() // desprins: trece mai departe
        adv(100)
        rule.onNodeWithText("Următorul termen: 13 ian.").assertDoesNotExist()
        fail()
        adv(100)
        rule.onNodeWithText("Nu am putut salva copia. Încerc la următoarea modificare.").assertExists()
        island.performTouchInput { swipe(Offset(width / 2f, height - 2f), Offset(width / 2f, -120f), 80) }
        adv(100)
        rule.onNodeWithText("Nu am putut salva copia. Încerc la următoarea modificare.").assertDoesNotExist()
    }

    @Test fun faceSleepsAtNight() {
        now = at(23, 30); show(CALM); mood("sleep")
    }

    @Test fun faceFollowsClockAcrossNightEdges() {
        show(CALM); mood("idle")
        rule.mainClock.autoAdvance = false
        for ((t, m) in listOf(at(6, 59) to "sleep", at(7) to "idle", at(22, 59) to "idle", at(23) to "sleep", at(3) to "sleep")) {
            now = t; adv(20_100); mood(m)
        }
    }

    @Test fun tapWakesSleepingFace() {
        now = at(2); show(CALM); mood("sleep")
        rule.mainClock.autoAdvance = false
        island.performClick()
        adv(50); mood("joy")
        adv(1300); mood("idle") // treaz încă 20 s
    }

    @Test fun faceBlinksEvery3600ms() {
        show(CALM, manual = true)
        island.assert(SemanticsMatcher.expectValue(IslandBlink, false))
        // pașii de 20 ms prind începutul și sfârșitul clipirii, oricât de întârziat pornește bucla
        fun blink() = island.fetchSemanticsNode().config.getOrNull(IslandBlink) == true
        fun until(want: Boolean): Long { val t0 = rule.mainClock.currentTime; while (blink() != want && rule.mainClock.currentTime - t0 < 5000) adv(20); return rule.mainClock.currentTime - t0 }
        val on1 = until(true); val off1 = until(false); val on2 = until(true)
        assertTrue("prima clipire ~3,6 s: $on1", on1 in 3500..3900)
        assertTrue("durează ~130 ms: $off1", off1 in 40..260)
        assertTrue("a doua după ~3,47 s: $on2", on2 in 3300..3700)
    }

    @Test fun reduceMotionStopsFaceAnimation() {
        show(state(FAR, extra = ""","ui":{"fs":"n","simple":false,"motion":"off"}"""), manual = true)
        island.assert(SemanticsMatcher.expectValue(IslandAnimated, false))
        adv(8000)
        island.assert(SemanticsMatcher.expectValue(IslandBlink, false))
    }

    @Test fun simpleModeHidesFace() {
        val simple = ""","ui":{"fs":"n","simple":true,"motion":"auto"}"""
        show(state(FAR, extra = simple))
        island.assertDoesNotExist() // pastila liniștită dispare cu modul simplu (`.hid`)
        rule.runOnIdle { cur.value = LtState.parse(state(ENEL, FAR, extra = simple)) }
        shape("alert"); mood("none") // alerta rămâne, fără față
    }

    @Test fun badgeShowsUrgentCountOnAgendaTab() {
        show(EXPIRED)
        rule.onNodeWithTag("badge_agenda", useUnmergedTree = true).assertTextEquals("3").assertContentDescriptionEquals("3 de rezolvat")
        rule.runOnIdle { cur.value = LtState.parse(CALM) }
        rule.onNodeWithTag("badge_agenda", useUnmergedTree = true).assertDoesNotExist()
    }

    // `saveItem` (q3b/q3c): „Adăugat în agendă” / „Salvat”; `delItem` (q3b): „Șters”, apoi bara „Anulează” (q8h)
    private fun type(tag: String, v: String) = rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(v)
    @Test fun saveNewShowsAddedInIsland() {
        show(CALM)
        rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.onNodeWithTag("add_sub").performClick()
        type("f_n", "Netflix"); type("f_p", "40")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); adv(100)
        inIsland("Adăugat în agendă").assertExists()
    }
    @Test fun saveEditShowsSavedInIsland() {
        show(CALM)
        rule.onNodeWithTag("act_f1").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) // Detalii
        type("f_n", "Departe 2")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); adv(100)
        inIsland("Salvat").assertExists()
        inIsland("Adăugat în agendă").assertDoesNotExist()
    }
    @Test fun deleteShowsSiteMessageAndUndo() {
        show(CALM)
        rule.onNodeWithTag("act_f1").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("Șterge").performScrollTo().performClick()
        rule.onNodeWithText("Apasă din nou ca să ștergi").performScrollTo().performClick(); adv(400)
        inIsland("Șters").assertExists()
        rule.onNodeWithText("Anulează").assertExists() // bara de anulare rămâne, ca pe site
    }

    @Test fun kindMatchesSiteClassification() {
        listOf(
            "Nu am putut salva copia. Încerc la următoarea modificare." to Kind.ER, "Eroare la import" to Kind.ER, "Salvarea a eșuat" to Kind.ER, "Codul e greșit" to Kind.ER,
            "Nu există nimic aici" to Kind.ER, "Ți-a spus: Nu am putut" to Kind.INF, // prima alternativă e ancorată la început
            "Exemplele au fost șterse" to Kind.OK, "Gata, l-am scos din agendă" to Kind.OK, "Am adăugat 2 termene fiscale" to Kind.OK, "SALVAT" to Kind.OK,
            "Următorul termen: 13 ian." to Kind.INF, "Îți amintesc: mâine, 09:00" to Kind.INF, "Termenul a revenit" to Kind.INF, "Le ai deja în agendă" to Kind.INF,
        ).forEach { (m, k) -> assertEquals(m, k, kind(m)) }
    }
}
