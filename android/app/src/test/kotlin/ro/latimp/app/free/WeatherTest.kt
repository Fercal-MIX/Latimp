package ro.latimp.app.free

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from
import ro.latimp.app.AppCore
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.first.FirstHarness
import ro.latimp.app.lock.Wiper

private const val RAIN = "Azi: 1…9°, ploaie"

/** Vremea automată din „Idei” (q8f), în aplicația întreagă: permisiunea, locul, serverul și ce rămâne pe telefon. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3600dp")
internal class WeatherTest : FirstHarness() {
    private val server = FakeServer()
    private var time = today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant()
    /** Răspunsul la `wx_start` și `wx_poll`. */
    @Volatile private var reply: (String) -> String = { if ("wx_start" in it) """{"status":"wait"}""" else ok() }

    private fun day(n: Long, sy: String, mn: Int = 1, mx: Int = 9) = """{"d":"${today.plusDays(n)}","mn":$mn,"mx":$mx,"pr":0,"wet":0,"sy":"$sy"}"""
    private fun ok(sy: String = "rain") = """{"status":"ok","data":{"area":"44.4,26.1","now":{"tp":3},"days":[${(0L..3L).joinToString { day(it, sy) }}]}}"""

    @Before fun serve() { AppCore.supaUrl = server.url; AppCore.clock = { time }; server.reply = { r -> if ("/rpc/wx_" in r.path) 200 to reply(r.path) else 200 to "[]" }; location(true) }
    @After fun close() { server.close(); Wiper.reset() }

    private val lm get() = shadowOf(ctx.getSystemService(LocationManager::class.java))
    /** Locația telefonului, pornită (cu rețeaua ca sursă) sau oprită; metoda nu e publică. */
    private fun location(on: Boolean) {
        ReflectionHelpers.callInstanceMethod<Any?>(ctx.getSystemService(LocationManager::class.java), "setLocationEnabledForUser", from(Boolean::class.javaPrimitiveType, on), from(UserHandle::class.java, Process.myUserHandle()))
        lm.setProviderEnabled(LocationManager.NETWORK_PROVIDER, on)
    }
    private fun allow() = shadowOf(ctx).grantPermissions(ACCESS_COARSE_LOCATION)
    private fun place(lat: Double = 44.4268, lon: Double = 26.1025, ageMs: Long = 0) = Location(LocationManager.NETWORK_PROVIDER).apply { latitude = lat; longitude = lon; accuracy = 2000f; time = 1; elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - ageMs * 1_000_000 }
    private fun known(l: Location = place()) = lm.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, l)
    private fun later(ms: Long) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); settle() }
    private fun calls() = synchronized(server.requests) { server.requests.filter { "/rpc/wx_" in it.path } }
    private fun tab(t: String) { rule.onNodeWithTag("tab_$t").performClick(); settle() }
    private fun free() = tab("free")
    private fun waitFor(t: String) = until(t) { later(1500); shown(t) }
    private fun permissions(): List<String>? { var r: List<String>? = null; scenario.onActivity { r = shadowOf(it).lastRequestedPermission?.requestedPermissions?.toList() }; return r }
    @Suppress("DEPRECATION")
    private fun answer(ok: Boolean, again: Boolean = false) {
        if (ok) allow() else shadowOf(ctx.packageManager).setShouldShowRequestPermissionRationale(ACCESS_COARSE_LOCATION, again)
        scenario.onActivity { a ->
            val r = shadowOf(a).lastRequestedPermission
            ReflectionHelpers.setField(Activity::class.java, a, "mHasCurrentPermissionsRequest", false) // ca în `NotifTest`
            a.onRequestPermissionsResult(r.requestCode, r.requestedPermissions, intArrayOf(if (ok) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED))
        }
        settle()
    }
    private fun opened(): List<Intent> = generateSequence { shadowOf(ctx).nextStartedActivity }.toList()
    private val file get() = File(ctx.filesDir, "weather.json")
    /** Fișierele în care se găsește locul. */
    private fun traces(): List<String> = listOfNotNull(ctx.dataDir, ctx.externalCacheDir, ctx.getExternalFilesDir(null)).flatMap { it.walk().toList() }.filter { it.isFile && "44.4" in it.readBytes().decodeToString() }.map { it.name }.distinct()
    /** Pornită, cu locul știut și prognoza pe ecran. */
    private fun on() { allow(); known(); start(); free(); click("wx_on"); waitFor(RAIN) }

    @Test fun asksOnlyAfterTap() {
        known(); start(); free(); assertTrue(shown("Vremea automată")); assertTrue(shown("Folosim locația aproximativă (cam 10 km), doar pentru prognoză.")); later(20_000)
        assertNull(permissions()); assertEquals(0, calls().size); assertFalse(file.exists())
        click("wx_on"); assertEquals("doar cea aproximativă", listOf(ACCESS_COARSE_LOCATION), permissions()); assertEquals(0, calls().size); assertFalse("nu se apasă de două ori", has("wx_on"))
        answer(true); waitFor(RAIN); assertTrue(shown("Acum 3°. Ideile țin cont de asta: „Ploaie”.")); assertTrue(rule.onAllNodesWithContentDescription("Azi: între 1 și 9 grade, ploaie").fetchSemanticsNodes().isNotEmpty())
        val all = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.filter { "LOCATION" in it }
        assertEquals(listOf(ACCESS_COARSE_LOCATION), all)
        click("wx_src"); assertEquals("https://www.met.no/en", opened().last { it.action == Intent.ACTION_VIEW }.dataString)
    }

    @Test fun refusedOnceCanAskAgain() {
        known(); start(); free(); click("wx_on"); answer(false, again = true)
        assertTrue(shown("Îl poți permite acum: încearcă din nou și alege „Permite”.")); rule.onNodeWithTag("wx_solve").assertTextEquals("Încearcă din nou"); assertFalse(file.exists())
        click("wx_solve"); answer(true); waitFor(RAIN)
    }

    @Test fun refusedForeverOpensSettings() {
        known(); start(); free(); click("wx_on"); answer(false); opened()
        assertTrue(shown("Îl poți permite din setările telefonului, la Permisiuni.")); rule.onNodeWithTag("wx_solve").assertTextEquals("Deschide setările")
        click("wx_solve"); opened().single().let { assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, it.action); assertEquals("package:${ctx.packageName}", it.dataString) }
        leaveAndReturn(); assertTrue("nimic schimbat", has("wx_solve")); allow(); leaveAndReturn(); assertTrue(has("wx_on")); assertFalse(has("wx_solve")); later(2000); assertEquals("se caută doar la apăsare", 0, calls().size)
        click("wx_on"); waitFor(RAIN)
    }

    @Test fun locationOffSaysSo() {
        allow(); known(); location(false); start(); free(); click("wx_on"); opened()
        assertTrue(shown("Locația e oprită pe telefon.")); click("wx_solve"); assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, opened().single().action); assertEquals(0, calls().size)
        location(true); known(); leaveAndReturn(); click("wx_on"); waitFor(RAIN)
    }

    // Locul de ieri nu e bun: se caută altul, cel mult 15 secunde.
    @Test fun noFixInTime() {
        allow(); known(place(lat = 47.0, ageMs = 86_400_000)); start(); free(); click("wx_on"); assertTrue(shown("Aflăm vremea…")); later(14_000); assertFalse(has("wx_solve"))
        later(2_000); until("mesajul") { has("wx_solve") }; assertTrue(shown("Nu am putut afla locația.")); assertEquals(0, calls().size)
        click("wx_solve"); later(1_000); lm.simulateLocation(place()); waitFor(RAIN); assertTrue(calls().all { "47" !in it.body })
    }
    // Telefon fără serviciile Google și fără altă sursă: se spune pe loc.
    @Test fun noSourceAtAll() { allow(); for (p in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)) lm.setProviderEnabled(p, false); start(); free(); click("wx_on"); until("mesajul") { has("wx_solve") } }
    @Test fun leavingStopsTheSearch() {
        allow(); start(); free(); click("wx_on"); assertFalse(has("wx_on")); leaveAndReturn(); until("butonul") { has("wx_on") }; lm.simulateLocation(place()); later(2_000); assertEquals(0, calls().size); assertFalse(file.exists())
    }

    @Test fun roundedBeforeSending() {
        on(); assertEquals(listOf("/rest/v1/rpc/wx_start", "/rest/v1/rpc/wx_poll"), calls().map { it.path }); for (r in calls()) assertEquals(Json.parseToJsonElement("""{"p_lat":44.4,"p_lon":26.1}"""), Json.parseToJsonElement(r.body))
        assertFalse("nici pe telefon", "44.42" in file.readText())
    }

    @Test fun cachedForAnHour() {
        on(); val n = calls().size
        time = time.plusSeconds(3500); tab("agenda"); free(); leaveAndReturn(); later(2_000); assertEquals(n, calls().size); assertTrue(shown(RAIN))
        reply = { ok("snow") }; time = time.plusSeconds(200); tab("agenda"); free(); waitFor("Azi: 1…9°, ninsoare"); assertEquals(n + 1, calls().size); assertTrue(shown("Ideile țin cont de asta: „Frig”."))
    }

    @Test fun oldCopyOffline() {
        on(); server.reply = { 503 to "{}" }; time = time.plusSeconds(7200); tab("agenda"); free(); until("încercarea") { has("wx_again") }
        assertTrue(shown(RAIN)); assertTrue("cu ora ei", shown("Prognoza de la 09:00. Ideile țin cont de asta: „Ploaie”.")); assertFalse("gradele de atunci nu sunt de acum", shown("Acum 3°"))
        server.reply = { r -> 200 to reply(r.path) }; click("wx_again"); waitFor("Acum 3°.")
    }

    @Test fun failureCanBeRetried() {
        var begun = false
        for (bad in listOf("""{"status":"busy"}""", """{"status":"fail"}""", """{"status":"none"}""", """{"status":"bad"}""", "null", "[]", """{"status":"ok"}""", """{"status":"ok","data":{"days":[{"d":"$today","mn":null,"mx":null}]}}""")) {
            reply = { bad }; if (!begun) { begun = true; allow(); known(); start(); free(); click("wx_on") } else click("wx_again")
            val n = calls().size; until(bad) { has("wx_again") && calls().size >= n }; assertTrue(bad, shown("Nu am putut afla vremea acum")); assertFalse(bad, shown("null"))
        }
        reply = { """{"status":"wait"}""" }; val n = calls().size; click("wx_again"); until("renunță") { later(1500); has("wx_again") }; assertEquals("o dată, apoi de 12 ori", n + 13, calls().size)
        reply = { ok() }; click("wx_again"); waitFor(RAIN)
    }

    @Test fun personsChoiceWins() {
        File(ctx.filesDir.apply { mkdirs() }, "config.json").writeText("""{"content":{"fallback_ideas":["acasă | Parc 1 | Plimbare în parc | gratis","acasă | Parc 2 | Plimbare în parc | gratis","acasă | Parc 3 | Plimbare în parc | gratis","acasă | Puzzle 1 | Acasă | gratis","acasă | Puzzle 2 | Acasă | gratis"]}}""")
        fun titles() = (0..5).mapNotNull { i -> rule.onAllNodesWithTag("idea_$i").fetchSemanticsNodes(false).singleOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.first()?.text }
        on(); click("adjust"); rule.onNodeWithTag("flt_wx_1").assertIsSelected(); rule.onNodeWithTag("adjust").assertTextEquals("Ajustează · 1")
        click("ideas_go"); assertEquals("plouă: nimic afară", setOf("Puzzle 1", "Puzzle 2"), titles().toSet())
        click("flt_wx_0"); rule.onNodeWithTag("flt_wx_0").assertIsSelected(); rule.onNodeWithTag("flt_wx_1").assertIsNotSelected(); assertTrue(shown("Vremea pentru idei: „Senin”, din Ajustează.")); click("ideas_go"); assertTrue(titles().any { "Parc" in it })
        reply = { ok("snow") }; time = time.plusSeconds(7200); tab("agenda"); free(); waitFor("ninsoare"); rule.onNodeWithTag("flt_wx_0").assertIsSelected(); rotate(); rule.onNodeWithTag("flt_wx_0").assertIsSelected()
        click("flt_wx_0"); rule.onNodeWithTag("flt_wx_2").assertIsSelected() // fără alegere, revine cea automată
        click("wx_off"); island("Vremea automată e oprită"); assertFalse(has("wx_card")); rule.onNodeWithTag("flt_wx_2").assertIsNotSelected()
    }

    /** Cererea pornită deja se termină; alta nu mai pleacă. */
    private fun quiet(what: String) { Thread.sleep(200); settle(); val n = calls().size; repeat(4) { later(2_000); Thread.sleep(20) }; assertEquals(what, n, calls().size) }
    @Test fun stopsWhenLeft() {
        reply = { """{"status":"wait"}""" }; allow(); known(); start(pin = true); free(); click("wx_on"); until("întreabă") { later(1500); calls().size >= 3 }
        tab("agenda"); quiet("altă filă"); free(); var n = calls().size; until("reia") { later(1500); calls().size > n }
        scenario.moveToState(Lifecycle.State.CREATED); quiet("în fundal"); scenario.moveToState(Lifecycle.State.RESUMED); until("blocat") { has("lock") }; quiet("sub PIN"); n = calls().size; unlock(); until("reia") { later(1500); calls().size > n }
        click("wx_off"); quiet("oprită"); assertEquals("""{"no":1}""", file.readText())
    }

    @Test fun notNowRemembered() {
        start(); free(); click("wx_later"); assertFalse(has("wx_card")); assertEquals("""{"no":1}""", file.readText()); assertNull(permissions()); rotate(); assertTrue(has("sug_0")); assertFalse(has("wx_card")); assertEquals(0, calls().size)
    }
    @Test fun turnedOffForgetsThePlace() { on(); assertEquals(listOf("weather.json"), traces()); click("wx_off"); assertEquals(emptyList<String>(), traces()); assertFalse(has("wx_card")) }

    @Test fun oldAppChoiceImported() {
        start(legacy = mapOf("latimp.wx" to """{"on":1,"la":44.4,"lo":26.1}""")); free(); waitFor(RAIN); assertNull("locul e deja știut", permissions())
        assertEquals("nu rămâne și în copie", listOf("weather.json"), traces()); click("wx_off"); assertEquals(emptyList<String>(), traces())
    }
    @Test fun oldAppRefusalImported() { start(legacy = mapOf("latimp.wx" to """{"no":1}""")); free(); assertFalse(has("wx_card")); assertTrue(has("sug_0")); assertEquals("""{"no":1}""", file.readText()) }

    @Test @Config(shadows = [Wiper::class]) fun wipeRemovesPlace() {
        on(); assertEquals(listOf("weather.json"), traces()); rule.runOnUiThread { core.scope.launch { core.wipe() } }; until("șters") { Wiper.seen.size == 1 }; assertEquals(emptyList<String>(), traces())
    }

    @Test fun nothingInLogOrAccount() {
        on(); assertFalse("44.4" in state().toString()); tab("agenda"); assertFalse("44.4" in saved()) // `saved` cere fila Agendă
        for (l in ShadowLog.getLogs()) assertFalse(l.msg.orEmpty(), "44.4" in l.msg.orEmpty() || "44.4" in l.throwable?.toString().orEmpty())
        assertEquals("în nicio altă cerere", emptyList<String>(), server.requests.filter { "/rpc/wx_" !in it.path && "44.4" in it.path + it.body + it.headers }.map { it.path })
    }

    @Test @Config(qualifiers = "en-w360dp-h3600dp") fun englishTexts() {
        fun clean() { for (c in "ăâîșț") assertFalse("$c", shown("$c")) }
        reply = { """{"status":"fail"}""" }; known(); start(); free(); for (t in listOf("Automatic weather", "We use your approximate location (about 10 km), only for the forecast.", "Turn on", "Not now")) assertTrue(t, shown(t)); clean()
        click("wx_on"); assertTrue(shown("Getting the weather…")); answer(false, again = true); assertTrue(shown("try again and choose “Allow”.")); clean(); click("wx_solve"); answer(false); assertTrue(shown("You can allow it in the phone settings")); rule.onNodeWithTag("wx_solve").assertTextEquals("Open settings"); clean()
        allow(); leaveAndReturn(); click("wx_on"); waitFor("Couldn't get the weather right now"); assertTrue(shown("Try again in a little while.")); clean()
        reply = { ok("rainshowers_day") }; click("wx_again"); waitFor("Today: 1…9°, showers"); for (t in listOf("Now 3°. Ideas take it into account: “Rain”.", "Weather data:", "Turn off")) assertTrue(t, shown(t)); clean()
        click("adjust"); click("flt_wx_0"); assertTrue(shown("Weather for ideas: “Sunny”, under Adjust.")); click("flt_wx_0"); click("wx_off"); island("Automatic weather is off"); clean()
    }

    private fun fits() {
        val all = rule.onAllNodes(hasAnyAncestor(hasTestTag("wx_card")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true); val l = all.fetchSemanticsNodes(); assertTrue(l.size >= 4)
        for (n in l.indices) whole(l[n].config[SemanticsProperties.Text].joinToString { it.text }, all[n])
        for (t in listOf("wx_on", "wx_later", "wx_solve", "wx_again", "wx_src", "wx_off").filter(::has)) rule.onNodeWithTag(t).fetchSemanticsNode().size.let { assertTrue("$t $it", it.height >= 48 && it.width >= 48) }
    }
    private fun everythingFits() { known(); start(); free(); fits(); click("wx_on"); answer(false, again = true); fits(); click("wx_solve"); answer(false); fits(); allow(); leaveAndReturn(); reply = { ok("partlycloudy_day") }; click("wx_on"); waitFor("parțial noros"); fits() }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h3600dp") fun fitsOnASmallPhone() = everythingFits()
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ro-w320dp-h4800dp") fun fitsWithHugeText() { RuntimeEnvironment.setFontScale(2f); everythingFits() }
}
