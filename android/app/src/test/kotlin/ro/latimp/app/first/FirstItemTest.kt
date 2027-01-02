package ro.latimp.app.first

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.remind.Notifier
import ro.latimp.core.LtState

/** PIN-ul 7391, ca în `LockTest`. */
private const val PIN = """{"s":"0123456789abcdef0123456789abcdef","h":"841e0b5d6280fe6a607161181617df1bdd00abf8662a10566d694fa436bcb630","b":true,"t":0}"""
internal const val ONE = """{"id":"p1","g":"per","t":"prog","n":"Dentist","d":"2099-03-20"}"""

/** Aplicația întreagă, cu agenda dată. Ziua e cea adevărată; ceasul gărzii de atingere dublă merge doar cu [click]. */
internal abstract class FirstHarness {
    @get:Rule val rule = createEmptyComposeRule()
    protected val ctx get() = RuntimeEnvironment.getApplication()
    protected val core get() = (ctx as LatimpApp).core
    protected val today: LocalDate = LocalDate.now()
    private val began = Instant.now()
    @Volatile private var ticks = 0L
    protected lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun clocks() { AppCore.supaUrl = "http://127.0.0.1:1"; AppCore.elapsed = { ticks * 1000 }; AppCore.clock = { began.plusSeconds(ticks) } }
    @After fun stop() { scenario.close(); AppCore.supaUrl = BuildConfig.SB_URL; AppCore.elapsed = android.os.SystemClock::elapsedRealtime; AppCore.clock = Instant::now }

