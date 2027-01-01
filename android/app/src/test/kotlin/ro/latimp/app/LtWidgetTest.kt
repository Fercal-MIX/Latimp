package ro.latimp.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.widget.RemoteViews
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import java.io.File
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowAppWidgetManager
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.remind.ReminderReceiver
import ro.latimp.app.remind.Scheduler
import ro.latimp.core.LtState

/** Sistemul refuză desenarea widgetului. */
@Implements(AppWidgetManager::class)
class BrokenWidgets : ShadowAppWidgetManager() {
    @Implementation override fun updateAppWidget(appWidgetIds: IntArray, views: RemoteViews) { if (fail) throw IllegalStateException("probă"); super.updateAppWidget(appWidgetIds, views) }
    companion object { @Volatile var fail = false }
}

/** Widgetul: locul, datele și textele celui din aplicația veche (`mobile/native/LtWidget.java`, `q9x.html`). Ceasul e [time]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
@Suppress("DEPRECATION") // câmpurile `ScheduledAlarm`
class LtWidgetTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val dir: File get() = ctx.filesDir
    private val zone0 = TimeZone.getDefault()
    @Volatile private var time = at("2027-03-10T10:00")
    private val scopes = mutableListOf<CoroutineScope>()
    private val core get() = (ctx as LatimpApp).core
    private val alarms get() = shadowOf(ctx.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private val prefs get() = ctx.getSharedPreferences("latimp_widget", Context.MODE_PRIVATE)
    private val data get() = prefs.getString("data", null).orEmpty()
    private val widgets get() = shadowOf(AppWidgetManager.getInstance(ctx))

    @Before fun start() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Bucharest")); AppCore.clock = { time }; AppCore.supaUrl = "http://127.0.0.1:1" }
    @After fun stop() {
        scopes.forEach { it.cancel() }; core.scope.cancel(); TimeZone.setDefault(zone0)
        BrokenWidgets.fail = false; AppCore.clock = Instant::now; AppCore.supaUrl = BuildConfig.SB_URL; AppCore.readWeb = { LegacyImport.readWebStorage(it) }
    }

    private fun at(s: String, zone: String = "Europe/Bucharest") = LocalDateTime.parse(s).atZone(ZoneId.of(zone)).toInstant()
    private fun day(s: String, zone: String = "Europe/Bucharest") = at("${s}T00:00", zone).toEpochMilli()
    private fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (c()) return
            if (System.nanoTime() > end) throw AssertionError("așteptat: $what; date $data; alarme ${alarms.map { Instant.ofEpochMilli(it.triggerAtMs) }}")
            Thread.sleep(5)
        }
    }
    private fun pump(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) } }
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun AppCore.write() { var done = false; scope.launch { widget.write(); done = true }; until("scris") { done } }
    private fun restart() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).let { scopes += it; AppCore(ctx, it) }
    private fun send(action: String) = ctx.sendBroadcast(Intent(action).setClass(ctx, ReminderReceiver::class.java))

    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun item(id: String, d: String, n: String = id, more: String = "") = json("""{"id":"$id","g":"per","t":"prog","n":"$n","d":"$d"$more}""")
    private fun state(vararg items: JsonObject, more: String = "") = LtState.migrate(json("""{"at":1,"onb":true,"nt":{"d":7,"h":"09:00","push":true},"items":${JsonArray(items.toList())}$more}"""))
    private fun imported(s: JsonObject, vararg more: Pair<String, String>) = LegacyImport(dir, StateStore(dir)).apply(mapOf("buzunar.v2" to s.toString(), *more))
    private val pin = "latimp.lock" to """{"s":"${"a".repeat(32)}","h":"${"b".repeat(64)}","b":false,"t":0}"""
    /** Ca înainte de prima pornire a aplicației acesteia: PIN-ul se caută în copie. */
    private fun noLock() { File(dir, "lock.json").delete() }
    private fun oldAppNotOpened() { File(ctx.applicationInfo.dataDir, "app_webview").mkdirs(); AppCore.readWeb = { null } }

    /** Ce scria `LtNative.setWidget`: `{"lang":…,"items":[{"t":titlu,"d":miezul nopții,"l":data}]}`. */
    private fun oldData(vararg i: Triple<String, String, String>, lang: String = "ro") =
        put("""{"lang":"$lang","items":[${i.joinToString(",") { (t, d, l) -> """{"t":"$t","d":${day(d)},"l":"$l"}""" }}]}""")
    private fun put(s: String) { prefs.edit().putString("data", s).commit() }

    private fun place(): Int = widgets.createWidget(LtWidget::class.java, R.layout.lt_widget)
    private fun text(w: Int, id: Int) = widgets.getViewFor(w).findViewById<TextView>(id).text.toString()
    private fun first(w: Int) = listOf(R.id.lt_n, R.id.lt_u, R.id.lt_t, R.id.lt_d).map { text(w, it) }
    private fun rows(w: Int) = listOf(R.id.lt_r1t to R.id.lt_r1w, R.id.lt_r2t to R.id.lt_r2w, R.id.lt_r3t to R.id.lt_r3w).map { (t, n) -> text(w, t) to text(w, n) }
    private val noRows = List(3) { "" to "" }
    private val nothing = listOf("–", "", "Nimic programat", "Deschide LaTimp și adaugă un termen")

    // Android leagă widgeturile de pe ecran de numele componentei: cu altul, dispar la actualizare.
    @Test fun widgetKeepsComponentName() {
        val r = ctx.packageManager.getReceiverInfo(ComponentName("ro.latimp.app", "ro.latimp.app.LtWidget"), PackageManager.GET_META_DATA)
        assertFalse(r.exported); assertEquals(R.xml.lt_widget_info, r.metaData.getInt("android.appwidget.provider"))
        assertTrue(ctx.packageManager.queryBroadcastReceivers(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(ctx.packageName), 0).any { it.activityInfo.name == r.name })
        val xml = ctx.resources.getXml(R.xml.lt_widget_info); while (xml.name != "appwidget-provider") xml.next()
        val ns = "http://schemas.android.com/apk/res/android"
        assertEquals(R.layout.lt_widget, xml.getAttributeResourceValue(ns, "initialLayout", 0)); assertNull("48 de treziri pe zi", xml.getAttributeValue(ns, "updatePeriodMillis"))
    }

    // Actualizată din Google Play și nedeschisă: widgetul merge doar cu datele vechi, fără preluare.
    @Test fun oldDataIsShownBeforeImport() {
        oldAppNotOpened(); oldData(Triple("Dentist", "2027-03-11", "11 mar."), Triple("RCA · Logan", "2027-03-15", "15 mar.")); val before = data; val files = dir.list()!!.toSet()
        val w = place()
        assertEquals(listOf("1", "zi", "Dentist", "11 mar."), first(w)); assertEquals(listOf("RCA · Logan" to "în 5 zile", "" to "", "" to ""), rows(w))
        assertEquals("LaTimp · Ce urmează", text(w, R.id.lt_h))
        send(Intent.ACTION_MY_PACKAGE_REPLACED); pump(300); send(Intent.ACTION_BOOT_COMPLETED); pump(300)
        assertEquals(listOf("1", "zi", "Dentist", "11 mar."), first(w)); assertEquals(before, data); assertEquals(files, dir.list()!!.toSet()); assertNull(core.sync)
    }

    @Test fun nextFourFutureItems() {
        oldData(Triple("trecut", "2027-03-09", "9 mar."), Triple("azi", "2027-03-10", "10 mar."), Triple("maine", "2027-03-11", "11 mar."), Triple("trei", "2027-03-12", "12 mar."), Triple("patru", "2027-04-10", "10 apr."), Triple("cinci", "2027-05-10", "10 mai"))
        val w = place()
        assertEquals(listOf("0", "zile", "azi", "10 mar."), first(w)); assertEquals(listOf("maine" to "mâine", "trei" to "în 2 zile", "patru" to "în 31 de zile"), rows(w))

        val many = (1..9).map { item("t$it", "2027-04-0$it") }.reversed().toTypedArray()
        val s = state(*many, item("lung", "2027-03-20", "x".repeat(80)), item("exemplu", "2027-03-11", more = ""","ex":1"""), item("gresit", "2027-02-30"), item("trecut", "2027-03-09"),
            json("""{"id":"auto","g":"auto","t":"rca","n":"Logan","d":"2027-03-10"}"""))
        val o = widgetData(s, LocalDate.parse("2027-03-10"), false, ZoneId.of("Europe/Bucharest"), mapOf("rca" to "RCA"))
        assertEquals(setOf("lang", "items"), o.keys); assertEquals("ro", o["lang"]!!.jsonPrimitive.content)
        val items = o["items"]!!.jsonArray.map { it.jsonObject }
        assertTrue(items.all { it.keys == setOf("t", "d", "l") })
        assertEquals(listOf("RCA · Logan", "x".repeat(60), "t1", "t2", "t3", "t4", "t5", "t6"), items.map { it["t"]!!.jsonPrimitive.content })
        assertEquals("10 mar.", items[0]["l"]!!.jsonPrimitive.content); assertFalse(items[0]["d"]!!.jsonPrimitive.isString); assertEquals(day("2027-03-10"), items[0]["d"]!!.jsonPrimitive.long)
    }

    @Test fun titlesHiddenWithPin() {
        val s = state(item("aaa1111", "2027-03-12", "Dentist"))
        imported(s, pin); oldData(Triple("Dentist", "2027-03-12", "12 mar.")); val w = place()
        core.write()
        assertEquals(listOf("2", "zile", "Termen", "12 mar."), first(w)); assertFalse(data.contains("Dentist"))
        assertFalse("latimp.lock" in File(dir, "legacy-localstorage.json").readText()); oldData(Triple("Dentist", "2027-03-12", "12 mar.")); restart().write()
        assertEquals("și după ce a ieșit din copie", "Termen", text(w, R.id.lt_t)); assertFalse(data.contains("Dentist"))
        // copia din care se află nu se poate citi
        noLock(); File(dir, "legacy-localstorage.json").writeText("{rupt"); oldData(Triple("Dentist", "2027-03-12", "12 mar.")); restart().write()
        assertEquals("Termen", text(w, R.id.lt_t)); assertFalse(data.contains("Dentist"))
        // nici reînnoirea care eșuează nu lasă titlurile pe ecran
        StateStore(dir).save(state(item("aaa1111", "2027-03-12", "Dentist"), json("""{"id":"stricat","g":"per","t":"prog","n":"x","auto":true,"rep":-2147483647,"d":"2020-01-10"}""")))
        oldData(Triple("Dentist", "2027-03-12", "12 mar.")); restart().write()
        assertEquals("Termen", text(w, R.id.lt_t)); assertFalse(data.contains("Dentist"))
        // fără PIN în copie
        noLock(); imported(s); restart().write(); assertEquals("Dentist", text(w, R.id.lt_t))
        // preluarea încă nefăcută
        File(dir, "legacy-import.done").delete(); assertTrue(restart().locked())
    }

    @Test fun widgetFollowsPin() {
        imported(state(item("aaa1111", "2027-03-12", "Dentist"))); val w = place(); core.write(); later(1000); pump(100); assertEquals("Dentist", text(w, R.id.lt_t))
        runBlocking { core.lock.set("7391") }; until("pornit") { later(300); text(w, R.id.lt_t) == "Termen" }; assertFalse(data.contains("Dentist"))
        core.lock.clear(); until("oprit") { later(300); text(w, R.id.lt_t) == "Dentist" }
    }

    // Venit din cont: `adopt` nu trece prin `onSaved`.
    @Test fun adoptedItemsReachWidget() {
        imported(state()); val w = place(); core.write(); assertEquals(nothing, first(w))
        later(1000); pump(100)
        core.app.adopt(state(item("aaa1111", "2027-03-20", "Din cont")))
        later(700); pump(100); assertEquals(nothing, first(w))
        later(100); until("termenul") { first(w) == listOf("10", "zile", "Din cont", "20 mar.") }
        core.app.update { JsonObject(it + ("items" to JsonArray(emptyList()))) }; later(800); until("gol") { first(w) == nothing }
    }

    @Test fun emptyAgendaText() {
        val w = place(); assertEquals(nothing, first(w)); assertEquals(noRows, rows(w))
        imported(state(item("trecut", "2027-03-01"))); core.write()
        assertEquals("""{"lang":"ro","items":[]}""", data); assertEquals(nothing, first(w))
    }

    @Test fun dayCountAcrossClockChangeAndZone() {
        oldData(Triple("primavara", "2027-03-29", ""), Triple("vara", "2027-04-10", "")); time = at("2027-03-27T23:30"); val w = place()
        assertEquals("ziua de 23 de ore", "2", text(w, R.id.lt_n)); assertEquals("în 14 zile", rows(w)[0].second)
        time = at("2027-10-30T00:10"); oldData(Triple("toamna", "2027-11-01", "")); assertEquals("ziua de 25 de ore", "2", text(place(), R.id.lt_n))
        // zburat, cu datele scrise acasă
        oldData(Triple("acasa", "2027-03-15", ""))
        for (z in listOf("America/New_York", "Asia/Tokyo")) for (h in listOf("00:10", "23:50")) {
            TimeZone.setDefault(TimeZone.getTimeZone(z)); time = at("2027-03-10T$h", z); assertEquals("$z $h", "5", text(place(), R.id.lt_n))
        }
        val o = widgetData(state(item("aaa1111", "2027-03-15")), LocalDate.parse("2027-03-10"), false, ZoneId.of("Asia/Tokyo"), emptyMap())
        assertEquals(day("2027-03-15", "Asia/Tokyo"), o["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.long)
    }

    // Plătit ieri, cu aplicația închisă: rămâne în widget, cu data următoare, iar agenda de pe disc nu se schimbă.
    @Test fun renewedSubscriptionStays() {
        imported(state(json("""{"id":"net1111","g":"sub","n":"Netflix","p":40,"c":"m","d":"2027-03-12"}"""))); val w = place(); core.write()
        assertEquals(listOf("2", "zile", "Netflix", "12 mar."), first(w))
        val file = File(dir, "buzunar.v2.json"); val before = file.readText(); val state = core.app.state.value
        time = at("2027-03-13T00:00"); send(LtWidget.MIDNIGHT)
        until("reînnoit") { first(w) == listOf("30", "zile", "Netflix", "12 apr.") }
        assertEquals(before, file.readText()); assertEquals(state, core.app.state.value)
    }

    private fun midnight(s: String) { assertEquals(listOf(day(s)), alarms.map { it.triggerAtMs }) }

    @Test fun midnightUpdatesText() {
        oldAppNotOpened(); send(Intent.ACTION_BOOT_COMPLETED); pump(200); assertTrue("fără widget, fără alarmă", alarms.isEmpty())
        oldData(Triple("Dentist", "2027-03-12", "12 mar.")); val w = place()
        assertEquals("2", text(w, R.id.lt_n)); midnight("2027-03-11")
        val a = alarms.single()
        assertEquals("nu trezește telefonul", AlarmManager.RTC, a.type); assertTrue("nu întârzie ore", a.windowLengthMs in 0..600_000)
        time = at("2027-03-11T00:00"); a.operation!!.send(); until("mâine") { text(w, R.id.lt_n) == "1" }; midnight("2027-03-12"); pump(200)
        // ce o pierde sau o lasă la ora greșită
        for (e in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED)) {
            ctx.getSystemService(AlarmManager::class.java).cancel(alarms.single().operation!!); send(e); until(e) { alarms.isNotEmpty() }; midnight("2027-03-12"); pump(100)
        }
        time = at("2027-03-12T08:00"); send(Intent.ACTION_TIME_CHANGED); until("azi") { text(w, R.id.lt_n) == "0" }; midnight("2027-03-13"); pump(100)
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York")); send(Intent.ACTION_TIMEZONE_CHANGED)
        until("ora locală") { alarms.single().triggerAtMs == day("2027-03-13", "America/New_York") }
    }

    // Oprită forțat, aplicația își pierde alarmele. Deschisă după două zile, cu aceeași agendă: datele sunt aceleași, zilele nu.
    @Test fun openingRepairsAStaleWidget() {
        imported(state(item("aaa1111", "2027-03-12", "Dentist"))); val w = place(); core.write(); assertEquals("2", text(w, R.id.lt_n)); val before = data
        ctx.getSystemService(AlarmManager::class.java).cancel(alarms.single().operation!!); time = at("2027-03-12T10:00")
        restart().write(); assertEquals(before, data); assertEquals("0", text(w, R.id.lt_n)); midnight("2027-03-13")
    }

    // Același receptor: widgetul care nu se poate desena nu oprește memento-ul, iar cele două alarme nu se înlocuiesc una pe alta.
    @Test @Config(sdk = [35], qualifiers = "ro", shadows = [BrokenWidgets::class]) fun brokenWidgetDoesNotStopReminders() {
        fun both(reminder: String, midnight: String) = until("$reminder și $midnight") {
            alarms.associate { shadowOf(it.operation).savedIntent.action to it.triggerAtMs } == mapOf(Scheduler.FIRE to at(reminder).toEpochMilli(), LtWidget.MIDNIGHT to day(midnight)) && alarms.size == 2
        }
        imported(state(item("aaa1111", "2027-03-20"), item("bbb2222", "2027-03-25")), "latimp.ln" to "1"); BrokenWidgets.fail = true; place()
        send(Intent.ACTION_TIME_CHANGED); both("2027-03-13T09:00", "2027-03-11")
        time = at("2027-03-13T09:00"); send(Scheduler.FIRE); both("2027-03-18T09:00", "2027-03-14")
        assertEquals(listOf("aaa1111"), shadowOf(ctx.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() })
    }

    @Test fun corruptDataShowsEmptyText() {
        for (bad in listOf("", "{rupt", "[]", "5", """{"items":5}""", """{"items":[1]}""", """{"items":[{"t":"Dentist"}]}""", """{"items":[{"t":"Dentist","d":${day("2027-03-12")}},{"t":"x","d":"maine"}]}""")) {
            put(bad); val w = place(); assertEquals(bad, nothing, first(w)); assertEquals(bad, noRows, rows(w))
        }
        prefs.edit().putInt("data", 5).commit(); assertEquals(nothing, first(place()))
        imported(state(item("aaa1111", "2027-03-12", "Dentist"))); core.write(); assertEquals("Dentist", text(place(), R.id.lt_t)) // se repară singur
    }

    // Limba aplicației, nu a telefonului.
    @Test fun englishTexts() {
        imported(state(json("""{"id":"aaa1111","g":"fac","t":"cur","n":"Enel","d":"2027-03-11"}"""), item("bbb2222", "2027-03-11", "Dentist"), item("ccc3333", "2027-03-15"), item("ddd4444", "2027-09-16"), more = ""","lang":"en""""))
        core.write(); val w = place()
        assertEquals("LaTimp · Coming up", text(w, R.id.lt_h)); assertEquals(listOf("1", "day", "Electricity · Enel", "11 Mar"), first(w))
        assertEquals(listOf("Dentist" to "tomorrow", "ccc3333" to "in 5 days", "ddd4444" to "in 190 days"), rows(w))
        time = at("2027-03-15T10:00"); assertEquals("0" to "days", place().let { text(it, R.id.lt_n) to text(it, R.id.lt_u) })
        noLock(); imported(StateStore(dir).load(), pin); restart().write(); assertEquals("Deadline", text(place(), R.id.lt_t))
        put("""{"lang":"en","items":[]}"""); assertEquals(listOf("–", "", "Nothing coming up", "Open LaTimp to add a date"), first(place()))
    }

    // Ștergerea datelor: nici scrierea începută, nici cea care așteaptă nu aduc titlurile înapoi.
    @Test fun clearedWidgetStaysEmpty() {
        imported(state(item("aaa1111", "2027-03-12", "Dentist"))); val w = place(); core.write(); assertEquals("Dentist", text(w, R.id.lt_t)); later(1000); pump(100)
        core.app.update { JsonObject(it + ("items" to JsonArray(it["items"]!!.jsonArray + item("bbb2222", "2027-03-11", "Analize")))) } // așteaptă 0,8 s
        var done = false
        core.scope.launch { core.widget.write() }; core.scope.launch { core.widget.clear(); done = true }; core.scope.launch { core.widget.write() }
        until("golit") { done }; assertEquals("{}", data); assertEquals(nothing, first(w)); assertEquals(noRows, rows(w))
        core.app.update { JsonObject(it + ("lang" to JsonPrimitive("en"))) }; core.widget.finishWaiting(); later(2000); pump(200)
        assertEquals("{}", data); assertEquals(nothing, first(w))
    }

    // Editat și închis imediat: datele nu așteaptă cele 0,8 s, procesul poate să nu mai existe atunci.
    @Test fun leavingTheAppWritesAtOnce() {
        imported(state()); val w = place()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            until("prima scriere") { later(200); data.isNotEmpty() }; later(1000); pump(100)
            assertNotNull(core.app.update { JsonObject(it + ("items" to JsonArray(listOf(item("aaa1111", "2027-03-12", "Dentist"))))) })
            screen.moveToState(Lifecycle.State.CREATED); until("fără așteptare") { text(w, R.id.lt_t) == "Dentist" }
        }
    }
}
