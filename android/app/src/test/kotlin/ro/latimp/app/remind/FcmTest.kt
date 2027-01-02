package ro.latimp.app.remind

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ActivityScenario
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.RemoteMessage
import java.io.File
import java.net.URLDecoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.lock.Wiper
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.MainViewModel
import ro.latimp.app.NoTokens
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.cloud.Req
import ro.latimp.app.cloud.Session
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.aesKey
import ro.latimp.app.cloud.allowPatch
import ro.latimp.app.cloud.keystoreKey
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.core.LtState

private const val TOKEN = "tokenSecret:APA91b-telefonul_acesta-0123456789"

/** Firebase fals: tokenul se schimbă după ștergere. */
internal class FakeTokens : TokenSource {
    @Volatile var token = TOKEN
    @Volatile var fail: Exception? = null
    @Volatile var failDelete = false
    @Volatile var asked = 0
    @Volatile var deleted = 0
    override suspend fun token(): String { asked++; fail?.let { throw it }; return token }
    override suspend fun delete() { if (failDelete) throw TokenError("SERVICE_NOT_AVAILABLE"); deleted++; token += "n" }
}

/** Un telefon cu un cont, un server local și ceasul în [time]; un proces nou = [process]. */
internal abstract class FcmHarness {
    protected val server = FakeServer()
    protected val tokens = FakeTokens()
    protected val ctx get() = RuntimeEnvironment.getApplication()
    protected val dir: File get() = ctx.filesDir
    private val key = aesKey()
    private val zone0 = TimeZone.getDefault()
    /** Ora adevărată, a serverului, și cu cât e dat înainte ceasul telefonului. */
    @Volatile protected var real = at("2027-03-10T10:00")
    @Volatile protected var ahead: Duration = Duration.ZERO
    /** Ceasul telefonului; pus aici, e cel adevărat. */
    protected var time: Instant get() = real + ahead; set(v) { real = v; ahead = Duration.ZERO }
    /** Rândurile din `reminders`, ținute ca `private.set_reminders`: cele din următoarele 10 minute rămân, aceeași oră și etichetă nu se pun de două ori, cel mult [cap]. */
    @Volatile protected var rows = emptyList<JsonObject>()
    @Volatile protected var cap = 300
    private var scope: CoroutineScope? = null
    protected val alarms get() = shadowOf(ctx.getSystemService(AlarmManager::class.java)).scheduledAlarms
    protected val manager get() = ctx.getSystemService(NotificationManager::class.java)
    protected val shown: List<Notification> get() = shadowOf(manager).allNotifications

    @Volatile protected var fcm = "true"
    @Volatile protected var rev = 5L
    @Volatile protected var cloud = LtState.fresh()
    /** Răspunsul în locul celui obișnuit; `null` = răspunde normal. */
    @Volatile protected var refuse: (Req) -> Pair<Int, String>? = { null }

    private fun answer(r: Req): Pair<Int, String> = refuse(r) ?: synchronized(this) {
        when {
            r.path.startsWith("/rest/v1/app_config") -> 200 to """[{"key":"app","value":{"flags":{"fcm":$fcm}}}]"""
            r.path.startsWith("/rest/v1/user_state") -> if (r.method == "GET") 200 to """[{"state":$cloud,"rev":$rev}]"""
                else if (!r.path.contains("rev=eq.$rev&")) 200 to "[]" else { cloud = json(r.body)["state"]!!.jsonObject; rev++; 200 to """[{"rev":$rev}]""" }
            r.path.startsWith("/rest/v1/rpc/set_reminders") -> 200 to "${store(json(r.body)["p"]!!.jsonArray.map { it.jsonObject })}"
            r.path.startsWith("/rest/v1/rpc/register_fcm") || r.path.startsWith("/rest/v1/fcm_tokens") || r.path.startsWith("/auth/v1/logout") -> 204 to ""
            else -> 404 to ""
        }
    }

    private fun store(p: List<JsonObject>): Int {
        fun JsonObject.at() = Instant.parse(text("at"))
        val kept = rows.filter { it.at() <= real.plusSeconds(600) }
        val new = p.take(minOf(200, maxOf(0, cap - kept.size))).filter { n -> n.at() > real.minusSeconds(300) && kept.none { it.text("at") == n.text("at") && it.text("tag") == n.text("tag") } }
        rows = kept + new
        return new.size
    }
    /** Ce a trimis serverul (rândurile trecute rămân) și ce are de trimis. */
    protected fun onServer() = rows.map { it.text("title") to it.text("at") }