    protected fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    protected fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) { settle(); if (c()) return; assertTrue("așteptat: $what", System.nanoTime() < end); Thread.sleep(5) }
    }
    protected fun open() { scenario = ActivityScenario.launch(Intent(ctx, MainActivity::class.java)); until("ecranul") { has("lock") || has("tab_agenda") } }
    /** [asked]: întrebarea despre notificări a fost deja pusă; [legacy]: alte chei din aplicația veche. */
    protected fun start(items: String = "", more: String = "", pin: Boolean = false, asked: Boolean = true, legacy: Map<String, String> = emptyMap()) {
        val state = """{"at":1,"onb":true,"nt":{"d":7,"h":"09:00","ask":"${if (asked) "x" else ""}"},"cars":[],"items":[$items]$more}"""
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(mapOf("buzunar.v2" to state) + legacy + if (pin) mapOf("latimp.lock" to PIN) else emptyMap())
        open(); if (pin) unlock()
    }
    protected fun leaveAndReturn() { scenario.moveToState(Lifecycle.State.CREATED); settle(); scenario.moveToState(Lifecycle.State.RESUMED); settle() }
    protected fun unlock() { for (d in "7391") rule.onNodeWithTag("key_$d").performClick(); until("deblocat") { !has("lock") } }
    /** Cu aplicația pornită: singleTask, deci `onNewIntent`. */
    protected fun send(i: Intent) { scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, i) }; settle() }
    protected fun share(t: String) = send(Intent(Intent.ACTION_SEND).setClass(ctx, MainActivity::class.java).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t))
    /** Meniul Agendei: agenda goală nu are bara de unelte. */
    protected fun menu(item: String) { rule.onNodeWithTag("tab_agenda").performClick(); settle(); rule.onNodeWithTag(item).performClick(); settle() }
    /** Întrebarea de după primul termen, cu jumătatea ei de secundă. */
    protected fun asked(): Boolean { rule.mainClock.advanceTimeBy(1000); settle(); return has("prm_later") }
    /** Trec [days] zile pe ceasul aplicației. */
    protected fun pass(days: Long) { ticks += days * 86_400 }
    protected fun rotate() { scenario.recreate(); settle() }
    /** Înapoi, în fereastra foii deschise (calendarul închis e și el în listă). */
    protected fun back() { (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed(); settle() }

    protected fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes(false).isNotEmpty()
    protected fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    protected fun click(tag: String) { ticks++; rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
    /** Două atingeri date în aceeași clipă, înainte ca ecranul să se redeseneze. */
    protected fun twice(tag: String) { ticks++; val tap = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!; rule.runOnUiThread { tap(); tap() }; settle() }
    /** „Gata” de pe tastatură. */
    protected fun done(tag: String) { ticks++; rule.onNodeWithTag(tag).performImeAction(); settle() }
    protected fun type(tag: String, t: String) { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(t); settle() }
    protected fun typed(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
    /** Ziua, aleasă în calendarul din formular. */
    protected fun pick(tag: String, d: LocalDate, lang: String = "ro") {
        click(tag)
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex((d.year - 1900) * 12 + d.monthValue - 1); settle()
        val day = if (lang == "ro") d.format(DateTimeFormatter.ofPattern(", d MMMM yyyy", Locale("ro"))) else d.format(DateTimeFormatter.ofPattern(", MMMM d, yyyy", Locale.US))
        rule.onNode(hasText(day, substring = true) and hasClickAction()).performClick(); rule.onNodeWithText("OK").performClick(); settle()
        rule.onNodeWithTag(tag).assertTextContains("$d")
    }
    protected fun filter(g: String) { click("tb_filters"); rule.onNodeWithTag("nav_f_$g").performClick(); settle() }
    protected fun island(t: String) = until("insula: $t") { rule.onAllNodes(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty() }
    protected fun state(): JsonObject = core.app.state.value
    protected fun items() = state()["items"]!!.jsonArray.map { it.jsonObject }
    protected fun cars() = (state()["cars"] as? JsonArray).orEmpty().map { it.jsonObject }
    protected fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.content
    protected fun clear() { rule.runOnUiThread { core.app.update { JsonObject(it + ("items" to JsonArray(emptyList())) + ("cars" to JsonArray(emptyList()))) } }; settle() }
    protected fun saved(): String { val b = Bundle(); scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, b) }; assertTrue("starea salvată trebuia să se poată citi: $b", "AGENDA" in b.toString()); return b.toString() }
    /** Niciun cuvânt rupt între rânduri; după o cratimă se poate. */
    protected fun whole(t: String, node: SemanticsNodeInteraction) {
        val l = mutableListOf<TextLayoutResult>(); node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(l)
        for (i in 0 until l.single().lineCount - 1) l.single().getLineEnd(i).let { assertTrue("$t, rândul $i: rupt la $it", t[it - 1].isWhitespace() || t[it - 1] == '-' || t.getOrNull(it)?.isWhitespace() != false) }
    }
    protected fun filesWith(t: String) = ctx.dataDir.walkTopDown().filter { it.isFile && t in it.readBytes().decodeToString() }.toList()
}

/** Agenda goală și primul termen, pas cu pas; cardul profilului (`t60.py` din ramura `primul-termen` și q5h). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class FirstItemTest : FirstHarness() {
    private fun next() = click("tut_next")
    private fun step(n: Int) = assertTrue("pasul $n", shown("Pasul $n din 3"))

    @Test fun emptyAgendaOffersSixStarts() {
        start()
        assertTrue(shown("Adaugă primul tău termen")); assertTrue(shown("Alege ceva ce nu vrei să uiți. Te ghidăm în trei pași scurți."))
        for ((k, t) in listOf("rca" to "RCA", "itp" to "ITP", "bill" to "Factură", "sub" to "Abonament", "id" to "Buletin", "birthday" to "Zi de naștere")) rule.onNodeWithTag("start_$k").assertTextEquals(t)
        for (tag in listOf("hero", "tb_list", "empty_card", "prof_card")) assertFalse(tag, has(tag)) // un singur lucru de făcut
        assertFalse(shown("Din poză"))
        click("first_other"); assertTrue(shown("Termen nou")); click2("Renunță")
        click("first_unsure"); assertTrue(shown("Ce ai în viața ta?")); click2("Renunță"); assertTrue(has("first_card"))
        // calendarul rămâne la îndemână din meniul Agendei
        rule.onNodeWithTag("tab_agenda").performClick(); settle(); rule.onNodeWithTag("nav_v_month").performClick(); settle(); assertFalse(has("first_card")); assertTrue(has("tb_month"))
        click("tb_list"); assertTrue(has("first_card"))
    }
    private fun click2(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }

    @Test fun emptySubscriptionsHasItsOwnStart() {
        start(ONE); assertFalse(has("first_card")); filter("sub")
        assertTrue(shown("Adaugă primul tău abonament")); assertFalse(has("hero")); assertFalse(shown("Nimic aici încă")); assertTrue(has("tb_filters")); assertFalse(has("start_rca"))
        click("first_guided"); assertTrue(shown("Ce abonament ai?"))
        type("f_n", "Sala"); next(); assertTrue(shown("Scrie prețul. Dacă nu-l știi exact, pune unul aproximativ.")); assertEquals("Sala", typed("f_n")); rule.onNodeWithTag("f_p").assertIsFocused()
        type("f_p", "150,5"); next(); rule.onNodeWithTag("f_d").assertTextContains("AAAA-LL-ZZ")
        pick("f_d", today.plusDays(10)); next(); assertTrue(shown("După fiecare plată, data trece singură la următoarea.")); next()
        assertEquals(listOf("sub", "Sala", "150.5", "m", "${today.plusDays(10)}"), items().last().let { x -> listOf("g", "n", "p", "c", "d").map { x.s(it) } })
        assertFalse(has("first_card")); assertTrue(has("hero")); rule.mainClock.advanceTimeBy(1000); settle(); assertFalse("nu e primul termen", has("prm_later"))
    }

    @Test fun tutorialSavesThroughItemRules() {
        start(asked = false); click("start_rca"); step(1); assertTrue(shown("Pentru ce mașină e RCA-ul?"))
        type("f_n", "  Logan "); next(); step(2); assertTrue(shown("Data e scrisă pe polița RCA."))
        pick("f_d", today.plusDays(24)); next(); step(3)
        assertTrue(shown("Mai ai 24 de zile. Numărătoarea se face singură.")); assertTrue(shown("Îți putem aminti cu 7 zile înainte.")); assertTrue(shown("Când se apropie, „Rezolvă” îți arată ce acte pregătești și pașii."))
        // cardul adevărat, dar numai de privit: fără butoane pentru degete sau TalkBack, cu numele și data spuse
        rule.onNode(hasText("RCA · Logan") and hasAnyAncestor(hasTestTag("tut_card")), useUnmergedTree = true).assertExists()
        rule.onAllNodesWithText("Rezolvă").fetchSemanticsNodes(false).let { assertEquals(0, it.size) }
        assertTrue(rule.onNodeWithTag("tut_card").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().startsWith("RCA · Logan, "))
        assertEquals(0, items().size); assertEquals(0, cars().size)
        next(); val x = items().single(); val car = cars().single()
        assertEquals(setOf("id", "g", "t", "n", "d", "note", "sh", "rep", "auto", "car", "p", "cr"), x.keys)
        assertEquals(listOf("auto", "rca", "Logan", "${today.plusDays(24)}", "12", car.s("id")), listOf("g", "t", "n", "d", "rep", "car").map { x.s(it) })
        island("Adăugat în agendă"); assertTrue(has("card_" + x.s("id"))); assertFalse(has("first_card"))
        rule.mainClock.advanceTimeBy(1000); settle(); assertTrue(has("prm_later")); assertTrue(shown("Îți trimitem o notificare cu 7 zile înainte de „RCA · Logan”"))
    }

    @Test fun everyStartSavesItsKind() {
        start()
        val soon = today.plusDays(40); val born = today.plusDays(10).withYear(1990); val birthday = generateSequence(born) { it.plusYears(1) }.first { it >= today }
        fun save(k: String, name: String?, d: LocalDate, about: String, before3: () -> Unit = { }) {
            click("start_$k"); if (name != null) type("f_n", name); before3(); next(); pick("f_d", d); next(); assertTrue("$k: $about", shown(about)); next()
        }
        save("itp", "B 12 XYZ", soon, "Când se apropie, „Rezolvă”"); assertEquals(listOf("auto", "itp", "24"), listOf("g", "t", "rep").map { items().single().s(it) }); clear()
        save("bill", null, soon, "Când l-ai rezolvat, apeși „Am plătit” și îți pregătim data următoare.") { rule.onNodeWithText("Curent").assertIsSelected(); rule.onNodeWithText("Gaz").performClick(); settle(); rule.onNodeWithText("Gaz").assertIsSelected() }
        assertEquals(listOf("fac", "gaz", "1", ""), listOf("g", "t", "rep", "n").map { items().single().s(it) }); clear()
        save("id", null, soon, "Când se apropie, „Rezolvă”"); assertEquals(listOf("doc", "ci", "0"), listOf("g", "t", "rep").map { items().single().s(it) }); clear()
        // data nașterii devine aniversarea care vine, și în previzualizare, și în agendă
        save("birthday", "Ana", born, if (birthday == today) "Termenul e azi." else "În fiecare an, data trece singură la următoarea aniversare."); assertEquals(listOf("per", "zi", "$birthday", "true"), listOf("g", "t", "d", "auto").map { items().single().s(it) })
    }

    @Test fun tutorialExplainsMissingNameAndDate() {
        start(); click("start_rca"); next()
        step(1); assertTrue(shown("Scrie numărul sau un nume pentru mașină.")); rule.onNodeWithTag("f_n").assertIsFocused()
        type("f_n", "   "); assertFalse("mesajul pleacă la scris", shown("Scrie numărul")); next(); assertTrue(shown("Scrie numărul"))
        type("f_n", "Logan"); done("f_n"); step(2)
        next(); step(2); assertTrue(shown("Alege o dată.")); pick("f_d", today.plusDays(5)); assertFalse(shown("Alege o dată.")); next(); step(3)
        click("tut_back"); click("tut_back"); click("tut_back"); assertFalse(has("tut_next"))
        for ((k, t) in listOf("sub" to "Scrie numele abonamentului.", "birthday" to "Scrie un nume.")) { click("start_$k"); next(); step(1); assertTrue(shown(t)); click("tut_back") }
        for (k in listOf("bill", "id")) { click("start_$k"); next(); step(2); click("tut_back"); click("tut_back") }
        assertEquals(0, items().size)
    }

    @Test fun pastAndTodayDatesAreSaidPlainly() {
        start(); click("start_rca"); type("f_n", "Logan"); next(); pick("f_d", today.minusDays(3)); next()
        assertTrue(shown("Data a trecut deja, dar îl poți salva și rezolva.")); assertFalse("niciun memento nu mai vine", shown("Îți putem aminti"))
        click("tut_back"); pick("f_d", today); next(); assertTrue(shown("Termenul e azi."))
        click("tut_back"); pick("f_d", today.plusDays(1)); next(); assertTrue(shown("Mai ai o zi. Numărătoarea se face singură."))
        click("tut_back"); pick("f_d", today.minusDays(3)); next(); next(); assertEquals("${today.minusDays(3)}", items().single().s("d"))
    }

    @Test fun tutorialSurvivesRotationAndLock() {
        val name = "Salacuvantrar"
        start(pin = true); click("start_sub"); type("f_n", name); type("f_p", "150"); rotate(); step(1); assertEquals(name, typed("f_n")); assertEquals("150", typed("f_p"))
        next(); pick("f_d", today.plusDays(9)); rotate(); step(2); rule.onNodeWithTag("f_d").assertTextContains("${today.plusDays(9)}")
        leaveAndReturn(); assertTrue(has("lock")); for (tag in listOf("tut_next", "f_d", "first_card")) assertFalse(tag, has(tag)); assertFalse(shown("Pasul"))
        unlock(); step(2); next(); step(3); rotate(); step(3); click("tut_back"); click("tut_back"); assertEquals(name, typed("f_n"))
        assertFalse("ce s-a scris nu ajunge în starea salvată", name in saved()); assertTrue(filesWith(name).isEmpty())
        assertEquals(emptyList<String>(), ShadowLog.getLogs().filter { name in "${it.msg} ${it.throwable}" }.map { it.tag })
        assertEquals(0, items().size)
    }

    @Test fun backGoesOneStepBack() {
        start(); click("start_rca"); type("f_n", "Logan"); next(); pick("f_d", today.plusDays(5)); next(); step(3)
        back(); step(2); rule.onNodeWithTag("f_d").assertTextContains("${today.plusDays(5)}"); back(); step(1); assertEquals("Logan", typed("f_n"))
        back(); assertFalse(has("tut_next")); assertTrue(has("first_card")); scenario.onActivity { assertFalse(it.isFinishing) }
        assertEquals(0, items().size)
        click("start_itp"); assertEquals("alt început pornește gol", "", typed("f_n"))
    }

    @Test fun leavingSavesNothing() {
        start(); click("start_rca"); type("f_n", "Logan"); next(); pick("f_d", today.plusDays(5)); next(); step(3)
        val before = state(); scenario.close(); assertEquals(before, state()); open()
        assertFalse(has("tut_next")); assertTrue(has("first_card")); assertEquals(0, items().size); assertEquals(0, cars().size); assertTrue(filesWith("Logan").isEmpty())
        click("start_rca"); type("f_n", "Logan"); click("tut_back"); assertFalse(has("tut_next")); assertEquals(0, cars().size)
    }

    // „Continuă” și „Salvează în agendă” stau în același loc, la fel „Înapoi” și „Renunță”.
    @Test fun doubleTapDoesNotSkipAStepOrSaveTwice() {
        start(); click("start_id"); twice("tut_next"); step(2); assertFalse(shown("Alege o dată."))
        pick("f_d", today.plusDays(5)); twice("tut_next"); step(3); assertEquals(0, items().size)
        click("tut_back"); twice("tut_back"); step(1); next(); next()
        twice("tut_next"); assertEquals(1, items().size)
    }

    // `ItemRules.save` refuză „Altă factură” fără nume: numele se cere aici, nu la salvare.
    @Test fun otherBillNeedsAName() {
        start(); click("start_bill"); assertTrue(shown("Furnizor (opțional)"))
        rule.onNodeWithText("Altă factură").performClick(); settle(); assertFalse(shown("(opțional)"))
        next(); step(1); assertTrue(shown("Scrie un nume.")); rule.onNodeWithTag("f_n").assertIsFocused()
        rule.onNodeWithText("Curent").performClick(); settle(); assertFalse("alt tip, altă regulă", shown("Scrie un nume.")); rule.onNodeWithText("Altă factură").performClick(); settle()
        type("f_n", "Paza"); next(); pick("f_d", today.plusDays(12)); next(); assertTrue(has("tut_card")); next()
        assertEquals(listOf("fac", "xf", "Paza"), listOf("g", "t", "n").map { items().single().s(it) })
    }

    // Orice alt refuz al regulii de salvare se spune, nu se înghite: aici un nume dintr-un semn care nu se vede.
    @Test fun refusedSaveIsExplained() {
        start(); click("start_rca"); type("f_n", "\uFEFF"); next(); pick("f_d", today.plusDays(12)); next(); step(3)
        next(); step(3); assertTrue(shown("Completează numărul sau numele mașinii")); assertEquals(0, items().size)
    }

    // Termenul primit se deschide după foaie, cu ce era scris în ea neatins.
    @Test fun notificationAndSharedTextWait() {
        start(ONE.replace("p1", "pro1111")); filter("sub"); click("first_guided"); type("f_n", "Sala")
        send(Intent(ctx, MainActivity::class.java).putExtra(Notifier.ITEM, "pro1111")); share("Factura Digi, total 50 lei, scadentă 20.12.2099")
        step(1); assertEquals("Sala", typed("f_n")); assertFalse(has("inbox_text")); assertFalse(has("f_note")); assertTrue(has("sheet_note"))
        click("tut_back"); assertEquals("Dentist", typed("f_n")); assertTrue(has("f_note")); click2("Renunță"); assertTrue(has("inbox_text")); assertEquals(1, items().size)
    }

    // Cardul din previzualizare nu ia nici focusul unei tastaturi fizice.
    @OptIn(ExperimentalTestApi::class)
    @Test fun previewCardIsSkippedByTheTabKey() {
        start(); click("start_rca"); type("f_n", "Logan"); next(); pick("f_d", today.plusDays(24)); next(); InstrumentationRegistry.getInstrumentation().setInTouchMode(false); settle()
        val seen = mutableSetOf<String>()
        repeat(12) {
            rule.onNodeWithTag("tut_next").performKeyInput { pressKey(Key.Tab) }; settle()
            if (rule.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("tut_card")), useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty()) seen += "card"
            for (t in listOf("tut_next", "tut_back")) if (rule.onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true) seen += t
        }
        assertEquals(setOf("tut_next", "tut_back"), seen)
    }

    // Întrebarea vorbește despre un termen care mai primește un memento, nu despre unul trecut.
    @Test fun questionAfterAPastFirstItemNamesNoDay() {
        start(asked = false); click("start_rca"); type("f_n", "Logan"); next(); pick("f_d", today.minusDays(3)); next(); next()
        assertTrue(asked()); assertFalse(shown("A expirat pe")); assertTrue(shown("Îți trimitem notificări despre termenele tale, chiar și cu aplicația închisă."))
    }
    @Test fun questionFollowsSharedTextOnAnEmptyAgenda() {
        start(asked = false); share("Factura Digi, total 50 lei, scadentă 20.12.2099"); click2("Salvează"); assertEquals(1, items().size); assertTrue(asked()); assertTrue(shown("cu 7 zile înainte de"))
    }
    @Test fun questionFollowsTheTaxPackOnAnEmptyAgenda() {
        start(asked = false); menu("nav_f_fis"); click("fis_pack"); assertEquals(3, items().size); assertTrue(asked())
        val first = items().minBy { it.s("d")!! }.s("t"); assertTrue(first, shown(mapOf("imp" to "„Impozit local”", "imp2" to "„Impozit local, rata a doua”", "du" to "„Declarația unică”").getValue(first!!)))
        click("prm_later"); clear(); click("fis_pack"); assertFalse("o singură dată", asked())
    }

    // ---- cine începe aici, fără întrebările de pornire ale site-ului (`onb`) ----

    private fun checked(): String? { rule.mainClock.advanceTimeBy(1000); settle(); return state().s("onb") }
    private fun history() = state()["nh"]!!.jsonArray.map { it.jsonObject.s("t") }

    // Instalare nouă, fără nicio stare pregătită: ce a sunat cât aplicația era închisă se vede la revenire și rămâne în „Ultimele notificări”.
    @Test fun newInstallGetsMissedReminders() {
        open(); leaveAndReturn(); assertEquals("false", checked()); assertEquals("agenda goală nu scrie nimic", listOf("0", "0"), listOf("nl", "at").map { state().s(it) })
        click("start_rca"); type("f_n", "Logan"); next(); pick("f_d", today.plusDays(9)); next(); next(); assertTrue(asked()); click("prm_later")
        assertEquals("true", checked()); val s = state(); rule.mainClock.advanceTimeBy(5000); settle(); assertTrue("se scrie o singură dată", s === state())
        leaveAndReturn(); checked(); assertFalse(has("banner"))
        pass(3); leaveAndReturn(); checked(); rule.onNodeWithTag("banner").assertTextContains("RCA · Logan"); assertEquals(listOf("RCA · Logan"), history())
        rule.onNodeWithTag("tab_more").performClick(); settle(); click("ntf_open"); assertTrue(shown("RCA · Logan")); assertFalse(shown("Nicio notificare încă."))
    }

    // Termenele puse cu o versiune care nu scria `onb`: ce a fost până acum nu mai sună, ce urmează da.
    @Test fun itemsWithoutTheStartQuestionsGetMissedReminders() {
        fun x(id: String, n: String, d: Long) = """{"id":"$id","g":"per","t":"prog","n":"$n","d":"${today.plusDays(d)}"}"""
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(mapOf("buzunar.v2" to """{"at":1,"onb":false,"nt":{"d":7,"h":"09:00","ask":"x"},"cars":[],"items":[${x("a1", "Dentist", 5)},${x("b1", "Vaccin", 9)}]}"""))
        open(); assertEquals("true", checked()); assertFalse(has("banner")); assertEquals(0, history().size)
        pass(3); leaveAndReturn(); checked(); rule.onNodeWithTag("banner").assertTextContains("Vaccin"); assertEquals(listOf("Vaccin"), history())
    }

    // Mașina rămasă după ce termenele ei au fost șterse e propusă; alt nume face altă mașină, nu se pierde.
    @Test fun carNameIsProposedAndCanChange() {
        start(); rule.runOnUiThread { core.app.update { JsonObject(it + ("cars" to LtState.parse("""{"cars":[{"id":"k1","n":"Logan"}]}""")["cars"]!!)) } }; settle()
        fun save() { next(); pick("f_d", today.plusDays(5)); next(); next() }
        click("start_rca"); assertEquals("Logan", typed("f_n")); save(); assertEquals("k1", items().single().s("car"))
        rule.runOnUiThread { core.app.update { JsonObject(it + ("items" to JsonArray(emptyList()))) } }; settle()
        click("start_itp"); type("f_n", "Duster"); save(); assertEquals("Duster", items().single().s("n")); assertEquals(listOf("Logan", "Duster"), cars().map { it.s("n") })
    }

    @Test fun noExamplesAnywhere() {
        start("""{"id":"e1","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2099-01-01","ex":1}""")
        assertTrue(has("first_card")); for (t in listOf("Netflix", "exemplu", "Exemplele", "Primii pași")) assertFalse(t, shown(t))
        menu("nav_f_sub"); assertTrue(shown("Adaugă primul tău abonament")); assertEquals(1, rule.onAllNodesWithText("Netflix", substring = true).fetchSemanticsNodes().size) // doar în îndemn
    }

    // ---- profilul ----

    private fun prof() = state()["prof"]!!.jsonObject
    private fun sel(vararg k: String) = ""","prof":{"sel":[${k.joinToString { "\"$it\"" }}],"skip":[],"hide":false}"""

    @Test fun profileProposesAndSkips() {
        start(ONE); assertTrue(shown("Ce să urmărim pentru tine?")); click("prof_choose")
        click("prof_car"); click("prof_pet"); click("prof_kids"); click("prof_kids"); rule.onNodeWithTag("prof_car").assertIsSelected(); rotate(); rule.onNodeWithTag("prof_pet").assertIsSelected()
        assertFalse("nimic scris până la buton", "\"car\"" in "${state()["prof"]}")
        click("prof_go"); assertEquals("""["car","pet"]""", "${prof()["sel"]}"); island("Am pregătit 8 termene de completat")
        assertTrue(shown("Termene propuse după profilul tău. Adaugă-le pe cele care te privesc.")); assertTrue(has("prof_add_auto_itp"))
        twice("prof_skip_auto_itp"); assertFalse(has("prof_add_auto_itp")); assertEquals("""["auto:itp"]""", "${prof()["skip"]}")
        click("prof_skip_auto_rca"); assertEquals("""["auto:itp","auto:rca"]""", "${prof()["skip"]}")
        click("prof_change"); rule.onNodeWithTag("prof_car").assertIsSelected(); click2("Renunță")
        click("prof_dismiss"); assertFalse(has("prof_card")); assertEquals("true", prof().s("hide")); rotate(); assertFalse(has("prof_card"))
    }

    // În agenda goală, propunerile stau sub ecranul gol; fără profil, îl cere legătura din el.
    @Test fun emptyAgendaShowsProposalsUnderTheStarts() {
        start(more = sel("rent")); assertTrue(has("first_card")); assertFalse(has("first_unsure")); assertTrue(has("prof_card")); assertTrue(has("prof_add_fac_chi"))
        click("prof_change"); click("prof_rent"); click("prof_go"); assertFalse(has("prof_card")); assertTrue(has("first_unsure")) // nimic ales: fără propuneri și fără „Ai deja tot”
        assertFalse(shown("Ai deja tot ce se potrivește"))
    }

    @Test fun profileRowWithThreeItems() {
        val three = ONE + "," + ONE.replace("p1", "p2") + "," + ONE.replace("p1", "p3")
        start(three, sel("rent")); rule.onNodeWithTag("prof_row").assertTextContains("2 termene propuse", substring = true); assertFalse(has("prof_card"))
        click("prof_row"); assertTrue(shown("Termene propuse după profilul tău.")); click("prof_skip_fac_chi"); assertTrue(has("prof_add_fac_cur")); rule.onNodeWithTag("prof_row").assertTextContains("1 termen propus", substring = true)
        click("prof_skip_fac_cur"); assertFalse(has("prof_hide")); assertFalse(has("prof_row"))
    }
    @Test fun threeItemsWithoutAProfileAskNothing() { start(ONE + "," + ONE.replace("p1", "p2") + "," + ONE.replace("p1", "p3")); assertFalse(has("prof_card")); assertFalse(has("prof_row")) }
    @Test fun hidingTheListFromItsSheet() {
        start(ONE + "," + ONE.replace("p1", "p2") + "," + ONE.replace("p1", "p3"), sel("rent")); click("prof_row"); click("prof_hide"); assertFalse(has("prof_hide")); assertFalse(has("prof_row"))
    }

    private fun chosen(t: String) { rule.onNode(hasText(t) and isSelected()).assertExists() }
    @Test fun profileAddOpensDraft() {
        start(ONE, sel("car", "kids")); click("prof_add_auto_ulei"); assertTrue(shown("Termen nou")); chosen("Schimb ulei"); click2("Renunță")
        val three = ONE.replace("p1", "p2") + "," + ONE.replace("p1", "p3")
        rule.runOnUiThread { core.app.update { JsonObject(it + ("items" to LtState.parse("""{"items":[$ONE,$three]}""")["items"]!!)) } }; settle()
        click("prof_row"); click("prof_add_per_zi"); assertFalse(has("prof_hide")); assertTrue(shown("Termen nou")); chosen("Zi de naștere")
    }

    // ---- blocarea, limba, ecranele mici ----

    @Test fun hiddenWhileLocked() {
        start(more = sel("car"), pin = true); assertTrue(has("first_card")); leaveAndReturn(); assertTrue(has("lock"))
        for (tag in listOf("first_card", "start_rca", "prof_card")) assertFalse(tag, has(tag))
        unlock(); click("prof_change"); leaveAndReturn(); assertFalse(has("prof_go")); assertFalse(shown("Am mașină")); unlock(); assertTrue(has("prof_go"))
    }

    // Preluarea eșuată: nu se poate scrie și nu se știe ce e în agendă, deci nu invită la primul termen.
    @Test fun failedImportDoesNotInvite() {
        java.io.File(ctx.applicationInfo.dataDir, "app_webview").mkdirs(); AppCore.readWeb = { null }
        try { open(); assertTrue(shown("Se încarcă…")); assertFalse(has("first_card")); assertFalse(has("prof_card")) } finally { AppCore.readWeb = { LegacyImport.readWebStorage(it) } }
    }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTexts() {
        start()
        for (t in listOf("Add your first due date", "Pick something you don't want to forget. We'll guide you in three short steps.", "RCA", "ITP", "Bill", "Subscription", "ID card", "Birthday", "Something else", "Not sure where to start?")) assertTrue(t, shown(t))
        click("start_rca"); for (t in listOf("Step 1 of 3", "Which car is the insurance for?", "Continue", "Cancel")) assertTrue(t, shown(t))
        next(); assertTrue(shown("Enter the plate number or a name for the car.")); type("f_n", "Logan"); next(); assertTrue(shown("Until when is it valid?")); assertTrue(shown("The date is on the insurance policy."))
        next(); assertTrue(shown("Pick a date.")); pick("f_d", today.plusDays(24), "en"); next()
        for (t in listOf("This is how it looks in your agenda", "24 days left. The countdown runs by itself.", "We can remind you 7 days before.", "When it gets close, “Solve” shows the papers to prepare and the steps.", "Save to agenda", "Back")) assertTrue(t, shown(t))
        next(); assertTrue(shown("What should we track for you?")); click("prof_choose"); for (t in listOf("What's in your life?", "I have a car", "I live in a flat", "I have a house", "I rent", "I have kids", "I have a pet", "Suggest dates")) assertTrue(t, shown(t))
        click("prof_rent"); click("prof_go"); island("2 dates ready to fill in"); for (t in listOf("To fill in", "Rent", "Change profile")) assertTrue(t, shown(t))
        filter("sub"); assertTrue(shown("Add your first subscription")); assertTrue(shown("Add it step by step"))
        for (c in "ăâîșț") assertFalse("$c", shown("$c"))
    }

    /** Cuvintele butoanelor nu se rup în două: o coloană când două nu încap. */
    private fun wholeWords(vararg words: Pair<String, String>) {
        for ((k, t) in words) whole(t, rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("start_$k")), useUnmergedTree = true))
    }
    private val labels = arrayOf("sub" to "Abonament", "bill" to "Factură", "id" to "Buletin", "birthday" to "Zi de naștere")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun startsFitOnACommonPhone() { start(); wholeWords(*labels) }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "en-w360dp-h2400dp") fun startsFitInEnglish() { start(); wholeWords("sub" to "Subscription", "birthday" to "Birthday", "id" to "ID card") }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h2400dp") fun startsFitOnASmallPhone() { start(); wholeWords(*labels) }
    // La 320 dp și text de două ori mai mare, butoanele coboară sub nume, care rămâne cu cuvintele întregi.
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h2400dp") fun proposalNamesFitWithHugeText() {
        RuntimeEnvironment.setFontScale(2f); start(ONE, sel("apt"))
        for (t in listOf("Verificare centrală", "Verificare instalație gaz", "Asigurare PAD")) whole(t, rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("prof_card")), useUnmergedTree = true))
        click("prof_skip_casa_cen"); assertFalse(has("prof_add_casa_cen"))
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun startsFitWithLargeText() { RuntimeEnvironment.setFontScale(1.3f); start(); wholeWords(*labels) }

    // Pe un ecran scund, fiecare pas se deschide de sus, iar mesajul greșelii se vede.
    @Test @Config(qualifiers = "ro-w320dp-h470dp") fun smallScreenShowsTheError() {
        start(); rule.onNodeWithTag("start_bill").performSemanticsAction(SemanticsActions.OnClick); settle() // derulat, butonul ar sta sub bara plutitoare
        next(); rule.onNodeWithText("Pasul 2 din 3", substring = true).assertIsDisplayed(); next(); rule.onNodeWithText("Alege o dată.").assertIsDisplayed()
    }
    @Test fun smallScreenOpensEachStepAtTheTop() {
        start(); click("start_bill"); next(); pick("f_d", today.plusDays(9)); RuntimeEnvironment.setQualifiers("ro-w320dp-h470dp"); rotate()
        next(); rule.onNodeWithText("Pasul 3 din 3", substring = true).assertIsDisplayed(); click("tut_back"); click("tut_back"); rule.onNodeWithText("Pasul 1 din 3", substring = true).assertIsDisplayed()
    }
}
