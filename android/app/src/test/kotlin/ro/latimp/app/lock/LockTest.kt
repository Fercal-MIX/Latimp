package ro.latimp.app.lock

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.lock.Lock.Result
import ro.latimp.app.remind.Notifier

private const val PIN = "7391"
private const val SALT = "0123456789abcdef0123456789abcdef"
/** `pinHash("7391", SALT)` din q5c.html, rulat cu WebCrypto. */
private const val HASH = "841e0b5d6280fe6a607161181617df1bdd00abf8662a10566d694fa436bcb630"
private const val OLD = """{"s":"$SALT","h":"$HASH","b":true,"t":0}"""
private const val BILL = "Factura Enel, total de plată 214,37 lei, scadentă 15.12.2099"
private const val AGENDA = """{"at":1,"onb":true,"nt":{"push":true},"items":[{"id":"aaa1111","g":"per","t":"prog","n":"Dentist","d":"2099-03-20"},{"id":"bbb2222","g":"per","t":"prog","n":"Vaccin","d":"2099-03-21"}]}"""

/** Ce i-a cerut ecranul sistemului pentru lista de aplicații recente. */
@Implements(Activity::class)
class RecentsScreen : ShadowActivity() {
    @Implementation(minSdk = 33) fun setRecentsScreenshotEnabled(on: Boolean) { shown = on }
    companion object { var shown = true }
}

