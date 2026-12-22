package ro.latimp.app

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import java.time.Duration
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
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

/** Pornirea întreagă (`MainViewModel`) cu un cont: ce aduce aplicația veche, prima sincronizare și cursul valutar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncStartTest {
    private val server = FakeServer()
    private val key = aesKey()
    private val owner = ViewModelStore()
    private val dir: File get() = RuntimeEnvironment.getApplication().filesDir
    private val baseFile get() = File(dir, "sync-base.json")
    private val dump get() = File(dir, "legacy-localstorage.json")

    @Volatile private var rev = 5L
    @Volatile private var cloud = LtState.fresh()
    @Volatile private var fx: String? = null // null = 503
    @Volatile private var stateDown = false
    /** Agenda se citește abia după ce cursul a ajuns pe telefon. */
    @Volatile private var fxFirst = false
    @Volatile private var fxServed = false

    private fun answer(r: Req): Pair<Int, String> = when {
        r.path.startsWith("/rest/v1/app_config") -> (fx?.let { 200 to """[{"key":"fx","value":$it}]""" } ?: (503 to "")).also { fxServed = fx != null }
        !r.path.startsWith("/rest/v1/user_state") -> 404 to ""
        stateDown -> 503 to ""
        r.method == "GET" -> {
            if (fxFirst) { while (!fxServed) Thread.sleep(5); Thread.sleep(300) }
            200 to synchronized(this) { """[{"state":$cloud,"rev":$rev}]""" }
        }
        else -> synchronized(this) {
            if (!r.path.contains("rev=eq.$rev&")) 200 to "[]"
            else { cloud = Json.parseToJsonElement(r.body).jsonObject["state"]!!.jsonObject; rev++; 200 to """[{"rev":$rev}]""" }
        }
    }

    @Before fun start() { allowPatch(); MainViewModel.supaUrl = server.url; MainViewModel.sessionKey = { key }; server.reply = ::answer }
    @After fun stop() { owner.clear(); MainViewModel.supaUrl = BuildConfig.SB_URL; MainViewModel.sessionKey = ::keystoreKey; server.close() }

    private fun open() = ViewModelProvider(owner, viewModelFactory { initializer { MainViewModel(RuntimeEnvironment.getApplication(), StateStore(dir)) } })[MainViewModel::class.java]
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
}
