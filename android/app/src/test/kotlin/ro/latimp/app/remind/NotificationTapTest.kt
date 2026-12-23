package ro.latimp.app.remind

import android.content.Intent
import android.os.BadParcelableException
import android.os.Looper
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.MainActivity
import ro.latimp.app.cloud.keystoreKey
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore

/** Atingerea notificării: deschide termenul în editare, o singură dată, fără să piardă ce era în lucru. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
class NotificationTapTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = RuntimeEnvironment.getApplication()
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun start() {
        AppCore.supaUrl = "http://127.0.0.1:1"
        LegacyImport(ctx.filesDir, StateStore(ctx.filesDir)).apply(mapOf("latimp.ln" to "1", "buzunar.v2" to
            """{"at":1,"nt":{"push":true},"items":[{"id":"aaa1111","g":"per","t":"prog","n":"Dentist","d":"2099-03-20"},{"id":"bbb2222","g":"per","t":"prog","n":"Vaccin","d":"2099-03-21"}]}"""))
    }
    @After fun stop() { scenario.close(); AppCore.supaUrl = BuildConfig.SB_URL; AppCore.sessionKey = ::keystoreKey }

    private fun tap(id: String?) = Intent(ctx, MainActivity::class.java).apply { if (id != null) putExtra(Notifier.ITEM, id) }
    /** Doar încărcarea trece pe alt fir; după ea totul e pe cel principal. */
    private fun open(i: Intent) {
        scenario = ActivityScenario.launch(i)
        val end = System.nanoTime() + 10_000_000_000
        while (rule.onAllNodesWithTag("tab_agenda").fetchSemanticsNodes(false).isEmpty()) { assertTrue("aplicația nu s-a încărcat", System.nanoTime() < end); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        settle()
    }
    private fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    /** Cu aplicația pornită: singleTask, deci `onNewIntent`. */
    private fun tapRunning(id: String) { scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, tap(id)) }; settle() }
    private fun sheetOf(name: String) = rule.onNodeWithTag("f_n").assertTextContains(name)
    private fun noSheet() = rule.onNodeWithTag("f_note").assertDoesNotExist()
    private fun cancel() { rule.onNodeWithText("Renunță").performScrollTo().performClick(); settle() }

    @Test fun tapOpensItem() {
        open(tap("aaa1111")); sheetOf("Dentist")
        cancel(); noSheet()
        rule.onNodeWithTag("tab_more").performClick()
        tapRunning("bbb2222"); sheetOf("Vaccin"); cancel()
        rule.onNodeWithTag("tab_agenda").assertIsSelected()
    }

    // Pornirea citește de pe disc pe alt fir, cât durează: termenul atins așteaptă.
    @Test fun slowStartStillOpensTheItem() {
        File(ctx.filesDir, "session.bin").writeBytes(ByteArray(64)); AppCore.sessionKey = { Thread.sleep(500); throw IOException("lent") }
        open(tap("aaa1111")); sheetOf("Dentist")
    }

    @Test fun missingItemOpensAgenda() {
        open(tap(null)); noSheet()
        rule.onNodeWithTag("tab_more").performClick()
        tapRunning("disparut"); noSheet(); rule.onNodeWithTag("tab_agenda").assertIsSelected()
    }

    @Test fun unsavedEditsWaitForTheirSheet() {
        open(tap("aaa1111"))
        rule.onNodeWithTag("f_n").performTextReplacement("Dentist nou")
        tapRunning("bbb2222"); sheetOf("Dentist nou") // ce ai scris rămâne
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); settle()
        sheetOf("Vaccin"); cancel(); noSheet()
        tapRunning("aaa1111"); sheetOf("Dentist nou")
        rule.onNodeWithTag("f_n").performTextReplacement("altceva")
        tapRunning("aaa1111"); sheetOf("altceva"); cancel(); noSheet() // același termen: deja deschis
    }

    @Test fun recreatedScreenDoesNotOpenItAgain() {
        open(tap("aaa1111")); cancel()
        scenario.recreate(); settle(); noSheet() // și după oprirea procesului: intentul vechi vine cu starea salvată
        scenario.close()
        open(tap("aaa1111").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)); noSheet() // din Recente
    }

    // Afișată de Android dintr-un mesaj FCM: datele mesajului vin ca extra ale intentului de pornire.
    @Test fun tapOnServerNotificationOpensItOnce() {
        fun fcm(id: String) = Intent(Intent.ACTION_MAIN).setClass(ctx, MainActivity::class.java).addCategory(Intent.CATEGORY_LAUNCHER).putExtra("google.message_id", "0:1").putExtra("tag", "lt-1~$id~g").putExtra("it", id)
        open(fcm("aaa1111")); sheetOf("Dentist"); cancel(); noSheet()
        scenario.recreate(); settle(); noSheet()
        scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, fcm("bbb2222")) }; settle(); sheetOf("Vaccin"); cancel(); noSheet()
        // rezumatele nu au termen; orice altceva nu e un id
        rule.onNodeWithTag("tab_more").performClick()
        for (bad in listOf("", "a", "../aaa1111", "aaa1111 ", "x".repeat(5000))) { scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, fcm(bad)) }; settle(); noSheet(); rule.onNodeWithTag("tab_more").assertIsSelected() }
    }

    // Ecranul e pornit și de alte aplicații: extra stricate nu au voie să-l închidă.
    @Test fun malformedExtrasAreIgnored() {
        open(tap(null))
        val bad = object : Intent(ctx, MainActivity::class.java) { override fun getStringExtra(name: String?): String? = throw BadParcelableException("probă") }
        scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, bad) }
        settle(); noSheet(); rule.onNodeWithTag("tab_agenda").assertIsSelected()
    }

    // Permisiunea dată aplicației vechi rămâne a pachetului: la pornire nu se cere nimic.
    @Test fun startDoesNotAskForPermission() {
        open(tap(null)); scenario.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
    }
}
