package ro.latimp.app.remind

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 16)
private const val RCA = """{"id":"rca1111","g":"auto","t":"rca","n":"Dacia","d":"2027-01-25","rep":12}"""
private const val EXAMPLE = """{"id":"exe1111","g":"sub","t":"sub","n":"Exemplu","p":1,"c":"m","d":"2026-12-28","ex":true}"""
private const val DENTIST = """{"id":"den1111","g":"per","t":"prog","n":"Dentist","d":"2026-12-23"}"""

/** Ecranul Notificări, bannerul, întrebarea după primul termen și linia „Memento” din formular, prin [Shell], cu [Notifier] adevărat. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3600dp") // tot ecranul încape: `performScrollTo` ar duce butonul de jos sub bara plutitoare
class NotifTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val manager get() = shadowOf(ctx.getSystemService(NotificationManager::class.java))
    private lateinit var app: AppState
    private lateinit var notifier: Notifier
    private var writes = 0
    private var plans = 0
    private var time = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ZoneId.systemDefault()).toInstant()

    /** [on]: notificările pornite pe telefon, cu permisiunea dată. */
    private fun start(items: String = RCA, nt: String = "", more: String = "", on: Boolean = true, mail: Boolean = false, font: Float = 1f) {
        val store = StateStore(folder.root)
        store.save(LtState.parse("""{"at":1,"onb":true,"nl":${time.toEpochMilli()},"cars":[],"items":[$items],"nt":{"d":7,"h":"09:00","push":$on,"ask":"x"$nt}$more}"""))
        val li = LegacyImport(folder.root, store); li.apply(emptyMap())
        app = AppState(store, li); app.load(TODAY)
        notifier = Notifier(ctx) { app.state.value }
        notifier.here = on
        if (on) shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) { LtTheme {
            val s by app.state.collectAsState()
            Shell(s, TODAY, true, 0, onUpdate = { f -> app.update { cur -> f(cur)?.also { writes++ } } }, clock = { time.toEpochMilli() }, notifier = notifier, onPlan = { plans++ }, mailRem = mail)
        } } }
        settle(); writes = 0
    }
    private fun settle(ms: Long = 1000) { shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun open() { rule.onNodeWithTag("tab_more").performClick(); rule.onNodeWithTag("ntf_open").performScrollTo().performClick(); settle(50) }
    private fun tag(t: String) = rule.onNodeWithTag(t)
    private fun tap(t: String) { tag(t).performScrollTo().performClick(); settle(50) }
    private fun text(t: String, sub: Boolean = false) = rule.onNodeWithText(t, substring = sub, useUnmergedTree = true)
    private fun nt(k: String) = (app.state.value["nt"]!!.jsonObject[k] as? JsonPrimitive)?.content
    private fun history() = app.state.value["nh"]!!.jsonArray.map { it.jsonObject }
    private fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle(50) }
    @Suppress("DEPRECATION")
    private fun answer(ok: Boolean) {
        rule.activityRule.scenario.onActivity { a ->
            val r = shadowOf(a).lastRequestedPermission
            if (ok) shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            a.onRequestPermissionsResult(r.requestCode, r.requestedPermissions, intArrayOf(if (ok) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED))
        }
        settle(100)
    }
    private fun asked(): Boolean { var r = false; rule.activityRule.scenario.onActivity { r = shadowOf(it).lastRequestedPermission?.requestedPermissions?.contains(Manifest.permission.POST_NOTIFICATIONS) == true }; return r }
    private fun comeBack() { rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED); rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); settle() }

    @Test fun moreRowShowsTheSummary() {
        start(nt = ""","rep":true,"n":3,"i":2""")
        rule.onNodeWithTag("tab_more").performClick()
        tag("ntf_open").assertTextContains("3 memento-uri, primul cu o săptămână înainte, la 09:00")
    }

    @Test fun daysAndHourWriteOnce() {
        start(); open()
        tag("nt_d").performTextReplacement("10"); tag("nt_d").performImeAction(); settle(50)
        assertEquals("10", nt("d")); assertEquals(1, writes)
        tap("nt_d_3"); assertEquals("3", nt("d")); assertEquals(2, writes); tag("nt_d_3").assertIsSelected()
        tap("nt_d_3"); assertEquals(2, writes)
        tap("nt_hh"); rule.onNodeWithText("18").performClick(); settle(50)
        assertEquals("18:00", nt("h")); assertEquals(3, writes)
        tap("nt_mm"); rule.onNodeWithText("35").performClick(); settle(50)
        assertEquals("18:35", nt("h")); assertEquals(4, writes)
        // ce e scris în câmp nu se pierde la ieșirea din ecran fără „Gata”
        tag("nt_d").performTextReplacement("400"); tap("ntf_back")
        assertEquals("365", nt("d")); assertEquals(5, writes)
    }

    // Ora vine din două liste, deci una greșită poate fi doar în datele preluate: se arată 09:00 și nu se scrie nimic până la o alegere.
    @Test fun invalidHourIsRefused() {
        start(nt = ""","h":"25:99""""); open()
        tag("nt_hh").assertTextContains("09"); tag("nt_mm").assertTextContains("00"); assertEquals(0, writes)
        tap("nt_mm"); rule.onNodeWithText("15").performClick(); settle(50)
        assertEquals("09:15", nt("h"))
    }

    @Test fun repeatShowsHowItLooks() {
        start(); open()
        tag("nt_n_more").assertDoesNotExist()
        text("Pentru un termen pe 2 ian. primești:").assertExists()
        text("sâm., 26 dec., 09:00").assertExists()
        tag("nt_rep").assertIsOff(); tap("nt_rep"); tag("nt_rep").assertIsOn(); assertEquals("true", nt("rep"))
        text("Până la termen încap doar 2 memento-uri la intervalul ales.").assertExists() // 3 memento-uri la 7 zile, din 7 zile
        tap("nt_i_2"); tap("nt_n_more"); assertEquals("4", nt("n")); assertEquals("2", nt("i"))
        for (t in listOf("cu o săptămână înainte", "cu 5 zile înainte", "cu 3 zile înainte", "cu o zi înainte")) text(t).assertExists()
        text("încap doar", true).assertDoesNotExist()
        tap("nt_day"); text("în ziua termenului").assertExists()
        tap("nt_n_less"); tap("nt_n_less"); tag("nt_n_less").assertIsNotEnabled(); assertEquals("2", nt("n"))
    }

    @Test fun messagesHaveTheirOwnSwitches() {
        start(); open()
        for (k in listOf("smart", "mr", "news")) { tag("nt_$k").assertIsOn(); tap("nt_$k"); assertEquals("false", nt(k)); tap("nt_$k"); assertEquals("true", nt(k)) }
        tag("nt_wk").assertIsOff(); tap("nt_wk"); assertEquals("true", nt("wk"))
    }

    @Test fun pauseUntilDateAndResume() {
        start(); open()
        tap("ntf_pause_3")
        assertEquals("2026-12-19", app.state.value["np"]!!.jsonPrimitive.content)
        text("Până la 19 dec. Cele de până atunci nu mai apar.").assertExists()
        tap("ntf_back"); tag("ntf_open").assertTextContains("În pauză până la 19 dec."); tap("ntf_open")
        tap("ntf_resume"); assertEquals("", app.state.value["np"]!!.jsonPrimitive.content)
        tag("ntf_pause_3").assertExists()
        // ziua din pauză rămâne inclusiv
        rule.runOnIdle { app.update { JsonObject(it + ("np" to JsonPrimitive("2026-12-16"))) } }; tag("ntf_resume").assertExists()
        rule.runOnIdle { app.update { JsonObject(it + ("np" to JsonPrimitive("2026-12-15"))) } }; tag("ntf_resume").assertDoesNotExist()
    }

    @Test fun historyShowsAndClears() {
        val ms = time.toEpochMilli()
        start(more = ""","nh":[{"t":"RCA · Dacia","b":"Termenul e mâine, pe 17 dec.","ts":${ms - 180_000}},{"t":"Dentist","b":"A expirat pe 1 dec. Și încă un lucru.","ts":${ms - 5 * 3_600_000}},{"t":"Vechi","b":"text","ts":${ms - 3 * 86_400_000}}]"""); open()
        text("RCA · Dacia").assertExists(); text("Termenul e mâine, pe 17 dec.").assertExists(); text("acum 3 min").assertExists(); text("acum 5 h").assertExists(); text("13 dec.").assertExists()
        tap("ntf_clear"); assertTrue(history().isEmpty()); text("Nicio notificare încă.").assertExists()
    }

    @Test fun bannerShowsMissedOnceAndKeepsHistory() {
        val muted = """{"id":"mut1111","g":"per","t":"prog","n":"Mut","d":"2026-12-23","mu":true}"""
        val yesterday = time.minusSeconds(86_400).toEpochMilli()
        start(items = "$DENTIST,$muted", more = ""","nl":$yesterday""")
        tag("banner").assertTextContains("Dentist").assertTextContains("Termenul e în 7 zile, pe 23 dec.").assertTextContains("LaTimp · acum")
        assertEquals(listOf("Dentist"), history().map { it["t"]!!.jsonPrimitive.content })
        settle(8000); tag("banner").assertDoesNotExist()
        comeBack(); tag("banner").assertDoesNotExist(); assertEquals(1, history().size)
        time = LocalDateTime.of(2026, 12, 16, 12, 0).atZone(ZoneId.systemDefault()).toInstant()
        comeBack(); tag("banner").assertDoesNotExist(); assertEquals(time.toEpochMilli().toString(), app.state.value["nl"]!!.jsonPrimitive.content)
    }

    @Test fun bannerTapOpensAgenda() {
        start(items = DENTIST, more = ""","nl":${time.minusSeconds(86_400).toEpochMilli()}""")
        rule.onNodeWithTag("tab_more").performClick(); tag("banner").performClick(); settle(50)
        tag("banner").assertDoesNotExist(); tag("tab_agenda").assertIsSelected()
    }

    // Istoricul rămâne în română, ca pe site; ecranul îl arată în limba telefonului.
    @Test @Config(sdk = [35], qualifiers = "en-w360dp-h3600dp") fun bannerAndHistoryAreEnglish() {
        val ms = time.toEpochMilli()
        start(items = """{"id":"cur1111","g":"fac","t":"cur","n":"Enel","d":"2026-12-23"}""", more = ""","nl":${ms - 86_400_000},"nh":[{"t":"Dentist","b":"Termenul e azi. Și încă 2 termene.","ts":$ms},{"t":"Altul","b":"A expirat pe 1 dec.","ts":$ms}]""")
        tag("banner").assertTextContains("Electricity · Enel").assertTextContains("Due in 7 days, on 23 Dec.")
        assertEquals("Curent · Enel", history()[0]["t"]!!.jsonPrimitive.content); assertEquals("Termenul e în 7 zile, pe 23 dec.", history()[0]["b"]!!.jsonPrimitive.content)
        settle(8000); open()
        text("Electricity · Enel").assertExists(); text("Due today. And 2 more.").assertExists(); text("Expired on 1 Dec.").assertExists()
        text("1 week before").assertExists()
    }

    @Test fun turningOnAsksPermission() {
        start(on = false); open()
        assertFalse(asked()); tag("ntf_phone_state").assertDoesNotExist()
        tap("ntf_phone_on"); assertTrue(asked()); assertEquals(PushState.Off, notifier.state())
        answer(true)
        assertEquals(PushState.On, notifier.state()); assertEquals("true", nt("push")); assertEquals(1, plans)
        tag("ntf_phone_state").assertExists(); text("Memento-urile sunt programate pe acest telefon și sună chiar și fără internet.").assertExists()
        tap("ntf_phone_off"); assertEquals("false", nt("push")); assertFalse(notifier.here); assertEquals(2, plans)
        tag("ntf_phone_on").assertExists()
    }

    @Test fun deniedLinksToSystemSettings() {
        start(on = false); open()
        tap("ntf_phone_on"); answer(false)
        assertEquals("false", nt("push")); assertFalse(notifier.here)
        rule.onNode(hasText("Notificările sunt blocate pentru LaTimp. Le pornești din setările telefonului.") and hasAnyAncestor(hasTestTag("ntf_screen")), useUnmergedTree = true).assertExists()
        tap("ntf_phone_settings")
        val i = shadowOf(ctx).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, i.action); assertEquals(ctx.packageName, i.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); comeBack() // permise din setări: ce ai cerut se duce la capăt
        assertEquals(PushState.On, notifier.state()); tag("ntf_phone_state").assertExists()
        manager.setNotificationsEnabled(false); comeBack() // oprite din setări: ecranul spune adevărul
        tag("ntf_phone_settings").assertExists(); tag("ntf_phone_state").assertDoesNotExist()
    }

    // Până la Android 12 nu există cerere de permisiune: dacă sunt oprite din setări, doar setările ajută.
    @Test @Config(sdk = [30], qualifiers = "ro-w360dp-h3600dp") fun olderAndroidTurnsOnWithoutAsking() {
        start(on = false); open(); manager.setNotificationsEnabled(false)
        tap("ntf_phone_on"); assertFalse(notifier.here); tag("ntf_phone_settings").assertExists()
        manager.setNotificationsEnabled(true); comeBack(); assertEquals(PushState.On, notifier.state())
    }

    @Test fun testNotificationComesAtOnce() {
        start(on = false); open()
        tap("ntf_test"); assertTrue(manager.allNotifications.isEmpty())
        shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); tap("ntf_phone_on")
        tap("ntf_test"); assertEquals("Aceasta este o notificare de test.", manager.allNotifications.single().extras.getCharSequence("android.text").toString())
    }

    @Test fun emailRowFollowsServerSwitch() {
        start(more = ""","acct":{"p":"email","e":"ana@test.ro"}""", mail = true); open()
        tag("nt_mail").assertIsOff().assertTextContains("La ana@test.ro, la aceeași oră ca memento-urile.")
        tap("nt_mail"); assertEquals("true", nt("mail")); tag("nt_mail").assertIsOn()
        tap("nt_mail"); assertEquals("false", nt("mail"))
    }
    @Test fun emailRowIsHiddenByDefault() { start(more = ""","acct":{"p":"email","e":"ana@test.ro"}"""); open(); tag("nt_mail").assertDoesNotExist() }

    @Test fun backReturnsToMore() {
        start(); open(); tag("ntf_title").assertExists()
        back(); tag("ntf_title").assertDoesNotExist(); tag("ntf_open").assertExists(); tag("tab_more").assertIsSelected()
        tap("ntf_open"); tap("ntf_back"); tag("ntf_open").assertExists()
        tap("ntf_open"); rule.onNodeWithTag("tab_more").performClick(); settle(50); tag("ntf_open").assertExists() // atingerea filei
        tap("ntf_open"); rule.onNodeWithTag("tab_agenda").performClick(); rule.onNodeWithTag("tab_more").performClick(); settle(50); tag("ntf_open").assertExists()
        back(); tag("tab_agenda").assertIsSelected()
    }

    @Test fun testInAnHourSchedulesAndCancels() {
        start(); open()
        tap("ntf_hour_set")
        assertEquals(time.plusSeconds(3600), Instant.parse(nt("test"))); text("Programat la 11:00. Închide aplicația și așteaptă-l.").assertExists()
        tap("ntf_hour_cancel"); assertNull(nt("test")); tag("ntf_hour_set").assertExists()
        tap("ntf_phone_off"); tag("ntf_hour_set").assertIsNotEnabled(); text("Pornește întâi notificările sau e-mailul, mai sus.").assertExists()
    }

    @Test fun primeAsksOnceAfterFirstItem() {
        start(items = EXAMPLE, nt = ""","ask":""""", on = false)
        openDayAndSave("Ana")
        text("Vrei să-ți amintim la timp?").assertExists(); assertEquals("2026-12-16", nt("ask")); text("„Ana”", true).assertExists()
        tap("prm_later"); tag("prm_later").assertDoesNotExist()
        rule.runOnIdle { app.update { JsonObject(it + ("items" to JsonArray(it["items"]!!.jsonArray.take(1)))) } } // rămâne doar exemplul
        openDayAndSave("Vlad", "2026-12-21"); assertEquals(2, app.state.value["items"]!!.jsonArray.size); tag("prm_later").assertDoesNotExist()
    }
    @Test fun primeYesAsksPermission() {
        start(items = EXAMPLE, nt = ""","ask":""""", on = false); openDayAndSave("Ana")
        assertFalse(asked()); tap("prm_yes"); assertTrue(asked()); answer(true); assertEquals(PushState.On, notifier.state())
    }
    @Test fun primeStaysQuietWhenRemindersAreOn() { start(items = EXAMPLE, nt = ""","ask":"""""); openDayAndSave("Ana"); tag("prm_later").assertDoesNotExist(); assertEquals("", nt("ask")) }

    /** Termen nou din calendar, ca data să fie deja aleasă. */
    private fun openDayAndSave(name: String, day: String = "2026-12-20") {
        tap("tb_month"); tap("cday_$day"); tap("cal_empty_add"); settle(300)
        tag("f_n").performScrollTo().performTextReplacement(name); tag("f_p").performScrollTo().performTextReplacement("5")
        rule.onNodeWithText("Salvează").performScrollTo().performClick(); settle(1500)
    }

    @Test fun formLineTellsTheRoute() {
        start(on = false)
        rule.onNodeWithTag("more_rca1111").performScrollTo().performClick(); rule.onNodeWithTag("more_edit").performClick(); settle(300)
        tag("rem_line").performScrollTo(); text("Memento: doar când deschizi aplicația, 30 zile înainte, 7 zile înainte, la 09:00.").assertExists()
        tap("rem_line_on"); answer(true) // foaia rămâne deschisă, cu ce ai scris în ea
        text("Memento: notificare pe telefon, 30 zile înainte, 7 zile înainte, la 09:00.").assertExists(); tag("rem_line_on").assertDoesNotExist()
        tap("f_mu"); tag("rem_line").assertDoesNotExist()
    }

    @Test fun cardSaysWhenRemindersStayInTheApp() {
        start(items = "$DENTIST,$RCA", on = false)
        rule.onAllNodesWithText("memento doar în aplicație", useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(1, it.size) } // RCA e peste 40 de zile
        shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); open(); tap("ntf_phone_on"); rule.onNodeWithTag("tab_agenda").performClick(); settle(300)
        text("memento doar în aplicație").assertDoesNotExist()
    }

    @Test fun islandPanelOpensNotifications() {
        start(items = DENTIST)
        tag("island").performClick(); settle(300)
        rule.onNode(hasText("Memento: cu o săptămână înainte, la 09:00.") and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).assertExists()
        tag("island_reminder").performClick(); settle(300); tag("ntf_title").assertExists()
    }

    /** Tot ecranul, cu toate secțiunile pline. */
    private fun full(font: Float) {
        val ms = time.toEpochMilli()
        start(nt = ""","rep":true,"n":10,"i":1,"d":9,"day":true""", more = ""","acct":{"p":"email","e":"un.nume.destul.de.lung@exemplu.test.ro"},"nh":[{"t":"Asigurare locuință · apartamentul din oraș","b":"Termenul e în 7 zile, pe 23 dec. Și încă 12 termene.","ts":$ms}]""", mail = true, font = font); open()
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun everyTargetIs48dp() {
        full(1f)
        val small = rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("ntf_screen"))).fetchSemanticsNodes().filter { n -> with(n.layoutInfo.density) { n.size.height.toDp() < 47.9.dp || n.size.width.toDp() < 47.9.dp } }
        assertTrue(small.joinToString { "${it.config.getOrNull(SemanticsProperties.TestTag)} ${it.size}" }, small.isEmpty())
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun largeFontKeepsTextWhole() {
        full(1.3f)
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasAnyAncestor(hasTestTag("ntf_screen")), useUnmergedTree = true)
        val cut = (0 until nodes.fetchSemanticsNodes().size).map { nodes[it].layout() }.filter { l -> (0 until l.lineCount).any { l.isLineEllipsized(it) } || l.size.width > l.layoutInput.constraints.maxWidth || l.multiParagraph.didExceedMaxLines }
        assertTrue(cut.joinToString { it.layoutInput.text.text }, cut.isEmpty())
        // nimic nu iese din lățimea ecranului
        val out = rule.onAllNodes(hasAnyAncestor(hasTestTag("ntf_screen")), useUnmergedTree = true).fetchSemanticsNodes().filter { it.positionInRoot.x < 0 || it.positionInRoot.x + it.size.width > rule.onNodeWithTag("ntf_screen").fetchSemanticsNode().size.width }
        assertTrue(out.joinToString { "${it.config.getOrNull(SemanticsProperties.Text)}" }, out.isEmpty())
    }
    private fun SemanticsNodeInteraction.layout(): TextLayoutResult = mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
}
