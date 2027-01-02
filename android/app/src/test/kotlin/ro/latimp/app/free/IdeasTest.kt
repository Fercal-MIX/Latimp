package ro.latimp.app.free

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import org.junit.Rule
import ro.latimp.app.MainActivity
import ro.latimp.app.remind.FcmHarness
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.first.FirstHarness

private const val SECRET = "Salacuvantrar"

/** Ecranul „Idei” din Timp liber, în aplicația întreagă (q4a1, q8d, q8k, q8l, q9v). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class IdeasTest : FirstHarness() {
    /** Copia din panou, pusă pe disc înainte de pornire. */
    private fun panel(content: String) = File(ctx.filesDir.apply { mkdirs() }, "config.json").writeText("""{"content":$content}""")
    private fun many(cat: String = "acasă", n: Int = 12) = """{"fallback_ideas":[${(1..n).joinToString { "\"$cat | Ideea $it | Textul ideii $it | gratis\"" }}]}"""
    private fun tab(t: String) { rule.onNodeWithTag("tab_$t").performClick(); settle() }
    private fun free() = tab("free")
    private fun ask() = click("ideas_go")
    private fun node(tag: String): SemanticsNode = rule.onNodeWithTag(tag).fetchSemanticsNode()
    private fun idea(i: Int): SemanticsNode? = rule.onAllNodesWithTag("idea_$i").fetchSemanticsNodes(false).singleOrNull()
    private fun texts(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    private fun ideas() = generateSequence(0) { it + 1 }.map(::idea).takeWhile { it != null }.map { texts(it!!).first() }.toList()
    private fun on(tag: String) = rule.onNodeWithTag(tag).assertIsSelected()
    private fun off(tag: String) = rule.onNodeWithTag(tag).assertIsNotSelected()
    private fun budget(t: String) { click("free_bud"); rule.onNodeWithText(t).performClick(); settle() }
    private fun keptIdeas() = (state()["saved"] as? JsonArray).orEmpty().map { it.jsonObject }
    private fun web(): List<String> = generateSequence { shadowOf(ctx).nextStartedActivity }.filter { it.action == Intent.ACTION_VIEW }.map { it.dataString!! }.toList()
    private fun inOrder(vararg tags: String) { val y = tags.map { it to node(it).positionInRoot.y }; assertEquals(y.sortedBy { it.second }, y) }

    @Test fun tabShowsIdeasInOrder() {
        start(); free()
        rule.onNodeWithTag("tab_title").assertTextEquals("Timp liber"); on("free_seg_ideas"); off("free_seg_saved")
        inOrder("tab_title", "free_seg_ideas", "free_hero", "sug_0", "cat_home", "sit_h1", "adjust", "free_det", "ideas_go")
        assertTrue(shown("Idei pentru")); assertTrue(shown("Alege situația și primești idei concrete.")); assertTrue(shown("Idei nelimitate în perioada de lansare."))
        on("cat_home"); on("sit_h1"); off("cat_out")
        assertFalse("sugestia nu e o alegere", SemanticsProperties.Selected in node("sug_0").config)
        ask(); inOrder("free_det", "ideas_title", "idea_0", "refine_cheap", "ideas_note")
        // ce nu merge încă nu se vede
        for (t in listOf("Cadouri", "Lângă mine", "Vremea automată", "scântei", "✦", "Raportează", "Mai multe ca asta", "Plan pe ore")) assertFalse(t, shown(t))
    }

    @Test fun chipsFillTheRequest() {
        start(); free(); assertFalse(has("flt_wx_1"))
        rule.onNodeWithText("Plouă, 2 copii de 4 și 7 ani").performScrollTo().performClick(); settle()
        on("cat_home"); on("sit_h2"); assertEquals("2 copii de 4 și 7 ani", typed("free_det")); assertTrue(shown("Idei și planuri")); rule.onNodeWithTag("adjust").assertTextEquals("Ajustează · 1")
        on("flt_wx_1"); click("flt_wx_1"); off("flt_wx_1"); rule.onNodeWithTag("adjust").assertTextEquals("Ajustează")
        click("flt_who_2"); click("flt_who_1"); off("flt_who_2"); on("flt_who_1"); click("flt_en_0"); rule.onNodeWithTag("adjust").assertTextEquals("Ajustează · 2")
        budget("Sub 50 lei"); rule.onNodeWithTag("free_bud").assertTextContains("Sub 50 lei"); rule.onNodeWithTag("adjust").assertTextEquals("Ajustează · 2") // bugetul nu se numără, ca pe site
        click("cat_out"); on("sit_o1"); off("cat_home"); on("flt_who_1"); assertEquals("2 copii de 4 și 7 ani", typed("free_det"))
        click("adjust"); assertFalse(has("flt_who_1")); click("adjust"); on("flt_who_1")
        type("free_det", "x".repeat(300)); assertEquals(200, typed("free_det")!!.length)
        click("cat_say"); assertFalse(has("adjust")); type("free_det", ""); assertTrue(shown("Despre cine e vorba, ce s-a întâmplat"))
    }

    @Test fun askShowsIdeasAndNote() {
        panel(many()); start(); free(); assertFalse(has("idea_0")); ask()
        val first = ideas(); assertEquals(6, first.size); assertTrue(shown("Idei · Seară în doi")); assertTrue(shown("Idei alese din lista LaTimp. Costurile sunt estimări. Verifică prețurile și programul."))
        val n = first[0].removePrefix("Ideea "); assertEquals(listOf("Ideea $n", "gratis", "Textul ideii $n", "în casă"), texts(idea(0)!!))
        ask(); val second = ideas(); assertEquals(6, second.size); assertEquals("a doua oară, alte idei", 12, (first + second).toSet().size)
        click("sit_h3"); assertTrue("titlul e al întrebării la care s-a răspuns", shown("Idei · Seară în doi")); ask(); assertTrue(shown("Idei · Seară de jocuri"))
    }

    @Test fun whatWasShownDoesNotComeBack() {
        panel(many(n = 24)); start(); free(); ask(); val seen = ideas().toMutableList()
        type("free_det", "altceva"); ask(); seen += ideas(); click("refine_short"); seen += ideas(); click("cat_out"); click("cat_home"); ask(); seen += ideas()
        assertEquals("nicio idee refuzată nu revine", 24, seen.toSet().size)
    }
    @Test fun doubleTapAsksOnce() {
        panel(many()); start(); free(); ask(); val first = ideas()
        rule.onNodeWithTag("ideas_go").performScrollTo().performClick(); settle(); assertEquals("primul set nu trece nevăzut", first, ideas()); ask(); assertTrue(ideas().none { it in first })
    }

    @Test fun wordingsHaveOnlySave() {
        start(); free(); click("cat_say"); ask()
        assertTrue(shown("Formulări · Cum refuz")); assertEquals(listOf("Scurt și cald", "Cu o alternativă", "Sincer, cu răbdare"), ideas())
        for (tag in listOf("idea_agenda_0", "idea_map_0", "refine_cheap")) assertFalse(tag, has(tag)); assertTrue(has("idea_save_0")); assertFalse(shown("Costurile sunt estimări"))
    }

    @Test fun surpriseNeverPicksWords() {
        start(); free(); click("adjust"); click("flt_who_0"); budget("Gratis"); type("free_det", SECRET); click("cat_say")
        val seen = mutableSetOf<String>()
        repeat(40) {
            click("ideas_any"); off("cat_say"); assertTrue(shown("Idei · ")); assertEquals("", typed("free_det"))
            seen += listOf("home", "out", "soc", "me").single { node("cat_$it").config[SemanticsProperties.Selected] }
        }
        assertEquals(4, seen.size); off("flt_who_0"); rule.onNodeWithTag("free_bud").assertTextContains("Gratis")
    }

    @Test fun refineChangesRequest() {
        start(); free(); click("cat_soc"); ask(); assertFalse(has("free_bud"))
        click("refine_cheap"); rule.onNodeWithTag("free_bud").assertTextContains("Sub 150 lei"); click("refine_cheap"); rule.onNodeWithTag("free_bud").assertTextContains("Sub 50 lei")
        click("refine_short"); on("flt_time_2"); click("refine_short"); on("flt_time_1")
        click("refine_in"); on("cat_home"); on("flt_wx_1"); assertTrue(shown("Idei · Seară în doi"))
        click("cat_out"); click("flt_wx_0"); ask(); click("refine_rain"); on("cat_home"); on("flt_wx_1"); off("flt_wx_0"); assertEquals(3, ideas().size)
    }

    @Test fun saveAndUnsave() {
        start(); free(); ask(); val (a, b) = ideas()
        click("idea_save_0"); island("Salvată"); val x = keptIdeas().single(); assertEquals(setOf("t", "d", "c", "m", "ts"), x.keys); assertEquals(a, x.s("t"))
        rule.onNodeWithTag("idea_save_0").assertTextEquals("Salvată"); rule.onNodeWithTag("free_seg_saved").assertTextEquals("Salvate 1")
        twice("idea_save_1"); assertEquals("a doua atingere nu o scoate", listOf(b, a), keptIdeas().map { it.s("t") })
        click("free_seg_saved"); assertEquals(listOf(b, a), ideas()); assertFalse(has("ideas_go")); assertFalse("fără loc în carusel", SemanticsProperties.StateDescription in idea(0)!!.config)
        click("idea_save_0"); assertTrue(shown("Idee ștearsă")); assertEquals(listOf(a), ideas()); click("idea_save_0"); assertTrue(shown("Nu ai salvat nimic încă.")); rule.onNodeWithTag("free_seg_saved").assertTextEquals("Salvate")
        click("free_seg_ideas"); assertEquals("rezultatele au rămas", 3, ideas().size); rule.onNodeWithTag("idea_save_0").assertTextEquals("Salvează")
    }

    // Cardul de dedesubt urcă sub deget: a doua atingere repede nu îl scoate și pe el.
    @Test fun doubleTapRemovesOneSaved() {
        start(more = ""","saved":[{"t":"Unu","d":""},{"t":"Doi","d":""}]"""); free(); click("free_seg_saved"); pass(1)
        repeat(2) { rule.onNodeWithTag("idea_save_0").performScrollTo().performClick(); settle() }
        assertEquals(listOf("Doi"), ideas()); click("idea_save_0"); assertEquals(0, keptIdeas().size)
    }

    @Test fun fullListSaysSo() {
        start(more = ""","saved":[${(1..60).joinToString { """{"t":"Veche $it","d":"","ts":1}""" }}]"""); free(); ask()
        click("idea_save_0"); island("Ai 60 de idei salvate. Șterge câteva.")
        scenario.onActivity { val page = (it.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0); assertNotEquals("un refuz nu vibrează ca o reușită", HapticFeedbackConstants.CONFIRM, shadowOf(page).lastHapticFeedbackPerformed()) }
        assertEquals(60, keptIdeas().size); rule.onNodeWithTag("idea_save_0").assertTextEquals("Salvează")
    }

    @Test fun toAgendaOpensFilledForm() {
        start(); free(); ask(); val t = ideas()[0]; click("idea_agenda_0")
        assertTrue(shown("Termen nou")); assertEquals(t, typed("f_n")); rule.onNodeWithTag("f_d").assertTextContains("${today.plusDays(7)}"); assertEquals("doar formularul, nimic salvat", 0, items().size)
        rule.onNode(hasText("Salvează") and hasClickAction() and SemanticsMatcher.keyNotDefined(SemanticsProperties.TestTag)).performScrollTo().performClick(); settle()
        assertEquals(listOf("per", "ev", t, "${today.plusDays(7)}"), listOf("g", "t", "n", "d").map { items().single().s(it) }); island("Adăugat în agendă"); assertEquals(3, ideas().size)
    }

    @Test fun mapOpensOnlyHttps() {
        panel("""{"rules":{"events":[["Rău","javascript:alert(1)"],["Vechi","http://exemplu.ro"],["Bun","https://exemplu.ro/e"]]}}""")
        start(more = ""","saved":[{"t":"Ceva","d":"","m":"javascript:alert(1)&x=1 lac"}]"""); free(); click("cat_out"); ask(); web()
        val i = ideas().indexOf("Misiunea „frunze de 5 culori”"); click("idea_map_$i"); assertEquals(listOf("https://www.google.com/maps/search/?api=1&query=parc"), web())
        for (t in listOf("Rău", "Vechi")) assertFalse(t, shown(t)); click("event_0"); assertEquals(listOf("https://exemplu.ro/e"), web())
        click("free_seg_saved"); click("idea_map_0"); val u = web().single(); assertTrue(u, u.startsWith("https://www.google.com/maps/search/?api=1&query=javascript%3A") && "&x" !in u && " " !in u)
    }

    @Test fun eventsOnlyInTwoCategories() {
        start(); free()
        for (k in listOf("home", "out", "soc", "me", "say")) { click("cat_$k"); assertEquals(k, k == "out" || k == "soc", has("event_0")) }
        click("cat_out"); ask(); inOrder("ideas_note", "event_0"); assertTrue(shown("Evenimente reale")); for (t in listOf("Zile și Nopți", "iabilet", "Fever București")) assertTrue(t, shown(t))
    }

    @Test fun stateSurvivesRotationLockAndTabs() {
        panel(many()); start(pin = true); free(); click("adjust"); click("flt_time_1"); budget("Sub 50 lei"); type("free_det", SECRET); ask(); val was = ideas(); assertEquals(6, was.size)
        fun same(after: String) { assertEquals(after, was, ideas()); assertEquals(after, SECRET, typed("free_det")); on("flt_time_1"); rule.onNodeWithTag("free_bud").assertTextContains("Sub 50 lei"); assertTrue(after, shown("Idei · Seară în doi")) }
        rotate(); same("rotire"); tab("agenda"); free(); same("altă filă"); leaveAndReturn(); unlock(); same("blocare")
        click("free_seg_saved"); rotate(); on("free_seg_saved"); tab("more"); free(); on("free_seg_saved"); click("free_seg_ideas"); same("segmente")
        ask(); assertTrue("ce s-a arătat se ține minte", ideas().none { it in was })
        val b = Bundle(); scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, b) }; assertTrue("starea salvată trebuia să se poată citi: $b", "FREE" in b.toString()); assertFalse("nu ajunge în starea salvată", SECRET in b.toString()); assertTrue(filesWith(SECRET).isEmpty())
    }

    // Android oprește aplicația: revine din starea salvată, pe aceeași filă, dar cu ecranul curat; ce s-a scris nu a ajuns nicăieri.
    @Test fun restartedAppOpensCleanIdeas() {
        panel(many()); start(); free(); click("cat_out"); click("adjust"); click("flt_who_2"); type("free_det", SECRET); ask(); assertTrue(has("idea_0"))
        scenario.onActivity { it.viewModelStore.clear() }; scenario.recreate(); until("ecranul") { has("free_det") }
        assertFalse(has("idea_0")); assertEquals("", typed("free_det")); on("cat_home"); rule.onNodeWithTag("adjust").assertTextEquals("Ajustează"); assertFalse(has("flt_who_2")); assertTrue(filesWith(SECRET).isEmpty())
        ask(); assertEquals(6, ideas().size)
    }

    @Test fun worksWithoutPanelCopy() {
        start(); free()
        for (k in listOf("home", "out", "soc", "me", "say")) { click("cat_$k"); ask(); assertEquals(k, 3, ideas().size); ask(); assertEquals(k, 3, ideas().size) }
    }
    @Test fun worksWithABrokenPanelCopy() {
        panel("""{"fallback_ideas":{"a":1},"rules":{"events":"x"}}"""); start(more = ""","saved":{"a":5,"b":{"t":"Bună"}}"""); free(); click("cat_out"); ask()
        assertEquals(3, ideas().size); rule.onNodeWithTag("free_seg_saved").assertTextEquals("Salvate 1")
    }

    @Test fun nothingLeavesThePhone() {
        val server = FakeServer()
        try {
            AppCore.supaUrl = server.url; panel(many()); start(); until("setările citite") { server.requests.isNotEmpty() }; Thread.sleep(300); settle(); val n = server.requests.size
            free(); click("adjust"); click("flt_who_2"); type("free_det", SECRET); ask(); click("refine_rain"); click("idea_save_0"); click("ideas_any"); Thread.sleep(300); settle()
            assertEquals("${server.requests.drop(n).map { it.path }}", n, server.requests.size); assertNull(web().firstOrNull())
            assertEquals(emptyList<String>(), ShadowLog.getLogs().filter { SECRET in "${it.msg} ${it.throwable}" || "Ideea " in "${it.msg}" }.map { it.tag })
        } finally { server.close() }
    }

    @Test fun hiddenWhileLocked() {
        start(pin = true); free(); type("free_det", SECRET); ask(); val t = ideas()[0]; assertTrue(shown(t))
        leaveAndReturn(); assertTrue(has("lock")); for (tag in listOf("idea_0", "free_det", "cat_home", "free_seg_ideas")) assertFalse(tag, has(tag)); assertFalse(shown(t)); assertFalse(shown(SECRET))
        unlock(); assertEquals(t, ideas()[0])
        tab("free"); assertTrue(has("nav_menu")); leaveAndReturn(); unlock(); assertFalse("meniul se închide la blocare", has("nav_menu"))
    }

    @Test fun carouselSaysPosition() {
        panel(many()); start(); free(); ask()
        for (i in 0..5) assertEquals("${i + 1} din 6", idea(i)!!.config[SemanticsProperties.StateDescription])
        assertEquals("toate cartonașele au aceeași înălțime", 1, (0..5).map { node("poster_$it").size.height }.toSet().size)
        // butoanele spun despre ce idee e vorba
        assertEquals(listOf("Salvează: ${ideas()[1]}"), node("idea_save_1").config[SemanticsProperties.ContentDescription])
    }
    /** Cartonașul cel mai aproape de mijlocul ecranului și cât îi lipsește până acolo. */
    private fun front(): Pair<Int, Float> = ideas().indices.map { i -> i to node("poster_$i").let { it.positionInRoot.x + it.size.width / 2f - node("page").size.width / 2f } }.minBy { abs(it.second) }
    private fun centred(i: Int, after: String) { val (k, off) = front(); assertEquals(after, i, k); assertTrue("$after: $off", abs(off) <= 2f) }
    @Test fun carouselKeepsItsCard() {
        panel(many()); start(); free(); ask(); assertEquals(0, front().first)
        rule.onNodeWithTag("poster_4").performScrollTo(); settle(); assertEquals(4, front().first)
        rotate(); centred(4, "rotire"); tab("agenda"); free(); centred(4, "altă filă"); RuntimeEnvironment.setQualifiers("ro-w700dp-h2400dp"); rotate(); centred(4, "alt ecran")
        ask(); assertEquals("alte idei, de la început", 0, front().first)
        rule.onNodeWithTag("poster_0").performTouchInput { swipeLeft() }; settle(); front().first.let { assertTrue("$it", it > 0); centred(it, "glisare") }
    }
    // Întoarcerea în filă nu arată o clipă primul cartonaș.
    @Test fun carouselOpensAtItsCard() {
        panel(many()); start(); free(); ask(); rule.onNodeWithTag("poster_4").performScrollTo(); settle(); tab("agenda")
        rule.mainClock.autoAdvance = false; rule.onNodeWithTag("tab_free").performClick()
        for (i in 1..20) { if (has("poster_0")) break; rule.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }
        centred(4, "primul desen"); rule.mainClock.autoAdvance = true; settle()
    }
    @Test fun oneIdeaIsAPlainCard() { panel(many(n = 1)); start(); free(); ask(); assertEquals(listOf("Ideea 1"), ideas()); assertFalse(has("poster_0")); assertFalse(SemanticsProperties.StateDescription in idea(0)!!.config) }

    @Test fun tabMenuRows() {
        start(more = ""","saved":[{"t":"Ceva","d":""}]"""); free(); free(); assertTrue(has("nav_menu"))
        rule.onNodeWithTag("nav_menu_filter").assertTextEquals("Idei"); rule.onNodeWithTag("nav_s_ideas").assertTextEquals("Idei"); rule.onNodeWithTag("nav_s_saved").assertTextEquals("Salvate 1"); on("nav_s_ideas"); off("nav_s_saved")
        for (t in listOf("Ce vezi", "Cum arată")) assertFalse(t, shown(t)); assertFalse(has("nav_f_all")); assertTrue(node("nav_s_saved").size.height >= 48)
        rule.onNodeWithTag("nav_s_saved").performClick(); settle(); assertFalse(has("nav_menu")); on("free_seg_saved"); assertEquals(listOf("Ceva"), ideas())
        free(); rule.onNodeWithTag("nav_menu_filter").assertTextEquals("Salvate 1"); scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle(); assertFalse(has("nav_menu")); on("free_seg_saved")
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle(); on("tab_agenda")
        tab("agenda"); assertTrue("meniul Agendei e al ei", has("nav_f_all"))
    }

    // `fsMark("idea")`: pasul din „Primii pași” al site-ului, în aceeași stare; fără ghid nu se scrie nimic.
    @Test fun askTicksTheFirstStep() {
        start(more = ""","fs":{"at":"2026-01-01"}"""); free(); ask(); assertEquals("1", state()["fs"]!!.jsonObject.s("idea"))
    }
    @Test fun askWritesNothingWithoutTheGuide() { start(); free(); val s = state(); ask(); assertTrue(s === state()) }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTexts() {
        start(); free()
        for (t in listOf("Free time", "Ideas and plans", "Ideas for this ", "Pick the situation and get concrete ideas.", "Suggestions for you", "Category", "Situation", "At home", "Evening for two", "Details (optional)", "For example: 2 kids aged 4 and 7, it's raining", "Give me ideas", "Surprise me", "Unlimited ideas during the launch period.")) assertTrue(t, shown(t))
        rule.onNodeWithText("Raining, 2 kids aged 4 and 7").performScrollTo().performClick(); settle(); assertEquals("2 kids aged 4 and 7", typed("free_det"))
        for (t in listOf("Adjust", "Who with", "How long", "Weather", "Energy", "Budget", "Any budget", "An evening")) assertTrue(t, shown(t))
        click("cat_out"); ask(); for (t in listOf("Ideas · A walk", "Day hike", "Add to agenda", "On the map", "Not quite it?", "Cheaper", "Shorter", "Indoors", "Bad weather", "Costs are estimates.", "Real events", "outdoors")) assertTrue(t, shown(t))
        assertEquals("1 of 3", idea(0)!!.config[SemanticsProperties.StateDescription])
        click("idea_save_0"); island("Saved"); assertTrue("în stare rămâne româna", keptIdeas().single().s("t") in listOf("Misiunea „frunze de 5 culori”", "Drumeție de o zi", "Tren spre un oraș apropiat"))
        fun clean() { for (c in "ăâîșț") assertFalse("$c", rule.onAllNodes(hasText("$c", substring = true) and !hasTestTag("event_0")).fetchSemanticsNodes(false).any { "București" !in texts(it).joinToString() }) }
        clean(); type("free_det", ""); rule.onNodeWithTag("tab_title").performScrollTo(); click("cat_say"); ask(); assertTrue(shown("Wordings · How to say no")); assertTrue(shown("Who it's about, what happened")); clean()
        click("idea_save_0"); click("idea_save_1"); click("free_seg_saved"); assertTrue(shown("Saved 3")); clean(); free(); assertTrue(shown("Free time")); clean()
    }

    // ---- ecranele mici ----

    /** Tot ce scrie pe cartonașe e așezat, cu cuvintele întregi; un text fără loc n-are deloc așezare. */
    private fun postersFit() {
        for (i in ideas().indices) rule.onAllNodes(hasAnyAncestor(hasTestTag("poster_$i")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).let { l -> repeat(l.fetchSemanticsNodes().size) { n -> whole(texts(l.fetchSemanticsNodes()[n]).single(), l[n]) } }
        assertEquals(1, ideas().indices.map { node("poster_$it").size.height }.toSet().size)
    }
    private fun everythingFits() {
        for (k in listOf("home", "out", "soc", "me", "say")) {
            click("cat_$k"); ask(); postersFit()
        }
        for (t in listOf("Dă-mi idei", "Surprinde-mă", "Idei", "Salvate")) whole(t, rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("page")), useUnmergedTree = true))
        val page = rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("page"))).fetchSemanticsNodes(); assertTrue(page.size > 20)
        for (n in page) assertTrue("${n.config.getOrNull(SemanticsProperties.TestTag)}: ${n.size}", n.size.height >= 48 && n.size.width >= 48)
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h2400dp") fun longPanelTextKeepsEveryButton() {
        panel("""{"fallback_ideas":[${(1..6).joinToString { """{"t":"Ideea $it ${"cu un titlu lung ".repeat(if (it % 2 == 0) 4 else 0)}","d":"${"o seară cu prietenii ".repeat(it * 2)}","c":"cam 100 sau 150 de lei","m":"parc"}""" }}]}""")
        start(); free(); ask(); assertEquals(6, ideas().size); postersFit(); for (i in 0..5) assertTrue(has("idea_map_$i"))
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun fitsOnACommonPhone() { start(); free(); click("adjust"); everythingFits() }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h2400dp") fun fitsOnASmallPhone() { start(); free(); click("adjust"); everythingFits() }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h4800dp") fun fitsWithHugeText() { RuntimeEnvironment.setFontScale(2f); start(); free(); click("adjust"); everythingFits() }
}

/** Cu cont: starea se trimite, dar nimic din ce s-a cerut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class IdeasAccountTest : FcmHarness() {
    @get:Rule val rule = createEmptyComposeRule()

    @Test fun detailsStayOnThePhoneWithAnAccount() {
        fcm = "false"; imported(state(nt = """"push":false""", more = ""","cars":[],"fs":{"at":"2026-01-01"}"""))
        fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
        fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
        ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java)).use {
            until("ecranul") { rule.onAllNodesWithTag("tab_free").fetchSemanticsNodes(false).isNotEmpty() }
            rule.onNodeWithTag("tab_free").performClick(); settle(); rule.onNodeWithTag("free_det").performScrollTo().performTextReplacement(SECRET); settle(); tap("adjust"); tap("flt_who_2")
            tap("ideas_go"); tap("idea_save_0"); until("ideea salvată ajunge în cont") { later(300); (cloud["saved"] as? JsonArray).orEmpty().size == 1 }
            assertTrue("bifa din „Primii pași”", "\"idea\":1" in "${cloud["fs"]}")
            assertEquals(emptyList<String>(), server.requests.filter { SECRET in it.body || SECRET in it.path || "Cu copiii" in it.body }.map { it.path })
        }
    }
}
