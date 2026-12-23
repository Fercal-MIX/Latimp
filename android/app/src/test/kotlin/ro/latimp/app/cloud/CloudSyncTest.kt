package ro.latimp.app.cloud

import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.latimp.app.cloud.CloudSync.Event
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.core.LtState
import ro.latimp.core.Sync

private val TODAY = LocalDate.of(2026, 12, 22)
private const val SAVE = 1_200L
private const val MIN = 60_000L

class CloudSyncTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private val key = aesKey()
    private var time = 1_000_000_000_000L
    private val sessions by lazy { SessionStore(File(folder.root, "session.bin")) { key } }
    private val baseFile get() = File(folder.root, "sync-base.json")

    // user_state: un rând, cu `rev` crescut la fiecare UPDATE
    @Volatile private var rev = 0L // 0 = fără rând
    @Volatile private var cloud = LtState.fresh()
    /** Răspunsul serverului în locul rândului; `null` = răspunde normal. */
    @Volatile private var refuse: (Req) -> Pair<Int, String>? = { null }

    private fun userState(r: Req): Pair<Int, String> {
        refuse(r)?.let { return it }
        return synchronized(this) {
            when (r.method) {
                "GET" -> 200 to if (rev == 0L) "[]" else """[{"state":$cloud,"rev":$rev}]"""
                "PATCH" -> if (rev == 0L || !r.path.contains("rev=eq.$rev&")) 200 to "[]" else { cloud = state(r); rev++; 200 to """[{"rev":$rev}]""" }
                else -> if (rev != 0L) 409 to """{"code":"23505"}""" else { cloud = state(r); rev = 1; 201 to """[{"rev":1}]""" }
            }
        }
    }
    private fun state(r: Req) = body(r)["state"]!!.jsonObject
    private fun body(r: Req) = Json.parseToJsonElement(r.body).jsonObject
    private fun calls() = synchronized(server.requests) { server.requests.map { it.method } }

    // Timpul: pauzele nu trec singure, le încheie testul.
    private class Pause(val ms: Long) { val gate = CompletableDeferred<Unit>() }
    private val pauses = mutableListOf<Pause>()
    private suspend fun pause(ms: Long) { val p = Pause(ms); pauses += p; try { p.gate.await() } finally { pauses -= p } }
    private suspend fun fire(ms: Long) { until("pauza de $ms") { pauses.any { it.ms == ms } }; pauses.first { it.ms == ms }.gate.complete(Unit); delay(1) }
    private suspend fun until(what: String, c: () -> Boolean) {
        try { withTimeout(5_000) { while (!c()) delay(2) } } catch (e: Exception) { throw AssertionError("așteptat: $what; cereri ${calls()}; pauze ${pauses.map { it.ms }}", e) }
    }
    /** Destul cât o cerere în plus să ajungă la serverul local. */
    private suspend fun settle() = delay(150)

    private fun agenda(vararg ids: String, more: Map<String, JsonPrimitive> = emptyMap()) = JsonObject(LtState.fresh() + mapOf(
        "items" to JsonArray(ids.map { item(it) }), "at" to JsonPrimitive(1000),
        "acct" to Json.parseToJsonElement("""{"p":"email","e":"A@b.ro","n":"","at":1,"v":true}"""),
    ) + more)
    private fun item(id: String) = JsonObject(mapOf("id" to JsonPrimitive(id), "g" to JsonPrimitive("fac"), "n" to JsonPrimitive(id), "d" to JsonPrimitive("2030-01-10")))
    private fun ids(s: JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }.toSet()
    private fun JsonObject.plusItem(id: String) = JsonObject(this + ("items" to JsonArray(this["items"]!!.jsonArray + item(id))))
    private fun JsonObject.minusItem(id: String) = JsonObject(this + ("items" to JsonArray(this["items"]!!.jsonArray.filter { it.jsonObject["id"]!!.jsonPrimitive.content != id })))
    private fun writeBase(rev: Long, s: JsonObject, uid: String = "u1") = baseFile.writeText("""{"uid":"$uid","rev":$rev,"s":$s}""")
    private fun savedBase() = Json.parseToJsonElement(baseFile.readText()).jsonObject
    private fun savedRev() = runCatching { savedBase()["rev"]!!.jsonPrimitive.long }.getOrDefault(0)

    private var screen = true // se vede ecranul aplicației
    private var baseBroken = false // baza nu se poate citi

    /** Baza pe un disc lent: scrierea începe, dar ajunge la loc abia după [gate] (`AtomicFile` întreabă `isDirectory` chiar înaintea redenumirii). */
    private fun slowBase(gate: CountDownLatch) = object : File(baseFile.path) {
        override fun isDirectory(): Boolean { gate.await(5, TimeUnit.SECONDS); return super.isDirectory() }
    }

    private class Phone(val app: AppState, val supa: Supa, val sync: CloudSync, val events: MutableList<Event>)

    /** Aplicația pornită cu [local] pe disc; firul `runBlocking` ține loc de fir principal. */
    private fun phone(
        local: JsonObject, imported: Boolean = true, session: Session? = Session("acc", "ref", time / 1000 + 36_000, "u1", "a@b.ro"),
        store: StateStore = StateStore(folder.root), basePath: File = baseFile, block: suspend Phone.() -> Unit,
    ) = runBlocking {
        StateStore(folder.root).save(local); sessions.save(session)
        val import = LegacyImport(folder.root, store); if (imported) import.apply(emptyMap())
        val app = AppState(store, import); app.load(TODAY)
        val job = Job(coroutineContext[Job])
        val scope = CoroutineScope(coroutineContext + job)
        val supa = Supa(server.url, "pub-key", sessions) { time }
        val p = Phone(app, supa, CloudSync(app, supa, basePath, scope, { time }, ::pause, { _, _ -> if (baseBroken) throw IOException("disc") }, { screen }), mutableListOf())
        scope.launch(start = CoroutineStart.UNDISPATCHED) { p.sync.events.collect { p.events += it } }
        try { p.block() } finally { job.cancel(); job.join(); pauses.clear() }
    }

    @Before fun start() { allowPatch(); server.reply = { if (it.path.startsWith("/rest/v1/user_state")) userState(it) else 404 to "" } }
    @After fun stop() = server.close()

    @Test fun firstPushInserts() = phone(agenda("a")) {
        sync.kick()
        until("salvat") { sync.info.value.status == SyncStatus.Saved && savedRev() == 1L }
        val (get, post) = server.requests
        assertEquals("GET /rest/v1/user_state?user_id=eq.u1&select=state,rev", "${get.method} ${get.path}")
        assertEquals("POST /rest/v1/user_state?select=rev", "${post.method} ${post.path}")
        assertEquals("return=representation", post.header("Prefer")); assertEquals("Bearer acc", post.header("Authorization"))
        assertEquals("u1", body(post)["user_id"]!!.jsonPrimitive.content); assertEquals("2", body(post)["schema_ver"]!!.jsonPrimitive.content)
        assertTrue(body(post)["device"]!!.jsonPrimitive.content.length in 1..80)
        assertEquals(Sync.up(app.state.value), state(post))
        assertEquals("u1", savedBase()["uid"]!!.jsonPrimitive.content)
        assertEquals(time, sync.info.value.at)
        settle(); assertEquals(listOf("GET", "POST"), calls())
    }

    // Alt cont pe același telefon: ora copiei și eșecurile celui vechi nu se arată la cel nou.
    @Test fun newBaseForgetsOldCopyTime() = phone(agenda("a")) {
        sync.kick(); until("salvat") { sync.info.value.status == SyncStatus.Saved }
        sync.keepBase(Sync.Base(0, null))
        assertEquals(SyncInfo(SyncStatus.Checking, 0), sync.info.value)
    }

    @Test fun pushUsesRevAndKeepsBase() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            app.update { it.plusItem("b") }; app.update { it.plusItem("c") }
            settle(); assertEquals(emptyList<String>(), calls()) // 1,2 s după ultima salvare
            assertEquals(1, pauses.count { it.ms == SAVE })
            fire(SAVE); until("salvat") { savedRev() == 6L }
            assertEquals("PATCH /rest/v1/user_state?user_id=eq.u1&rev=eq.5&select=rev", server.requests.single().let { "${it.method} ${it.path}" })
            assertEquals("return=representation", server.requests.single().header("Prefer"))
            assertFalse("user_id" in body(server.requests.single()))
            assertEquals(setOf("a", "b", "c"), ids(cloud))
        }
        server.requests.clear()
        phone(StateStore(folder.root).load()) { // repornire: baza de pe disc e cea trimisă, deci nimic de trimis
            sync.kick(); until("verificat") { sync.info.value.status == SyncStatus.Saved }
            settle(); assertEquals(listOf("GET"), calls())
        }
    }

    @Test fun conflictMergesAndPushesOnce() {
        writeBase(5, agenda("a", "b", "c")); rev = 6; cloud = agenda("a", "c", "srv") // alt telefon: fără b, cu srv
        phone(agenda("a", "b", "c")) {
            app.update { it.minusItem("c").plusItem("loc") }
            fire(SAVE); until("salvat") { savedRev() == 7L }
            settle(); assertEquals(listOf("PATCH", "GET", "PATCH"), calls())
            assertEquals(setOf("a", "srv", "loc"), ids(app.state.value)); assertEquals(setOf("a", "srv", "loc"), ids(cloud))
            assertEquals(setOf("a", "srv", "loc"), ids(StateStore(folder.root).load()))
        }
    }

    @Test fun insertConflictMerges() {
        phone(agenda("a")) {
            refuse = { r -> if (r.method == "POST" && rev == 0L) { cloud = agenda("srv"); rev = 1 }; null } // alt telefon a inserat primul
            sync.kick(); until("salvat") { savedRev() == 2L }
            assertEquals(listOf("GET", "POST", "GET", "PATCH"), calls())
            assertEquals(setOf("a", "srv"), ids(cloud))
        }
    }

    @Test fun editDuringPullIsKept() {
        val a = agenda("a"); writeBase(5, a); rev = 6; cloud = agenda("a", "srv")
        phone(a) {
            val hold = CountDownLatch(1); refuse = { if (it.method == "GET") hold.await(5, TimeUnit.SECONDS); null }
            sync.kick(); until("cererea") { calls() == listOf("GET") }
            app.update { it.plusItem("nou") }
            hold.countDown()
            until("salvat") { savedRev() == 7L }
            assertEquals(setOf("a", "srv", "nou"), ids(app.state.value)); assertEquals(setOf("a", "srv", "nou"), ids(cloud))
        }
    }

    @Test fun saveDuringPushIsPushedNext() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            val hold = CountDownLatch(1); refuse = { if (rev == 5L) hold.await(5, TimeUnit.SECONDS); null }
            app.update { it.plusItem("b") }; fire(SAVE); until("cererea") { calls().size == 1 }
            app.update { it.plusItem("c") }; fire(SAVE)
            settle(); assertEquals(1, calls().size) // una singură pe drum
            hold.countDown()
            fire(SAVE); until("a doua") { savedRev() == 7L }
            assertEquals(listOf("PATCH", "PATCH"), calls()); assertEquals(setOf("a", "b", "c"), ids(cloud))
        }
    }

    @Test fun failedPushBacksOff() {
        val a = agenda("a")
        for (error in listOf(503 to "", 413 to """{"code":"PT413"}""")) {
            // abia după ce telefonul dinainte s-a oprit de tot: `phone` așteaptă scrierile lui, iar una târzie ar pune baza veche la loc
            writeBase(5, a); rev = 5; cloud = a
            val gate = CountDownLatch(1)
            phone(a, basePath = slowBase(gate)) {
                server.requests.clear(); refuse = { error }
                app.update { it.plusItem("b") }; fire(SAVE)
                for ((i, wait) in listOf(1, 2, 4, 5, 5).withIndex()) {
                    until("pauza $wait") { pauses.map { it.ms } == listOf(wait * MIN) }
                    assertEquals(i + 1, calls().size); assertEquals(SyncStatus.Failed, sync.info.value.status)
                    if (i < 4) fire(wait * MIN)
                }
                assertEquals(setOf("a", "b"), ids(StateStore(folder.root).load())) // rămâne pe telefon
                val before = pauses.single() // are și ea 5 minute: fără să le deosebim, testul putea porni reîncercarea veche, cu a șasea cerere încă în lucru
                app.update { it.plusItem("c") }; fire(SAVE); until("salvare nouă") { calls().size == 6 } // nu așteaptă cele 5 minute
                until("eșec") { pauses.singleOrNull()?.let { it !== before && it.ms == 5 * MIN } == true }
                refuse = { null }; fire(5 * MIN); until("salvat") { sync.info.value.status == SyncStatus.Saved }
                assertEquals("la $error", setOf("a", "b", "c"), ids(cloud)); until("fără pauze rămase") { pauses.isEmpty() }
                until("baza pe drum") { File(baseFile.path + ".new").exists() }; assertEquals(5L, savedRev()) // „salvat” vine înaintea bazei de pe disc
                refuse = { error }; app.update { it.plusItem("d") }; fire(SAVE); until("de la capăt") { pauses.map { it.ms } == listOf(MIN) }
                gate.countDown()
            }
            assertEquals(6L, savedRev())
        }
    }

    // Fără rețea la pornire: agenda nu e „verificată” și citirea se reia, și la revenirea rețelei.
    @Test fun failedPullIsRetried() {
        val a = agenda("a"); writeBase(5, a); rev = 6; cloud = agenda("a", "srv")
        phone(a) {
            refuse = { 503 to "" }
            sync.kick(); until("eșec") { sync.info.value.status == SyncStatus.Failed }
            refuse = { null }; fire(MIN); until("adus") { ids(app.state.value) == setOf("a", "srv") }
            // rețeaua revine cât cererea veche încă așteaptă
            val hold = CountDownLatch(1); refuse = { hold.await(5, TimeUnit.SECONDS); 503 to "" }
            synchronized(this@CloudSyncTest) { rev = 7; cloud = agenda("a", "srv", "srv2") }
            val n = calls().size; sync.kick(); until("cererea") { calls().size == n + 1 }
            sync.kick(); refuse = { null }; hold.countDown()
            until("adus din nou") { "srv2" in ids(app.state.value) }
        }
    }

    // Răspunsul pe drum poate fi vechi (aplicația a stat în fundal): revenirea citește din nou, o singură dată.
    @Test fun kickDuringSyncIsRepeatedOnce() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            val hold = CountDownLatch(1); val old = 200 to """[{"state":$a,"rev":5}]"""
            refuse = { if (hold.count == 0L) null else { hold.await(5, TimeUnit.SECONDS); old } }
            sync.kick(); until("cererea") { calls().size == 1 }
            synchronized(this@CloudSyncTest) { rev = 6; cloud = agenda("a", "srv") }
            sync.kick(); sync.kick(); hold.countDown()
            until("adus") { ids(app.state.value) == setOf("a", "srv") }
            settle(); assertEquals(listOf("GET", "GET"), calls())
        }
    }

    // Un rând fără agendă nu înseamnă o agendă goală.
    @Test fun rowWithoutStateIsAnError() {
        val a = agenda("a"); writeBase(5, a)
        phone(a) {
            refuse = { 200 to """[{"state":null,"rev":6}]""" }
            sync.kick(); until("eșec") { sync.info.value.status == SyncStatus.Failed }
            assertEquals(setOf("a"), ids(app.state.value)); assertEquals(5L, savedRev())
        }
    }

    @Test fun signOutDuringRequestDropsAnswer() {
        val a = agenda("a"); writeBase(5, a); rev = 6; cloud = agenda("a", "srv")
        phone(a) { // citire
            val hold = CountDownLatch(1); refuse = { hold.await(5, TimeUnit.SECONDS); null }
            sync.kick(); until("cererea") { calls() == listOf("GET") }
            supa.signOut(false); hold.countDown()
            settle(); assertEquals(setOf("a"), ids(app.state.value)); assertEquals(5L, savedRev())
            assertEquals(SyncStatus.Expired, sync.info.value.status); assertEquals(0, pauses.size)
        }
        rev = 5; cloud = a; server.requests.clear()
        phone(a) { // trimitere
            val hold = CountDownLatch(1); refuse = { hold.await(5, TimeUnit.SECONDS); null }
            app.update { it.plusItem("b") }; fire(SAVE); until("cererea") { calls() == listOf("PATCH") }
            supa.signOut(false); hold.countDown()
            settle(); assertEquals(5L, savedRev()); assertEquals(setOf("a", "b"), ids(app.state.value))
        }
    }

    @Test fun accountChangeDuringRequestDropsAnswer() {
        val a = agenda("a"); writeBase(5, a); rev = 6; cloud = agenda("a", "srv")
        server.reply = { if (it.path.startsWith("/auth/")) 200 to """{"access_token":"acc2","refresh_token":"r2","expires_in":3600,"user":{"id":"u2","email":"a@b.ro"}}""" else userState(it) }
        phone(a) {
            val hold = CountDownLatch(1); refuse = { hold.await(5, TimeUnit.SECONDS); null }
            sync.kick(); until("cererea") { calls() == listOf("GET") }
            supa.verify("a@b.ro", "123456"); hold.countDown()
            settle(); assertEquals(setOf("a"), ids(app.state.value)); assertEquals(5L, savedRev())
            assertEquals("u1", savedBase()["uid"]!!.jsonPrimitive.content)
        }
    }

    // PATCH primit de server, răspuns pierdut: reîncercarea nu pierde și nu dublează nimic.
    @Test fun lostAnswerAfterAcceptedPushIsMerged() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            var lose = true
            refuse = { r -> if (r.method == "PATCH" && lose) { lose = false; synchronized(this@CloudSyncTest) { cloud = state(r); rev = 6 }; 0 to "" } else null }
            app.update { it.plusItem("b") }; fire(SAVE); until("eșec") { sync.info.value.status == SyncStatus.Failed }
            app.update { it.plusItem("c") }; fire(SAVE); until("salvat") { savedRev() == 7L }
            assertEquals(listOf("PATCH", "PATCH", "GET", "PATCH"), calls())
            for (s in listOf(cloud, app.state.value)) { assertEquals(setOf("a", "b", "c"), ids(s)); assertEquals(3, s["items"]!!.jsonArray.size) }
        }
    }

    @Test fun busyIsAnnouncedOncePerMinute() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            fun busy() = events.count { it == Event.Busy }
            refuse = { 429 to "" }
            app.update { it.plusItem("b") }; fire(SAVE); until("mesaj") { busy() == 1 }
            time += 30_000; refuse = { 400 to """{"code":"PT429"}""" }
            app.update { it.plusItem("c") }; fire(SAVE); until("al doilea refuz") { pauses.any { it.ms == 2 * MIN } }
            settle(); assertEquals(1, busy())
            time += 31_000; fire(2 * MIN); until("mesaj nou") { busy() == 2 }
            refuse = { 500 to "" }; time += MIN; fire(4 * MIN); until("altă eroare") { calls().size == 4 && pauses.any { it.ms == 5 * MIN } }
            settle(); assertEquals(2, busy())
        }
    }

    @Test fun familyCodeStaysLocal() {
        val code = mapOf("fam" to JsonPrimitive("COD-SECRET"))
        phone(agenda("a", more = code)) {
            sync.kick(); until("inserat") { savedRev() == 1L }
            synchronized(this@CloudSyncTest) { rev = 2; cloud = agenda("a", "srv") }
            sync.kick(); until("adus") { savedRev() == 2L }
            assertFalse(baseFile.readText().contains("COD-SECRET"))
            app.update { it.plusItem("b") }; fire(SAVE); until("trimis") { savedRev() == 3L }
            assertEquals("COD-SECRET", app.state.value["fam"]!!.jsonPrimitive.content) // rămâne pe telefon
            assertFalse(server.requests.any { it.body.contains("COD-SECRET") || it.body.contains("\"fam\"") })
            assertFalse(baseFile.readText().contains("COD-SECRET"))
        }
    }

    @Test fun nothingSyncsWhileImportPending() = phone(agenda("a"), imported = false) {
        assertFalse(app.canWrite.value)
        sync.kick(); settle()
        assertEquals(emptyList<String>(), calls())
    }

    @Test fun nothingSyncsWithoutAccountSessionOrForAnotherAccount() {
        phone(JsonObject(agenda("a") + ("acct" to kotlinx.serialization.json.JsonNull))) {
            sync.kick(); app.update { it.plusItem("b") }; fire(SAVE); settle(); assertEquals(SyncStatus.None, sync.info.value.status)
        }
        phone(agenda("a"), session = null) { sync.kick(); settle(); assertEquals(SyncStatus.Expired, sync.info.value.status) }
        // agenda unui cont nu pleacă în altul
        phone(agenda("a"), session = Session("acc", "ref", time / 1000 + 36_000, "u2", "alt@b.ro")) { sync.kick(); settle(); assertEquals(SyncStatus.Expired, sync.info.value.status) }
        assertEquals(emptyList<String>(), calls())
    }

    @Test fun pullDoesNotTouchAt() {
        val a = agenda("a"); writeBase(5, a); rev = 6; cloud = agenda("a", "srv", more = mapOf("at" to JsonPrimitive(777)))
        phone(a) {
            sync.kick(); until("adus") { savedRev() == 6L }
            assertEquals("777", app.state.value["at"]!!.jsonPrimitive.content)
            assertEquals("777", StateStore(folder.root).load()["at"]!!.jsonPrimitive.content)
            settle(); assertEquals(listOf("GET"), calls()); assertEquals(0, pauses.size) // o stare adusă nu cere trimitere
        }
    }

    @Test fun unsentChangesLeaveAfterRestart() {
        writeBase(5, agenda("a")); rev = 5; cloud = agenda("a")
        phone(agenda("a", "nou")) { sync.kick(); until("trimis") { savedRev() == 6L }; assertEquals(setOf("a", "nou"), ids(cloud)) }
    }

    // Baza altui utilizator nu contează: altfel termenele lipsă din contul acesta ar părea șterse.
    @Test fun baseOfAnotherUserIsNoBase() {
        writeBase(6, agenda("a", "b"), uid = "u2"); rev = 6; cloud = agenda("srv")
        phone(agenda("a", "b")) { sync.kick(); until("trimis") { savedRev() == 7L }; assertEquals(setOf("a", "b", "srv"), ids(cloud)) }
    }

    // Oprire între scrierea stării și a bazei: unirea se repetă fără pierderi și fără dubluri.
    @Test fun crashBeforeBaseIsSavedLosesNothing() {
        val old = agenda("a", "b"); writeBase(5, old); rev = 6; cloud = agenda("a", "srv")
        val merged = Sync.pulled(old.plusItem("loc"), Sync.Base(5, old), 6, cloud, time)!!.state
        phone(merged) {
            sync.kick(); until("trimis") { savedRev() == 7L }
            assertEquals(listOf("a", "srv", "loc").toSet(), ids(cloud)); assertEquals(3, cloud["items"]!!.jsonArray.size)
        }
    }

    // Disc plin: baza nu ajunge pe disc înaintea stării, altfel la repornire starea veche ar părea o schimbare și ar șterge ce a venit din cont.
    @Test fun baseWaitsForStateOnDisk() {
        val a = agenda("a"); writeBase(5, a); rev = 6; cloud = agenda("a", "srv")
        var full = false
        val store = object : StateStore(folder.root) { override fun save(s: JsonObject) { if (full) throw IOException("disc plin"); super.save(s) } }
        phone(a, store = store) {
            full = true
            sync.kick(); until("adus") { "srv" in ids(app.state.value) }
            settle(); assertEquals(5L, savedRev())
            full = false; app.onResume(TODAY)
            until("baza") { savedRev() == 6L }; assertEquals(setOf("a", "srv"), ids(StateStore(folder.root).load()))
        }
    }

    @Test fun missingRowIsInsertedAgain() {
        val a = agenda("a"); writeBase(5, a)
        phone(a) { sync.kick(); until("inserat") { savedRev() == 1L }; settle(); assertEquals(listOf("GET", "POST"), calls()) }
    }

    @Test fun endlessConflictBacksOff() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            refuse = { if (it.method == "PATCH") 200 to "[]" else null }
            app.update { it.plusItem("b") }; fire(SAVE)
            until("pauza") { pauses.map { it.ms } == listOf(MIN) }
            val n = calls().size; assertTrue("$n", n <= 6); settle(); assertEquals(n, calls().size)
        }
    }

    @Test fun savingIsShownOnlyWhenSlow() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a
        phone(a) {
            app.update { it.plusItem("b") }; fire(SAVE); until("rapid") { savedRev() == 6L }
            settle(); assertEquals(emptyList<Event>(), events)
            val hold = CountDownLatch(1); refuse = { hold.await(5, TimeUnit.SECONDS); null }
            app.update { it.plusItem("c") }; fire(SAVE); fire(700); until("se salvează") { events == listOf(Event.Saving) }
            hold.countDown(); until("salvat") { events == listOf(Event.Saving, Event.Saved) }
            val hold2 = CountDownLatch(1); refuse = { hold2.await(5, TimeUnit.SECONDS); 503 to "" }
            app.update { it.plusItem("d") }; fire(SAVE); fire(700); until("din nou") { events.size == 3 }
            hold2.countDown(); until("încheiat") { events.drop(2) == listOf(Event.Saving, Event.Ended) }
        }
    }

    @Test fun refusedRefreshStopsSyncAndKeepsAgenda() {
        val old = Session("acc", "ref", time / 1000 + 10, "u1", "a@b.ro") // expirată
        server.reply = { if (it.path.startsWith("/auth/")) 400 to """{"code":"refresh_token_not_found"}""" else userState(it) }
        phone(agenda("a"), session = old) {
            sync.kick(); until("expirat") { sync.info.value.status == SyncStatus.Expired }
            app.update { it.plusItem("b") }; fire(SAVE); settle()
            assertEquals(1, server.requests.size); assertEquals(0, pauses.size)
            assertEquals(setOf("a", "b"), ids(StateStore(folder.root).load()))
        }
    }

    @Test fun remoteKeepBaseAndClear() {
        phone(agenda("a")) {
            assertEquals(null, sync.remote())
            synchronized(this@CloudSyncTest) { rev = 4; cloud = agenda("srv") }
            val (r, s) = sync.remote()!!
            assertEquals(4L, r); assertEquals(setOf("srv"), ids(s))
            sync.keepBase(Sync.Base(r, s)); until("baza") { savedRev() == 4L }
            sync.kick(); until("trimis") { savedRev() == 5L }
            assertEquals(setOf("a"), ids(cloud)) // „Păstrează agenda de pe telefon”
            refuse = { 503 to "" }; app.update { it.plusItem("b") }; fire(SAVE); until("eșec") { pauses.any { it.ms == MIN } }
            sync.clear(); until("ștearsă") { !baseFile.exists() && pauses.isEmpty() }
            assertEquals(SyncStatus.Checking, sync.info.value.status)
        }
    }

    // ---- fără ecran: se reia doar ce e de trimis ----

    @Test fun unsentEditIsRetriedWithoutScreenUntilSent() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a; screen = false
        phone(a) {
            refuse = { 503 to "" }
            app.update { it.plusItem("b") }; fire(SAVE)
            for ((i, wait) in listOf(1, 2, 4, 5, 5).withIndex()) {
                until("pauza $wait") { pauses.map { it.ms } == listOf(wait * MIN) }
                assertEquals(i + 1, calls().size)
                if (i < 4) fire(wait * MIN)
            }
            refuse = { null }; fire(5 * MIN); until("trimis") { savedRev() == 6L }
            assertEquals(setOf("a", "b"), ids(cloud))
            settle(); assertEquals(6, calls().size); assertEquals(0, pauses.size)
            refuse = { 503 to "" }; sync.kick(); fire(MIN) // nimic de trimis: o citire eșuată nu se mai reia
            settle(); assertEquals(7, calls().size); assertEquals(0, pauses.size)
        }
    }

    // Încă nicio versiune sincronizată: agenda salvată aici nu e în cont, deci e de trimis.
    @Test fun firstUploadIsRetriedWithoutScreen() {
        screen = false
        phone(agenda("a")) {
            refuse = { 503 to "" }
            sync.kick(); fire(MIN); until("a doua încercare") { pauses.map { it.ms } == listOf(2 * MIN) }
            refuse = { null }; fire(2 * MIN); until("trimis") { savedRev() == 1L }
            assertEquals(setOf("a"), ids(cloud)); settle(); assertEquals(0, pauses.size)
        }
    }

    @Test fun nothingToSendStopsWithoutScreen() {
        screen = false
        phone(agenda("a", more = mapOf("at" to JsonPrimitive(0)))) { // agendă nesalvată niciodată
            refuse = { 503 to "" }
            sync.kick(); fire(MIN); settle(); assertEquals(1, calls().size); assertEquals(0, pauses.size)
        }
    }

    // Fără bază citită nu se știe ce e de trimis: din fundal nu se încearcă la nesfârșit; ecranul reia.
    @Test fun unreadableBaseStopsWithoutScreen() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a; screen = false; baseBroken = true
        phone(a) {
            app.update { it.plusItem("b") }; fire(SAVE); fire(MIN)
            settle(); assertEquals(0, calls().size); assertEquals(0, pauses.size)
            baseBroken = false; sync.kick(); until("trimis") { savedRev() == 6L }
            assertEquals(setOf("a", "b"), ids(cloud))
        }
    }

    @Test fun signOutStopsRetryWithoutScreen() {
        val a = agenda("a"); writeBase(5, a); rev = 5; cloud = a; screen = false
        phone(a) {
            refuse = { 503 to "" }
            app.update { it.plusItem("b") }; fire(SAVE); until("eșec") { pauses.map { it.ms } == listOf(MIN) }
            supa.signOut(false)
            val n = calls().size
            fire(MIN); settle(); assertEquals(n, calls().size); assertEquals(0, pauses.size)
        }
    }
}