    @Before fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Bucharest")); allowPatch(); server.reply = ::answer
        server.date = { real }; AppCore.elapsed = { real.toEpochMilli() }; AppCore.clock = { time }; AppCore.supaUrl = server.url; AppCore.sessionKey = { key }; AppCore.tokensFor = { tokens }
    }
    @After fun tearDown() {
        scope?.cancel(); (ctx as LatimpApp).core.scope.cancel(); server.close(); TimeZone.setDefault(zone0)
        AppCore.clock = Instant::now; AppCore.elapsed = SystemClock::elapsedRealtime; AppCore.supaUrl = BuildConfig.SB_URL; AppCore.sessionKey = ::keystoreKey
    }

    protected fun at(s: String): Instant = LocalDateTime.parse(s).atZone(ZoneId.of("Europe/Bucharest")).toInstant()
    protected fun json(s: String) = Json.parseToJsonElement(s).jsonObject
    protected fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (c()) return
            if (System.nanoTime() > end) throw AssertionError("așteptat: $what; alarme ${alarms.map { Instant.ofEpochMilli(it.triggerAtMs) }}, cereri ${server.requests.map { it.method + " " + it.path }}")
            Thread.sleep(5)
        }
    }
    protected fun pump(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) } }
    protected fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    protected fun calls(path: String) = synchronized(server.requests) { server.requests.filter { it.path.contains(path) } }
    /** Programele trimise, în ordine. */
    protected fun plans() = calls("set_reminders").map { r -> json(r.body)["p"]!!.jsonArray.map { it.jsonObject } }
    protected fun JsonObject.text(k: String) = this[k]!!.jsonPrimitive.content

    protected fun item(id: String, d: String, more: String = "") = json("""{"id":"$id","g":"per","t":"prog","n":"$id","d":"$d"$more}""")
    protected fun state(vararg items: JsonObject, nt: String = """"push":true""", more: String = "") = LtState.migrate(json(
        """{"at":1,"onb":true,"nl":${time.toEpochMilli()},"nt":{"d":7,"h":"09:00","mr":false,"smart":false,"ask":"x",$nt},"acct":{"p":"email","e":"a@b.ro","n":"","at":1,"v":true},"items":${JsonArray(items.toList())}$more}"""))
    /** Preluat din aplicația veche, cu contul conectat și sincronizat; [old] = `latimp.fcm`, [ln] = notificările pornite aici. */
    protected fun imported(s: JsonObject, old: String? = null, ln: Boolean = true) {
        cloud = s
        LegacyImport(dir, StateStore(dir)).apply(listOfNotNull(
            "buzunar.v2" to s.toString(), "latimp.sbase:u1" to """{"rev":5,"s":$s}""", "latimp.cfg" to """{"flags":{"fcm":$fcm}}""",
            "latimp.auth" to """{"access_token":"acc","refresh_token":"ref","expires_at":${System.currentTimeMillis() / 1000 + 36_000},"user":{"id":"u1","email":"a@b.ro"}}""",
            if (ln) "latimp.ln" to "1" else null, old?.let { "latimp.fcm" to it },
        ).toMap())
    }
    protected fun signIn(uid: String) = SessionStore(File(dir, "session.bin")) { key }.save(Session("acc", "ref", System.currentTimeMillis() / 1000 + 36_000, uid, "a@b.ro"))
    /** Alt proces, cu ce a rămas pe disc; cel dinainte se oprește. */
    protected fun process(screen: Boolean = true): AppCore {
        scope?.cancel()
        return CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).let { scope = it; AppCore(ctx, it).also { c -> c.screens = if (screen) 1 else 0 } }
    }
    /** Refacerea programului și tot ce pornește ea spre server. */
    protected fun AppCore.go() { var done = false; scope.launch { scheduler.fire(); push?.idle(); done = true }; until("programul") { done } }
    protected fun AppCore.edit(f: (JsonObject) -> JsonObject) { app.update(f) }
    protected fun JsonObject.plus(x: JsonObject) = JsonObject(this + ("items" to JsonArray(this["items"]!!.jsonArray + x)))
    protected fun JsonObject.nt(k: String, v: Boolean) = JsonObject(this + ("nt" to JsonObject(this["nt"]!!.jsonObject + (k to JsonPrimitive(v)))))

    protected fun title(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    protected fun body(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    protected fun alarmAt(s: String) = assertEquals(listOf(at(s)), alarms.map { Instant.ofEpochMilli(it.triggerAtMs) })
    /** Memento-urile vin de la server: aici rămâne doar alarma care reia legătura, a doua zi. */
    protected fun nothingLocal() = assertEquals(listOf(time.plus(Duration.ofDays(1))), alarms.map { Instant.ofEpochMilli(it.triggerAtMs) })
    protected fun linked(vararg items: JsonObject, nt: String = """"push":true""", more: String = ""): AppCore {
        imported(state(*items, nt = nt, more = more)); return process().also { it.go(); assertTrue("legat", it.push!!.active.value) }
    }
}

/** Memento-urile de la server: programul trimis, înregistrarea telefonului și trecerea între server și alarma locală. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
internal class FcmTest : FcmHarness() {

    // ---- programul ----

    @Test fun planIsSentWhenItChanges() {
        val c = linked(item("aaa1111", "2027-03-20"), item("sters11", "2027-03-22"))
        assertEquals(1, plans().size)
        plans()[0][0].let { r ->
            assertEquals(setOf("at", "title", "body", "tag", "mail"), r.keys)
            assertEquals("2027-03-13T07:00:00Z", r.text("at")); assertEquals("aaa1111", r.text("title")); assertEquals("Termenul e în 7 zile, pe 20 mar.", r.text("body"))
            assertEquals("lt-${at("2027-03-13T09:00").toEpochMilli()}~aaa1111~g", r.text("tag")); assertEquals("false", r.text("mail"))
        }
        c.go(); later(5_000); pump(200); assertEquals("neschimbat, nu se retrimite", 1, plans().size)
        c.edit { s -> JsonObject(s + ("items" to JsonArray(listOf(s["items"]!!.jsonArray[0], item("nou2222", "2027-03-25"))))) }
        later(1_400); pump(100); assertEquals(1, plans().size)
        later(200); until("programul nou") { plans().size == 2 }
        assertEquals(listOf("aaa1111", "nou2222"), plans()[1].map { it.text("title") })
        c.edit { JsonObject(it + ("ui" to json("""{"fs":"l"}"""))) }; c.go(); assertEquals("altă schimbare, același program", 2, plans().size)
    }

    // Regulile alarmei locale: termenul amânat tace, limba e a aplicației.
    @Test fun serverPlanFollowsTheLocalRules() {
        linked(item("aaa1111", "2027-03-20"), item("amanat1", "2027-03-20", ""","snz":"2027-03-15T10:00:00.000Z""""), item("mut1111", "2027-03-20", ""","mu":true"""), more = ""","lang":"en"""")
        assertEquals(listOf("Due in 7 days, on 20 Mar.", "You asked to be reminded now."), plans()[0].map { it.text("body") })
        assertEquals("en", json(calls("register_fcm").single().body).text("p_lang"))
    }

    // Programul de pe server e unul pe cont: din fundal, întâi se aduce agenda, altfel cel vechi de aici ar șterge memento-urile puse de alt telefon.
    @Test fun planIsMadeFromTheAccountsAgenda() {
        linked(item("aaa1111", "2027-03-20"))
        synchronized(this) { rev = 6; cloud = cloud.plus(item("altul22", "2027-03-22")) }
        val c = process(screen = false); c.go()
        assertEquals(listOf("aaa1111", "altul22"), plans().last().map { it.text("title") }); assertEquals(2, plans().size); nothingLocal()
        refuse = { if (it.path.contains("user_state")) 503 to "" else null }
        c.edit { it.plus(item("ultim33", "2027-03-25")) }; c.go()
        assertEquals("agenda nu s-a putut aduce, deci nici programul nu pleacă", 2, plans().size)
    }

    // Aplicația nu mai e deschisă: programul de pe server acoperă 60 de zile și trebuie prelungit de aici.
    @Test fun serverPlanIsExtendedWithoutOpeningTheApp() {
        linked(item("departe", "2027-06-01")); assertEquals(emptyList<JsonObject>(), plans()[0]); nothingLocal()
        time = at("2027-04-09T10:00"); process(screen = false).go()
        assertEquals(listOf("departe"), plans().last().map { it.text("title") }); nothingLocal(); assertTrue(shown.isEmpty())
    }

    // Mutat în alt fus cu aplicația închisă: serverul primește orele de acolo, ca 09:00 să nu vină la 02:00.
    @Test fun timeZoneChangeMovesTheServerPlan() {
        linked(item("aaa1111", "2027-03-20")); TimeZone.setDefault(TimeZone.getTimeZone("America/New_York")); process(screen = false).go()
        assertEquals(listOf("2027-03-13T14:00:00Z"), plans().last().map { it.text("at") }); nothingLocal()
    }

    // ---- local sau de la server ----

    @Test fun localAlarmsStopOnlyAfterServerIsReady() {
        imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-21")))
        fun local(c: AppCore) { assertFalse(c.push!!.active.value); assertTrue(alarms.single().triggerAtMs <= at("2027-03-13T09:00").toEpochMilli()) }
        refuse = { if (it.path.contains("set_reminders")) 503 to "" else null }
        var c = process(); c.go(); local(c); assertEquals("fără program, telefonul nu se înregistrează", 0, calls("register_fcm").size)
        refuse = { if (it.path.contains("register_fcm")) 503 to "" else null }
        c = process(); c.go(); local(c); assertEquals("server: 503", c.push!!.error.value)
        time = at("2027-03-13T09:00"); c.go(); assertEquals(listOf("aaa1111"), shown.map(::title)); manager.cancelAll()
        refuse = { null }; c = process(); c.go()
        assertTrue(c.push!!.active.value); assertNull(c.push!!.error.value); nothingLocal()
        time = at("2027-03-14T09:00"); c.go(); assertTrue("doar de la server", shown.isEmpty())
    }

    @Test fun flagOffKeepsLocal() {
        fcm = "false"; imported(state(item("aaa1111", "2027-03-20"))); val c = process(); c.go()
        alarmAt("2027-03-13T09:00"); assertEquals(0, tokens.asked); assertEquals(0, calls("fcm").size); assertFalse(c.push!!.active.value); assertNull(c.push!!.error.value)
        assertEquals("notificările din browser și e-mailul au tot nevoie de program", 1, plans().size)
    }

    // Oprit din panou după ce telefonul era legat: serverul ar trimite în continuare, deci tokenul pleacă.
    @Test fun flagTurnedOffUnlinks() {
        val c = linked(item("aaa1111", "2027-03-20")); fcm = "false"
        c.wake(); until("setările") { c.config.fcm.value == false }; c.go()
        assertFalse(c.push!!.active.value); alarmAt("2027-03-13T09:00"); assertEquals(listOf("DELETE"), calls("fcm_tokens").map { it.method }); assertEquals(1, tokens.deleted)
    }

    // Întrerupătorul de urgență ajunge și la telefoanele cu aplicația închisă, la trezirea zilnică.
    @Test fun flagTurnedOffReachesAClosedPhone() {
        linked(item("aaa1111", "2027-03-20")); fcm = "false"; time = at("2027-03-11T10:00")
        val c = process(screen = false); c.go(); assertFalse(c.push!!.active.value); alarmAt("2027-03-13T09:00"); assertEquals(1, tokens.deleted)
        time = at("2027-03-13T09:00"); process(screen = false).go(); assertEquals(listOf("aaa1111"), shown.map(::title))
    }

    // O citire eșuată a setărilor nu schimbă nimic: rămâne ultima valoare știută.
    @Test fun failedSettingsKeepTheLastValue() {
        linked(item("aaa1111", "2027-03-20")); fcm = "false"
        for (status in listOf(503, 0)) {
            refuse = { if (it.path.contains("app_config")) status to "" else null }; time = time.plus(Duration.ofDays(1)); server.requests.clear()
            val c = process(screen = false); c.go(); assertEquals("a întrebat", 1, calls("app_config").size); assertTrue(c.push!!.active.value); nothingLocal(); assertEquals(0, tokens.deleted)
        }
    }

    // Un termen nou cât serverul nu răspunde: sună de aici; cel deja trimis rămâne al serverului.
    @Test fun unsentChangeRingsHere() {
        val c = linked(item("aaa1111", "2027-03-20")); refuse = { if (it.path.contains("rpc/")) 503 to "" else null }
        c.edit { it.plus(item("nou2222", "2027-03-18")) }; c.go(); assertTrue(alarms.single().triggerAtMs <= at("2027-03-11T09:00").toEpochMilli())
        time = at("2027-03-11T09:00"); process(screen = false).go(); assertEquals(listOf("nou2222"), shown.map(::title))
        time = at("2027-03-13T09:00"); process(screen = false).go(); assertEquals(1, shown.size)
        refuse = { null }; process().go(); nothingLocal()
    }

    // Termenul nou are aceeași oră cu unul trimis: pe server memento-ul are aceeași etichetă, dar nu știe de el. Al nostru nu are voie să fie înlocuit de cel vechi.
    @Test fun unsentItemInTheSameHourIsNotLost() {
        val c = linked(item("aaa1111", "2027-03-20")); refuse = { if (it.path.contains("rpc/")) 503 to "" else null }
        c.edit { it.plus(item("nou2222", "2027-03-20")) }; c.go()
        time = at("2027-03-13T09:00"); c.go()
        assertEquals("Termenul e în 7 zile, pe 20 mar. Și încă 1 termen.", body(shown.single()))
        assertNull(shadowOf(manager).getNotification("lt-${time.toEpochMilli()}~aaa1111~g", 0))
    }

    // Memento-ul „adăugat prea aproape” vine o dată, deși telefonul nu află că a fost arătat; nici trecerea pe local nu îl repetă.
    @Test fun passedServerRemindersCountAsShown() {
        linked(item("tarziu1", "2027-03-14")); assertEquals(listOf("2027-03-11T07:00:00Z"), plans()[0].map { it.text("at") })
        time = at("2027-03-11T10:00"); val c = process(); c.go()
        assertEquals("nu încă o dată mâine", emptyList<JsonObject>(), plans().last())
        c.notifier.here = false; c.go(); c.notifier.here = true; fcm = "false"; c.wake(); until("setările") { c.config.fcm.value == false }; c.go()
        assertTrue(shown.isEmpty()); assertTrue(alarms.single().triggerAtMs > at("2027-03-14T23:00").toEpochMilli()); assertEquals(emptyList<Any>(), onServer().filter { it.second > "2027-03-11T08" })
    }

    // Serverul păstrează rândurile din următoarele 10 minute așa cum sunt: termenul adăugat acum la aceeași oră nu ajunge la el.
    @Test fun lastMinuteItemInTheSameHourRingsHere() {
        val c = linked(item("aaa1111", "2027-03-20")); time = at("2027-03-13T08:55"); c.go()
        c.edit { it.plus(item("nou2222", "2027-03-20")) }; c.go(); assertEquals("Termenul e în 7 zile, pe 20 mar.", rows.single { it.text("at") == "2027-03-13T07:00:00Z" }.text("body"))
        alarmAt("2027-03-13T09:00"); time = at("2027-03-13T09:00"); c.go()
        assertEquals("Termenul e în 7 zile, pe 20 mar. Și încă 1 termen.", body(shown.single()))
    }
    @Test fun unchangedLastMinuteReminderStaysWithTheServer() {
        linked(item("aaa1111", "2027-03-20")); time = at("2027-03-13T08:55"); val c = process(); c.go()
        assertEquals(2, plans().size); time = at("2027-03-13T09:00"); c.go(); assertTrue(shown.isEmpty())
    }

    // Serverul a pus tot ce i s-a trimis: și memento-ul din următoarele minute e al lui, nu sună și de aici.
    @Test fun lastMinuteReminderTheServerTookRingsOnce() {
        time = at("2027-03-13T08:52"); val c = linked(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25")); nothingLocal() // legat chiar acum
        time = at("2027-03-13T09:00"); c.go(); assertTrue(shown.isEmpty())
    }
    @Test fun lastMinuteReminderOfANewItemRingsOnce() {
        time = at("2027-03-13T08:52"); val c = linked(item("bbb2222", "2027-03-25")); c.edit { it.plus(item("nou3333", "2027-03-20")) }; c.go()
        assertEquals(2, rows.size); nothingLocal(); time = at("2027-03-13T09:00"); c.go(); assertTrue(shown.isEmpty())
    }

    // Două termene la aceeași oră, primul șters fără rețea: mesajul serverului îl numește pe el, deci al doilea sună de aici, pe numele lui.
    @Test fun removedFirstItemDoesNotSilenceTheOther() {
        val c = linked(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-20")); assertEquals(1, rows.size)
        refuse = { if (it.path.contains("rpc/") || it.path.contains("user_state")) 503 to "" else null }
        c.edit { s -> JsonObject(s + ("items" to JsonArray(s["items"]!!.jsonArray.drop(1)))) }; c.go()
        time = at("2027-03-13T09:00"); process(screen = false).go()
        assertEquals(listOf("bbb2222"), shown.map(::title)); assertEquals("Termenul e în 7 zile, pe 20 mar.", body(shown.single()))
    }

    // Serverul are loc pentru 300 de rânduri: ce nu a primit sună de aici.
    @Test fun entriesTheServerDidNotTakeRingHere() {
        cap = 1; val c = linked(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25")); assertEquals(1, rows.size)
        time = at("2027-03-13T09:00"); c.go(); assertTrue(shown.isEmpty())
        cap = 0; time = at("2027-03-18T09:00"); c.go(); assertEquals(listOf("bbb2222"), shown.map(::title))
    }

    // Site-ul poate pune peste programul nostru unul vechi, iar serverul poate uita tokenul; telefonul nu află. O dată pe zi le trimite din nou, și neschimbate.
    @Test fun serverModeRepairsItselfDaily() {
        val c = linked(item("aaa1111", "2027-04-20")); rows = emptyList(); c.go(); assertEquals(1, plans().size)
        time = Instant.ofEpochMilli(alarms.single().triggerAtMs); assertEquals(at("2027-03-11T10:00"), time); c.screens = 0; c.go()
        assertEquals(listOf("aaa1111" to "2027-04-13T06:00:00Z"), onServer()); assertEquals(2, plans().size); assertEquals(2, calls("register_fcm").size); nothingLocal()
    }

    // Fără ecran, cu o schimbare încă netrimisă aici și alta făcută pe alt telefon: agenda se unește și se scrie, apoi programul le are pe amândouă. Datele nu se reînnoiesc.
    @Test fun backgroundMergeKeepsBothEditsAndNoDateRoll() {
        val sub = json("""{"id":"net1111","g":"sub","n":"Netflix","p":40,"c":"m","d":"2027-03-12"}""")
        val c = linked(item("aaa1111", "2027-03-20"), sub); c.edit { it.plus(item("aici222", "2027-03-22")) }
        synchronized(this) { rev = 6; cloud = cloud.plus(item("altul33", "2027-03-24")) }; time = at("2027-03-14T10:00")
        process(screen = false).go()
        for (s in listOf(cloud, StateStore(dir).load())) assertEquals(mapOf("aaa1111" to "2027-03-20", "net1111" to "2027-03-12", "aici222" to "2027-03-22", "altul33" to "2027-03-24"), s["items"]!!.jsonArray.associate { it.jsonObject.text("id") to it.jsonObject.text("d") })
        assertTrue(plans().last().map { it.text("title") }.containsAll(listOf("aici222", "altul33")))
    }

    // Din cont vine un termen pe care programul nu-l poate calcula: o singură citire a agendei, nu una după alta.
    @Test fun failedPlanDoesNotSpin() {
        linked(item("aaa1111", "2027-03-20")); synchronized(this) { rev = 6; cloud = cloud.plus(json("""{"id":"stricat","g":"per","t":"prog","n":"x","auto":true,"rep":-2147483647,"d":"2020-01-10"}""")) }
        val before = calls("user_state").size; val c = process(screen = false); c.go(); pump(500)
        assertTrue("${calls("user_state").size - before}", calls("user_state").size - before in 1..2); assertEquals(1, plans().size)
        time = at("2027-03-13T09:00"); c.go(); assertTrue("rămâne al serverului", shown.isEmpty())
    }

    // Android blochează notificările: serverul le-ar socoti primite, deci telefonul nu se înregistrează cât timp sunt blocate.
    @Test fun blockedNotificationsDoNotRegister() {
        shadowOf(manager).setNotificationsEnabled(false); imported(state(item("aaa1111", "2027-03-20"))); val c = process(); c.go()
        assertEquals(0, calls("fcm").size); assertEquals(0, tokens.asked); assertEquals("programul rămâne pentru celelalte telefoane", 1, plans().size)
        shadowOf(manager).setNotificationsEnabled(true); c.go(); assertTrue(c.push!!.active.value)
        shadowOf(manager).setNotificationsEnabled(false); c.go(); assertFalse(c.push!!.active.value); assertEquals(1, tokens.deleted); assertTrue(alarms.single().triggerAtMs <= at("2027-03-13T09:00").toEpochMilli())
    }

    // ---- înregistrarea ----

    // Serverul poate uita tokenul fără să ne spună: o înregistrare la fiecare pornire.
    @Test fun registersOncePerProcess() {
        val c = linked(item("aaa1111", "2027-03-20")); c.go(); c.wake(); pump(200); assertEquals(1, calls("register_fcm").size)
        assertEquals(json("""{"p_token":"$TOKEN","p_platform":"android","p_lang":"ro"}"""), json(calls("register_fcm")[0].body))
        process().go(); assertEquals(2, calls("register_fcm").size)
    }

    @Test fun tokenRefreshRegistersAgain() {
        val c = linked(item("aaa1111", "2027-03-20"))
        c.push!!.renew(TOKEN); c.go(); assertEquals("același token", 1, calls("register_fcm").size)
        tokens.token = "altTokenNou:APA91b-0123456789"; refuse = { if (it.path.contains("register_fcm")) 503 to "" else null }
        c.push!!.renew(tokens.token); c.go(); assertTrue("până la înregistrare sună de aici", alarms.single().triggerAtMs <= at("2027-03-13T09:00").toEpochMilli())
        refuse = { null }; c.push!!.kick(); c.go()
        assertEquals(tokens.token, json(calls("register_fcm").last().body).text("p_token")); nothingLocal()
        assertEquals("rândul vechi", "eq.$TOKEN", URLDecoder.decode(calls("fcm_tokens").single().path.substringAfter("token="), "UTF-8"))
    }

    // Token nou descoperit abia la înregistrare, care nu reușește: cel vechi e mort, deci sună de aici, fără să aștepte `onNewToken`.
    @Test fun newTokenThatCannotRegisterTurnsLocal() {
        linked(item("aaa1111", "2027-03-20")); tokens.token = "altTokenNou:APA91b-0123456789"; refuse = { if (it.path.contains("register_fcm")) 503 to "" else null }
        val c = process(); c.go(); assertFalse(c.push!!.active.value)
        time = at("2027-03-13T09:00"); c.go(); assertEquals(listOf("aaa1111"), shown.map(::title))
    }

    // Aplicația veche avea telefonul înregistrat: în primele minute, chiar fără rețea, nimic nu sună de două ori.
    @Test fun oldAppTokenMeansNoDoubles() {
        imported(state(item("aaa1111", "2027-03-20")), old = TOKEN); refuse = { 503 to "" }
        var c = process(); c.go(); assertTrue(c.push!!.active.value); time = at("2027-03-13T09:00"); c.go(); assertTrue(shown.isEmpty())
        refuse = { null }; c = process(); c.go(); assertEquals(1, calls("register_fcm").size); assertEquals(0, calls("fcm_tokens").size); nothingLocal()
    }

    // Tokenul aplicației vechi, dar contul ei a expirat: serverul mai trimite, deci tokenul se șterge.
    @Test fun oldAppTokenWithoutSessionIsDropped() {
        LegacyImport(dir, StateStore(dir)).apply(mapOf("buzunar.v2" to state(item("aaa1111", "2027-03-20")).toString(), "latimp.ln" to "1", "latimp.fcm" to TOKEN))
        val c = process(); c.go(); alarmAt("2027-03-13T09:00"); assertEquals(1, tokens.deleted); assertEquals(0, server.requests.size); assertFalse(c.push!!.active.value)
    }

    @Test fun refusedSessionTurnsLocalAtOnce() {
        linked(item("aaa1111", "2027-03-20")); tokens.failDelete = true
        refuse = { if (it.path.contains("grant_type")) 400 to """{"error_code":"refresh_token_not_found"}""" else 401 to "" }
        var c = process(screen = false); c.go()
        assertNull(c.supa.session.value); assertFalse(c.push!!.active.value); assertTrue("reluat în cel mult o oră", alarms.single().triggerAtMs <= time.plusSeconds(3600).toEpochMilli())
        assertEquals(0, tokens.deleted); tokens.failDelete = false // fără rețea; se reia mai târziu
        c = process(screen = false); c.go(); assertEquals(1, tokens.deleted); alarmAt("2027-03-13T09:00")
        process(screen = false).go(); assertEquals("o singură dată", 1, tokens.deleted)
    }

    @Test fun phoneWithoutGoogleStaysLocal() {
        tokens.fail = tokenError(java.io.IOException(java.util.concurrent.ExecutionException(java.io.IOException("MISSING_INSTANCEID_SERVICE"))))
        imported(state(item("aaa1111", "2027-03-20"))); val c = process(); c.go()
        assertEquals(NO_GOOGLE, c.push!!.error.value); time = at("2027-03-13T09:00"); c.go(); assertEquals(1, shown.size)
    }

    // ---- oprirea ----

    @Test fun pushOffWithMailKeepsServerPlan() {
        val c = linked(item("aaa1111", "2027-03-20"), nt = """"push":true,"mail":true"""); assertEquals("true", plans()[0][0].text("mail"))
        c.notifier.here = false; c.go()
        assertEquals("DELETE", calls("fcm_tokens").single().method); assertEquals(1, tokens.deleted); assertFalse(c.push!!.active.value)
        c.edit { it.nt("push", false) }; c.go(); assertEquals("programul rămâne pentru e-mail", 1, plans().size)
        c.edit { it.plus(item("nou2222", "2027-03-25")) }; c.go(); assertEquals(2, plans().last().size)
        c.edit { it.nt("mail", false) }; c.go(); assertEquals("nu-l mai cere nimeni", emptyList<JsonObject>(), plans().last()); assertEquals(3, plans().size)
        process().go(); assertEquals(3, plans().size); assertTrue(shown.isEmpty())
    }

    // „Oprește” privește doar telefonul acesta: `nt.push` rămâne pornit, iar programul celorlalte telefoane se ține la zi și de aici.
    @Test fun phoneThatIsOffStillKeepsThePlanForTheOthers() {
        val c = linked(item("aaa1111", "2027-03-20")); c.notifier.here = false; c.go()
        c.edit { it.plus(item("nou2222", "2027-03-25")) }; c.go()
        assertEquals(listOf("aaa1111", "nou2222"), plans().last().map { it.text("title") }); assertEquals(1, calls("register_fcm").size)
        time = at("2027-03-13T09:00"); c.go(); assertTrue(shown.isEmpty())
        c.notifier.here = true; c.go(); assertTrue("pornirea nu arată ce a trecut", shown.isEmpty()); assertTrue(c.push!!.active.value)
    }

    @Test fun emailSwitchSendsThePlan() {
        fcm = "false"; imported(state(item("aaa1111", "2027-03-20"), nt = """"push":false"""), ln = false); val c = process(); c.go(); assertEquals(0, plans().size)
        c.edit { it.nt("mail", true) }; c.go(); assertEquals(listOf("true"), plans().single().map { it.text("mail") })
    }

    private fun screen(c: AppCore, owner: ViewModelStore = ViewModelStore()): MainViewModel {
        val vm = ViewModelProvider(owner, viewModelFactory { initializer { MainViewModel(ctx, c) } })[MainViewModel::class.java]
        until("ecranul") { vm.loaded.value }; vm.account.open(); return vm
    }
    private fun signOut(c: AppCore, owner: ViewModelStore = ViewModelStore()) = screen(c, owner).also { it.account.signOut(); Thread.sleep(700); it.account.signOut() }

    /** Se întoarce doar o ștergere refuzată. */
    private fun AppCore.wiped(): () -> Boolean { var back = false; scope.launch { wipe(); back = true }; return { back } }

    // „Șterge datele de pe telefon”: altfel serverul ar trimite mai departe titlurile pe un telefon fără cont.
    @Test @Config(shadows = [Wiper::class]) fun wipeRemovesTokenFirst() = try {
        val c = linked(item("aaa1111", "2027-03-20")); var before = -1; Wiper.called = { before = calls("fcm_tokens").count { it.method == "DELETE" } }
        Wiper.works = false; val refused = c.wiped(); until("refuzată") { refused() }; assertEquals("întâi rândul de pe server", 1, before)
        until("legat din nou") { calls("register_fcm").size == 2 }
        Wiper.works = true; val done = c.wiped(); until("ștearsă") { Wiper.seen.size == 2 }; assertEquals(2, before)
        pump(300); assertEquals("nu se leagă la loc cât Android închide aplicația", 2, calls("register_fcm").size); assertFalse(done())
    } finally { Wiper.reset() }

    @Test @Config(shadows = [Wiper::class]) fun wipeDoesNotWaitForADeadServer() {
        val hold = CountDownLatch(1)
        try {
            val c = linked(item("aaa1111", "2027-03-20")); refuse = { r -> if (r.path.contains("fcm_tokens")) hold.await(); null }
            c.wiped(); until("cererea") { calls("fcm_tokens").size == 1 }; pump(200); assertEquals(0, Wiper.seen.size)
            later(5_000); until("ștearsă și fără răspuns") { Wiper.seen.size == 1 }
        } finally { hold.countDown(); Wiper.reset() }
    }

    @Test fun signOutRemovesTokenFirst() {
        val c = linked(item("aaa1111", "2027-03-20")); val vm = signOut(c)
        until("deconectat") { c.supa.session.value == null && vm.account.busy == null }; until("tokenul șters") { tokens.deleted == 1 }; c.go()
        val order = server.requests.map { it.path }.filter { "fcm_tokens" in it || "logout" in it }
        assertEquals(listOf("/rest/v1/fcm_tokens?token=eq.tokenSecret%3AAPA91b-telefonul_acesta-0123456789", "/auth/v1/logout?scope=global"), order)
        assertEquals(1, calls("register_fcm").size); alarmAt("2027-03-13T09:00"); assertFalse(c.push!!.active.value)
    }

    @Test fun signOutOfflineStillWorks() {
        val c = linked(item("aaa1111", "2027-03-20")); tokens.failDelete = true
        val hold = CountDownLatch(1); refuse = { if (it.path.contains("fcm_tokens")) { hold.await(30, TimeUnit.SECONDS); 503 to "" } else null }
        val vm = signOut(c); until("cererea") { calls("fcm_tokens").size == 1 }; pump(200); assertEquals(0, calls("logout").size)
        later(6_000); until("deconectat") { c.supa.session.value == null && vm.account.busy == null }; hold.countDown(); c.go()
        assertTrue(alarms.single().triggerAtMs <= at("2027-03-13T09:00").toEpochMilli()); assertEquals(0, tokens.deleted)
        tokens.failDelete = false; process(screen = false).go(); assertEquals(1, tokens.deleted); assertEquals(1, calls("register_fcm").size)
    }

    // Ecranul închis chiar după confirmare, pe o rețea lentă: deconectarea merge până la capăt, nu rămâne contul conectat sau „expirat”.
    @Test fun signOutFinishesWithoutTheScreen() {
        val c = linked(item("aaa1111", "2027-03-20")); val hold = CountDownLatch(1); val owner = ViewModelStore()
        refuse = { if (it.path.contains("fcm_tokens")) hold.await(30, TimeUnit.SECONDS); null }
        signOut(c, owner); until("cererea") { calls("fcm_tokens").size == 1 }; owner.clear(); pump(100); later(6_000)
        until("deconectat") { c.supa.session.value == null && c.app.state.value["acct"] == JsonNull }; hold.countDown(); until("tokenul șters") { tokens.deleted == 1 }
        assertEquals(1, calls("logout").size)
    }

    // Întâi contul (rândurile lui se șterg odată cu el), apoi tokenul: o ștergere refuzată lasă telefonul legat.
    @Test fun accountDeletionRemovesTheTokenAfterwards() {
        val c = linked(item("aaa1111", "2027-03-20")); val vm = screen(c)
        fun delete() { vm.account.delete(); Thread.sleep(700); vm.account.delete() }
        refuse = { if (it.path.contains("delete-account")) 409 to """{"error":"active_subscription"}""" else null }
        delete(); until("refuzat") { calls("delete-account").size == 1 && vm.account.busy == null }; c.go()
        assertTrue(c.push!!.active.value); assertEquals(0, tokens.deleted); assertEquals(0, calls("fcm_tokens").size)
        refuse = { if (it.path.contains("delete-account")) 200 to "{}" else null }; Thread.sleep(700); vm.account.delete()
        if (calls("delete-account").size == 1) { Thread.sleep(700); vm.account.delete() }
        until("șters") { c.supa.session.value == null && vm.account.busy == null }; until("tokenul șters") { tokens.deleted == 1 }; c.go()
        assertEquals(listOf("delete-account", "delete-account", "fcm_tokens"), server.requests.mapNotNull { r -> listOf("delete-account", "fcm_tokens").firstOrNull { it in r.path } })
        assertFalse(c.push!!.active.value); alarmAt("2027-03-13T09:00")
    }

    // ---- ceasul telefonului ----

    // Dat înainte (jocuri), cu sau fără rețea, apoi pus la loc: nimic nu dispare din cont și nimic nu trece drept arătat.
    private fun wrongClock(by: Duration, offline: Boolean, restart: Boolean) {
        val what = "$by, offline $offline, proces nou $restart"
        var c = linked(item("aaa1111", "2027-03-20"), item("tarziu1", "2027-03-12"), item("bbb2222", "2027-04-25")); val before = onServer(); assertEquals(3, before.size)
        ahead = by; if (offline) refuse = { 503 to "" }
        if (restart) c = process(screen = false); c.go(); assertEquals(what, before, onServer()); assertEquals("nimic nu sună de aici", emptyList<String>(), shown.map(::title))
        ahead = Duration.ZERO; refuse = { null }; if (restart) c = process(screen = false); c.go(); assertEquals(what, before, onServer())
        // și pentru telefon: trecut pe local, sună tot
        if (restart) { c = process(); c.go() } // cel din fundal tocmai a citit setările, iar ele se citesc cel mult o dată la 5 minute
        fcm = "false"; c.wake(); until("setările") { c.config.fcm.value == false }; c.go()
        val heard = mutableListOf<String>(); for (t in listOf("2027-03-11T09:00", "2027-03-13T09:00", "2027-04-18T09:00")) { time = at(t); c.go(); heard += shown.map(::title); manager.cancelAll() }
        assertEquals(what, listOf("tarziu1", "aaa1111", "bbb2222"), heard)
    }
    @Test fun clockMonthAheadOnline() = wrongClock(Duration.ofDays(30), offline = false, restart = false)
    @Test fun clockMonthAheadOffline() = wrongClock(Duration.ofDays(30), offline = true, restart = false)
    @Test fun clockMonthAheadInOtherProcesses() = wrongClock(Duration.ofDays(30), offline = false, restart = true)
    @Test fun clockHoursAhead() = wrongClock(Duration.ofHours(23).plusMinutes(30), offline = true, restart = true) // peste memento-ul de mâine

    // Câteva ore, în aceeași zi: memento-ul de la 09:00 pare trecut la 08:00.
    @Test fun clockHoursAheadTheSameDay() {
        linked(item("aaa1111", "2027-03-20")); time = at("2027-03-13T08:00"); val c = process(); c.go(); ahead = Duration.ofHours(4); c.go()
        ahead = Duration.ZERO; fcm = "false"; c.wake(); until("setările") { c.config.fcm.value == false }; c.go()
        time = at("2027-03-13T09:00"); c.go(); assertEquals(listOf("aaa1111"), shown.map(::title))
    }

    // Rămas în urmă: la fel.
    @Test fun clockBehindOnline() { for (by in listOf(Duration.ofMinutes(-10), Duration.ofDays(-30))) { wrongClock(by, offline = false, restart = false); again() } }
    @Test fun clockBehindOffline() = wrongClock(Duration.ofDays(-30), offline = true, restart = false)
    @Test fun clockBehindInOtherProcesses() = wrongClock(Duration.ofDays(-2), offline = false, restart = true)
    /** Telefonul de la început: alt set de date, aceeași oră. */
    private fun again() { process(); pump(100); manager.cancelAll(); dir.listFiles()!!.forEach { it.deleteRecursively() }; for (p in listOf("fcm", "remind")) ctx.getSharedPreferences(p, 0).edit().clear().commit(); rows = emptyList(); rev = 5; fcm = "true"; time = at("2027-03-10T10:00") }

    // Un ceas ținut greșit cu mâna: factura plătită, mutată pe luna viitoare, nu mai are memento-ul vechi pe server, pentru niciun telefon și niciun e-mail.
    @Test fun wrongClockDoesNotFreezeThePlan() {
        for (by in listOf(Duration.ofMinutes(10), Duration.ofDays(2), Duration.ofDays(30), Duration.ofMinutes(-10), Duration.ofDays(-2))) for (restart in listOf(false, true)) {
            var c = linked(item("fact111", "2027-03-20"), item("aaa1111", "2027-03-25")); ahead = by
            c.edit { s -> JsonObject(s + ("items" to JsonArray(listOf(item("fact111", "2027-04-20"), s["items"]!!.jsonArray[1])))) }
            if (restart) c = process(screen = false); c.go()
            assertEquals("$by, proces nou $restart", listOf("aaa1111" to "2027-03-18T07:00:00Z", "fact111" to "2027-04-13T06:00:00Z"), onServer()); assertTrue(c.push!!.active.value)
            assertTrue(shown.isEmpty()); again()
        }
    }

    // Legarea nu ține de ceas, iar ce nu a ajuns la server sună de aici, după ceasul telefonului.
    @Test fun wrongClockLinksAndCoversTheRest() {
        imported(state(item("aaa1111", "2027-03-20"))); ahead = Duration.ofDays(2); var c = process(); c.go()
        assertTrue(c.push!!.active.value); assertNull(c.push!!.error.value); assertEquals(listOf("aaa1111" to "2027-03-13T07:00:00Z"), onServer())
        refuse = { if (it.path.contains("rpc/")) 503 to "" else null }; c.edit { it.plus(item("nou2222", "2027-03-22")) }; c.go()
        ahead = Duration.ofDays(5); c = process(screen = false); c.go(); assertEquals("15 martie, după telefon", listOf("nou2222"), shown.map(::title))
    }

    // „Prea aproape”, trimis deja: serverul nu îl primește încă o dată pentru că telefonul a rămas în urmă.
    @Test fun lateReminderIsNotSentAgainWithTheClockBehind() {
        linked(item("tarziu1", "2027-03-14")); time = at("2027-03-11T10:00"); ahead = Duration.ofDays(-1)
        repeat(2) { process().go(); assertEquals(emptyList<JsonObject>(), plans().last()) }
    }

    // Telefonul nelegat sună singur, după ceasul lui, dar programul lui îl folosesc e-mailul și celelalte telefoane: ce a sunat aici devreme rămâne pe server până la ora adevărată.
    private fun ringsEarly(by: Duration) {
        imported(state(item("aaa1111", "2027-03-20"), item("amanat1", "2027-03-22", ""","snz":"2027-03-13T07:10:00.000Z""""), nt = """"push":true,"mail":true"""))
        val c = process(); c.go(); assertFalse(c.push!!.active.value); val before = onServer().filter { it.second.startsWith("2027-03-13") }; assertEquals(2, before.size)
        time = at("2027-03-13T07:20"); c.go(); ahead = by
        repeat(2) { c.go() }; process(screen = false).go()
        if (by < Duration.ofDays(1)) assertEquals(listOf("aaa1111", "amanat1"), shown.map(::title).sorted())
        assertEquals("$by", before, onServer().filter { it.second.startsWith("2027-03-13") })
        ahead = Duration.ZERO; time = at("2027-03-13T09:20"); process().go(); assertEquals(before, onServer().filter { it.second.startsWith("2027-03-13") })
    }
    @Test fun unlinkedPhoneTwoHoursAheadKeepsTheRows() { fcm = "false"; ringsEarly(Duration.ofHours(2)) }
    @Test fun unlinkedPhoneTwoDaysAheadKeepsTheRows() { fcm = "false"; ringsEarly(Duration.ofDays(2)) }
    @Test fun phoneThatCannotRegisterKeepsTheRows() { refuse = { if (it.path.contains("register_fcm")) 503 to "" else null }; ringsEarly(Duration.ofHours(2)) }

    // Pe 1 ale lunii, la fel, recapitularea.
    @Test fun monthlySummaryRungEarlyStaysOnTheServer() {
        fcm = "false"; imported(state(item("aaa1111", "2027-04-20"), nt = """"push":true,"mail":true,"mr":true""")); val c = process(); c.go()
        time = at("2027-04-01T07:20"); ahead = Duration.ofHours(2); repeat(2) { c.go() }; assertEquals(listOf("Luna ta"), shown.map(::title))
        assertEquals(1, onServer().count { it == "Luna ta" to "2027-04-01T06:00:00Z" })
    }

    // Legat, cu ceasul înainte cu două zile, apoi ora memento-urilor mutată seara: rândul de seară rămâne și după 09:00.
    @Test fun movedHourSurvivesAClockAhead() {
        val c = linked(item("aaa1111", "2027-03-19")); ahead = Duration.ofDays(2); c.go()
        c.edit { JsonObject(it + ("nt" to JsonObject(it["nt"]!!.jsonObject + ("h" to JsonPrimitive("20:00"))))) }; c.go()
        for (by in listOf(Duration.ofDays(2), Duration.ZERO)) { real = at("2027-03-12T10:00"); ahead = by; c.go(); assertEquals("$by", listOf("aaa1111" to "2027-03-12T18:00:00Z"), onServer()) }
    }

    @Test fun snoozedItemSurvivesAWrongClock() {
        val c = linked(item("amanat1", "2027-03-20", ""","snz":"2027-03-13T10:00:00.000Z"""")); val before = onServer(); assertEquals(listOf("amanat1" to "2027-03-13T10:00:00Z"), before)
        for (by in listOf(Duration.ofHours(2), Duration.ofDays(4), Duration.ofDays(-4), Duration.ZERO)) { ahead = by; c.go(); assertEquals("$by", before, onServer()); assertTrue(shown.isEmpty()) }
    }

    // „Prea aproape”, pe un telefon nelegat: sună aici o dată și pleacă la server o dată, și cu ceasul în urmă.
    @Test fun lateReminderOfAnUnlinkedPhoneIsSentOnce() {
        fcm = "false"; imported(state(item("tarziu1", "2027-03-14"))); var c = process(); c.go(); val n = plans().size
        time = at("2027-03-11T09:00"); c.go(); assertEquals(listOf("tarziu1"), shown.map(::title))
        for (t in listOf("2027-03-11T10:00", "2027-03-12T10:00", "2027-03-13T10:00")) { time = at(t); c = process(); c.go() }
        assertEquals(emptyList<JsonObject>(), plans().drop(n).flatten()); assertEquals(1, onServer().size); assertEquals(1, shown.size)
    }
    @Test fun lateReminderOfAnUnlinkedPhoneBehindIsSentOnce() {
        fcm = "false"; imported(state(item("tarziu1", "2027-03-14"))); process().go()
        for (t in listOf("2027-03-11T10:00", "2027-03-12T10:00", "2027-03-13T10:00")) { real = at(t); ahead = Duration.ofDays(-2); process().go() }
        assertEquals(listOf("tarziu1" to "2027-03-11T07:00:00Z"), onServer())
    }

    // Telefonul e cu câteva secunde înainte: a sunat deja, iar serverul e încă în minutul de dinainte. Nu e ratat acolo, deci nu pleacă încă o dată, pentru mâine.
    @Test fun reminderThatJustRangIsNotSentForTomorrow() {
        fcm = "false"; imported(state(item("aaa1111", "2027-03-20"))); val c = process(); c.go()
        time = at("2027-03-13T09:00").minusSeconds(5); ahead = Duration.ofSeconds(5); c.go()
        assertEquals(listOf("aaa1111"), shown.map(::title)); assertEquals(listOf("aaa1111" to "2027-03-13T07:00:00Z"), onServer())
    }

    // „Prea aproape” sunat aici cât serverul nu răspundea: ceilalți nu l-au primit, deci pleacă la server pentru ora următoare. Termenul de la aceeași oră, adunat acolo cu el, nu sună și de aici.
    @Test fun lateReminderRungOfflineGoesToTheOthers() {
        val c = linked(item("bbb2222", "2027-03-19")); refuse = { if (it.path.contains("rpc/")) 503 to "" else null }; c.edit { it.plus(item("tarziu1", "2027-03-14")) }; c.go()
        time = at("2027-03-11T09:00"); c.go(); assertEquals(listOf("tarziu1"), shown.map(::title)); manager.cancelAll()
        refuse = { null }; time = at("2027-03-11T10:00"); c.go(); nothingLocal(); assertEquals("Termenul e în 2 zile, pe 14 mar. Și încă 1 termen.", rows.single().text("body"))
        time = at("2027-03-12T09:00"); c.go(); assertTrue(shown.isEmpty()); assertEquals(1, onServer().size)
    }

    // Nelegat, legat și înapoi: fiecare memento o dată, pe telefon sau de la server; serverul le trimite pe toate o dată, pentru ceilalți.
    @Test fun switchingBetweenServerAndPhoneRingsOnce() {
        fcm = "false"; imported(state(item("tarziu1", "2027-03-12"), item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-22"), item("ccc3333", "2027-03-25"))); var c = process(); c.go()
        val heard = mutableListOf<String>(); fun hear(t: String) { time = at(t); c.go(); heard += shown.map(::title); manager.cancelAll() }
        fun switch(t: String, on: String) { fcm = on; c = process(); hear(t); c.wake(); until("setările") { c.config.fcm.value == (on == "true") }; hear(t); assertEquals(on == "true", c.push!!.active.value) }
        hear("2027-03-11T09:00"); switch("2027-03-11T10:00", "true"); hear("2027-03-13T09:00")
        switch("2027-03-13T10:00", "false"); hear("2027-03-15T09:00"); switch("2027-03-15T10:00", "true"); hear("2027-03-18T09:00")
        assertEquals("pe telefon", listOf("tarziu1", "bbb2222"), heard)
        assertEquals("pe server", listOf("tarziu1" to "2027-03-11T07:00:00Z", "aaa1111" to "2027-03-13T07:00:00Z", "bbb2222" to "2027-03-15T07:00:00Z", "ccc3333" to "2027-03-18T07:00:00Z"), onServer())
    }

    // Ce a trimis serverul e al unui cont: același, conectat din nou, nu primește a doua oară; altul nu l-a primit niciodată.
    @Test fun whatTheServerSentBelongsToTheAccount() {
        linked(item("tarziu1", "2027-03-14")); time = at("2027-03-11T10:00"); process().go()
        refuse = { if (it.path.contains("grant_type")) 400 to """{"error_code":"refresh_token_not_found"}""" else 401 to "" }
        process().let { it.go(); assertNull(it.supa.session.value) }
        refuse = { null }; signIn("u1"); process().go(); assertEquals(1, onServer().size)
        signIn("u2"); process().go(); assertEquals(listOf("2027-03-11T07:00:00Z", "2027-03-12T07:00:00Z"), onServer().map { it.second })
    }

    // Un răspuns fără antetul `Date`: rămâne ora telefonului.
    @Test fun withoutServerTimeThePhoneClockIsUsed() {
        server.date = null; imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25"))); ahead = Duration.ofDays(5); process().go()
        assertEquals("după telefon e 15 martie", listOf("aaa1111" to "2027-03-16T07:00:00Z", "bbb2222" to "2027-03-18T07:00:00Z"), onServer())
    }

    // ---- secretul ----

    @Test fun tokenNeverLogged() {
        ShadowLog.clear()
        tokens.fail = java.io.IOException("refuzat: $TOKEN"); imported(state(item("aaa1111", "2027-03-20"))); var c = process(); c.go()
        val errors = mutableListOf(c.push!!.error.value); assertEquals("Firebase: IOException", errors[0])
        tokens.fail = null; refuse = { if (it.path.contains("fcm")) 400 to """{"code":"$TOKEN","message":"$TOKEN"}""" else null }
        c = process(); c.go(); errors += c.push!!.error.value; assertEquals("server: 400", errors[1])
        refuse = { null }; c = process(); c.go(); c.push!!.renew("altTokenNou:$TOKEN"); c.go(); c.notifier.here = false; c.go()
        errors += tokenError(java.io.IOException(TOKEN)).toString()
        for (secret in listOf(TOKEN, "APA91b")) {
            assertFalse(ShadowLog.getLogs().any { secret in it.msg.orEmpty() || secret in it.throwable?.stackTraceToString().orEmpty() }); assertFalse(errors.any { secret in it.orEmpty() })
            for (f in listOf("remind.json", "buzunar.v2.json")) assertFalse(f, secret in File(dir, f).readText())
        }
        assertEquals("tokenul pleacă numai spre `register_fcm` și `fcm_tokens`", emptyList<String>(), server.requests.filter { ("APA91b" in it.path || "APA91b" in it.body) && "fcm" !in it.path }.map { it.path })
    }

    @Test fun testsNeverUseFirebase() { ro.latimp.app.TestApp(); assertSame(NoTokens, AppCore.tokensFor(ctx)) }

    // Biblioteca citește setarea salvată de aplicația veche la pornirea procesului, înainte de codul nostru; numele fișierului și al cheii sunt cele scrise chiar de ea.
    @Test fun probeBuildClearsTheOldAutoInit() {
        val fb = FirebaseApp.initializeApp(ctx)!!; FirebaseMessaging.getInstance().isAutoInitEnabled = false; fb.delete() // oprit, deci fără rețea
        val saved = ctx.getSharedPreferences(AUTO_INIT_FILE, 0); assertEquals(mapOf(AUTO_INIT to false), saved.all)
        saved.edit().putBoolean(AUTO_INIT, true).commit(); stopAutoInit(ctx); assertEquals(mapOf(AUTO_INIT to false), saved.all)
    }

    // ---- serviciul și manifestul ----

    private fun message(tag: String, title: String) = RemoteMessage(Bundle().apply {
        for ((k, v) in mapOf("gcm.n.e" to "1", "gcm.n.title" to title, "gcm.n.body" to "Termenul e mâine", "gcm.n.tag" to tag, "tag" to tag, "it" to "aaa1111")) putString(k, v)
    })
    /** Firebase cheamă serviciul de pe firul lui. */
    private fun service(f: (PushService) -> Unit) { val s = Robolectric.buildService(PushService::class.java).create().get(); val t = thread { f(s) }; until("serviciul") { !t.isAlive } }

    @Test fun messageInTheOpenAppIsShownOnce() {
        imported(state(item("aaa1111", "2027-03-20"))); val c = (ctx as LatimpApp).core; c.screens = 1
        service { it.onMessageReceived(message("lt-1~aaa1111~g", "Prea devreme")) }; assertTrue("nelegat: sună alarma de aici", shown.isEmpty())
        c.go(); val tag = "lt-${at("2027-03-13T09:00").toEpochMilli()}~aaa1111~g"
        // ce a afișat deja Android pentru același memento: FCM folosește eticheta și numărul 0
        manager.notify(tag, 0, Notification.Builder(ctx, Notifier.CHANNEL).setSmallIcon(ro.latimp.app.R.drawable.ic_notif).setContentTitle("de la sistem").build())
        service { it.onMessageReceived(message(tag, "Dentist")) }
        assertEquals("Dentist", title(shown.single())); assertEquals("aaa1111", shadowOf(shown.single().contentIntent).savedIntent.getStringExtra(Notifier.ITEM)); assertEquals(Notifier.CHANNEL, shown.single().channelId)
    }

    // Reînnoit cu aplicația închisă: tokenul vechi e mort, deci înregistrarea nu așteaptă deschiderea ei.
    @Test fun tokenRenewedInBackgroundRegisters() {
        linked(item("aaa1111", "2027-03-20")); process(); tokens.token = "altTokenNou:APA91b-0123456789"
        service { it.onNewToken(tokens.token) }; until("înregistrat") { calls("register_fcm").size == 2 }
        assertEquals(tokens.token, json(calls("register_fcm").last().body).text("p_token"))
    }

    // Actualizată peste aplicația veche și încă nedeschisă: mesajele vin deja de la server, deci canalul trebuie să existe; altceva nu se atinge.
    @Test fun channelExistsBeforeTheFirstMessage() {
        File(ctx.applicationInfo.dataDir, "app_webview").mkdirs(); AppCore.readWeb = { null }
        manager.createNotificationChannel(android.app.NotificationChannel("fcm_fallback_notification_channel", "Miscellaneous", NotificationManager.IMPORTANCE_LOW))
        service { it.onNewToken("x") }
        assertEquals(listOf(Notifier.CHANNEL to NotificationManager.IMPORTANCE_LOW), manager.notificationChannels.map { it.id to it.importance })
        assertEquals(0, server.requests.size); assertEquals(0, tokens.asked); AppCore.readWeb = { LegacyImport.readWebStorage(it) }
    }

    @Test fun manifestIsWhatWeExpect() {
        val pm = ctx.packageManager
        val p = pm.getPackageInfo(ctx.packageName, PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS)
        val all = listOf(p.activities, p.receivers, p.services, p.providers).flatMap { it.orEmpty().toList() }
        // ce aduce biblioteca: la o versiune nouă, orice adaos se vede aici
        assertEquals(listOf("android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_NETWORK_STATE", "android.permission.INTERNET", "android.permission.POST_NOTIFICATIONS", "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.USE_BIOMETRIC", "android.permission.WAKE_LOCK",
            "com.google.android.c2dm.permission.RECEIVE", "ro.latimp.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"), p.requestedPermissions!!.toSortedSet().toList())
        assertEquals(listOf("com.google.android.datatransport.runtime.backends.TransportBackendDiscovery", "com.google.android.datatransport.runtime.scheduling.jobscheduling.AlarmManagerSchedulerBroadcastReceiver",
            "com.google.android.datatransport.runtime.scheduling.jobscheduling.JobInfoSchedulerService", "com.google.android.gms.common.api.GoogleApiActivity", "com.google.firebase.components.ComponentDiscoveryService",
            "com.google.firebase.iid.FirebaseInstanceIdReceiver", "com.google.firebase.messaging.FirebaseMessagingService", "com.google.firebase.provider.FirebaseInitProvider"), all.map { it.name }.filter { it.startsWith("com.google") }.sorted())
        assertEquals(setOf("ro.latimp.app.MainActivity", "com.google.firebase.iid.FirebaseInstanceIdReceiver", "androidx.profileinstaller.ProfileInstallReceiver", "androidx.activity.ComponentActivity"), all.filter { it.exported }.map { it.name }.toSet())
        assertEquals("singurul nou exportat e închis altor aplicații", "com.google.android.c2dm.permission.SEND", p.receivers!!.single { it.name == "com.google.firebase.iid.FirebaseInstanceIdReceiver" }.permission)
        assertFalse("fără Analytics", all.any { "measurement" in it.name || "analytics" in it.name })
        val meta = pm.getApplicationInfo(ctx.packageName, PackageManager.GET_META_DATA).metaData
        @Suppress("DEPRECATION") fun m(k: String) = meta.get("com.google.firebase.messaging.default_notification_$k")
        assertEquals(Notifier.CHANNEL, m("channel_id")); assertEquals(ro.latimp.app.R.drawable.ic_notif, m("icon")); assertEquals(0xFF1C7752.toInt(), ctx.getColor(m("color") as Int))
        assertEquals(false, meta.getBoolean("firebase_messaging_auto_init_enabled", true))
        assertEquals(PushService::class.java.name, pm.queryIntentServices(Intent("com.google.firebase.MESSAGING_EVENT").setPackage(ctx.packageName), 0).maxBy { it.priority }.serviceInfo.name)
    }
}

/** Rândul „Pe telefon” din Notificări: de unde vin memento-urile și de ce telefonul nu s-a legat. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3600dp")
internal class FcmScreenTest : FcmHarness() {
    @get:Rule val rule = createEmptyComposeRule()
    private val push get() = (ctx as LatimpApp).core.push!!
    private fun open(): ActivityScenario<MainActivity> = ActivityScenario.launch(MainActivity::class.java).also {
        until("pornit") { (ctx as LatimpApp).core.push != null }
        until("legătura") { later(200); push.error.value != null || push.active.value }; rule.waitForIdle()
        rule.onNodeWithTag("tab_more").performClick(); rule.onNodeWithTag("ntf_open").performScrollTo().performClick(); rule.waitForIdle()
    }
    private fun text(t: String) = rule.onNodeWithText(t, substring = true, useUnmergedTree = true)
    private val late = "Poate veni și cu până la o oră mai târziu"

    @Test fun failedRegistrationKeepsLocalAndExplains() {
        tokens.fail = TokenError("SERVICE_NOT_AVAILABLE"); imported(state(item("aaa1111", "2027-03-20")))
        open().use {
            text("Memento-urile sunt programate pe acest telefon și sună chiar și fără internet.").assertExists(); text("Legătura cu serverul de notificări nu s-a făcut încă.").assertExists()
            text("Firebase: SERVICE_NOT_AVAILABLE").assertExists(); text(late).assertExists(); assertTrue(alarms.single().triggerAtMs <= at("2027-03-13T09:00").toEpochMilli())
            tokens.fail = null; rule.onNodeWithTag("ntf_link_retry").performScrollTo().performClick()
            until("legat") { later(200); push.active.value }; rule.waitForIdle()
            text("Memento-urile vin de la server pe acest telefon, chiar și cu aplicația închisă.").assertExists(); rule.onNodeWithTag("ntf_link_retry").assertDoesNotExist(); text(late).assertDoesNotExist()
        }
    }

    @Test fun phoneWithoutGoogleIsToldSo() {
        tokens.fail = TokenError("MISSING_INSTANCEID_SERVICE"); imported(state(item("aaa1111", "2027-03-20")))
        open().use { text("Telefonul acesta nu are serviciile Google, așa că memento-urile rămân programate pe el.").assertExists(); rule.onNodeWithTag("ntf_link_retry").assertDoesNotExist() }
    }
}
