package ro.latimp.app.inbox

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.text.SpannableString
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.agenda.CardFlash
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.remind.Notifier

private const val BILL = "Factura Enel, total de plată 214,37 lei, scadentă 15.12.2099"
private const val OTHER = "Factura Digi, total de plată 50 lei, scadentă 20.12.2099"
private const val WAIT = "Am primit textul. Îl deschid după ce termini aici."
private val DATA = mapOf("latimp.ln" to "1", "buzunar.v2" to
    """{"at":1,"nt":{"push":true},"items":[{"id":"aaa1111","g":"per","t":"prog","n":"Dentist","d":"2099-03-20"},{"id":"bbb2222","g":"per","t":"prog","n":"Vaccin","d":"2099-03-21"},{"id":"eee3333","g":"sub","t":"sub","n":"Exemplu","p":5,"c":"m","d":"2099-03-22","ex":1}]}""")

/** Textul din „Partajează” și din meniul „+”: se deschide o dată, nu pierde ce era în lucru și nu rămâne nicăieri până la „Salvează”. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class InboxShareTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = RuntimeEnvironment.getApplication()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun start() {
        AppCore.supaUrl = "http://127.0.0.1:1"
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(DATA)
    }
    @After fun stop() { scenario.close(); AppCore.supaUrl = BuildConfig.SB_URL; AppCore.readWeb = { LegacyImport.readWebStorage(it) } }

    private fun share(text: CharSequence?, subject: String? = null, type: String = "text/plain") = Intent(Intent.ACTION_SEND).setClass(ctx, MainActivity::class.java).setType(type).apply {
        if (text != null) putExtra(Intent.EXTRA_TEXT, text)
        if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    private fun tap(id: String) = Intent(ctx, MainActivity::class.java).putExtra(Notifier.ITEM, id)
    private fun loaded() = rule.onAllNodesWithTag("tab_agenda").fetchSemanticsNodes(false).isNotEmpty()
    private fun await() {
        val end = System.nanoTime() + 10_000_000_000
        while (!loaded()) { assertTrue("aplicația nu s-a încărcat", System.nanoTime() < end); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        settle()
    }
    private fun open(i: Intent = Intent(ctx, MainActivity::class.java)) { scenario = ActivityScenario.launch(i); await() }
    private fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    /** Cu aplicația pornită: singleTask, deci `onNewIntent`. */
    private fun send(i: Intent) { scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, i) }; settle() }
    private fun field() = rule.onNodeWithTag("inbox_text")
    private fun fieldText() = field().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
    private fun noInbox() = field().assertDoesNotExist()
    private fun press(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }
    private fun island(t: String) = rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true)
    private fun state() = (ctx as LatimpApp).core.app.state.value
    private fun items() = state()["items"]!!.jsonArray.map { it.jsonObject }
    private fun filesWith(t: String) = ctx.dataDir.walkTopDown().filter { it.isFile && t in it.readBytes().decodeToString() }.toList()
    private fun JsonObject.s(k: String) = get(k)?.jsonPrimitive?.content

    @Test fun sharedTextOpensOnce() {
        open(share(BILL)); assertEquals(BILL, fieldText())
        scenario.recreate(); settle(); assertEquals(BILL, fieldText()) // limba sau mărimea textului schimbată cu foaia deschisă
        press("Renunță"); noInbox()
        scenario.recreate(); settle(); noInbox()
        send(share(BILL)); assertEquals(BILL, fieldText()) // același text, trimis din nou
        send(share(OTHER)); assertEquals(OTHER, fieldText()) // al doilea, fără să fi umblat la primul: ca pe site, cel nou
        press("Renunță"); noInbox()
        scenario.close()
        open(share(BILL).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)); noInbox() // din Recente
    }

    @Test fun shareTargetIsPlainText() {
        open()
        fun offered(type: String) = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_SEND).setType(type).setPackage(ctx.packageName), 0).map { it.activityInfo.name }
        assertEquals(listOf(MainActivity::class.java.name), offered("text/plain")); assertEquals(emptyList<String>(), offered("image/png"))
    }

    @Test fun subjectAndBodyAreJoined() {
        open(share("Total 50 lei\n", "Factura Digi")); assertEquals("Factura Digi\nTotal 50 lei", fieldText())
        send(share(null, "Doar subiect")); assertEquals("Doar subiect", fieldText())
        send(share(SpannableString("Text formatat"))); assertEquals("Text formatat", fieldText())
        send(share("x".repeat(300_000))); assertEquals(4000, fieldText()!!.length)
        rule.onNodeWithText("nu am găsit-o").assertExists()
    }

    @Test fun emptyShareIsIgnored() {
        open(share(" \n ")); noInbox()
        rule.onNodeWithTag("tab_more").performClick()
        for (i in listOf(share(null), share("", ""), share("\u0000 "), share(BILL, type = "image/png"), Intent(ctx, MainActivity::class.java).putExtra(Intent.EXTRA_TEXT, BILL))) {
            send(i); noInbox(); rule.onNodeWithTag("tab_more").assertIsSelected()
        }
    }

    @Test fun noDateDisablesSave() {
        open(share("Programare la dentist"))
        rule.onNodeWithText("nu am găsit-o").assertExists(); rule.onNodeWithText("Sănătate · Stomatolog").assertExists(); rule.onNodeWithText("la 6 luni").assertExists()
        rule.onNodeWithText("Salvează").assertIsNotEnabled(); rule.onNodeWithText("Modifică").assertIsEnabled()
        field().performTextReplacement(BILL); settle(); rule.onNodeWithText("Salvează").assertIsEnabled(); rule.onNodeWithText("214 lei").assertExists(); rule.onNodeWithText("lunar").assertExists()
        field().performTextReplacement("Factura Enel 15.12.126"); settle() // site-ul citește anul 126, dată pe care formularul n-o primește
        rule.onNodeWithText("nu am găsit-o").assertExists(); rule.onNodeWithText("Salvează").assertIsNotEnabled()
        press("Modifică"); rule.onNodeWithText("AAAA-LL-ZZ").assertExists()
    }

    @Test fun saveAddsOneItemAndHighlights() {
        open(); rule.onNodeWithTag("tab_more").performClick()
        send(share(BILL))
        val save = rule.onNodeWithText("Salvează").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { save(); save() } // atins de două ori înainte să dispară foaia
        val x = items().single { it.s("n") == "Enel" }
        val flashed = (1..16).any { rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); rule.onAllNodesWithTag("card_" + x.s("id")).fetchSemanticsNodes().any { it.config.getOrNull(CardFlash) == true } }
        assertTrue("cardul trebuia să clipească", flashed)
        rule.mainClock.autoAdvance = true; settle()
        noInbox(); rule.onNodeWithTag("tab_agenda").assertIsSelected(); island("Am adăugat Curent · Enel").assertExists()
        assertEquals(listOf("fac", "cur", "2099-12-15", "214.37"), listOf("g", "t", "d", "p").map { x.s(it) })
        assertEquals(listOf("Dentist", "Vaccin", "Enel"), items().map { it.s("n") }) // exemplele ies, ca pe site
    }

    // Pe site mașina o pune `roll()` la prima desenare, deci titlul o are deja.
    @Test fun savedCarTermGetsACarAndNoEmptyPrice() {
        open(share("Polița RCA expiră pe 15.12.2099")); press("Salvează")
        val x = items().last()
        assertFalse("p" in x); assertEquals(state()["cars"]!!.jsonArray.single().jsonObject.s("id"), x.s("car"))
        island("Am adăugat RCA · Mașina mea").assertExists()
    }

    // Serverul nu primește NUL în stare: un singur termen cu el ar opri copia întregii agende.
    @Test fun savedTermHasNoNul() {
        open(share("Vizita\u0000 la notar\nhttps://a.ro/\u0000x 15.12.2099\u0000")); press("Salvează")
        assertEquals(listOf("Vizita la notar", "https://a.ro/x"), items().last().let { listOf(it.s("n"), it.s("note")) })
    }

    @Test fun editOpensPrefilledForm() {
        open(share(BILL)); press("Modifică")
        noInbox(); rule.onNodeWithText("Termen nou").assertExists()
        rule.onNodeWithTag("f_n").assertTextContains("Enel"); rule.onNodeWithTag("f_p").assertTextContains("214.37"); rule.onNodeWithText("2099-12-15").assertExists()
        assertEquals(3, items().size) // nimic salvat până la „Salvează”
        press("Salvează"); assertEquals("Enel", items().last().s("n"))
    }

    @Test fun shareWaitsForOpenForm() {
        open(tap("aaa1111")); rule.onNodeWithTag("f_n").performTextReplacement("Dentist nou")
        send(share(BILL)); noInbox()
        rule.onNodeWithTag("f_n").assertTextContains("Dentist nou"); island(WAIT).assertExists(); rule.onNodeWithTag("sheet_note").assertTextContains(WAIT)
        press("Salvează"); assertEquals("Dentist nou", items().first().s("n")); assertEquals(BILL, fieldText()); rule.onNodeWithTag("sheet_note").assertDoesNotExist()
        // și ce ai scris chiar în foaia mesajului
        field().performTextReplacement("scris de mână"); send(share(OTHER)); assertEquals("scris de mână", fieldText())
        press("Renunță"); assertEquals(OTHER, fieldText()); press("Renunță"); noInbox()
    }

    // Una peste alta n-ar mai lăsa-o pe prima la îndemână.
    @Test fun tapAndShareOpenOneAtATime() {
        open(share(BILL)); send(tap("bbb2222")); assertEquals(BILL, fieldText()); rule.onNodeWithTag("f_n").assertDoesNotExist()
        press("Renunță"); noInbox(); rule.onNodeWithTag("f_n").assertTextContains("Vaccin")
        send(tap("aaa1111")); send(share(OTHER)); press("Renunță")
        rule.onNodeWithTag("f_n").assertTextContains("Dentist"); noInbox(); press("Renunță")
        rule.onNodeWithTag("f_n").assertDoesNotExist(); assertEquals(OTHER, fieldText())
    }

    private fun oldAppWaiting(read: suspend () -> Map<String, String>?) {
        ctx.filesDir.listFiles()!!.forEach { it.deleteRecursively() } // ca înainte de prima deschidere după actualizare
        File(ctx.applicationInfo.dataDir, "app_webview").mkdirs(); AppCore.readWeb = { read() }
    }

    @Test fun shareWaitsForImport() {
        val old = CompletableDeferred<Map<String, String>?>(); oldAppWaiting { old.await() }
        scenario = ActivityScenario.launch(share(BILL))
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertFalse(loaded()); noInbox()
        old.complete(DATA); await()
        assertEquals(BILL, fieldText()); press("Salvează"); assertEquals(listOf("Dentist", "Vaccin", "Enel"), items().map { it.s("n") })
    }

    @Test fun shareAfterFailedImportWritesNothing() {
        oldAppWaiting { null }; open(share(BILL)); noInbox()
        rule.onNodeWithText("Se încarcă…").assertExists()
        island("Nu am putut încărca agenda. Repornește aplicația și trimite textul din nou.").assertExists()
        assertFalse(StateStore(ctx.filesDir).exists()); assertEquals(emptyList<File>(), filesWith("Enel"))
    }

    // Bara „Anulează” e sub foi: cât se vede, textul nu se pune peste ea.
    @Test fun shareWaitsForUndo() {
        fun deleteWhileSharing() {
            send(tap("aaa1111")); send(share(BILL))
            press("Șterge"); press("Apasă din nou ca să ștergi"); noInbox()
            rule.mainClock.advanceTimeBy(400); settle()
            assertEquals(listOf("bbb2222", "eee3333"), items().map { it.s("id") }); noInbox()
        }
        open(); deleteWhileSharing()
        rule.onNodeWithText("Anulează").performClick(); settle()
        assertEquals("aaa1111", items().first().s("id")); assertEquals(BILL, fieldText()); press("Renunță")
        deleteWhileSharing()
        rule.mainClock.advanceTimeBy(6000); settle()
        rule.onNodeWithText("Anulează").assertDoesNotExist(); assertEquals(BILL, fieldText())
    }

    @Test fun shareWaitsForNotificationQuestion() {
        ctx.filesDir.listFiles()!!.forEach { it.deleteRecursively() }
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(mapOf("buzunar.v2" to """{"at":1,"items":[]}"""))
        open(share(BILL)); press("Modifică"); send(share(OTHER))
        press("Salvează"); assertEquals("Enel", items().single().s("n")); noInbox()
        rule.mainClock.advanceTimeBy(600); settle()
        rule.onNodeWithText("Vrei să-ți amintim la timp?").assertExists(); noInbox(); rule.onNodeWithTag("sheet_note").assertTextContains(WAIT)
        rule.onNodeWithTag("prm_later").performScrollTo().performClick(); settle()
        rule.onNodeWithTag("prm_later").assertDoesNotExist(); assertEquals(OTHER, fieldText())
    }

    @Test fun menuOpensEmptySheet() {
        open(); rule.onNodeWithContentDescription("Adaugă un termen").performClick()
        rule.onNodeWithText("Din mesaj sau e-mail").performClick(); settle()
        assertEquals("", fieldText()); rule.onNodeWithText("Salvează").assertDoesNotExist(); press("Închide"); noInbox()
    }

    @Test fun sharedTextIsNotKept() {
        val secret = "cuvantulsecret"
        open(share("$secret 15.12.2099")); assertEquals("$secret 15.12.2099", fieldText())
        val saved = Bundle(); scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, saved) }
        assertTrue("starea salvată trebuia să se poată citi: $saved", "AGENDA" in saved.toString()); assertFalse(secret in saved.toString())
        assertTrue(filesWith("Dentist").isNotEmpty()); assertEquals(emptyList<File>(), filesWith(secret))
        assertEquals(emptyList<String>(), ShadowLog.getLogs().filter { secret in "${it.msg} ${it.throwable}" }.map { it.tag })
    }
}
