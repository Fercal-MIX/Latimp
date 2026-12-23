package ro.latimp.app.remind

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowNotificationManager
import ro.latimp.app.AppCore
import ro.latimp.app.BuildConfig
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.core.LtState
import ro.latimp.core.Reminders

/** Sistemul refuză notificarea. */
@Implements(NotificationManager::class)
class FlakyNotifications : ShadowNotificationManager() {
    @Implementation override fun notify(tag: String?, id: Int, notification: Notification?) { if (fail) throw IllegalStateException("probă"); super.notify(tag, id, notification) }
    companion object { @Volatile var fail = false }
}

/** Memento-urile de pe telefon: alarma, receptorul, notificarea. Ceasul e [time]; un proces nou = [restart]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
@Suppress("DEPRECATION") // `ScheduledAlarm.operation`
class ReminderTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val dir: File get() = ctx.filesDir
    private val zone0 = TimeZone.getDefault()
    @Volatile private var time = at("2027-03-10T10:00")
    private val scopes = mutableListOf<CoroutineScope>()
    /** Al aplicației, pe care îl folosește și receptorul. */
    private val core get() = (ctx as LatimpApp).core
    private val alarms get() = shadowOf(ctx.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private val manager get() = ctx.getSystemService(NotificationManager::class.java)
    private val shown: List<Notification> get() = shadowOf(manager).allNotifications

    @Before fun start() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Bucharest")); AppCore.clock = { time }; AppCore.supaUrl = "http://127.0.0.1:1" }
    @After fun stop() {
        scopes.forEach { it.cancel() }; core.scope.cancel(); TimeZone.setDefault(zone0)
        FlakyNotifications.fail = false; AppCore.storeFor = { StateStore(it) }
        AppCore.clock = Instant::now; AppCore.supaUrl = BuildConfig.SB_URL; AppCore.readWeb = { LegacyImport.readWebStorage(it) }
    }

    private fun at(s: String, zone: String = "Europe/Bucharest") = LocalDateTime.parse(s).atZone(ZoneId.of(zone)).toInstant()
    private fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (c()) return
            if (System.nanoTime() > end) throw AssertionError("așteptat: $what; alarme ${alarms.map { Instant.ofEpochMilli(it.triggerAtMs) }}, notificări ${shown.map { body(it) }}")
            Thread.sleep(5)
        }
    }
    private fun pump(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) } }
    private fun AppCore.go(): Boolean { var r: Boolean? = null; scope.launch { r = scheduler.fire() }; until("fire") { r != null }; return r!! }
    /** Alt proces, cu ce a rămas pe disc. */
    private fun restart() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).let { scopes += it; AppCore(ctx, it) }
    private fun send(action: String) = ctx.sendBroadcast(Intent(action).setClass(ctx, ReminderReceiver::class.java))

    private fun item(id: String, d: String, n: String = id, more: String = "") = Json.parseToJsonElement("""{"id":"$id","g":"per","t":"prog","n":"$n","d":"$d"$more}""").jsonObject
    private fun state(vararg items: JsonObject, nt: String = "", more: String = "") = LtState.migrate(Json.parseToJsonElement(
        """{"at":1,"onb":true,"nt":{"d":7,"h":"09:00","push":true,"mr":false,"smart":false$nt},"items":${JsonArray(items.toList())}$more}""").jsonObject)
    /** Preluat din aplicația veche, cu notificările pornite pe telefon ([ln]). */
    private fun imported(s: JsonObject, ln: String? = "1") = LegacyImport(dir, StateStore(dir)).apply(listOfNotNull("buzunar.v2" to s.toString(), ln?.let { "latimp.ln" to it }).toMap())
    private fun oldAppNotOpened(data: Map<String, String>? = null) { File(ctx.applicationInfo.dataDir, "app_webview").mkdirs(); AppCore.readWeb = { data } }
    /** Formatul scris de pluginul LocalNotifications 7.0.7. */
    private fun oldAlarms(vararg v: Any) = ctx.getSharedPreferences("NOTIFICATION_STORE", Context.MODE_PRIVATE).edit().apply {
        v.forEachIndexed { i, x -> if (x is String) putString("${i + 1}", x) else putInt("${i + 1}", x as Int) }
    }.commit()
    private val oldAlarm = """{"id":1,"title":"Dentist","body":"Termenul e mâine","schedule":{"at":"2027-03-12T07:00:00.000Z","allowWhileIdle":true},"extra":{"tag":"lt-1~abc1234","it":"abc1234"}}"""

    private fun alarmAt(s: String, zone: String = "Europe/Bucharest") { assertEquals(listOf(at(s, zone)), alarms.map { Instant.ofEpochMilli(it.triggerAtMs) }) }
    /** Alarma adevărată, nu cea de siguranță de la începutul lucrului. */
    private fun untilAlarm(what: String, s: String, zone: String = "Europe/Bucharest") = until(what) { alarms.singleOrNull()?.triggerAtMs == at(s, zone).toEpochMilli() }
    private fun title(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun body(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    private fun add(c: AppCore, x: JsonObject) = c.app.update { JsonObject(it + ("items" to JsonArray(it["items"]!!.jsonArray + x))) }

    @Test fun schedulesNearestOnly() {
        imported(state(item("aaa1111", "2027-03-25"), item("bbb2222", "2027-03-20")))
        core.go()
        alarmAt("2027-03-13T09:00"); assertTrue(alarms.single().isAllowWhileIdle)
        val pi = shadowOf(alarms.single().operation)
        assertTrue("PendingIntent neschimbabil", pi.flags and PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(ReminderReceiver::class.java.name, pi.savedIntent.component!!.className)
        // o schimbare refăcută la 1,5 s
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2)); pump(100)
        add(core, item("ccc3333", "2027-03-18"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1400)); pump(100); alarmAt("2027-03-13T09:00")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); untilAlarm("alarma nouă", "2027-03-11T09:00")
    }

    @Test fun firesDueAndArmsNext() {
        imported(state(Json.parseToJsonElement("""{"id":"aaa1111","g":"fac","t":"cur","n":"Enel","d":"2027-03-20"}""").jsonObject, item("bbb2222", "2027-03-25")))
        core.go(); assertTrue(shown.isEmpty())
        time = at("2027-03-13T09:04") // alarma inexactă întârzie
        send(Scheduler.FIRE); until("notificarea") { shown.size == 1 }
        val n = shown.single()
        assertEquals("Curent · Enel", title(n)); assertEquals("Termenul e în 7 zile, pe 20 mar.", body(n))
        assertEquals(n, shadowOf(manager).getNotification("lt-${at("2027-03-13T09:00").toEpochMilli()}~aaa1111~p", 0)) // ca FCM: aceeași etichetă se înlocuiește, nu se dublează
        assertEquals("Memento-uri", manager.getNotificationChannel(n.channelId).name.toString())
        assertTrue(shadowOf(n.contentIntent).flags and PendingIntent.FLAG_IMMUTABLE != 0)
        core.go(); alarmAt("2027-03-18T09:00"); assertEquals(1, shown.size)
    }

    // `nid` din q9n, calculat cu node pentru aceste etichete.
    @Test fun idMatchesTheSite() {
        assertEquals(116690104, Notifier.idOf("lt-1806269400000~abc1234~p")); assertEquals(97222, Notifier.idOf("a~b")); assertEquals(1, Notifier.idOf(""))
    }

    @Test fun englishFollowsTheAppNotThePhone() {
        imported(state(Json.parseToJsonElement("""{"id":"aaa1111","g":"fac","t":"cur","n":"Enel","d":"2027-03-20"}""").jsonObject, more = ""","lang":"en""""))
        core.go(); time = at("2027-03-13T09:00"); send(Scheduler.FIRE); until("notificarea") { shown.size == 1 }
        assertEquals("Electricity · Enel", title(shown.single())); assertEquals("Due in 7 days, on 20 Mar.", body(shown.single()))
        assertEquals("Reminders", manager.getNotificationChannel(shown.single().channelId).name.toString())
    }

    // Telefon oprit de pe 9 până pe 14 martie, 08:00: doar memento-ul de ieri, o dată, cu zilele rămase de azi.
    @Test fun missedWithinDayShownOnce() {
        time = at("2027-03-09T10:00")
        imported(state(item("vechi11", "2027-03-17"), item("ieri222", "2027-03-20"), item("azi3333", "2027-03-21")))
        restart().go(); alarmAt("2027-03-10T09:00")
        time = at("2027-03-14T08:00")
        send(Intent.ACTION_BOOT_COMPLETED); until("ratat") { shown.isNotEmpty() }
        core.go()
        assertEquals(listOf("ieri222"), shown.map(::title)); assertEquals("Termenul e în 6 zile, pe 20 mar.", body(shown.single()))
        alarmAt("2027-03-14T09:00")
        manager.cancelAll(); restart().go(); core.go()
        assertTrue("o singură dată, și după altă repornire", shown.isEmpty())
    }

    /** Programat într-un proces, apoi starea de pe disc se schimbă fără ca programul să se refacă. */
    private fun changedBeforeAlarm(before: JsonObject, after: JsonObject) {
        imported(before); restart().go(); alarmAt("2027-03-13T09:00")
        StateStore(dir).save(after)
        time = at("2027-03-13T09:00"); restart().go()
    }

    @Test fun deletedOrSnoozedItemDoesNotFire() {
        val snoozed = item("snz4444", "2027-03-20", more = ""","snz":"2027-03-15T10:00:00.000Z"""")
        val items = arrayOf("del1111", "mov2222", "mut3333", "snz4444").map { item(it, "2027-03-20") }.toTypedArray()
        changedBeforeAlarm(state(*items), state(item("mov2222", "2028-03-20"), item("mut3333", "2027-03-20", more = ""","mu":true"""), snoozed))
        assertTrue(shown.isEmpty())
        time = at("2027-03-15T12:00"); restart().go()
        assertEquals("Ai cerut să-ți amintim acum.", body(shown.single()))
    }

    // Într-un grup, rămâne doar ce mai cere memento; nici titlul, nici numărul nu pomenesc termenul amânat.
    @Test fun snoozedItemLeavesTheGroup() {
        val s = item("snz4444", "2027-03-20", more = ""","snz":"2027-03-15T10:00:00.000Z"""")
        changedBeforeAlarm(state(item("snz4444", "2027-03-20"), item("ram5555", "2027-03-20")), state(s, item("ram5555", "2027-03-20")))
        assertEquals("ram5555", title(shown.single())); assertEquals("Termenul e în 7 zile, pe 20 mar.", body(shown.single()))
    }

    // Termen adăugat prea aproape: un memento la următoarea oră, nu câte unul în fiecare zi cu aplicația închisă.
    @Test fun lateReminderIsNotRepeatedDaily() {
        imported(state(item("tarziu1", "2027-03-14")))
        core.go(); alarmAt("2027-03-11T09:00")
        time = at("2027-03-11T09:00"); core.go(); assertEquals("Termenul e în 3 zile, pe 14 mar.", body(shown.single()))
        manager.cancelAll(); time = at("2027-03-12T09:00"); restart().go()
        assertTrue(shown.isEmpty()); assertTrue(alarms.single().triggerAtMs > at("2027-03-14T23:00").toEpochMilli())
    }

    // Venit din cont: `adopt` nu trece prin `onSaved`.
    @Test fun adoptedItemsGetReminders() {
        imported(state()); core.go()
        core.app.adopt(state(item("aaa1111", "2027-03-20")))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        untilAlarm("alarma", "2027-03-13T09:00")
    }

    @Test fun pausedSchedulesNothing() {
        changedBeforeAlarm(state(item("aaa1111", "2027-03-20")), state(item("aaa1111", "2027-03-20"), more = ""","np":"2027-03-31""""))
        assertTrue(shown.isEmpty())
        assertTrue("nimic înainte de sfârșitul pauzei", alarms.single().triggerAtMs >= at("2027-04-01T00:00").toEpochMilli())
    }

    // Pe 1 ale lunii programul nou nu mai are recapitularea lunii: cea programată rămâne, și după o repornire dimineața.
    @Test fun monthlySummarySurvivesItsOwnMorning() {
        imported(state(item("aaa1111", "2027-04-20"), nt = ""","mr":true""")); core.go(); alarmAt("2027-04-01T09:00")
        time = at("2027-04-01T08:00"); restart().go(); alarmAt("2027-04-01T09:00")
        time = at("2027-04-01T09:00"); restart().go()
        assertEquals("Luna ta", title(shown.single())); assertEquals("În aprilie: un termen. Primul: aaa1111, pe 20.", body(shown.single()))
        manager.cancelAll(); restart().go(); assertTrue(shown.isEmpty()); alarmAt("2027-04-13T09:00")
    }

    // Primul termen e peste mai mult de 60 de zile: alarma tot există, altfel memento-ul lui n-ar mai fi programat niciodată fără să deschizi aplicația.
    @Test fun farItemIsPlannedWithoutOpeningTheApp() {
        imported(state(item("departe", "2027-07-01"))); core.go()
        repeat(6) { time = Instant.ofEpochMilli(alarms.single().triggerAtMs); if (shown.isEmpty()) restart().go() }
        assertEquals("Termenul e în 7 zile, pe 1 iul.", body(shown.single()))
    }

    @Test fun legacyOnFlagIsKept() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        assertEquals(PushState.On, core.notifier.state()); alarmAt("2027-03-13T09:00")
        core.notifier.here = false; core.go()
        assertEquals(PushState.Off, core.notifier.state()); assertTrue(alarms.isEmpty())
        restart().also { it.go(); assertEquals("preluat o singură dată", PushState.Off, it.notifier.state()) }
    }

    @Test fun offInOldAppStaysOff() {
        imported(state(item("aaa1111", "2027-03-20")), ln = null); core.go()
        assertEquals(PushState.Off, core.notifier.state()); assertTrue(alarms.isEmpty())
        core.notifier.here = true; core.go(); alarmAt("2027-03-13T09:00")
        core.app.update { JsonObject(it + ("nt" to JsonObject(it["nt"]!!.jsonObject + ("push" to JsonPrimitive(false))))) }; core.go()
        assertEquals(PushState.Off, core.notifier.state()); assertTrue(alarms.isEmpty())
    }

    @Test fun deniedPermissionIsReported() {
        imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25")))
        shadowOf(manager).setNotificationsEnabled(false)
        core.go(); assertEquals(PushState.Denied, core.notifier.state()); alarmAt("2027-03-13T09:00")
        time = at("2027-03-13T09:00"); core.go()
        assertTrue(shown.isEmpty()); alarmAt("2027-03-14T09:00") // neprimit, deci reluat a doua zi; permisiunea redată din setări e de ajuns, fără să deschizi aplicația
        shadowOf(manager).setNotificationsEnabled(true); assertEquals(PushState.On, core.notifier.state())
        time = at("2027-03-18T09:00"); core.go(); assertEquals("bbb2222", title(shown.single()))
    }

    // Canalul oprit de utilizator în aplicația veche rămâne oprit și se spune adevărul.
    @Test fun blockedOldChannelStaysBlocked() {
        manager.createNotificationChannel(NotificationChannel("default", "Default", NotificationManager.IMPORTANCE_NONE))
        imported(state()); core.go()
        assertEquals(PushState.Denied, core.notifier.state()); assertEquals(listOf(Notifier.CHANNEL), manager.notificationChannels.map { it.id })
    }

    @Test fun rebootAndTimeChangeReschedule() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        fun lost() = ctx.getSystemService(AlarmManager::class.java).cancel(alarms.single().operation!!)
        for (a in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED)) {
            lost(); assertTrue(alarms.isEmpty()); send(a); untilAlarm(a, "2027-03-13T09:00")
        }
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York")); send(Intent.ACTION_TIMEZONE_CHANGED)
        until("ora locală") { alarms.single().triggerAtMs == at("2027-03-13T09:00", "America/New_York").toEpochMilli() }
        lost(); send("alta.actiune"); pump(200); assertTrue(alarms.isEmpty()); assertTrue(shown.isEmpty())
    }

    @Test fun receiverIsClosedToOtherApps() {
        val r = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_RECEIVERS).receivers!!.single { it.name == ReminderReceiver::class.java.name }
        assertFalse(r.exported)
        for (a in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED))
            assertTrue(a, ctx.packageManager.queryBroadcastReceivers(Intent(a).setPackage(ctx.packageName), 0).any { it.activityInfo.name == r.name })
    }

    // Zbor spre est: la aterizare ora locală 09:00 a trecut deja, iar memento-ul nu sunase încă. Spre vest: ora 09:00 vine a doua oară, memento-ul nu.
    @Test fun flightsNeitherLoseNorRepeatReminders() {
        imported(state(item("est1111", "2027-03-20"), item("vest222", "2027-03-22"))); core.go()
        time = at("2027-03-13T03:30"); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo")) // 10:30 la Tokyo
        core.go(); assertEquals("est1111", title(shown.single())); alarmAt("2027-03-15T09:00", "Asia/Tokyo")
        time = at("2027-03-15T09:00", "Asia/Tokyo"); core.go(); assertEquals(2, shown.size)
        manager.cancelAll(); TimeZone.setDefault(TimeZone.getTimeZone("Europe/Bucharest")); core.go() // tot 15 martie, 02:00
        time = at("2027-03-15T09:00"); core.go(); assertTrue(shown.isEmpty())
    }

    // Aplicația deschisă cu câteva secunde înainte de memento: programul sare peste ultimul minut, memento-ul nu are voie să se piardă.
    @Test fun refreshJustBeforeKeepsTheReminder() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        time = at("2027-03-13T08:59").plusSeconds(30); core.go(); alarmAt("2027-03-13T09:00")
        time = at("2027-03-13T09:00"); core.go(); assertEquals(1, shown.size)
    }

    private val broken = """{"id":"stricat","g":"per","t":"prog","n":"x","auto":true,"rep":-2147483647,"d":"2020-01-10"}""" // reînnoirea lui iese din calendar

    @Test fun failedPlanKeepsTheSavedOne() {
        imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25"), item("ccc3333", "2027-03-20"))); core.go()
        core.app.update { JsonObject(it + ("items" to JsonArray(it["items"]!!.jsonArray.filter { x -> x.jsonObject["id"]!!.jsonPrimitive.content != "ccc3333" } + Json.parseToJsonElement(broken)))) }
        time = at("2027-03-13T09:00"); assertTrue(core.go())
        assertEquals("aaa1111", title(shown.single())); alarmAt("2027-03-14T09:00") // reîncearcă a doua zi, înaintea celui de pe 18
    }

    // Nici încărcarea stării nu reușește (proces nou).
    @Test fun failedLoadKeepsTheChain() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        AppCore.storeFor = { object : StateStore(it) { override fun load(setAside: Boolean): JsonObject = throw IOException("disc") } }
        time = at("2027-03-13T09:00"); assertTrue(restart().go())
        assertEquals("aaa1111", title(shown.single())); assertEquals(1, alarms.size)
    }

    // Citită din fundal, o stare stricată nu înseamnă „notificări oprite”: programul salvat sună, iar fișierul rămâne la loc pentru ecran.
    @Test fun corruptStateInBackgroundKeepsThePlan() {
        imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25"))); core.go()
        val file = File(dir, "buzunar.v2.json"); file.writeText("{rupt")
        time = at("2027-03-13T09:00"); restart().go()
        assertEquals("aaa1111", title(shown.single())); assertEquals(1, alarms.size); assertEquals("{rupt", file.readText())
    }

    // Planificarea eșuează: programul salvat respectă pauza și nu amintește de proba unui abonament șters.
    @Test fun fallbackRespectsPauseAndDeletedTrials() {
        fun sub(id: String, n: String) = Json.parseToJsonElement("""{"id":"$id","g":"sub","n":"$n","p":1,"c":"m","d":"2027-03-14","tr":"2027-03-14"}""").jsonObject
        imported(state(item("aaa1111", "2027-03-20"), sub("sters11", "Sters"), sub("ramas22", "Ramas"), nt = ""","d":7""")); core.go()
        core.app.update { cur ->
            JsonObject(cur + mapOf("np" to JsonPrimitive("2027-03-31"), "items" to JsonArray(cur["items"]!!.jsonArray.filter { it.jsonObject["id"]!!.jsonPrimitive.content != "sters11" } + Json.parseToJsonElement(broken))))
        }
        time = at("2027-03-13T09:00"); core.go()
        assertEquals("doar proba rămasă, care nu ține de pauză", listOf("Proba gratuită se termină mâine. Rămâi sau anulezi?"), shown.map(::body)); assertEquals("Ramas", title(shown.single()))
    }

    // Ora schimbată în ziua memento-ului: cel nearătat se mută, cel arătat nu se repetă.
    @Test fun hourChangedTheSameDay() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        fun hour(h: String) = core.app.update { JsonObject(it + ("nt" to JsonObject(it["nt"]!!.jsonObject + ("h" to JsonPrimitive(h))))) }
        time = at("2027-03-13T08:00"); hour("12:00"); core.go(); alarmAt("2027-03-13T12:00")
        time = at("2027-03-13T12:00"); core.go(); assertEquals(1, shown.size)
        manager.cancelAll(); hour("18:00"); core.go(); time = at("2027-03-13T18:00"); core.go()
        assertTrue(shown.isEmpty())
    }

    // O notificare care nu s-a putut afișa nu e socotită arătată și se reia curând.
    @Test @Config(sdk = [35], qualifiers = "ro", shadows = [FlakyNotifications::class]) fun failedShowIsRetried() {
        imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25"))); core.go()
        time = at("2027-03-13T09:00"); FlakyNotifications.fail = true; core.go()
        assertTrue(shown.isEmpty()); assertTrue("reluat în cel mult o oră", alarms.single().triggerAtMs <= at("2027-03-13T10:00").toEpochMilli())
        FlakyNotifications.fail = false; time = Instant.ofEpochMilli(alarms.single().triggerAtMs); restart().go()
        assertEquals("aaa1111", title(shown.single())); alarmAt("2027-03-18T09:00")
    }

    // Cererea de deschidere eșuează în receptor: aplicația nu cade, iar cererea vine la repornirea următoare.
    @Test @Config(sdk = [35], qualifiers = "ro", shadows = [FlakyNotifications::class]) fun failedRequestDoesNotCrash() {
        oldAppNotOpened(); oldAlarms(oldAlarm); FlakyNotifications.fail = true
        val caught = mutableListOf<Throwable>(); val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> caught += e }
        try { send(Intent.ACTION_MY_PACKAGE_REPLACED); runCatching { pump(200) }.onFailure { caught += it } } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
        assertEquals(emptyList<Throwable>(), caught); assertTrue(shown.isEmpty())
        FlakyNotifications.fail = false; send(Intent.ACTION_BOOT_COMPLETED); until("cererea") { shown.size == 1 }
    }

    // Procesul oprit la mijloc (aici, o eroare care nu se prinde la încărcare): alarma care a sunat e consumată, deci trebuie să existe deja alta, apropiată.
    @Test fun killedWhileLoadingLeavesANearAlarm() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        ctx.getSystemService(AlarmManager::class.java).cancel(alarms.single().operation!!)
        AppCore.storeFor = { object : StateStore(it) { override fun load(setAside: Boolean): JsonObject = throw OutOfMemoryError("probă") } }
        time = at("2027-03-13T09:00"); val c = restart(); var done = false
        c.scope.launch { runCatching { c.scheduler.fire() }; done = true }; until("fire") { done }
        assertTrue(alarms.single().triggerAtMs in time.toEpochMilli() + 1..time.plusSeconds(3600).toEpochMilli())
    }

    @Test fun corruptPlanIsLoggedWithoutItsContent() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        File(dir, "remind.json").writeText("""{"plan":"Dentist secret"""); ShadowLog.clear()
        restart().go()
        val l = ShadowLog.getLogsForTag("Scheduler"); assertEquals(1, l.size)
        assertFalse(l.any { (it.msg + it.throwable?.message).contains("secret") }); alarmAt("2027-03-13T09:00")
    }

    // ---- fundalul nu scrie agenda ----

    // Disc plin: o singură încercare și un singur mesaj la o schimbare, nu câte unul la 1,5 s.
    @Test fun failedSaveIsNotRetriedByReminders() {
        var fail = false
        AppCore.storeFor = { object : StateStore(it) { override fun save(s: JsonObject) { if (fail) throw IOException("disc plin"); super.save(s) } } }
        imported(state(item("aaa1111", "2027-03-20"))); core.go()
        fail = true; add(core, item("bbb2222", "2027-03-18"))
        repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); pump(50) }
        assertEquals(1, core.app.saveFailed.value); alarmAt("2027-03-11T09:00")
    }

    // Ceasul telefonului dat înainte, cu aplicația închisă: abonamentele nu se reînnoiesc, dar memento-urile urmează ziua de acum.
    @Test fun backgroundNeverWritesTheAgenda() {
        imported(state(Json.parseToJsonElement("""{"id":"net1111","g":"sub","n":"Netflix","p":40,"c":"m","d":"2027-03-20"}""").jsonObject)); core.go()
        val file = File(dir, "buzunar.v2.json"); val before = file.readText(); val state = core.app.state.value
        time = at("2027-06-01T10:00"); send(Intent.ACTION_TIME_CHANGED)
        untilAlarm("programul de iunie", "2027-06-13T09:00")
        assertEquals(before, file.readText()); assertEquals(state, core.app.state.value)
        time = at("2027-06-13T09:00"); core.go(); assertEquals("Termenul e în 7 zile, pe 20 iun.", body(shown.single()))
        restart().go(); assertEquals(before, file.readText())
    }

    // ---- ecranul ----

    // Editat și închis imediat: programul nu așteaptă cele 1,5 s, procesul poate să nu mai existe atunci.
    @Test fun leavingTheAppSchedulesAtOnce() {
        imported(state(item("aaa1111", "2027-03-20")))
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            until("alarma") { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); alarms.singleOrNull()?.triggerAtMs == at("2027-03-13T09:00").toEpochMilli() }
            add(core, item("bbb2222", "2027-03-18")); screen.moveToState(Lifecycle.State.CREATED)
            untilAlarm("fără așteptare", "2027-03-11T09:00")
        }
    }

    @Test fun comingBackRefreshesThePlan() {
        imported(state(item("aaa1111", "2027-03-20")))
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            until("alarma") { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); alarms.singleOrNull()?.triggerAtMs == at("2027-03-13T09:00").toEpochMilli() }
            screen.moveToState(Lifecycle.State.CREATED); pump(100)
            time = at("2027-03-14T10:00"); screen.moveToState(Lifecycle.State.RESUMED)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2)); until("refăcut") { alarms.single().triggerAtMs > time.toEpochMilli() }
        }
    }

    // Până la Android 11 alarma exactă nu cere permisiune; de la 12 ar arunca fără ea.
    @Test @Config(sdk = [30, 31], qualifiers = "ro") fun alarmIsExactOnlyBelowAndroid12() {
        imported(state(item("aaa1111", "2027-03-20"))); core.go(); alarmAt("2027-03-13T09:00")
        val a = alarms.single(); assertTrue(a.isAllowWhileIdle)
        assertEquals("sdk ${Build.VERSION.SDK_INT}", Build.VERSION.SDK_INT < 31, a.windowLengthMs == 0L)
    }

    @Test fun nothingScheduledWhileImportPending() {
        oldAppNotOpened(); val files = dir.list()!!.toSet()
        assertFalse(core.go()); send(Intent.ACTION_TIME_CHANGED); pump(200)
        assertTrue(alarms.isEmpty()); assertTrue(shown.isEmpty()); assertEquals(files, dir.list()!!.toSet())
        assertNull(core.sync)
    }

    // ---- actualizare de la aplicația veche, fără să fie deschisă ----

    @Test fun updateWithoutOpeningAsksOnce() {
        oldAppNotOpened(); oldAlarms("nu e json", 5, """{"id":2,"schedule":{}}""", oldAlarm)
        send(Intent.ACTION_MY_PACKAGE_REPLACED); until("cererea") { shown.size == 1 }
        val n = shown.single()
        assertEquals("LaTimp s-a actualizat", title(n)); assertEquals("Deschide aplicația o dată, ca memento-urile să vină în continuare.", body(n))
        assertNull(shadowOf(n.contentIntent).savedIntent.getStringExtra(Notifier.ITEM))
        assertEquals("doar citit", 4, ctx.getSharedPreferences("NOTIFICATION_STORE", Context.MODE_PRIVATE).all.size)
        manager.cancelAll(); send(Intent.ACTION_BOOT_COMPLETED); pump(200)
        assertTrue(shown.isEmpty()); alarmAt("2027-03-12T09:00")
    }

    private fun old(id: Int, title: String, at: String) = """{"id":$id,"title":"$title","body":"Text $title","schedule":{"at":"${at(at)}","allowWhileIdle":true},"extra":{"tag":"lt-${at(at).toEpochMilli()}~$title~g","it":"$title"}}"""

    // Actualizată noaptea din Google Play și nedeschisă: memento-urile vechi vin la ora lor, cu textul lor, fără preluare.
    @Test fun oldRemindersRingWithoutOpening() {
        oldAppNotOpened(); val files = dir.list()!!.toSet()
        oldAlarms("nu e json", 5, "[]", """{"id":4,"schedule":{"at":"maine"}}""", """{"id":5,"title":"x","schedule":{"at":7}}""", old(6, "vechi11", "2027-03-08T09:00"), old(7, "bbb2222", "2027-03-15T09:00"), old(8, "aaa1111", "2027-03-12T09:00"), old(9, "ratat11", "2027-03-16T09:00"), old(10, "ultim11", "2027-03-20T09:00"))
        val store = ctx.getSharedPreferences("NOTIFICATION_STORE", Context.MODE_PRIVATE); val before = store.all.toMap()
        send(Intent.ACTION_MY_PACKAGE_REPLACED); until("cererea") { shown.size == 1 }; alarmAt("2027-03-12T09:00"); manager.cancelAll()
        time = at("2027-03-12T09:00"); send(Scheduler.FIRE); until("primul") { shown.size == 1 }
        assertEquals("aaa1111", title(shown.single())); assertEquals("Text aaa1111", body(shown.single())); alarmAt("2027-03-15T09:00")
        assertEquals("aaa1111", shadowOf(shown.single().contentIntent).savedIntent.getStringExtra(Notifier.ITEM))
        manager.cancelAll(); send(Intent.ACTION_BOOT_COMPLETED); pump(200); assertFalse(restart().go()); assertTrue("o singură dată", shown.isEmpty())
        time = at("2027-03-15T20:00"); assertFalse(restart().go()); assertEquals("telefon oprit la ora lui", "bbb2222", title(shown.single())); alarmAt("2027-03-16T09:00"); manager.cancelAll()
        time = at("2027-03-17T09:30"); assertFalse(restart().go()); assertTrue("mai vechi de o zi", shown.isEmpty()); alarmAt("2027-03-20T09:00")
        time = at("2027-03-20T09:00"); assertFalse(restart().go()); assertEquals("ultim11", title(shown.single())); assertTrue(alarms.isEmpty())
        assertEquals("doar citit", before, store.all); assertEquals("nimic preluat", files, dir.list()!!.toSet())
    }

    @Test @Config(sdk = [35], qualifiers = "ro", shadows = [FlakyNotifications::class]) fun failedOldReminderIsRetried() {
        oldAppNotOpened(); oldAlarms(old(1, "aaa1111", "2027-03-12T09:00")); assertFalse(core.go())
        time = at("2027-03-12T09:00"); FlakyNotifications.fail = true; assertFalse(core.go()); alarmAt("2027-03-12T09:15")
        FlakyNotifications.fail = false; time = at("2027-03-12T09:15"); assertFalse(core.go()); assertEquals("aaa1111", title(shown.single()))
    }

    // Deschisă după câteva zile: ce a sunat fără ea nu mai vine (nici ca „prea aproape”, nici termenul al doilea din grup), iar ce nu apucase să sune vine acum.
    @Test fun openingNeitherRepeatsNorLosesOldReminders() {
        val s = state(item("aaa1111", "2027-03-19"), item("bbb2222", "2027-03-19"), item("scurt11", "2027-03-16"), item("ddd4444", "2027-03-21"), item("eee5555", "2027-03-25"))
        val plan = Reminders.plan(s, time, ZoneId.systemDefault(), JsonObject(emptyMap()), emptyMap()) // programul site-ului, verificat cu oracolul
        oldAppNotOpened(mapOf("buzunar.v2" to s.toString(), "latimp.ln" to "1"))
        oldAlarms(*plan.map { """{"id":${Notifier.idOf(it.tag)},"title":"${it.title}","body":"${it.body}","schedule":{"at":"${it.at}","allowWhileIdle":true},"extra":{"tag":"${it.tag}","it":"${Reminders.itemId(it.tag)}"}}""" }.toTypedArray())
        time = at("2027-03-11T09:00"); assertFalse(core.go()); assertEquals("scurt11", title(shown.single())); manager.cancelAll()
        time = at("2027-03-12T09:00"); assertFalse(restart().go()); assertEquals("Termenul e în 7 zile, pe 19 mar. Și încă 1 termen.", body(shown.single())); manager.cancelAll()
        time = at("2027-03-14T09:20") // alarma de la 09:00 întârzie, iar aplicația e deschisă înaintea ei
        core.scope.launch { core.ready(screen = true) }; until("preluat") { core.app.canWrite.value }
        until("ce nu a sunat") { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); shown.isNotEmpty() }
        untilAlarm("următorul", "2027-03-18T09:00"); assertEquals(listOf("ddd4444"), shown.map(::title)); manager.cancelAll()
        core.go(); restart().go(); assertTrue(shown.isEmpty()); alarmAt("2027-03-18T09:00")
        time = at("2027-03-18T09:00"); restart().go(); assertEquals(listOf("eee5555"), shown.map(::title))
    }

    @Test @Config(sdk = [35], qualifiers = "en") fun requestFollowsThePhoneLanguage() {
        oldAppNotOpened(); oldAlarms(oldAlarm)
        send(Intent.ACTION_BOOT_COMPLETED); until("cererea") { shown.size == 1 }
        assertEquals("LaTimp was updated", title(shown.single())); assertEquals("Open the app once so your reminders keep coming.", body(shown.single()))
    }

    @Test fun freshInstallShowsNothing() {
        send(Intent.ACTION_MY_PACKAGE_REPLACED); pump(200); assertTrue(shown.isEmpty())
        oldAppNotOpened(); oldAlarms("nu e json", 5, """{"id":2,"schedule":{}}""", "[]"); send(Intent.ACTION_BOOT_COMPLETED); pump(200); assertTrue(shown.isEmpty())
    }

    @Test fun openingClearsTheRequest() {
        oldAppNotOpened(mapOf("buzunar.v2" to state(item("aaa1111", "2027-03-20")).toString(), "latimp.ln" to "1")); oldAlarms(oldAlarm)
        send(Intent.ACTION_MY_PACKAGE_REPLACED); until("cererea") { shown.size == 1 }
        core.scope.launch { core.ready(screen = true) }
        until("preluat") { core.app.canWrite.value && shown.isEmpty() }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2)); untilAlarm("alarma", "2027-03-13T09:00")
    }

    // „Memento de test peste o oră” scrie doar `nt.test`: alarma și notificarea vin prin programul adevărat, iar anularea îl scoate.
    @Test fun testInAnHourGoesThroughThePlan() {
        imported(state(item("aaa1111", "2027-03-25"))); core.go(); alarmAt("2027-03-18T09:00")
        fun test(v: String?) { core.app.update { s -> JsonObject(s + ("nt" to JsonObject(s["nt"]!!.jsonObject.let { n -> if (v == null) n - "test" else n + ("test" to JsonPrimitive(v)) }))) }; core.go() }
        test("${at("2027-03-10T11:00")}"); alarmAt("2027-03-10T11:00")
        test(null); alarmAt("2027-03-18T09:00")
        test("${at("2027-03-10T11:00")}"); time = at("2027-03-10T11:20"); send(Scheduler.FIRE); until("testul") { shown.size == 1 }
        assertEquals("LaTimp", title(shown.single())); assertEquals("Memento de test: așa arată un memento. Dacă îl vezi, memento-urile ajung la tine.", body(shown.single()))
        core.go(); assertEquals(1, shown.size); alarmAt("2027-03-18T09:00")
    }
}
