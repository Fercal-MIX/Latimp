package ro.latimp.app

import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ActivityScenario
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.cloud.Req
import ro.latimp.app.cloud.Session
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.app.cloud.aesKey
import ro.latimp.app.cloud.allowPatch
import ro.latimp.app.cloud.keystoreKey
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.core.LtState

/** Pornirea întreagă (`AppCore` și `MainViewModel`), din ecran sau din fundal: ce aduce aplicația veche, prima sincronizare și cursul valutar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncStartTest {
    private val server = FakeServer()
    private val key = aesKey()
    private val owner = ViewModelStore()
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) // al procesului
    private val core by lazy { AppCore(ctx, scope).also { it.screens = 1 } }
    private val dir: File get() = ctx.filesDir
    private val baseFile get() = File(dir, "sync-base.json")
    private val dump get() = File(dir, "legacy-localstorage.json")

    @Volatile private var rev = 5L
    @Volatile private var cloud = LtState.fresh()
    @Volatile private var fx: String? = null // null = 503
    @Volatile private var stateDown = false
    /** Agenda se citește abia după ce cursul a ajuns pe telefon. */
    @Volatile private var fxFirst = false
    @Volatile private var fxServed = false
    /** Răspunsul cu agenda așteaptă. */
    @Volatile private var hold = false
    private var reads = 0

    private fun answer(r: Req): Pair<Int, String> = when {
        r.path.startsWith("/rest/v1/app_config") -> (fx?.let { 200 to """[{"key":"fx","value":$it}]""" } ?: (503 to "")).also { fxServed = fx != null }
        !r.path.startsWith("/rest/v1/user_state") -> 404 to ""
        stateDown -> 503 to ""
        r.method == "GET" -> {
            while (hold) Thread.sleep(5)
            if (fxFirst) { while (!fxServed) Thread.sleep(5); Thread.sleep(300) }
            200 to synchronized(this) { """[{"state":$cloud,"rev":$rev}]""" }
        }
        else -> synchronized(this) {
            if (!r.path.contains("rev=eq.$rev&")) 200 to "[]"
            else { cloud = Json.parseToJsonElement(r.body).jsonObject["state"]!!.jsonObject; rev++; 200 to """[{"rev":$rev}]""" }
        }
    }

    /** Ora ecranului. Noaptea fața insulei doarme, cu o animație fără sfârșit: aici, fără regula Compose, `idle()` nu s-ar mai întoarce. */
    private val noon = LocalDate.now().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()

    @Before fun start() { AppCore.clock = { noon }; allowPatch(); AppCore.supaUrl = server.url; AppCore.sessionKey = { key }; server.reply = ::answer }
    @After fun stop() {
        hold = false; owner.clear(); scope.cancel(); server.close()
        AppCore.clock = Instant::now; AppCore.supaUrl = BuildConfig.SB_URL; AppCore.sessionKey = ::keystoreKey; AppCore.readWeb = { LegacyImport.readWebStorage(it) }; AppCore.storeFor = { StateStore(it) }
    }

    private fun open(o: ViewModelStore = owner) = ViewModelProvider(o, viewModelFactory { initializer { MainViewModel(ctx, core) } })[MainViewModel::class.java]
    /** Pornirea din fundal: alarmă sau FCM, fără ecran. */
    private fun background(): Boolean { var r: Boolean? = null; scope.launch { r = core.ready() }; until("ready") { r != null }; return r!! }
    /** Există date ale aplicației vechi; citirea din WebView e înlocuită cu [data] (`null` = eșuată). */
    private fun oldApp(data: suspend () -> Map<String, String>?) {
        File(ctx.applicationInfo.dataDir, "app_webview").mkdirs()
        AppCore.readWeb = { reads++; yield(); data() }
    }
    private fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle() // și ce vine de pe alte fire
            if (c()) return
            if (System.nanoTime() > end) throw AssertionError("așteptat: $what; cereri ${stateCalls()}")
            Thread.sleep(5)
        }
    }
    private fun pump(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) } }
    private fun stateCalls() = synchronized(server.requests) { server.requests.filter { it.path.startsWith("/rest/v1/user_state") }.map { it.method } }

    private fun item(id: String, n: String = id) = JsonObject(mapOf("id" to JsonPrimitive(id), "g" to JsonPrimitive("fac"), "n" to JsonPrimitive(n), "d" to JsonPrimitive("2099-01-10")))
    private fun euro(id: String) = JsonObject(mapOf("id" to JsonPrimitive(id), "g" to JsonPrimitive("sub"), "n" to JsonPrimitive(id), "cu" to JsonPrimitive("EUR"), "pa" to JsonPrimitive(10), "p" to JsonPrimitive(50), "c" to JsonPrimitive("m"), "d" to JsonPrimitive("2099-01-10")))
    private fun agenda(vararg items: JsonObject) = JsonObject(LtState.fresh() + mapOf<String, JsonElement>(
        "items" to JsonArray(items.toList()), "at" to JsonPrimitive(1000), "acct" to Json.parseToJsonElement("""{"p":"email","e":"a@b.ro","n":"","at":1,"v":true}"""),
    ))
    private fun items(s: JsonObject) = s["items"]!!.jsonArray.associate { it.jsonObject["id"]!!.jsonPrimitive.content to it.jsonObject }
    private fun MainViewModel.items() = items(app.state.value)
    private fun price(x: JsonObject?) = x?.get("p")?.jsonPrimitive?.content?.toDouble()
    private fun savedRev() = runCatching { Json.parseToJsonElement(baseFile.readText()).jsonObject["rev"]!!.jsonPrimitive.long }.getOrDefault(0)
    private fun signedIn() = SessionStore(File(dir, "session.bin")) { key }.save(Session("acc", "ref", System.currentTimeMillis() / 1000 + 36_000, "u1", "a@b.ro"))
    private fun legacyBase(s: JsonObject) = "latimp.sbase:u1" to """{"rev":5,"s":${JsonObject(s + ("fam" to JsonPrimitive("COD-SECRET")))}}"""
    private fun legacyAuth() = "latimp.auth" to """{"access_token":"acc","refresh_token":"ref","expires_at":${System.currentTimeMillis() / 1000 + 36_000},"user":{"id":"u1","email":"a@b.ro"}}"""

    // Pe site, după ultima sincronizare a telefonului: x editat, y șters, srv adăugat; pe telefon: loc adăugat.
    private val before = agenda(item("x"), item("y"))
    private val local = agenda(item("x"), item("y"), item("loc"))
    private fun serverMovedOn() { rev = 6; cloud = agenda(item("x", "X nou"), item("srv")) }
    private fun checkMerged(vm: MainViewModel, calls: List<String> = listOf("GET", "PATCH")) {
        until("trimis") { savedRev() == 7L }
        for (s in listOf(vm.app.state.value, cloud, StateStore(dir).load())) {
            assertEquals(setOf("x", "srv", "loc"), items(s).keys); assertEquals("X nou", items(s)["x"]!!["n"]!!.jsonPrimitive.content)
        }
        assertEquals(calls, stateCalls())
        assertFalse(dump.readText().contains("latimp.sbase")); assertFalse(baseFile.readText().contains("COD-SECRET"))
    }

    @Test fun updateFromOldAppMergesWithItsBase() {
        serverMovedOn()
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(before), "buzunar.v2" to local.toString()))
        checkMerged(open())
    }

    // Datele preluate cu o versiune Kotlin mai veche: sesiunea e deja mutată, baza e încă în copie.
    @Test fun earlierImportMergesWithOldAppBase() {
        serverMovedOn()
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyBase(before), "buzunar.v2" to local.toString())); signedIn()
        checkMerged(open())
    }

    @Test fun newerBaseIsNotReplacedByOldAppBase() {
        serverMovedOn()
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyBase(before), "buzunar.v2" to cloud.toString())); signedIn()
        baseFile.writeText("""{"uid":"u1","rev":6,"s":$cloud}""")
        val vm = open(); until("verificat") { vm.loaded.value && vm.sync.info.value.status == SyncStatus.Saved }
        pump(200)
        assertEquals(listOf("GET"), stateCalls().distinct()); assertEquals(6L, savedRev()); assertFalse(dump.readText().contains("latimp.sbase"))
    }

    // Baza există, dar nu se poate scrie: nu pleacă nicio cerere (unirea fără bază ar suprascrie contul); reîncercarea continuă de unde a rămas.
    @Test fun syncWaitsUntilOldAppBaseIsSaved() {
        serverMovedOn()
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(before), "buzunar.v2" to local.toString()))
        File(baseFile, "x").mkdirs()
        val vm = open(); until("eșec") { vm.loaded.value && vm.sync.info.value.status == SyncStatus.Failed }
        pump(200)
        assertEquals(emptyList<String>(), stateCalls()); assertTrue(dump.readText().contains("latimp.sbase:u1")); assertEquals(setOf("x", "y", "loc"), vm.items().keys)
        baseFile.deleteRecursively()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
        checkMerged(vm, listOf("PATCH", "GET", "PATCH")) // reîncercarea trimite întâi; versiunea veche e refuzată, apoi se unește
    }

    // După o deconectare baza veche nu mai are voie să revină.
    @Test fun oldAppBaseIsDroppedAfterSignOut() {
        serverMovedOn()
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyBase(before), "buzunar.v2" to local.toString()))
        SessionStore(File(dir, "session.bin")) { key }.save(null); signedIn()
        val vm = open(); until("trimis") { savedRev() == 7L }
        assertTrue("y" in vm.items()); assertFalse(dump.readText().contains("latimp.sbase"))
    }

    /** Pe site: `x` (în euro) șters; `z` (în euro) neatins. */
    private fun euroSetup() {
        val a = agenda(euro("x"), euro("z")); StateStore(dir).save(a); signedIn()
        baseFile.writeText("""{"uid":"u1","rev":5,"s":$a}""")
        cloud = a
    }
    private fun euroMovedOn() = synchronized(this) { rev = 6; cloud = agenda(euro("z"), item("srv")) }

    // Cursul nou nu are voie să pară o editare făcută aici înainte de citirea agendei.
    @Test fun rateWaitsForAgendaAtColdStart() {
        euroSetup(); euroMovedOn(); fx = """{"EUR":5.5}"""; fxFirst = true
        val vm = open()
        until("agenda și cursul") { vm.loaded.value && "srv" in vm.items() && price(vm.items()["z"]) == 55.0 }
        assertEquals(setOf("z", "srv"), vm.items().keys)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2)); until("trimis") { price(items(cloud)["z"]) == 55.0 }
        assertEquals(setOf("z", "srv"), items(cloud).keys)
    }

    @Test fun rateWaitsForAgendaOnResume() {
        euroSetup() // la pornire cursul nu se poate citi
        val vm = open(); until("pornit") { vm.loaded.value && vm.sync.info.value.status == SyncStatus.Saved }
        pump(200)
        euroMovedOn(); fx = """{"EUR":5.5}"""; fxServed = false; fxFirst = true
        vm.onResume()
        until("agenda și cursul") { "srv" in vm.items() && price(vm.items()["z"]) == 55.0 }
        assertEquals(setOf("z", "srv"), vm.items().keys)
    }

    @Test fun failedSyncDoesNotBlockRates() {
        euroSetup(); fx = """{"EUR":5.5}"""; stateDown = true
        val vm = open()
        until("cursul") { vm.loaded.value && price(vm.items()["z"]) == 55.0 }
        assertEquals(SyncStatus.Failed, vm.sync.info.value.status)
    }

    // ---- o singură stare pe proces ----

    @Test fun twoViewModelsShareOneState() {
        StateStore(dir).save(agenda(item("x")))
        val other = ViewModelStore()
        val a = open(); val b = open(other)
        until("pornite") { a.loaded.value && b.loaded.value }
        a.app.update { JsonObject(it + ("items" to JsonArray(listOf(item("nou"))))) }
        assertEquals(setOf("nou"), b.items().keys); assertSame(a.sync, b.sync)
        other.clear()
    }

    @Test fun readyRunsImportOnce() {
        oldApp { mapOf("buzunar.v2" to agenda(item("x")).toString()) }
        val got = mutableListOf<Boolean>()
        repeat(3) { scope.launch { got += core.ready(screen = true) } } // al doilea și al treilea vin cât primul citește
        until("gata") { got.size == 3 }
        assertEquals(listOf(true, true, true), got); assertTrue(background())
        assertEquals(1, reads); assertEquals(setOf("x"), items(core.app.state.value).keys)
    }

    // Actualizată peste aplicația veche și pornită întâi de o alarmă: nimic citit, scris sau trimis; ecranul preia apoi ca de obicei.
    @Test fun backgroundStartDoesNotImport() {
        serverMovedOn()
        oldApp { mapOf(legacyAuth(), legacyBase(before), "buzunar.v2" to local.toString()) }
        val files = dir.list()!!.toSet()
        assertFalse(background())
        pump(200)
        assertEquals(0, reads); assertNull(core.sync); assertFalse(core.app.canWrite.value)
        assertEquals(files, dir.list()!!.toSet()); assertEquals(0, server.requests.size)
        checkMerged(open()); assertEquals(1, reads)
    }

    @Test fun backgroundStartLoadsWithoutSyncing() {
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(before), "buzunar.v2" to local.toString()))
        serverMovedOn()
        assertTrue(background())
        pump(200)
        assertEquals(setOf("x", "y", "loc"), items(core.app.state.value).keys); assertEquals(0, server.requests.size)
        checkMerged(open())
    }

    // O preluare eșuată nu blochează pornirea și nu ține aplicația doar-citire până la oprirea procesului.
    @Test fun nextScreenRetriesFailedImport() {
        var ok = false
        oldApp { if (ok) mapOf(legacyAuth(), "buzunar.v2" to agenda(item("x")).toString()) else null }
        val a = open(); until("pornit") { a.loaded.value }
        assertFalse(a.app.canWrite.value); assertFalse(background()); assertEquals(1, reads)
        owner.clear(); ok = true
        val b = open(); until("reluat") { b.loaded.value }
        assertTrue(b.app.canWrite.value); assertEquals(setOf("x"), b.items().keys)
        until("sesiunea preluată") { b.sync.info.value.status == SyncStatus.Saved }
    }

    // Din fundal datele nu se reînnoiesc (ceasul telefonului poate fi greșit); ecranul deschis după aceea le reînnoiește și le scrie.
    @Test fun onlyAScreenRollsDates() {
        LegacyImport(dir, StateStore(dir)).apply(emptyMap())
        StateStore(dir).save(agenda(JsonObject(euro("x") + ("d" to JsonPrimitive("2020-01-10")))))
        val file = File(dir, "buzunar.v2.json"); val before = file.readText()
        fun day(s: JsonObject) = items(s)["x"]!!["d"]!!.jsonPrimitive.content
        assertTrue(background()); pump(200)
        assertEquals("2020-01-10", day(core.app.state.value)); assertEquals(before, file.readText())
        val vm = open(); until("pornit") { vm.loaded.value }
        assertTrue(day(vm.app.state.value) > "2026"); assertEquals(day(vm.app.state.value), day(StateStore(dir).load()))
    }

    @Test fun rotationKeepsSyncRunning() {
        serverMovedOn(); hold = true
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(before), "buzunar.v2" to local.toString()))
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val core = (ctx as LatimpApp).core
            until("cererea") { stateCalls() == listOf("GET") }
            val sync = core.sync
            screen.recreate()
            assertSame(sync, core.sync); assertTrue(core.visible)
            hold = false
            until("trimis") { savedRev() == 7L }
            assertEquals(listOf("GET", "PATCH"), stateCalls().take(2)); assertEquals(setOf("x", "srv", "loc"), items(cloud).keys)
            screen.moveToState(Lifecycle.State.CREATED); assertFalse(core.visible)
        }
    }

    // Bannerul scrie `nh` (se trimite) și `nl` (doar al telefonului), iar `nl` la fiecare revenire: o singură trimitere, fără altele după ea.
    @Test fun bannerIsUploadedOnce() {
        val s = JsonObject(agenda(JsonObject(item("x") + ("d" to JsonPrimitive(LocalDate.now().plusDays(7).toString())))) + mapOf("onb" to JsonPrimitive(true), "nl" to JsonPrimitive(noon.toEpochMilli() - 86_400_000)))
        cloud = s
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(s), "buzunar.v2" to s.toString()))
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val core = (ctx as LatimpApp).core
            fun history() = (core.app.state.value["nh"] as JsonArray).size
            until("bannerul") { history() == 1 }; until("trimis") { savedRev() == 6L }
            repeat(3) {
                AppCore.clock = { noon.plusSeconds(it + 1L) }
                screen.moveToState(Lifecycle.State.STARTED); screen.moveToState(Lifecycle.State.RESUMED)
                until("verificat din nou") { core.app.state.value["nl"].toString() == "${noon.toEpochMilli() + (it + 1) * 1000}" }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10)); pump(300)
            }
            assertEquals(1, history()); assertEquals(1, stateCalls().count { it == "PATCH" }); assertEquals(6L, rev)
        }
    }

    /** `onb` din contul cu agenda [s], după pornire și trei reveniri, și câte trimiteri s-au făcut. */
    private fun startQuestions(s: JsonObject): Pair<String, Int> {
        cloud = s
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(s), "buzunar.v2" to s.toString()))
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val core = (ctx as LatimpApp).core
            until("pornit") { core.sync?.info?.value?.status == SyncStatus.Saved }
            repeat(3) {
                AppCore.clock = { noon.plusSeconds(it + 1L) }
                screen.moveToState(Lifecycle.State.STARTED); screen.moveToState(Lifecycle.State.RESUMED)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10)); pump(300)
            }
            assertEquals(cloud["onb"], core.app.state.value["onb"])
        }
        return cloud["onb"]!!.jsonPrimitive.content to stateCalls().count { it == "PATCH" }
    }
    // Cine are termene nu mai primește întrebările de pornire ale site-ului; contul află o singură dată, iar agenda goală nu trimite nimic.
    @Test fun itemsAnswerTheStartQuestionsOnce() = assertEquals("true" to 1, startQuestions(agenda(item("x"))))
    @Test fun emptyAgendaKeepsTheStartQuestions() = assertEquals("false" to 0, startQuestions(agenda()))

    @Test fun syncFinishesAfterScreenCloses() {
        serverMovedOn(); hold = true
        LegacyImport(dir, StateStore(dir)).apply(mapOf(legacyAuth(), legacyBase(before), "buzunar.v2" to local.toString()))
        val vm = open(); until("cererea") { stateCalls() == listOf("GET") }
        owner.clear(); core.screens = 0; hold = false
        checkMerged(vm)
    }

    @Test fun failedSyncIsNotRetriedWithoutScreen() {
        euroSetup(); stateDown = true
        val vm = open(); until("eșec") { vm.loaded.value && vm.sync.info.value.status == SyncStatus.Failed }
        core.screens = 0
        val before = stateCalls().size
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10)); pump(200)
        assertEquals(before, stateCalls().size)
        core.screens = 1; stateDown = false; vm.onResume()
        until("reluat") { vm.sync.info.value.status == SyncStatus.Saved }
    }

    // Ecranul care a cerut preluarea dispare la mijlocul ei: preluarea continuă, iar cine urmează o așteaptă, nu o reia.
    @Test fun cancelledCallerLeavesCompleteCore() {
        val gate = CompletableDeferred<Unit>()
        oldApp { gate.await(); mapOf("buzunar.v2" to agenda(item("x")).toString()) }
        val first = scope.launch { core.ready(screen = true) }
        until("citirea") { reads == 1 }
        var second: Boolean? = null
        scope.launch { second = core.ready(screen = true) }
        first.cancel(); gate.complete(Unit)
        until("al doilea") { second != null }
        assertEquals(true, second); assertNotNull(core.sync); assertNotNull(core.config)
        assertEquals(1, reads); assertEquals(setOf("x"), items(core.app.state.value).keys)
    }

    // Încărcarea aruncă după ce starea a fost citită: nucleul nu e gata, iar apelul următor o reia.
    @Test fun failedLoadIsNotReady() {
        LegacyImport(dir, StateStore(dir)).apply(emptyMap())
        StateStore(dir).save(agenda(JsonObject(item("x") + mapOf("auto" to JsonPrimitive(true), "rep" to JsonPrimitive(-2147483647), "d" to JsonPrimitive("2020-01-10"))))) // iese din calendar
        fun attempt(): Result<Boolean> { var r: Result<Boolean>? = null; scope.launch { r = runCatching { core.ready(screen = true) } }; until("ready") { r != null }; return r!! }
        assertTrue(attempt().isFailure); assertTrue(attempt().isFailure); assertNull(core.sync)
        StateStore(dir).save(agenda(item("x")))
        assertTrue(attempt().getOrThrow()); assertNotNull(core.sync)
    }

    // FCM cheamă de pe firul lui: citirea și scrierile rămân pe cel principal.
    @Test fun readyMovesToMainThread() {
        val onMain = Collections.synchronizedList(mutableListOf<Boolean>())
        fun note() { onMain += Looper.myLooper() == Looper.getMainLooper() }
        AppCore.storeFor = { object : StateStore(it) { override fun save(s: JsonObject) { note(); super.save(s) } } }
        oldApp { note(); mapOf("buzunar.v2" to agenda(JsonObject(euro("x") + ("d" to JsonPrimitive("2020-01-10")))).toString()) }
        val job = scope.launch(Dispatchers.IO) { core.ready(screen = true) }
        until("gata") { job.isCompleted }
        assertEquals(listOf(true, true, true), onMain.toList()) // citirea, starea preluată, starea cu data reînnoită
    }

    // Închis și redeschis repede: `onStop` al ecranului vechi vine după `onStart` al celui nou.
    @Test fun lateStopOfOldScreenKeepsNewOneVisible() {
        val core = (ctx as LatimpApp).core
        val old = Robolectric.buildActivity(MainActivity::class.java).create().start()
        val new = Robolectric.buildActivity(MainActivity::class.java).create().start()
        old.stop(); assertTrue(core.visible)
        new.stop(); assertFalse(core.visible)
        old.destroy(); new.destroy()
    }
}
