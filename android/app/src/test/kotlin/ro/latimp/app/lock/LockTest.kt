package ro.latimp.app.lock

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.Executor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.robolectric.shadows.ShadowActivityManager
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.cloud.BaseStore
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.cloud.Req
import ro.latimp.app.cloud.Session
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.aesKey
import ro.latimp.app.cloud.allowPatch
import ro.latimp.app.cloud.keystoreKey
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.lock.Lock.Result
import ro.latimp.app.remind.Notifier
import ro.latimp.core.Sync

private const val PIN = "7391"
private const val SALT = "0123456789abcdef0123456789abcdef"
/** `pinHash("7391", SALT)` din q5c.html, rulat cu WebCrypto. */
private const val HASH = "841e0b5d6280fe6a607161181617df1bdd00abf8662a10566d694fa436bcb630"
private const val OLD = """{"s":"$SALT","h":"$HASH","b":true,"t":0}"""
private const val BILL = "Factura Enel, total de plată 214,37 lei, scadentă 15.12.2099"
private const val MAIL = "ana.pop@exemplu.ro"
private const val CODE = "482915"
private const val OTHER = "Codul e al altui cont, cu aceeași adresă, nu al celui de pe acest telefon. Ca să intri fără PIN, șterge datele de pe telefon; agenda de pe el se pierde."
private const val REFUSED = "Nu am putut verifica. Scrie PIN-ul."
private const val AGENDA = """{"at":1,"onb":true,"nt":{"push":true},"items":[{"id":"aaa1111","g":"per","t":"prog","n":"Dentist","d":"2099-03-20"},{"id":"bbb2222","g":"per","t":"prog","n":"Vaccin","d":"2099-03-21"}]}"""

/** Ce i-a cerut ecranul sistemului pentru lista de aplicații recente. */
@Implements(Activity::class)
class RecentsScreen : ShadowActivity() {
    @Implementation(minSdk = 33) fun setRecentsScreenshotEnabled(on: Boolean) { shown = on }
    companion object { var shown = true }
}

/** Senzorul telefonului: ce are înregistrat. */
@Implements(BiometricManager::class)
class Sensor {
    @Implementation fun canAuthenticate(): Int = state
    @Implementation fun canAuthenticate(kinds: Int): Int = state
    companion object { var state = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED }
}

/** Ferestrele de amprentă cerute sistemului; răspunsul îl dă testul. */
@Implements(BiometricPrompt::class)
class SensorPrompt {
    @Implementation fun authenticate(cancel: CancellationSignal, executor: Executor, callback: BiometricPrompt.AuthenticationCallback) { asked++; signal = cancel; answer = { f -> executor.execute { f(callback) } } }
    companion object { var asked = 0; var signal = CancellationSignal(); var answer: ((BiometricPrompt.AuthenticationCallback) -> Unit) -> Unit = { } }
}

/** Golirea făcută de sistem; [seen] = ce avea widgetul în acea clipă, [called] = altceva de verificat atunci. */
@Implements(ActivityManager::class)
class Wiper : ShadowActivityManager() {
    @Implementation fun clearApplicationUserData(): Boolean {
        called(); val ctx = RuntimeEnvironment.getApplication(); seen += ctx.getSharedPreferences("latimp_widget", Context.MODE_PRIVATE).getString("data", null).orEmpty()
        if (works) ctx.dataDir.listFiles()!!.forEach { it.deleteRecursively() }
        return works
    }
    companion object {
        var works = true; val seen = mutableListOf<String>(); var called = { }
        fun reset() { works = true; seen.clear(); called = { } }
    }
}