/** Blocarea cu PIN: PIN-ul vechi, pauza după greșeli și tot ce ar putea arăta agenda înainte de deblocare. Ceasul care nu se poate muta e [now], ora telefonului [wall]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp", shadows = [RecentsScreen::class])
class LockTest {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val core get() = (ctx as LatimpApp).core
    private val lock get() = core.lock
    private val copy get() = File(ctx.filesDir, "legacy-localstorage.json")
    private val file get() = File(ctx.filesDir, "lock.json")
    private var scenario: ActivityScenario<MainActivity>? = null
    @Volatile private var now = 100_000L
    @Volatile private var wall: Instant = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ZoneId.systemDefault()).toInstant()

    @Before fun start() { AppCore.supaUrl = "http://127.0.0.1:1"; AppCore.elapsed = { now }; AppCore.clock = { wall } }
    @After fun stop() {
        scenario?.close(); RecentsScreen.shown = true
        AppCore.supaUrl = BuildConfig.SB_URL; AppCore.elapsed = android.os.SystemClock::elapsedRealtime; AppCore.clock = Instant::now; AppCore.readWeb = { LegacyImport.readWebStorage(it) }
    }

    private fun old(pin: String? = OLD, state: String = AGENDA, vararg more: Pair<String, String>) =
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(mapOf("latimp.ln" to "1", "buzunar.v2" to state, *more) + listOfNotNull(pin?.let { "latimp.lock" to it }))
    private fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    private fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) { settle(); if (c()) return; assertTrue("așteptat: $what", System.nanoTime() < end); Thread.sleep(5) }
    }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes(false).isNotEmpty()
    private fun open(i: Intent = Intent(ctx, MainActivity::class.java)) { scenario = ActivityScenario.launch(i); until("ecranul") { has("lock") || has("tab_agenda") } }
    private fun leave() { scenario!!.moveToState(Lifecycle.State.CREATED); settle() }
    private fun back() { scenario!!.moveToState(Lifecycle.State.RESUMED); settle() }
    private fun send(i: Intent) { scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, i) }; settle() }
    private fun tap(id: String) = Intent(ctx, MainActivity::class.java).putExtra(Notifier.ITEM, id)
    private fun share(text: String) = Intent(Intent.ACTION_SEND).setClass(ctx, MainActivity::class.java).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    private fun click(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
    private fun type(pin: String) { for (d in pin) rule.onNodeWithTag("key_$d").performClick(); settle() }
    private fun unlock(pin: String = PIN) { type(pin); until("deblocat") { !has("lock") }; assertFalse(lock.locked) }
    private fun title(t: String) = rule.onNodeWithTag("lock_title").assertTextEquals(t)
    private fun says(t: String) { until(t) { rule.onAllNodesWithTag("lock_msg").fetchSemanticsNodes(false).any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true } } }
    private fun island(t: String) = until("insula: $t") { rule.onAllNodes(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty() }

    /** Titlurile din agendă, în orice fereastră, scrise, în câmpuri sau în descrieri. Arborele îmbinat: cel neîmbinat arată și ce e acoperit, dar TalkBack nu-l primește. */
    private fun titles(): Int {
        val m = SemanticsMatcher("titlu") { n -> listOfNotNull(n.config.getOrNull(SemanticsProperties.Text)?.joinToString(), n.config.getOrNull(SemanticsProperties.EditableText)?.text, n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()).any { "Dentist" in it || "Vaccin" in it || "Enel" in it } }
        return rule.onAllNodes(m).fetchSemanticsNodes(false).size
    }
    private fun assertCovered() { assertTrue("blocat", lock.locked); assertTrue("ecranul blocat", has("lock")); assertEquals(0, titles()); assertFalse(has("tab_agenda")) }

    // Regulile, fără ecran: un dosar al lor.
    private fun disk(vararg data: Pair<String, String>) = folder.newFolder().also { LegacyImport(it, StateStore(it)).apply(mapOf(*data)) }
    private fun started(dir: File) = Lock(dir, LegacyImport(dir, StateStore(dir)), { now }) { wall.toEpochMilli() }.also { runBlocking { it.load() } }
    private fun Lock.enter(pin: String) = runBlocking { check(pin) }
    private fun Lock.fail(times: Int = 5) = (1..times).map { enter("0000") }.last()

    @Test fun oldPinStillUnlocks() {
        old(OLD.replace("\"t\":0", "\"t\":5")); open()
        assertCovered(); title("Introdu PIN-ul")
        type("1234"); says("PIN greșit."); assertCovered()
        unlock(); assertTrue(titles() > 0); rule.onNodeWithTag("card_aaa1111").assertExists()
        assertEquals(5, lock.after); assertFalse("amprenta din aplicația veche nu se preia", lock.bio)
    }

    @Test fun unreadableOldLockMeansLocked() {
        old(); val good = copy.readText(); copy.writeText("{rupt"); open()
        assertCovered(); assertTrue(core.locked()); assertFalse(file.exists())
        type(PIN); says("Nu am putut citi PIN-ul salvat. Repornește telefonul și încearcă din nou."); assertCovered()
        copy.writeText(good); unlock() // eșecul era trecător
        for (bad in listOf("", "null", "{}", "5", """{"s":"$SALT"}""", """{"s":"$SALT","h":"abc"}""")) {
            val dir = disk("latimp.lock" to bad); val l = started(dir)
            assertTrue(bad, l.on.value && l.locked); assertEquals(bad, Result.Unreadable, l.enter(PIN))
            l.clear(); assertFalse(l.locked); assertFalse(bad, started(dir).on.value) // ieșirea prin cont sau prin ștergerea datelor
        }
        for (bad in listOf("", "{", "\u0000\u0000", """{"s":1}""")) {
            val dir = disk("latimp.lock" to OLD); started(dir); File(dir, "lock.json").writeText(bad)
            started(dir).let { assertTrue(bad, it.on.value && it.locked); assertEquals(bad, Result.Unreadable, it.enter(PIN)) }
        }
        // greșelile stricate nu țin afară pe cine știe PIN-ul
        val dir = disk("latimp.lock" to OLD, "latimp.lkf" to "{rupt"); assertEquals(Result.Ok, started(dir).enter(PIN))
        File(dir, "lock-tries.json").writeText("{rupt"); assertEquals(Result.Ok, started(dir).enter(PIN))
        assertFalse("fără PIN în aplicația veche", started(disk("latimp.ln" to "1")).on.value)
    }

    @Test fun alarmStartedProcessIsLocked() {
        old(); var ready = false
        core.scope.launch { ready = core.ready() }; until("pornit de alarmă") { ready }
        assertTrue(lock.locked); assertTrue(core.locked())
        now += 6 * 3_600_000; open(); assertCovered(); unlock(); assertTrue(titles() > 0)
    }

    @Test fun lockCoversOpenFormAndDatePicker() {
        old(); open(); unlock(); send(tap("aaa1111"))
        rule.onNodeWithTag("f_n").assertTextContains("Dentist"); click("f_d"); rule.onNodeWithText("OK").assertExists()
        val before = ShadowDialog.getLatestDialog()
        leave(); back()
        assertCovered(); assertFalse(has("f_n")); rule.onNodeWithText("OK").assertDoesNotExist()
        val top = ShadowDialog.getLatestDialog(); assertNotSame(before, top); assertTrue("ultima fereastră deschisă", top.isShowing)
        top.window!!.attributes.let { assertEquals(listOf(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT), listOf(it.width, it.height)) }
        unlock(); assertFalse(top.isShowing); rule.onNodeWithTag("f_n").assertTextContains("Dentist"); rule.onNodeWithText("OK").assertDoesNotExist()
    }

    @Test fun oldLockLeavesTheCopy() {
        old(OLD, AGENDA, "latimp.lkf" to """{"n":2,"t":0,"k":0}"""); open()
        assertEquals(setOf("latimp.ln", "buzunar.v2"), Json.parseToJsonElement(copy.readText()).jsonObject.keys); assertFalse(HASH in copy.readText()); assertTrue(HASH in file.readText())
        // nesalvat încă dincoace: PIN-ul merge, copia rămâne pentru data viitoare
        val dir = disk("latimp.lock" to OLD); val full = File(dir, "lock.json.new").also { it.mkdirs() }; val dump = File(dir, "legacy-localstorage.json")
        val l = started(dir); assertTrue(l.locked); assertEquals(Result.Wrong, l.enter("0000")); assertEquals(Result.Ok, l.enter(PIN)); assertTrue(HASH in dump.readText())
        full.delete(); assertEquals(Result.Ok, started(dir).enter(PIN)); assertFalse("latimp.lock" in dump.readText())
        // schimbat sau oprit cât copia îl mai ține pe cel vechi: ea nu mai contează
        for (change in listOf<suspend (Lock) -> Unit>({ it.set("2222") }, { it.clear() })) {
            val stuck = disk("latimp.lock" to OLD); File(stuck, "legacy-localstorage.json.new").mkdirs()
            started(stuck).let { runBlocking { change(it) } }; assertTrue("încă în copie", HASH in File(stuck, "legacy-localstorage.json").readText())
            started(stuck).let { if (it.on.value) { assertEquals(Result.Wrong, it.enter(PIN)); assertEquals(Result.Ok, it.enter("2222")) } else assertFalse(it.locked) }
            assertFalse(HASH in File(stuck, "lock.json").readText())
        }
        // schimbat apoi: cel vechi nu mai revine
        runBlocking { started(dir).set("2222") }; assertEquals(Result.Wrong, started(dir).enter(PIN)); assertEquals(Result.Ok, started(dir).enter("2222"))
    }

    // Preluarea întreruptă după ce agenda ajunsese pe disc: PIN-ul nu e încă dincoace.
    @Test fun importPendingShowsNoAgenda() {
        old(); File(ctx.filesDir, "legacy-import.done").delete(); File(ctx.applicationInfo.dataDir, "app_webview").mkdirs()
        val read = CompletableDeferred<Map<String, String>?>(); AppCore.readWeb = { read.await() }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        repeat(20) { settle(); Thread.sleep(5) }; assertEquals(0, titles()); assertFalse(has("tab_agenda") || has("lock")); assertTrue(core.locked())
        read.complete(null); until("eșuată") { has("tab_agenda") }
        assertEquals(0, titles()); rule.onNodeWithText("Se încarcă…").assertExists(); assertTrue(core.locked())
        rule.onNodeWithTag("tab_more").performClick(); settle(); assertFalse("PIN-ul nu se poate schimba", has("lock_on"))
        scenario!!.close(); AppCore.readWeb = { mapOf("buzunar.v2" to AGENDA, "latimp.lock" to OLD) }
        open(); assertCovered(); unlock(); assertTrue(titles() > 0)
    }

    @Test fun wrongPinFiveTimesWaits() {
        old(); open()
        repeat(4) { type("0000"); says("PIN greșit.") }
        type("0000"); says("Prea multe încercări. Mai așteaptă 30 de secunde."); rule.onNodeWithTag("lock_dots").assertContentDescriptionEquals("0 din 4 cifre")
        now += 29_500; type(PIN); says("Prea multe încercări. Mai așteaptă o secundă."); assertCovered()
        now += 500; unlock()
        // dublată la fiecare serie, până la o oră; PIN-ul bun o ia de la capăt
        val l = started(disk("latimp.lock" to OLD))
        for (s in listOf(30L, 60, 120)) { assertEquals(Result.Wait(s), l.fail()); assertEquals(Result.Wait(s), l.enter(PIN)); now += s * 1000 }
        assertEquals(Result.Ok, l.enter(PIN)); assertEquals(Result.Wrong, l.fail(4)); assertEquals(Result.Wait(30), l.fail(1))
        val late = started(disk("latimp.lock" to OLD, "latimp.lkf" to """{"n":4,"t":0,"k":6}"""))
        assertEquals(Result.Wait(1920), late.fail(1)); now += 1_920_000; assertEquals(Result.Wait(3600), late.fail()); now += 3_600_000; assertEquals(Result.Wait(3600), late.fail())
    }

    @Test fun waitSurvivesRestartAndClockChange() {
        val dir = disk("latimp.lock" to OLD); assertEquals(Result.Wait(30), started(dir).fail())
        wall = wall.plusSeconds(86_400); now += 10_000
        started(dir).let { assertTrue(it.locked); assertEquals(Result.Wait(20), it.enter(PIN)) }
        now = 5_000; assertEquals("telefon repornit", Result.Wait(30), started(dir).enter(PIN)) // de la capăt, o singură dată
        now = 25_000; assertEquals(Result.Wait(10), started(dir).enter(PIN))
        now = 35_000; assertEquals(Result.Ok, started(dir).enter(PIN)); assertEquals(Result.Wrong, started(dir).enter("0000"))
        // o pauză terminată nu revine după repornirea telefonului: se șterge la ieșirea din aplicație sau la pornirea ei; seria rămâne
        for (end in listOf<(File, Lock) -> Unit>({ _, l -> l.leave() }, { d, _ -> started(d) })) {
            val over = disk("latimp.lock" to OLD); now = 500_000; val l = started(over); assertEquals(Result.Wait(30), l.fail())
            now += 30_000; end(over, l); now = 5_000; assertEquals(Result.Wait(60), started(over).fail())
            now += 60_000; started(over); now = 5_000; assertEquals(Result.Ok, started(over).enter(PIN))
        }
        // pauza începută în aplicația veche, scrisă cu ora telefonului
        fun left(ms: Long, k: Int = 2) = disk("latimp.lock" to OLD, "latimp.lkf" to """{"n":0,"t":${wall.toEpochMilli() + ms},"k":$k}""")
        val taken = left(45_000); started(taken); wall = wall.plusSeconds(3600); now += 5_000
        assertEquals(Result.Wait(40), started(taken).enter(PIN)); now += 40_000; assertEquals(Result.Wait(120), started(taken).fail())
        assertEquals("ora dată înapoi", Result.Wait(60), started(left(10L * 365 * 86_400_000)).enter(PIN))
        assertEquals(Result.Ok, started(left(-1000)).enter(PIN))
    }

    private fun security() { rule.onNodeWithTag("tab_more").performClick(); settle() }

    @Test fun setTwiceMustMatch() {
        old(pin = null); open(); assertFalse(has("lock")); assertFalse(lock.locked); security()
        rule.onNodeWithTag("lock_on").assertIsOff(); click("lock_on"); title("Alege un PIN de 4 cifre")
        type(PIN); title("Scrie din nou PIN-ul"); type("7392"); title("Alege un PIN de 4 cifre"); says("PIN-urile nu se potrivesc. Încearcă din nou.")
        click("lock_cancel"); assertFalse(has("lock")); assertFalse(lock.on.value); assertEquals("{}", file.readText())
        click("lock_on"); type(PIN); type("73"); click("key_del"); type("391"); until("pornit") { !has("lock") }
        assertTrue(lock.on.value); assertFalse(lock.locked); rule.onNodeWithTag("lock_on").assertIsOn(); island("Blocarea cu PIN este pornită")
        rule.onNodeWithTag("lock_after_0").assertIsSelected()
        leave(); back(); assertCovered(); unlock(); assertEquals(Result.Ok, started(ctx.filesDir).enter(PIN))
    }

    @Test fun changeAndTurnOff() {
        old(); open(); unlock(); security(); lock.bio = true
        click("lock_after_5"); assertEquals(5, lock.after); rule.onNodeWithTag("lock_after_5").assertIsSelected()
        click("lock_change"); type("2222"); type("2222"); until("schimbat") { !has("lock") }
        started(ctx.filesDir).let { assertEquals(Result.Wrong, it.enter(PIN)); assertEquals(Result.Ok, it.enter("2222")); assertEquals(5, it.after); assertTrue(it.bio) }
        click("lock_on"); title("Scrie PIN-ul ca să oprești blocarea"); type(PIN); says("PIN greșit."); assertTrue(lock.on.value)
        type("2222"); until("oprit") { !has("lock") }; assertFalse(lock.on.value); rule.onNodeWithTag("lock_on").assertIsOff(); assertFalse(has("lock_after_0")); island("Blocarea cu PIN este oprită")
        assertEquals("{}", file.readText()); assertFalse(started(ctx.filesDir).on.value)
        leave(); now += 3_600_000; back(); assertFalse(has("lock")); assertTrue(has("tab_agenda"))
    }

    // Nesalvat, PIN-ul rămâne cel dinainte și ecranul spune că n-a mers.
    @Test fun unsavedChangeIsRefused() {
        old(); open(); unlock(); security(); val full = File(ctx.filesDir, "lock.json.new").also { it.mkdirs() }
        click("lock_change"); type("2222"); type("2222"); says("Nu am putut salva. Încearcă din nou."); click("lock_cancel")
        click("lock_on"); type(PIN); says("Nu am putut salva. Încearcă din nou."); click("lock_cancel"); assertTrue(lock.on.value); assertFalse(lock.locked)
        full.delete(); leave(); back(); assertCovered(); unlock()
    }

    @Test fun locksAfterChosenTime() {
        old(); open(); unlock()
        leave(); wall = wall.plusSeconds(1); back(); assertCovered(); unlock() // „Imediat”
        for (m in listOf(1, 5)) {
            lock.after = m
            leave(); now += m * 60_000L - 1; wall = wall.plusSeconds(86_400); back(); assertFalse("$m min", has("lock")); assertTrue(titles() > 0)
            now += 3_600_000; leave(); now += m * 60_000L; back(); assertCovered(); unlock() // timpul se numără de la ultima ieșire
        }
        // închisă cu Înapoi și redeschisă în același proces
        lock.after = 0; scenario!!.close(); open(); assertCovered()
    }

    @Test fun rotationDoesNotLock() {
        old(); open(); unlock()
        RuntimeEnvironment.setQualifiers("+land"); settle(); assertFalse(has("lock"))
        now += 60_000; scenario!!.recreate(); settle(); assertFalse("limbă sau mărimea textului", has("lock")); assertTrue(titles() > 0)
        leave(); back(); assertCovered()
        RuntimeEnvironment.setQualifiers("+port"); settle(); assertCovered(); scenario!!.recreate(); settle(); assertCovered(); unlock()
    }

    @Test fun tapAndShareWaitForUnlock() {
        old(); open(share(BILL)); rule.mainClock.advanceTimeBy(1000); settle(); assertCovered(); assertFalse(has("inbox_text"))
        unlock(); rule.onNodeWithTag("inbox_text").assertTextContains(BILL)
        leave(); back(); assertCovered(); assertFalse(has("inbox_text")); unlock(); rule.onNodeWithTag("inbox_text").assertTextContains(BILL) // foaia deschisă revine
        rule.onNodeWithText("Renunță").performScrollTo().performClick(); settle()
        // o alegere de PIN începută se închide, nu rămâne sub formular
        security(); click("lock_change"); send(tap("aaa1111")); rule.onNodeWithTag("f_n").assertTextContains("Dentist"); assertFalse(has("lock"))
        leave(); back(); unlock(); rule.onNodeWithText("Renunță").performScrollTo().performClick(); settle()
        leave(); back(); send(tap("bbb2222")); send(share(BILL)); assertCovered(); assertFalse(has("f_n") || has("inbox_text"))
        unlock(); rule.onNodeWithTag("f_n").assertTextContains("Vaccin"); assertFalse(has("inbox_text"))
    }

    // `remCheck` mută `nl`: rulat sub ecranul blocat, bannerul s-ar pierde.
    @Test fun bannerWaitsForUnlock() {
        val before = wall.minusSeconds(86_400).toEpochMilli()
        old(state = """{"at":1,"onb":true,"nl":$before,"nt":{"d":7,"h":"09:00"},"items":[{"id":"aaa1111","g":"per","t":"prog","n":"Dentist","d":"2026-12-23"}]}""")
        fun nl() = core.app.state.value["nl"]!!.jsonPrimitive.content
        open(); rule.mainClock.advanceTimeBy(5000); settle(); assertCovered(); assertEquals("$before", nl()); assertFalse(has("banner"))
        unlock(); rule.mainClock.advanceTimeBy(800); settle()
        rule.onNodeWithTag("banner").assertTextContains("Dentist"); assertEquals("${wall.toEpochMilli()}", nl())
    }

    // Mesajul unei salvări eșuate cât aplicația e blocată nu trece nevăzut.
    @Test fun messagesWaitForUnlock() {
        old(); open(); val tmp = File(ctx.filesDir, "buzunar.v2.json.new").also { it.mkdirs() }
        core.app.update { it }; settle(); rule.mainClock.advanceTimeBy(20_000); settle(); assertCovered(); tmp.delete()
        unlock(); island("Nu am putut salva copia. Încerc la următoarea modificare.")
    }

    @Test fun openFormSurvivesLock() {
        old(); open(); unlock(); send(tap("aaa1111")); rule.onNodeWithTag("f_n").performTextReplacement("Dentist nou")
        leave(); back(); assertCovered(); type("0000"); says("PIN greșit.")
        // Înapoi iese din aplicație, nu din blocare și nu din formular
        (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed(); settle(); assertCovered(); scenario!!.onActivity { assertFalse(it.isFinishing) }
        leave(); back(); unlock(); rule.onNodeWithTag("f_n").assertTextContains("Dentist nou")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); settle(); assertTrue("Dentist nou" in core.app.state.value.toString())
    }

    @Test fun menusCloseOnLock() {
        old(); open(); unlock()
        fun through(open: () -> Unit, shown: () -> Boolean) { open(); settle(); assertTrue(shown()); leave(); back(); assertCovered(); unlock(); assertFalse(shown()) }
        through({ rule.onNodeWithContentDescription("Adaugă un termen").performClick() }) { has("add_sub") }
        through({ rule.onNodeWithTag("tb_filters").performClick() }) { has("nav_menu_filter") }
        through({ rule.onNodeWithTag("tb_search").performClick() }) { has("sr_q") }
        through({ rule.onNodeWithTag("tab_more").performClick(); settle(); rule.onNodeWithTag("lock_change").performScrollTo().performClick() }) { rule.onAllNodes(hasText("Alege un PIN de 4 cifre")).fetchSemanticsNodes(false).isNotEmpty() }
    }

    @Test fun lockedContentHiddenFromTalkBack() {
        old(); open(); unlock(); send(tap("aaa1111")); assertTrue(titles() > 0)
        leave(); back(); assertCovered()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Aplicația este blocată")).assertExists()
        type("73"); rule.onNodeWithTag("lock_dots").assertContentDescriptionEquals("2 din 4 cifre"); rule.onNodeWithContentDescription("Șterge o cifră").performClick(); settle()
        rule.onNodeWithTag("lock_dots").assertContentDescriptionEquals("1 din 4 cifre")
    }

    // Fiecare fereastră se acoperă singură, din primul cadru: cea cu PIN-ul apare abia după el.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun lockedWindowsDrawNothing() {
        fun colours(w: Window) = w.decorView.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toSet() }
        var screen: Window? = null
        old(); open(); unlock(); send(tap("aaa1111")); scenario!!.onActivity { screen = it.window }; val form = ShadowDialog.getLatestDialog().window!!
        assertTrue(colours(screen!!).size > 5); assertTrue(colours(form).size > 5)
        leave(); back(); assertCovered()
        assertEquals("ecranul", 1, colours(screen!!).size); assertEquals("formularul", 1, colours(form).size)
        assertTrue("fereastra cu PIN-ul e opacă", colours(ShadowDialog.getLatestDialog().window!!).all { it ushr 24 == 255 })
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun hardwareKeysWork() {
        old(); open()
        rule.onNodeWithTag("lock").performKeyInput { pressKey(Key.Seven); pressKey(Key.A); pressKey(Key.Nine); pressKey(Key.Backspace); pressKey(Key.Three) }; settle()
        rule.onNodeWithTag("lock_dots").assertContentDescriptionEquals("2 din 4 cifre")
        rule.onNodeWithTag("lock").performKeyInput { pressKey(Key.Nine); pressKey(Key.One) }; until("deblocat") { !has("lock") }
    }

    @Test fun recentsShowNothingWithPin() {
        old(); open(); assertFalse(RecentsScreen.shown); unlock(); assertFalse("și deblocată", RecentsScreen.shown)
        lock.clear(); settle(); assertTrue(RecentsScreen.shown)
    }

    @Test fun pinNeverInStateOrLog() {
        old(pin = null); open(); security(); click("lock_on"); type(PIN); type(PIN); until("pornit") { !has("lock") }
        leave(); back(); type("0000"); says("PIN greșit."); type("739")
        val saved = Bundle(); scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, saved) }
        type("1"); until("deblocat") { !has("lock") }
        val hash = Json.parseToJsonElement(file.readText()).jsonObject["h"]!!.jsonPrimitive.content
        fun String.leaks() = Regex("(?<![0-9a-f])$PIN(?![0-9a-f])").containsMatchIn(this) || hash in this
        assertTrue("starea salvată trebuia să se poată citi", "MORE" in saved.toString()); assertFalse("starea ecranului", saved.toString().leaks())
        assertFalse("agenda", core.app.state.value.toString().leaks())
        assertEquals(listOf("lock.json"), ctx.dataDir.walkTopDown().filter { it.isFile && it.readBytes().decodeToString().leaks() }.map { it.name }.toList()); assertFalse("\"$PIN\"" in file.readText())
        assertEquals(emptyList<String>(), ShadowLog.getLogs().filter { "${it.msg} ${it.throwable}".leaks() }.map { it.tag })
    }
}
