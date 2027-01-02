package ro.latimp.app.free

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import java.time.YearMonth
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.MainActivity
import ro.latimp.app.first.FirstHarness
import ro.latimp.app.remind.FcmHarness

private const val SECRET = "Salacuvantrar"
private const val TWO = ""","saved":[{"t":"Puzzle","d":"Alegeți unul.","c":"gratis","m":"","ts":5,"ai":1},{"t":"Drumeție de o zi","d":"Un traseu ușor.","c":"~60 lei","m":"traseu","ts":4}]"""
private const val LISTS = ""","tl":[{"id":"a1","k":"film","n":"Dune","dn":false},{"id":"a2","k":"film","n":"Solaris","dn":true},{"id":"a3","k":"rest","n":"La colț","dn":false}]"""

/** „Salvate”, listele „de încercat” și provocarea lunii, în aplicația întreagă (q4c, q5e, q7c). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class SavedTest : FirstHarness() {
    private val month = YearMonth.from(today)
    private fun panel(content: String) = File(ctx.filesDir.apply { mkdirs() }, "config.json").writeText("""{"content":$content}""")
    private fun tab(t: String) { rule.onNodeWithTag("tab_$t").performClick(); settle() }
    private fun saved(items: String = "", more: String = "", pin: Boolean = false) { start(items, more, pin); tab("free"); click("free_seg_saved") }
    private fun ideas(more: String = "", pin: Boolean = false) { start(more = more, pin = pin); tab("free") }
    private fun y(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
    private fun inOrder(vararg tags: String) { val l = tags.map { it to y(it) }; assertEquals(l.sortedBy { it.second }, l) }
    private fun list(k: String) = (state()[k] as? JsonArray).orEmpty().map { it.jsonObject }
    private fun names() = list("tl").map { it.s("n") }
    private fun did(m: YearMonth = month) = ((state()["ch"] as? JsonObject)?.get("m") as? JsonObject)?.get("$m")?.jsonObject?.s("t")
    private fun undo() { rule.onNodeWithText("Anulează").performClick(); settle(); rule.mainClock.advanceTimeBy(500); settle() }

    @Test fun savedListAndRemove() {
        saved(more = TWO + LISTS)
        inOrder("sr_open", "saved_hero", "idea_0", "idea_1", "tl_film", "tl_n", "tl_a1", "tl_a2")
        for (t in listOf("Colecția ta", "Idei salvate", "2 idei. Salvarea este gratuită.")) assertTrue(t, shown(t))
        rule.onNodeWithTag("idea_save_0").assertTextEquals("Șterge"); assertFalse("fără loc în hartă, fără buton", has("idea_map_0")); assertTrue(has("idea_map_1")); assertTrue(has("idea_agenda_0"))
        click("idea_save_0"); assertTrue(shown("Idee ștearsă")); assertFalse("un singur mesaj", shown("Scoasă din salvate")); assertEquals(listOf("Drumeție de o zi"), list("saved").map { it.s("t") }); assertTrue(shown("1 idee. Salvarea este gratuită.")); rule.onNodeWithTag("free_seg_saved").assertTextEquals("Salvate 1")
        click("idea_save_0"); assertTrue(shown("0 idei. Salvarea este gratuită.")); assertTrue(shown("Nu ai salvat nimic încă."))
        for (t in listOf("Alegeți împreună", "vot", "Raportează", "Idei din lista mea")) assertFalse(t, shown(t)) // votul vine cu 5b, ideile din listă cu etapa 6
    }

    // Site-ul șterge pe loc, fără cale înapoi; aici rămâne „Anulează” cinci secunde, ca la termene.
    @Test fun removedIdeaCanBeUndoneOrAsksAsOnSite() {
        saved(more = TWO + LISTS); val was = state()
        click("idea_save_0"); undo(); assertEquals("pe locul ei, cu tot ce avea", was["saved"], state()["saved"])
        click("idea_save_1"); undo(); assertEquals(was["saved"], state()["saved"])
        click("tl_x_a1"); assertEquals(listOf("Solaris", "La colț"), names()); undo(); assertEquals(was["tl"], state()["tl"])
        click("idea_save_0"); rule.mainClock.advanceTimeBy(6000); settle(); assertFalse(shown("Anulează")); assertEquals(1, list("saved").size)
    }

    @Test fun listsAddTickDelete() {
        saved(more = LISTS)
        rule.onNodeWithTag("tl_film").assertTextEquals("Filme 1").assertIsSelected(); rule.onNodeWithTag("tl_carte").assertTextEquals("Cărți"); rule.onNodeWithTag("tl_rest").assertTextEquals("Restaurante 1")
        rule.onNodeWithTag("tl_a1").assertIsOff(); rule.onNodeWithTag("tl_a2").assertIsOn(); assertFalse("altă listă", has("tl_a3"))
        click("tl_add"); island("Scrie ce vrei să adaugi"); assertEquals(3, list("tl").size)
        type("tl_n", "  Arrival  "); click("tl_add"); val x = list("tl").first(); assertEquals(listOf("film", "Arrival", "false"), listOf("k", "n", "dn").map { x.s(it) }); assertEquals("câmpul se golește", "", typed("tl_n"))
        type("tl_n", "x".repeat(99)); assertEquals(80, typed("tl_n")!!.length); done("tl_n"); assertEquals(5, list("tl").size)
        rule.onNodeWithTag("tl_n").assertIsFocused(); type("tl_n", "Alien"); done("tl_n"); assertEquals("mai multe la rând, cu tastatura deschisă", 6, list("tl").size); done("tl_n"); rule.onNodeWithTag("tl_n").assertIsNotFocused(); click("tl_x_" + list("tl").first().s("id"))
        click("tl_a1"); rule.onNodeWithTag("tl_a1").assertIsOn(); assertEquals("true", list("tl").first { it.s("id") == "a1" }.s("dn")); inOrder("tl_${x.s("id")}", "tl_a1"); click("tl_a1"); rule.onNodeWithTag("tl_a1").assertIsOff(); assertNull("fără provocare pornită nu se bifează luna", did())
        assertEquals(listOf("Șterge Dune"), rule.onNodeWithTag("tl_x_a1").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]); click("tl_x_a1"); assertFalse(has("tl_a1"))
        click("tl_carte"); assertTrue(shown("Nimic aici încă. Scrie ce vrei să încerci.")); assertTrue(shown("Adaugă la cărți"));
    }

    // Rândul bifat coboară cu tot cu animația și cu locul lui TalkBack, nu le lasă vecinului.
    @Test fun tickedRowMovesAsItself() {
        saved(more = ""","tl":[{"id":"a1","k":"film","n":"Dune","dn":false},{"id":"a2","k":"film","n":"Solaris","dn":false}]"""); fun id(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().id
        val was = listOf(id("tl_a1"), id("tl_a2")); click("tl_a1"); inOrder("tl_a2", "tl_a1"); assertEquals(was, listOf(id("tl_a1"), id("tl_a2")))
    }

    @Test fun fullListSaysSo() {
        saved(more = ""","tl":[${(1..300).joinToString { """{"id":"t$it","k":"alt","n":"V$it","dn":false}""" }}]"""); type("tl_n", "Dune"); click("tl_add"); island("Lista e plină. Șterge ce ai încercat."); assertEquals(300, list("tl").size); assertEquals("ce era scris rămâne", "Dune", typed("tl_n"))
    }

    @Test fun panelProposalsShown() {
        panel("""{"try_lists":[{"name":"Filme bune","items":["dune","Arrival","Blade Runner"]},{"name":"Gol","items":["Solaris"]},5]}"""); saved(more = LISTS)
        assertTrue(shown("Propuneri pentru liste")); assertTrue(shown("Filme bune")); for (t in listOf("+ dune", "Gol", "+ Solaris")) assertFalse(t, shown(t))
        assertEquals(listOf("Adaugă Arrival"), rule.onNodeWithTag("tl_offer_0_0").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]); click("tl_carte"); twice("tl_offer_0_0"); island("Adăugat la cărți"); assertEquals("în lista deschisă, o singură dată", listOf("Arrival"), list("tl").filter { it.s("k") == "carte" }.map { it.s("n") }); assertFalse(shown("+ Arrival")); assertTrue(shown("+ Blade Runner"))
    }
    @Test fun noProposalsWithoutThePanel() { saved(more = LISTS); assertFalse(shown("Propuneri pentru liste")) }

    @Test fun challengeOnOffAndDone() {
        ideas(TWO); inOrder("we_card", "ch_card"); assertTrue(shown("Provocare: ceva nou în fiecare lună")); assertFalse(has("ch_do"))
        click("ch_on"); island("Provocarea e pornită"); assertTrue(shown("Provocarea lunii · ")); assertTrue(shown("încă nu")); assertTrue(shown("Ceva nou luna asta: un loc, o activitate, o rețetă.")); assertFalse(shown("Serie"))
        click("ch_do"); assertTrue(shown("Ce ai făcut nou?")); assertFalse(has("ch_clear")); click("ch_save"); assertTrue(shown("Scrie pe scurt ce ai făcut")); assertNull(did())
        click("ch_idea_1"); assertEquals("Drumeție de o zi", typed("ch_t")); type("ch_t", "  Olărit "); assertFalse(shown("Scrie pe scurt ce ai făcut")); twice("ch_save"); assertFalse(has("ch_t")); assertEquals("Olărit", did())
        assertTrue(shown("Ai făcut: Olărit.")); assertTrue(shown("Serie: 1 lună la rând.")); assertTrue(shown("făcută")); rule.onNodeWithTag("ch_do").assertTextEquals("Schimbă")
        click("ch_do"); assertEquals("Olărit", typed("ch_t")); click("ch_clear"); assertNull(did()); assertTrue(shown("încă nu"))
        click("ch_do"); type("ch_t", "Schi"); click("ch_cancel"); assertNull(did()); click("ch_do"); assertEquals("altă deschidere pornește curat", "", typed("ch_t")); type("ch_t", "Schi"); done("ch_t"); assertEquals("Schi", did())
        click("ch_off"); island("Provocarea e oprită. Ce ai bifat rămâne."); assertEquals("Schi", did()); assertTrue(has("ch_on"))
    }
    @Test fun challengeStreakAndPanelText() {
        panel("""{"challenge":{"month":"$month","title":"Patinoar","text":"Mergi o dată la patinoar.","steps":["Alege unul","Ia mănuși"]}}"""); ideas(""","ch":{"on":false,"m":{"${month.minusMonths(1)}":{"t":"Schi","d":""}}}""")
        assertTrue(shown("Luna asta: Patinoar. O ieșire")); assertFalse(shown("Ia mănuși")); click("ch_on"); assertTrue(shown("Patinoar. Mergi o dată la patinoar. Serie: 1 lună la rând.")); assertTrue(shown("Ia mănuși"))
        click("ch_do"); type("ch_t", "Patinoar"); click("ch_save"); island("Bravo! 2 luni la rând."); assertTrue(shown("Ai făcut: Patinoar. Serie: 2 luni la rând."))
    }

    // Bifa din listă mută rândul jos, iar alt rând ajunge sub deget.
    @Test fun doubleTapSavesOnce() {
        saved(more = ""","tl":[{"id":"a1","k":"film","n":"Dune","dn":false},{"id":"a2","k":"film","n":"Solaris","dn":false}],"ch":{"on":true,"m":{}}""")
        type("tl_n", "Arrival"); twice("tl_add"); assertEquals(listOf("Arrival", "Dune", "Solaris"), names())
        twice("tl_a1"); assertEquals("true", list("tl")[1].s("dn")); island("Bifat și pentru provocarea lunii"); assertEquals("Dune", did())
        rule.onNodeWithTag("tl_a2").performScrollTo().performClick(); settle(); assertEquals("a doua atingere nu bifează vecinul", "false", list("tl")[2].s("dn"))
        click("tl_a2"); assertEquals("luna rămâne a primului", "Dune", did()); twice("tl_x_a1"); assertEquals(listOf("Arrival", "Solaris"), names())
        rule.onNodeWithTag("tl_x_a2").performScrollTo().performClick(); settle(); assertEquals(2, names().size)
    }

    // Rânduri diferite, atinse repede una după alta: nu e o atingere dublă.
    @Test fun quickTicksOnDifferentRowsAllCount() {
        panel("""{"try_lists":[{"name":"Cărți","items":["Unu","Doi","Trei"]}]}"""); saved(more = ""","tl":[{"id":"a1","k":"film","n":"Dune","dn":false},{"id":"a2","k":"film","n":"Solaris","dn":false},{"id":"a3","k":"film","n":"Alien","dn":false}]""")
        var ms = 10_000_000L; val base = Instant.now(); AppCore.elapsed = { ms }; AppCore.clock = { base.plusMillis(ms) }
        fun tap(tag: String, after: Long) { ms += after; rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
        tap("tl_a1", 1000); tap("tl_a2", 400); assertEquals(listOf("true", "true", "false"), list("tl").map { it.s("dn") }); tap("tl_a3", 200); assertEquals("atingere dublă, alt rând sub deget", "false", list("tl")[2].s("dn"))
        tap("tl_a2", 300); assertEquals("același rând, prea repede", "true", list("tl")[1].s("dn")); tap("tl_offer_0_0", 1000); tap("tl_offer_0_0", 400); assertEquals(listOf("Doi", "Unu"), names().take(2))
    }

    @Test fun clockSetBackDoesNotBlockTaps() { saved(more = LISTS); click("tl_a1"); AppCore.clock = { Instant.now().minusSeconds(3600) }; click("tl_a1"); assertEquals("false", list("tl")[0].s("dn")) }

    @Test fun challengeDoubleTapOnOnAndOff() { ideas(); twice("ch_on"); assertEquals("true", state()["ch"]!!.jsonObject.s("on")); twice("ch_off"); assertEquals("false", state()["ch"]!!.jsonObject.s("on")) }

    // Două idei cu același titlu, dintr-o stare veche: pleacă și revine chiar cea atinsă.
    @Test fun deleteTakesTheTappedCard() {
        saved(more = ""","saved":[{"t":"Picnic","d":"unu"},{"t":"Picnic","d":"doi"}]"""); val was = state()["saved"]; click("idea_save_1"); assertEquals(listOf("unu"), list("saved").map { it.s("d") }); undo(); assertEquals(was, state()["saved"])
    }

    @Test @Config(qualifiers = "ro-w360dp-h700dp") fun ideasComeIntoView() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true); ideas() // ca pe telefon: altfel Android dă focusul înapoi primului câmp care îl poate primi
        for (t in listOf("ideas_go", "refine_cheap", "ideas_any", "we_ideas")) {
            pass(1); type("free_det", "ceva"); rule.onNodeWithTag("free_det").assertIsFocused()
            rule.onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.OnClick); settle(); rule.mainClock.advanceTimeBy(200); settle()
            val at = y("ideas_title"); assertTrue("$t: $at", at in 0f..rule.onNodeWithTag("page").fetchSemanticsNode().size.height / 2f); rule.onNodeWithTag("free_det").assertIsNotFocused()
        }
    }

    @Test @Config(qualifiers = "ro-w360dp-h700dp") fun savedOpensAtTheTop() {
        ideas(TWO + LISTS); rule.onNodeWithTag("ch_on").performScrollTo(); tab("free"); rule.onNodeWithTag("nav_s_saved").performClick(); settle(); val at = y("tab_title"); assertTrue("$at", at >= 0f)
    }

    @Test fun searchFindsSavedAndLists() {
        saved(ONE_DUNE, TWO + LISTS); click("sr_open"); type("sr_q", "du"); assertTrue(has("sr_p1")); assertTrue(has("sr_tl_a1")); assertTrue(shown("Filme")); assertFalse(has("sr_idea_0")); inOrder("sr_p1", "sr_tl_a1")
        type("sr_q", "DRUMETIE"); rule.onNodeWithTag("sr_idea_0").assertTextContains("Drumeție de o zi"); assertFalse(shown("Nimic găsit")); type("sr_q", "solaris"); rule.onNodeWithTag("sr_tl_a2").assertTextContains("Filme · încercat")
        type("sr_q", "colt"); click("sr_tl_a3"); assertFalse(has("sr_q")); rule.onNodeWithTag("tl_rest").assertIsSelected()
        tab("agenda"); click("tb_search"); type("sr_q", "traseu"); click("sr_idea_0"); rule.onNodeWithTag("tab_free").assertIsSelected(); rule.onNodeWithTag("free_seg_saved").assertIsSelected(); assertTrue(has("idea_0"))
        click("sr_open"); type("sr_q", "zzz"); assertTrue(shown("Nimic găsit pentru „zzz”.")); type("sr_q", "du"); click("sr_p1"); rule.onNodeWithTag("tab_agenda").assertIsSelected(); assertTrue(has("card_p1"))
    }
    private val ONE_DUNE = """{"id":"p1","g":"per","t":"prog","n":"Dune la film","d":"2099-03-20"}"""

    @Test fun yearCountsLeisure() {
        saved(more = LISTS + ""","ch":{"on":true,"m":{}}"""); fun year(new: String, lists: String, ideas: String) {
            tab("more"); click("year_open"); for ((t, n) in listOf("yr_new" to new, "yr_lists" to lists, "yr_ideas" to ideas)) rule.onNodeWithTag(t).assertTextContains(n); click("yr_close"); tab("free")
        }
        year("0", "1", "0"); click("tl_a1"); click("free_seg_ideas"); click("ideas_go"); click("idea_save_0"); year("1", "2", "1")
    }

    @Test fun typedTextAndSheetsSurvive() {
        saved(more = TWO + LISTS + ""","ch":{"on":true,"m":{}}""", pin = true); click("tl_carte"); type("tl_n", SECRET)
        fun same(after: String) { assertEquals(after, SECRET, typed("tl_n")); rule.onNodeWithTag("tl_carte").assertIsSelected() }
        rotate(); same("rotire"); tab("agenda"); tab("free"); same("altă filă"); leaveAndReturn(); unlock(); same("blocare"); click("free_seg_ideas")
        click("ch_do"); type("ch_t", SECRET); rotate(); assertEquals(SECRET, typed("ch_t")); leaveAndReturn(); assertTrue(has("lock")); assertFalse(has("ch_t")); assertFalse(shown(SECRET)); unlock(); assertEquals(SECRET, typed("ch_t"))
        share("Factura Digi, total 50 lei, scadentă 20.12.2099"); assertEquals("textul partajat așteaptă", SECRET, typed("ch_t")); assertFalse(has("inbox_text")); assertTrue(has("sheet_note"))
        val b = Bundle(); scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, b) }; assertFalse("nu ajunge în starea salvată", SECRET in "$b"); assertTrue(filesWith(SECRET).isEmpty())
        leaveAndReturn(); unlock(); click("ch_cancel"); assertTrue(has("inbox_text")); assertEquals(emptyList<String>(), ShadowLog.getLogs().filter { l -> listOf(SECRET, "Puzzle", "Dune").any { it in "${l.msg} ${l.throwable}" } }.map { it.tag })
    }

    @Test fun hiddenWhileLocked() {
        saved(more = TWO + LISTS, pin = true); leaveAndReturn(); assertTrue(has("lock")); for (t in listOf("idea_0", "tl_a1", "tl_n", "sr_open")) assertFalse(t, has(t)); assertFalse(shown("Dune")); unlock(); assertTrue(has("tl_a1"))
        click("free_seg_ideas"); click("hol_open"); assertTrue(has("hol_close")); leaveAndReturn(); assertFalse(has("hol_close")); unlock(); assertTrue(has("hol_close")); click("hol_close"); assertFalse(has("hol_close"))
    }

    @Test fun brokenStateOpens() {
        saved(more = ""","saved":{"a":5,"b":{"t":"Bună"}},"tl":[null,5,{"id":"b","k":"film"},{"n":"fără id"},{"id":"c","k":"film","n":"Dune"}],"ch":{"on":true,"m":{"ciudat":7,"$month":{"t":{}}}}"""); assertTrue(shown("1 idee.")); assertTrue(has("tl_c"))
        type("tl_n", "Arrival"); click("tl_add"); assertEquals(6, state()["tl"]!!.jsonArray.size); click("free_seg_ideas"); assertTrue(has("ch_card")); click("ch_do"); type("ch_t", "Schi"); click("ch_save"); assertEquals("Schi", did()); assertTrue("ciudat" in "${state()["ch"]}")
    }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTexts() {
        fun clean() { for (c in "ăâîșț") assertFalse("$c", shown("$c")) }
        saved(more = ""","saved":[{"t":"Drumeție de o zi","d":"Un traseu ușor și sandvișuri de acasă.","c":"gratis","m":"","ts":4}],"tl":[{"id":"a1","k":"film","n":"Dune","dn":false}]""")
        for (t in listOf("Your collection", "Saved ideas", "1 idea. Saving is free.", "Day hike", "Delete", "Lists to try", "Films 1", "Books", "Add to films")) assertTrue(t, shown(t)); clean()
        click("sr_open"); type("sr_q", "hike"); assertTrue("se găsește după textul de pe ecran", has("sr_idea_0")); clean(); click("sr_idea_0")
        click("free_seg_ideas"); clean(); click("ch_on"); island("Challenge started")
        for (t in listOf("This month's challenge · ", "not yet", "Something new this month: a place, an activity, a recipe.", "I did it", "Stop the challenge")) assertTrue(t, shown(t)); clean()
        click("ch_do"); for (t in listOf("What new thing did you do?", "In short", "For example: I went to a pottery workshop", "Or choose from saved ideas", "Tick the month", "Cancel")) assertTrue(t, shown(t)); clean(); click("ch_idea_0"); assertEquals("Day hike", typed("ch_t")); click("ch_save"); assertTrue(shown("You did: Day hike. Streak: 1 month in a row."))
        click("hol_open"); assertTrue(shown("Days off and long weekends")); clean(); click("hol_close"); click("we_ideas"); clean()
    }

    // ---- ecranele mici ----

    private fun fits(where: SemanticsMatcher) {
        val all = rule.onAllNodes(where and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true); val l = all.fetchSemanticsNodes(); assertTrue(l.size > 5)
        for (n in l.indices) whole(l[n].config[SemanticsProperties.Text].joinToString { it.text }, all[n])
        for (n in rule.onAllNodes(hasClickAction() and where).fetchSemanticsNodes()) assertTrue("${n.config.getOrNull(SemanticsProperties.TestTag)}: ${n.size}", n.size.height >= 48 && n.size.width >= 48)
    }
    private fun everythingFits() {
        panel("""{"try_lists":[{"name":"Filme","items":["Arrival","Un film cu un titlu mai lung decât rândul"]}],"challenge":{"month":"$month","title":"Patinoar","text":"Mergi o dată.","steps":["Alege unul"]}}""")
        val page = hasAnyAncestor(hasTestTag("page")); val sheet = !hasAnyAncestor(hasAnyDescendant(hasTestTag("page"))) // altă fereastră
        saved(more = TWO + LISTS + ""","bud":{"fun":300}"""); fits(page); click("free_seg_ideas"); fits(page); click("ch_on"); fits(page); click("ch_do"); fits(sheet); click("ch_cancel"); click("hol_open"); fits(sheet)
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun fitsOnACommonPhone() = everythingFits()
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h2400dp") fun fitsOnASmallPhone() = everythingFits()
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h4800dp") fun fitsWithHugeText() { RuntimeEnvironment.setFontScale(2f); everythingFits() }
}

/** Cu cont: ce se salvează, se pune în liste și se bifează ajunge în cont, o singură dată. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class SavedAccountTest : FcmHarness() {
    @get:Rule val rule = createEmptyComposeRule()

    @Test fun savedSyncsWithAccount() {
        fcm = "false"; imported(state(nt = """"push":false""", more = ""","cars":[],"ch":{"on":true,"m":{}}""" + TWO))
        fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
        fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)).use {
            until("ecranul") { rule.onAllNodesWithTag("tab_free").fetchSemanticsNodes(false).isNotEmpty() }
            rule.onNodeWithTag("tab_free").performClick(); settle(); tap("free_seg_saved"); tap("idea_save_0"); rule.onNodeWithTag("tl_n").performScrollTo().performTextReplacement("Dune"); settle(); tap("tl_add")
            fun tl() = (cloud["tl"] as? JsonArray).orEmpty().map { it.jsonObject }
            until("ideea ștearsă și lista ajung în cont") { later(300); (cloud["saved"] as? JsonArray)?.size == 1 && tl().size == 1 }
            // alt telefon pune ceva între timp, apoi „Anulează”: revin amândouă
            cloud = JsonObject(cloud + ("tl" to JsonArray(tl() + JsonObject(mapOf("id" to JsonPrimitive("alt"), "k" to JsonPrimitive("loc"), "n" to JsonPrimitive("Bran"), "dn" to JsonPrimitive(false)))))); rev++
            tap("idea_save_0"); until("unirea cu celălalt telefon") { later(300); (cloud["saved"] as? JsonArray).orEmpty().isEmpty() && tl().size == 2 }
            rule.onNodeWithText("Anulează").performClick(); settle(); until("ideea revine în cont") { later(300); (cloud["saved"] as? JsonArray)?.size == 1 && tl().size == 2 }
            tap("tl_" + tl().first { "Dune" in "$it" }["id"]!!.toString().trim('"')); until("bifa și luna ajung în cont") { later(300); "\"dn\":true" in "${tl()}" && "Dune" in "${cloud["ch"]}" }
        }
    }
}