/** Blocarea cu PIN: PIN-ul vechi, pauza după greșeli și tot ce ar putea arăta agenda înainte de deblocare. Ceasul care nu se poate muta e [now], ora telefonului [wall]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp", shadows = [RecentsScreen::class, Sensor::class, SensorPrompt::class, Wiper::class])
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
        scenario?.close(); RecentsScreen.shown = true; server.close()
        Sensor.state = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED; SensorPrompt.asked = 0; Wiper.reset(); AppCore.sessionKey = ::keystoreKey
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
    /** Apoi și tastatura gata: în teste răspunsul vine pe alt fir, deci mesajul se poate vedea cu o clipă înainte ca ea să primească iar cifre. */
    private fun says(t: String) { until(t) { rule.onAllNodesWithTag("lock_dots").fetchSemanticsNodes(false).all { it.config.getOrNull(SemanticsProperties.ContentDescription)?.first()?.startsWith("0 ") == true } && rule.onAllNodesWithTag("lock_msg").fetchSemanticsNodes(false).any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true } } }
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
        type(PIN); says("Nu am putut citi PIN-ul salvat. Repornește telefonul; dacă tot nu merge, apasă „Am uitat PIN-ul”."); assertCovered()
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
            val stuck = disk("latimp.lock" to OLD); File(stuck, "legacy-localstorage.json.new/x").mkdirs() // nu e gol, deci nici citirea nu-l poate șterge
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

    private fun colours(w: Window) = w.decorView.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toSet() }

    // Fiecare fereastră se acoperă singură, din primul cadru: cea cu PIN-ul apare abia după el.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun lockedWindowsDrawNothing() {
        var screen: Window? = null
        old(); open(); unlock(); send(tap("aaa1111")); scenario!!.onActivity { screen = it.window }; val form = ShadowDialog.getLatestDialog().window!!
        assertTrue(colours(screen!!).size > 5); assertTrue(colours(form).size > 5)
        leave(); back(); assertCovered()
        assertEquals("ecranul", 1, colours(screen!!).size); assertEquals("formularul", 1, colours(form).size)
        assertTrue("fereastra cu PIN-ul e opacă", colours(ShadowDialog.getLatestDialog().window!!).all { it ushr 24 == 255 })
    }

    // La întoarcere Android desenează ferestrele încă oprite, înainte de `onStart` și de recompunere: pe emulator, formularul deschis se vedea câteva cadre.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun returningWindowsAreCoveredFromTheFirstFrame() {
        old(OLD.replace("\"t\":0", "\"t\":1")); open(); unlock(); send(tap("aaa1111")); val form = ShadowDialog.getLatestDialog().window!!
        fun shown(a: Activity) = colours(a.window).size > 1 || colours(form).size > 1
        val os = InstrumentationRegistry.getInstrumentation()
        assertTrue(colours(form).size > 5); leave()
        scenario!!.onActivity { a ->
            assertFalse("oprit, cu PIN", shown(a)); now += 59_000; os.callActivityOnStart(a); assertFalse(lock.locked); assertTrue("întors în timpul ales", shown(a))
            os.callActivityOnStop(a); assertFalse("oprit din nou", shown(a)); now += 60_000; os.callActivityOnStart(a); assertTrue(lock.locked); assertFalse("blocat", shown(a)); os.callActivityOnStop(a)
        }
        back(); unlock(); lock.clear(); settle(); leave()
        scenario!!.onActivity { a -> assertTrue("fără PIN nu se ascunde nimic", shown(a)) }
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

    // ---- amprenta sau fața ----

    private fun asked(n: Int) = until("fereastra $n") { rule.mainClock.advanceTimeBy(100); SensorPrompt.asked == n }
    private fun quiet(n: Int) { rule.mainClock.advanceTimeBy(3000); settle(); assertEquals(n, SensorPrompt.asked) }
    private fun sensor(f: (BiometricPrompt.AuthenticationCallback) -> Unit) { SensorPrompt.answer(f); settle() }
    private val yes = { c: BiometricPrompt.AuthenticationCallback -> c.onAuthenticationSucceeded(null) }
    private val stopped = { c: BiometricPrompt.AuthenticationCallback -> c.onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "") }

    @Test fun bioUnlocks() {
        Sensor.state = BiometricManager.BIOMETRIC_SUCCESS; old(); open()
        quiet(0); assertFalse("preferința veche nu se preia", has("key_bio")); unlock(); security()
        rule.onNodeWithTag("lock_bio").assertIsOff().assertTextContains("Folosește senzorul telefonului. PIN-ul rămâne varianta de rezervă."); click("lock_bio"); asked(1)
        assertFalse("abia după verificare", lock.bio); sensor(yes); assertTrue(lock.bio); rule.onNodeWithTag("lock_bio").assertIsOn(); island("Deblocarea cu amprenta sau fața este pornită")
        leave(); back(); assertCovered(); asked(2); assertCovered(); sensor(yes); until("deblocat") { !has("lock") }; assertFalse(lock.locked); assertTrue(has("tab_agenda"))
        // merge și în pauza de după greșeli, ca pe site, iar greșelile se iau de la capăt
        leave(); back(); asked(3); sensor(stopped); repeat(4) { type("0000"); says("PIN greșit.") }; type("0000"); says("Prea multe încercări. Mai așteaptă 30 de secunde.")
        rule.onNodeWithTag("key_bio").performClick(); asked(4); sensor(yes); until("deblocat") { !has("lock") }
        assertEquals(Result.Wait(30), lock.fail()); assertEquals(Result.Wait(30), started(ctx.filesDir).enter(PIN))
        click("lock_bio"); assertFalse(lock.bio); island("Deblocarea cu amprenta sau fața este oprită"); leave(); back(); assertCovered(); quiet(4)
    }

    @Test fun bioCancelFallsBackToPin() {
        Sensor.state = BiometricManager.BIOMETRIC_SUCCESS; old(); open(); unlock(); security()
        click("lock_bio"); asked(1); sensor(stopped); assertFalse(lock.bio); rule.onNodeWithTag("lock_bio").assertIsOff(); island("Nu am putut porni deblocarea. Încearcă din nou.")
        lock.bio = true
        leave(); back(); asked(2); sensor(stopped); says(REFUSED); assertCovered()
        quiet(2); leave(); back(); assertCovered(); quiet(2) // nu revine singură la fiecare întoarcere
        // trei refuzuri; un răspuns venit prea târziu nu mai deblochează
        rule.onNodeWithTag("key_bio").performClick(); asked(3)
        repeat(2) { sensor { it.onAuthenticationFailed() } }; assertFalse(SensorPrompt.signal.isCanceled); sensor { it.onAuthenticationFailed() }; assertTrue(SensorPrompt.signal.isCanceled); says(REFUSED)
        sensor(yes); assertCovered()
        // prima cifră închide fereastra, chiar dacă telefonul nu mai răspunde
        rule.onNodeWithTag("key_bio").performClick(); asked(4); type("7"); assertTrue(SensorPrompt.signal.isCanceled); sensor(yes); assertCovered(); type("391"); until("deblocat") { !has("lock") }
    }

    @Test fun bioUnavailableIsExplained() {
        old(); open(); unlock(); security()
        rule.onNodeWithTag("lock_bio").assertIsOff().assertIsNotEnabled().assertTextContains("Nu e disponibilă: telefonul nu are senzor sau nu i-ai adăugat încă o amprentă ori fața, din setările lui.")
        // adăugată din setări: rândul se vede la întoarcere
        lock.after = 5; leave(); Sensor.state = BiometricManager.BIOMETRIC_SUCCESS; back(); click("lock_bio"); asked(1); sensor(yes); assertTrue(lock.bio)
        // scoasă din telefon: rămâne PIN-ul, iar rândul se poate opri
        lock.after = 0; Sensor.state = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED; leave(); back(); assertCovered(); quiet(1); assertFalse(has("key_bio")); unlock()
        click("lock_bio"); assertFalse(lock.bio)
    }

    /** Textul butonului, la fontul de sistem 1,3: niciun rând nu se rupe în mijlocul unui cuvânt. */
    private fun sensorKey(words: String) {
        RuntimeEnvironment.setFontScale(1.3f); Sensor.state = BiometricManager.BIOMETRIC_SUCCESS; old(); core.scope.launch { core.ready(screen = true); lock.bio = true }; until("pornită") { lock.bio }
        open(); val node = rule.onNodeWithTag("key_bio").fetchSemanticsNode()
        val l = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single(); val text = l.layoutInput.text.text
        assertEquals(words, (0 until l.lineCount).joinToString("|") { text.substring(l.getLineStart(it), l.getLineEnd(it)).trim() }.replace('\u00a0', ' '))
        assertTrue("încape: ${l.size} în ${node.size}", l.size.width <= node.size.width && l.size.height <= node.size.height)
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun sensorKeyFitsLargeText() = sensorKey("Amprentă|sau față")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun sensorKeyFitsLargeEnglishText() = sensorKey("Fingerprint|or face")

    // Ieșirea din aplicație cu fereastra senzorului deschisă: o închide Android, nu omul, deci nu e nimic de spus.
    @Test fun leavingWithTheSensorOpenIsNotAnError() {
        Sensor.state = BiometricManager.BIOMETRIC_SUCCESS; old(); open(); unlock(); lock.bio = true; leave(); back(); asked(1); sensor(stopped); says(REFUSED)
        rule.onNodeWithTag("key_bio").performClick(); asked(2); assertFalse("mesajul de dinainte", shown(REFUSED))
        // pe Android 15, „Acasă” dă același cod ca renunțarea, înainte sau după ce ecranul s-a oprit
        sensor(stopped); leave(); back(); quiet(2); assertFalse("răspunsul dinainte de oprire", shown(REFUSED))
        rule.onNodeWithTag("key_bio").performClick(); asked(3); leave(); sensor(stopped); back(); quiet(3); assertFalse("răspunsul de după oprire", shown(REFUSED)); assertCovered(); unlock()
    }

    // ---- PIN uitat ----

    private val server = FakeServer()
    private val key = aesKey()
    @Volatile private var who = "u1" to MAIL // al cui e codul
    @Volatile private var refuse: (Req) -> Pair<Int, String>? = { null }
    private fun calls(path: String) = server.requests.filter { it.path.startsWith(path) }
    private val sessions get() = SessionStore(File(ctx.filesDir, "session.bin")) { key }

    /** Telefon cu PIN și cont; [exp]: cât mai e bună sesiunea, în secunde, `null` = pierdută de tot; [row] = `false`: conectarea nu s-a încheiat, contul nu e (încă) în agendă; [base]: al cui e versiunea sincronizată. */
    private fun account(exp: Long? = 36_000, row: Boolean = true, base: String = "u1") {
        allowPatch(); AppCore.supaUrl = server.url; AppCore.sessionKey = { key }
        server.reply = { r -> refuse(r) ?: when {
            r.path.startsWith("/auth/v1/verify") -> if ("\"$CODE\"" !in r.body) 403 to """{"error_code":"otp_expired"}""" else 200 to """{"access_token":"acc2","refresh_token":"ref2","expires_in":36000,"user":{"id":"${who.first}","email":"${who.second}"}}"""
            r.path.startsWith("/auth/v1/token") -> 400 to """{"error_code":"refresh_token_not_found"}"""
            r.path.startsWith("/auth/") -> 200 to "{}"
            r.method == "GET" -> 200 to "[]"
            else -> 200 to """[{"rev":4}]"""
        } }
        old(state = if (!row) AGENDA else AGENDA.replace("\"onb\":true", "\"onb\":true,\"acct\":{\"p\":\"email\",\"e\":\"$MAIL\",\"n\":\"\",\"at\":1,\"v\":true}"))
        if (exp != null) sessions.save(Session("acc1", "ref1", System.currentTimeMillis() / 1000 + exp, "u1", MAIL))
        BaseStore(File(ctx.filesDir, "sync-base.json")).save(base, Sync.Base(3, StateStore(ctx.filesDir).load()))
    }
    private fun shown(t: String) = rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes(false).isNotEmpty()
    private fun askCode() { click("lock_forgot"); click("lock_send"); until("câmpul codului") { has("lock_code") } }
    private fun enterCode(c: String) { rule.onNodeWithTag("lock_code").performTextReplacement(c); click("lock_code_clear") }
    private fun cleared() { until("PIN șters") { !has("lock") }; assertFalse(lock.on.value); assertEquals("{}", file.readText()); assertTrue(titles() > 0); island("PIN-ul a fost șters. Îl poți seta din nou din Mai mult.") }

    @Test fun resetCodeClearsPin() {
        account(); open(); assertCovered(); type("0000"); says("PIN greșit."); click("lock_forgot")
        rule.onNodeWithText("Ai uitat PIN-ul?").assertExists(); assertTrue(shown("(an•••@exemplu.ro)")); assertFalse("adresa întreagă", shown(MAIL)); assertEquals(0, titles())
        click("lock_send"); until("câmpul codului") { has("lock_code") }
        assertEquals(Json.parseToJsonElement("""{"email":"$MAIL","data":{},"create_user":false,"gotrue_meta_security":{}}"""), Json.parseToJsonElement(calls("/auth/v1/otp").single().body))
        enterCode("123"); says("Codul are cel puțin 6 cifre."); enterCode("111111"); says("Codul nu e bun sau a expirat. Cere alt cod."); assertTrue(lock.locked && lock.on.value); assertEquals(0, titles())
        rule.onNodeWithTag("lock_code").performTextReplacement("482 915"); val saved = Bundle(); scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, saved) }
        leave(); back(); assertCovered(); rule.onNodeWithTag("lock_code").assertTextContains(CODE) // drumul până la e-mail și înapoi
        click("lock_code_clear"); cleared()
        assertEquals("acc2", core.supa.session.value!!.access); assertTrue(calls("/auth/").all { it.header("Authorization") == "Bearer ${BuildConfig.SB_KEY}" })
        assertTrue(CODE !in saved.toString() && MAIL !in saved.toString())
        assertEquals(emptyList<String>(), ShadowLog.getLogs().map { "${it.tag} ${it.msg} ${it.throwable}" }.filter { CODE in it || MAIL in it || "Dentist" in it })
        assertEquals(emptyList<String>(), ctx.dataDir.walkTopDown().filter { it.isFile && CODE in it.readBytes().decodeToString() }.map { it.name }.toList())
        leave(); back(); assertFalse(has("lock"))
    }

    // Fișierul PIN-ului e stricat și sesiunea pierdută: codul e singura ieșire care păstrează agenda.
    @Test fun resetWorksWithExpiredSessionAndUnreadablePin() {
        account(exp = -60); lock.let { runBlocking { it.load() } }; file.writeText("{rupt"); open(); assertCovered()
        type(PIN); says("Nu am putut citi PIN-ul salvat. Repornește telefonul; dacă tot nu merge, apasă „Am uitat PIN-ul”.")
        until("sesiunea refuzată") { core.supa.session.value == null }
        who = "u2" to MAIL; askCode(); enterCode(CODE); says(OTHER); assertTrue(lock.locked); assertEquals("se știe al cui e contul și fără sesiune", null, core.supa.session.value)
        who = "u1" to MAIL; enterCode(CODE); cleared(); assertEquals("u1", core.supa.session.value!!.userId)
    }

    @Test fun resetCodeOfOtherUserIsRefused() {
        account(); open(); val before = file.readText(); val session = File(ctx.filesDir, "session.bin").readBytes()
        askCode(); who = "u2" to MAIL; enterCode(CODE); says(OTHER)
        assertTrue(lock.locked && lock.on.value); assertEquals(before, file.readText()); assertEquals("acc1", core.supa.session.value!!.access); assertTrue(session.contentEquals(File(ctx.filesDir, "session.bin").readBytes()))
        click("lock_back"); assertCovered(); unlock()
    }

    // Nu se știe id-ul contului (nici sesiune, nici versiune sincronizată): rămâne adresa.
    @Test fun resetWithoutKnownUserChecksTheAddress() {
        account(exp = null); File(ctx.filesDir, "sync-base.json").delete(); open()
        askCode(); who = "u9" to "alt@exemplu.ro"; enterCode(CODE); says(OTHER); assertTrue(lock.locked); assertEquals(null, core.supa.session.value)
        who = "u9" to MAIL.uppercase(); enterCode(CODE); cleared()
    }

    // Reconectare oprită între cod și alegerea agendei: contul a ieșit din agendă, dar sesiunea e bună, iar versiunea sincronizată e a contului dinainte.
    @Test fun resetInTheMiddleOfReconnecting() {
        account(row = false, base = "u0"); open(); click("lock_forgot"); assertTrue(shown("(an•••@exemplu.ro)")); click("lock_send"); until("câmpul codului") { has("lock_code") }
        who = "u0" to MAIL; enterCode(CODE); says(OTHER); who = "u1" to MAIL; enterCode(CODE); cleared()
    }

    // Disc plin: codul a fost folosit, deci se reia doar ștergerea PIN-ului.
    @Test fun resetOnFullDiskNeedsNoOtherCode() {
        account(); open(); askCode(); val full = File(ctx.filesDir, "lock.json.new").also { File(it, "x").mkdirs() }
        enterCode(CODE); says("Nu am putut salva. Încearcă din nou."); assertTrue(lock.locked && lock.on.value)
        full.deleteRecursively(); leave(); now += 4 * 60_000; back(); click("lock_code_clear"); cleared(); assertEquals(1, calls("/auth/v1/verify").size)
    }

    // Altfel cine ia telefonul mai târziu ar scoate PIN-ul cu o singură atingere.
    @Test fun resetOnFullDiskIsForgottenAfterFiveMinutes() {
        account(); open(); askCode(); val full = File(ctx.filesDir, "lock.json.new").also { File(it, "x").mkdirs() }
        enterCode(CODE); says("Nu am putut salva. Încearcă din nou.")
        full.deleteRecursively(); leave(); now += 6 * 60_000; back(); click("lock_code_clear"); says("Codul nu e bun sau a expirat. Cere alt cod.")
        assertTrue(lock.locked && lock.on.value); assertCovered(); rule.onNodeWithTag("lock_code").assertTextContains("")
        click("lock_code_clear"); says("Codul are cel puțin 6 cifre."); assertTrue(lock.locked && lock.on.value)
        enterCode(CODE); cleared(); assertEquals(2, calls("/auth/v1/verify").size)
    }

    @Test fun resetOfflineIsExplained() {
        account(); open(); refuse = { r -> if (r.path.startsWith("/auth/")) 0 to "" else null }
        click("lock_forgot"); click("lock_send"); says("Nu am putut trimite codul. Verifică internetul."); assertFalse(has("lock_code"))
        assertTrue("ieșirea când nu se mai ajunge la cont", has("lock_wipe") && shown("Ce e deja salvat în cont rămâne acolo."))
        refuse = { null }; click("lock_send"); until("câmpul codului") { has("lock_code") }
        refuse = { r -> if (r.path.startsWith("/auth/")) 0 to "" else null }; enterCode(CODE); says("Nu am putut verifica codul. Verifică internetul."); assertTrue(lock.locked && lock.on.value)
        // Înapoi duce la PIN, nu afară din aplicație
        (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed(); settle(); title("Introdu PIN-ul"); assertCovered(); unlock()
    }

    @Test fun resetCooldown() {
        account(); open(); askCode(); click("lock_resend"); says("Poți cere alt cod peste 60 de secunde."); assertEquals(1, calls("/auth/v1/otp").size)
        wall = wall.plusSeconds(59); click("lock_resend"); says("Poți cere alt cod peste o secundă.")
        // după citirea e-mailului se ajunge direct la câmpul codului
        click("lock_back"); scenario!!.close(); open(); click("lock_forgot"); assertTrue(has("lock_code"))
        // și după ce Android a oprit aplicația: alt proces, cu ce a rămas pe disc
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); val next = AppCore(ctx, scope); var ready = false
        scope.launch { ready = next.ready() }; until("alt proces") { ready }; next.reset.open(); assertEquals(Reset.Step.CODE, next.reset.step); scope.cancel()
        wall = wall.plusSeconds(1); click("lock_resend"); until("al doilea cod") { calls("/auth/v1/otp").size == 2 }; says("Am trimis un cod nou")
        wall = wall.plusSeconds(61); refuse = { r -> if (r.path == "/auth/v1/otp") 429 to """{"error_code":"over_email_send_rate_limit"}""" else null }
        click("lock_resend"); says("Ai cerut prea multe coduri. Încearcă din nou peste un minut."); refuse = { null }; enterCode(CODE); cleared()
    }

    private val widget get() = ctx.getSharedPreferences("latimp_widget", Context.MODE_PRIVATE).getString("data", null).orEmpty()

    @Test fun wipeNeedsSecondPress() {
        old(); open(); click("lock_forgot"); assertFalse(has("lock_send"))
        assertTrue(shown("Fără cont, PIN-ul nu poate fi resetat.")); assertTrue("spune dinainte", shown("Aplicația se închide")); assertEquals(0, titles())
        rule.onNodeWithTag("lock_wipe").assertTextEquals("Șterge datele de pe telefon"); click("lock_wipe"); rule.onNodeWithTag("lock_wipe").assertTextEquals("Apasă din nou: se șterge tot")
        click("lock_wipe"); assertEquals("atingere dublă din greșeală", 0, Wiper.seen.size)
        click("lock_back"); wall = wall.plusSeconds(5); click("lock_forgot"); rule.onNodeWithTag("lock_wipe").assertTextEquals("Șterge datele de pe telefon"); click("lock_wipe"); assertEquals(0, Wiper.seen.size); assertTrue(file.exists())
        wall = wall.plusSeconds(1); click("lock_wipe"); until("șters") { Wiper.seen.size == 1 }
    }

    // O apăsare rămasă de dinainte nu are voie să șteargă tot la prima atingere.
    @Test fun wipeIsDisarmedByAnythingElse() {
        account(); open(); askCode()
        fun disarmed(what: String, other: () -> Unit) {
            wall = wall.plusSeconds(120); click("lock_wipe"); rule.onNodeWithTag("lock_wipe").assertTextEquals("Apasă din nou: se șterge tot")
            other(); settle(); rule.onNodeWithTag("lock_wipe").assertTextEquals("Șterge datele de pe telefon"); assertTrue(what, Wiper.seen.isEmpty())
        }
        disarmed("alt cod") { click("lock_resend"); says("Am trimis un cod nou") }
        disarmed("cod scris") { rule.onNodeWithTag("lock_code").performTextReplacement("111") }
        disarmed("cod verificat") { click("lock_code_clear"); says("Codul are cel puțin 6 cifre.") }
        disarmed("ieșirea din aplicație") { leave(); back() }
    }

    // Review Focus 3: la pornirea de după, copia veche și WebView-ul nu mai aduc nimic înapoi.
    @Test fun wipeEmptiesWidgetThenClearsData() {
        File(ctx.applicationInfo.dataDir, "app_webview").mkdirs(); old(); open(); until("widgetul scris") { rule.mainClock.advanceTimeBy(100); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); "2099" in widget || "Termen" in widget }
        val full = widget; Wiper.works = false; click("lock_forgot"); click("lock_wipe"); wall = wall.plusSeconds(1); click("lock_wipe")
        says("Nu am putut șterge datele. Încearcă din nou."); assertEquals(listOf("{}"), Wiper.seen.toList()); until("widgetul pus la loc") { widget == full }; assertTrue(lock.locked)
        Wiper.works = true; wall = wall.plusSeconds(1); click("lock_wipe"); wall = wall.plusSeconds(1); click("lock_wipe"); until("șters") { Wiper.seen.size == 2 }; assertEquals("{}", Wiper.seen.last()); assertEquals("{}", widget)
        scenario!!.close(); scenario = null; AppCore.readWeb = { error("nu mai are ce citi") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); val next = AppCore(ctx, scope); var ready = false
        scope.launch { ready = next.ready(screen = true) }; until("pornită din nou") { ready }
        assertFalse(next.lock.on.value); assertEquals("[]", next.app.state.value["items"].toString()); scope.cancel()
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
