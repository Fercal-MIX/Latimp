package ro.latimp.app.family

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import ro.latimp.app.AppCore
import ro.latimp.app.MainViewModel
import ro.latimp.app.account.Step
import ro.latimp.app.cloud.Req
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.app.cloud.aesKey
import ro.latimp.app.data.StateStore
import ro.latimp.app.family.FamilySync.Status
import ro.latimp.app.lock.Wiper
import ro.latimp.app.remind.FcmHarness
import ro.latimp.core.FamilyCrypto

private const val CODE = "ABCDE23456"
private const val NEW = "QWERT98765"
private const val THIRD = "MNPRS45678"
private const val QUIET = """"push":false"""

/** Pachetele familiei: ce pleacă și când, ce se vede de la ceilalți și ce rămâne pe server după fiecare fel de a pleca din grup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
internal class FamilySyncTest : FcmHarness() {
    private class Row(val hash: String, val blob: String)
    /** `family_blobs`, cu regulile lui: vezi rândul tău și pe cele cu aceeași amprentă ca a lui; scrii și ștergi doar rândul tău. */
    private val blobs: MutableMap<String, Row> = ConcurrentHashMap()
    /** Răspunsul în locul tabelului; `null` = răspunde normal. */
    @Volatile private var down: (Req) -> Pair<Int, String>? = { null }
    @Volatile private var flag = "true"

    private fun table(r: Req): Pair<Int, String> {
        val me = mapOf("Bearer acc" to "u1", "Bearer acc2" to "u2")[r.header("Authorization")]
        return synchronized(blobs) {
            when (r.method) {
                "POST" -> {
                    val b = json(r.body); val id = b.text("user_id"); val row = Row(b.text("group_hash"), b.text("blob"))
                    if (id != me) 403 to """{"code":"42501"}""" else if (row.hash.length !in 16..128 || row.blob.length > 400_000) 400 to """{"code":"23514"}"""
                    else if (id in blobs && !(r.path.endsWith("?on_conflict=user_id") && r.header("Prefer") == "resolution=merge-duplicates")) 409 to """{"code":"23505"}"""
                    else { blobs[id] = row; 201 to "" }
                }
                "DELETE" -> {
                    val only = r.path.substringAfter("&group_hash=in.(", "").substringBefore(")").split(",")
                    if (me != null && "?user_id=eq.$me" in r.path && ("group_hash" !in r.path || blobs[me]?.hash in only)) blobs.remove(me); 204 to ""
                }
                else -> if (lookup(r)) 200 to (me?.takeIf { "user_id=eq.$it&" in r.path }?.let { blobs[it] }?.let { """[{"group_hash":"${it.hash}"}]""" } ?: "[]")
                    else 200 to blobs.filter { (id, x) -> me != null && (id == me || x.hash == blobs[me]?.hash) && r.path.contains("group_hash=eq.${x.hash}&") }.map { (id, x) -> """{"user_id":"$id","blob":"${x.blob}"}""" }.toString()
            }
        }
    }

    /** Citirea rândului propriu, înaintea unei trimiteri pe care nu a cerut-o omul. */
    private fun lookup(r: Req) = r.method == "GET" && "?user_id=eq." in r.path

    @Before fun family() {
        fcm = "false"
        refuse = { r ->
            when {
                "family_blobs" in r.path -> down(r) ?: table(r)
                "app_config" in r.path -> 200 to """[{"key":"app","value":{"flags":{"fcm":$fcm,"fam":$flag}}}]"""
                r.path.startsWith("/auth/v1/otp") -> 200 to "{}"
                r.path.startsWith("/auth/v1/verify") -> json(r.body).text("email").let { e -> 200 to """{"access_token":"${if (e == "a@b.ro") "acc" else "acc2"}","refresh_token":"r2","expires_in":36000,"user":{"id":"${if (e == "a@b.ro") "u1" else "u2"}","email":"$e"}}""" }
                else -> null
            }
        }
    }

    private val derived = ConcurrentHashMap<String, FamilyCrypto.Keys>()
    private fun keys(code: String) = derived.getOrPut(code) { FamilyCrypto.derive(code) }
    private fun other(user: String, name: String, code: String = CODE) { blobs[user] = Row(keys(code).h, FamilyCrypto.encrypt(keys(code), """{"w":"$name","it":[{"n":"Vaccin","d":"2027-04-01","t":"vac","g":"per","rep":0,"a":0}],"gc":[]}""")) }
    private fun packet(code: String = CODE, user: String = "u1") = json(FamilyCrypto.decrypt(keys(code), blobs[user]!!.blob)!!)
    private fun JsonObject.titles() = this["it"]!!.jsonArray.map { it.jsonObject.text("n") }
    private fun AppCore.names() = family!!.members.value.map { it.name }

    private fun fam(code: String = CODE) = ""","fam":{"code":"$code","who":"Ana"}"""
    private fun shared(id: String, more: String = "") = item(id, "2027-03-20", ""","sh":true$more""")
    /** Aplicația deschisă pe un ecran, cu ce e pe disc. */
    private fun open(): AppCore = process().also { c -> var done = false; c.scope.launch { c.ready(screen = true); c.wake(); done = true }; until("pornit") { done } }
    private fun inFamily(): AppCore { imported(state(shared("vac1111"), item("ascuns1", "2027-03-22", ""","sh":false"""), nt = QUIET, more = fam())); return open().also { it.settled() } }
    private fun AppCore.settled() = until("familia, ${family!!.status.value}") { family!!.status.value == Status.Ready }
    private fun AppCore.failed() = until("eșec, ${family!!.status.value}") { family!!.status.value == Status.Failed }
    private fun AppCore.waitFor(f: suspend FamilySync.() -> Unit) { var done = false; scope.launch { family!!.f(); done = true }; until("răspunsul") { done } }
    private fun AppCore.items() = app.state.value["items"]!!.jsonArray.map { it.jsonObject }
    private fun AppCore.code() = (app.state.value["fam"] as? JsonObject)?.text("code")
    private fun asked() = calls("family_blobs").filterNot(::lookup).map { it.method }
    /** Conturile care, după telefonul acesta, pot avea un pachet pe server. */
    private fun noted() = ctx.getSharedPreferences("family", 0).all.keys.filter { it.startsWith("row.") }.map { it.removePrefix("row.") }.toSet()
    private fun quiet(what: String, ms: Long = 10_000) { val n = calls("family_blobs").size; later(ms); pump(200); assertEquals(what, n, calls("family_blobs").size) }
    private fun ticked(s: JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject }.filter { it["sh"].toString() == "true" }.map { it.text("id") }

    // ---- trimiterea și citirea ----

    @Test fun writesThenReadsGroup() {
        other("u8", "Mama"); other("u9", "Străin", NEW); blobs["u7"] = Row(keys(CODE).h, "nu e un pachet")
        val c = inFamily()
        assertEquals(listOf("POST", "GET"), asked().take(2)); val sent = calls("family_blobs").first { it.method == "POST" }
        assertEquals("/rest/v1/family_blobs?on_conflict=user_id", sent.path); assertEquals("resolution=merge-duplicates", sent.header("Prefer")); assertEquals("Bearer acc", sent.header("Authorization"))
        assertEquals(setOf("user_id", "group_hash", "blob", "updated_at"), json(sent.body).keys); assertEquals(keys(CODE).h, json(sent.body).text("group_hash"))
        assertEquals("Ana", packet().text("w")); assertEquals(listOf("vac1111"), packet().titles())
        assertEquals(listOf("Mama"), c.names()); assertEquals("Vaccin", c.family!!.members.value[0].items[0].text("n"))
        assertFalse("ce vine de la ceilalți nu intră în agendă", "Vaccin" in StateStore(dir).load().toString())
    }

    // Titlul unui termen fără nume e numele tipului: în română, ca la cei de pe site.
    @Test @Config(qualifiers = "en") fun titlesLeaveInRomanian() {
        imported(state(json("""{"id":"buletin","g":"per","t":"ci","n":"","d":"2027-03-20","sh":true}"""), nt = QUIET, more = fam() + ""","lang":"en"""")); open().settled()
        assertEquals(listOf("Carte de identitate"), packet().titles())
    }

    @Test fun unchangedPacketIsNotSent() {
        val c = inFamily(); quiet("nimic nou")
        c.edit { it.plus(item("altul22", "2027-04-01")) }; quiet("un termen nebifat")
        c.wake(); until("citit din nou") { asked().last() == "GET" && asked().size > 2 }; pump(200); assertEquals(1, asked().count { it == "POST" })
        val before = asked().size; other("u8", "Mama"); c.edit { it.plus(shared("nou3333")) }
        later(1_400); pump(100); assertEquals("la 1,5 s după ultima schimbare", before, asked().size)
        later(200); until("trimis și citit") { c.names() == listOf("Mama") }; assertEquals(listOf("POST", "GET"), asked().drop(before)); assertEquals(listOf("vac1111", "nou3333"), packet().titles())
        c.family!!.rename("  Tata  "); later(1_600); until("numele") { packet().text("w") == "Tata" }; assertEquals(CODE, c.code())
    }

    @Test fun ownRowIsSkipped() {
        other("u1", "Eu, de pe site"); other("u8", "Mama"); val c = inFamily()
        assertEquals(listOf("Mama"), c.names()); assertEquals(setOf("u1", "u8"), blobs.keys)
    }

    // Același cont pe alt telefon a ieșit din cont: rândul e comun, iar fără el serverul nu mai arată grupul.
    @Test fun packetDeletedElsewhereIsPutBack() {
        other("u8", "Mama"); val c = inFamily(); blobs.remove("u1")
        c.wake(); until("pus la loc") { "u1" in blobs }; pump(300); assertEquals(listOf("Mama"), c.names()); quiet("o singură dată")
    }

    // ---- două telefoane cu același cont ----

    private fun AppCore.elsewhere() = until("schimbat pe alt telefon, ${family!!.status.value}") { family!!.status.value == Status.Elsewhere }
    /** Alt telefon al aceluiași cont a schimbat codul: rândul e unul singur. */
    private fun rotatedElsewhere() { other("u1", "Ana", NEW) }

    @Test fun rotationOnAnotherPhoneIsNotUndone() {
        other("u8", "Mama"); var c = inFamily(); rotatedElsewhere(); c.wake(); c.elsewhere()
        assertEquals(keys(NEW).h, blobs["u1"]!!.hash); assertEquals("cei cu codul vechi nu mai sunt familia lui", emptyList<String>(), c.names()); assertEquals(CODE, c.code())
        c.edit { it.plus(shared("nou3333")) }; later(1_600); pump(300); assertEquals("nici la o schimbare", keys(NEW).h, blobs["u1"]!!.hash); c.elsewhere()
        c = open(); c.elsewhere(); assertEquals("nici la prima trimitere după repornire", keys(NEW).h, blobs["u1"]!!.hash)
        // celălalt telefon s-a întors la codul de aici: starea trece singură
        other("u1", "Ana"); c.wake(); c.settled(); assertEquals(listOf("vac1111", "nou3333"), packet().titles()); assertEquals(listOf("Mama"), c.names())
    }

    @Test fun codeChosenHereAlwaysWins() {
        other("u9", "Tata", NEW); var c = inFamily(); rotatedElsewhere(); c.wake(); c.elsewhere()
        c.family!!.start(NEW, "Ana"); c.settled(); assertEquals(listOf("Tata"), c.names()); assertEquals("bifele rămân", listOf("vac1111"), packet(NEW).titles())
        other("u1", "Ana", THIRD); c.wake(); c.elsewhere(); c.family!!.start(NEW, "Ana"); c.settled(); assertEquals("și același cod, scris din nou", keys(NEW).h, blobs["u1"]!!.hash)
        // ales fără rețea, iar aplicația a fost oprită înainte să plece
        down = { 503 to "" }; c.waitFor { rotate() }; val code = c.code()!!; other("u1", "Ana", THIRD); down = { null }
        c = open(); c.settled(); assertEquals(keys(code).h, blobs["u1"]!!.hash)
        // ajuns la server, nu mai e o alegere nouă
        other("u1", "Ana", THIRD); c = open(); c.elsewhere(); assertEquals(keys(THIRD).h, blobs["u1"]!!.hash)
    }

    // Site-ul sau alt telefon pune la loc codul schimbat aici: cine a fost scos nu are voie să vadă iar termenele.
    @Test fun replacedCodeDoesNotComeBack() {
        var c = inFamily(); c.waitFor { rotate() }; val code = c.code()!!
        for (restart in listOf(false, true)) {
            other("u1", "Ana"); if (restart) c = open() else c.wake()
            until("codul de acum") { blobs["u1"]!!.hash == keys(code).h }; c.settled(); assertEquals(listOf("vac1111"), packet(code).titles())
        }
    }

    // Telefonul rămas cu codul vechi nu îl trimite nici când rândul lipsește: telefonul cu codul nou a ieșit din cont.
    @Test fun givenUpCodeIsNotSentEvenWithoutARow() {
        var c = inFamily(); rotatedElsewhere(); c.wake(); c.elsewhere(); blobs.remove("u1")
        val n = asked().count { it == "POST" }; c.wake(); later(1_600); pump(300); c.elsewhere(); c = open(); pump(300); c.elsewhere(); c.edit { it.plus(shared("nou3333")) }; later(1_600); pump(300)
        assertNull(blobs["u1"]); assertEquals(n, asked().count { it == "POST" }); assertEquals(Status.Elsewhere, c.family!!.status.value)
    }

    // Ieșit din cont și conectat iar pe telefonul cu codul vechi; a doua oară a ieșit între timp și telefonul cu cel nou ([gone]).
    @Test fun signOutWithTheOldCodeKeepsTheNewPacket() {
        val c = inFamily()
        for (gone in listOf(false, true)) {
            rotatedElsewhere(); val vm = screen(c); c.elsewhere(); twice { vm.account.signOut() }; until("deconectat") { c.supa.session.value == null && vm.account.busy == null }
            assertEquals("rândul e al codului nou", keys(NEW).h, blobs["u1"]?.hash); if (gone) blobs.remove("u1")
            screen(c).connect("a@b.ro", fromCloud = true); later(1_600); pump(300); c.elsewhere(); assertEquals(if (gone) null else keys(NEW).h, blobs["u1"]?.hash)
        }
    }

    // Știut de pe disc: nici la pornire, nici fără rețea nu apare iar codul vechi.
    @Test fun elsewhereIsKnownWithoutTheServer() {
        var c = inFamily(); rotatedElsewhere(); c.wake(); c.elsewhere(); down = { 503 to "" }
        fun stays(what: String) { val seen = mutableSetOf<Status>(); val j = c.scope.launch { c.family!!.status.collect { seen += it } }; pump(500); j.cancel(); assertEquals(what, setOf(Status.Elsewhere), seen) }
        val n = calls("family_blobs").size; c.wake(); until("întrebat") { calls("family_blobs").size > n }; stays("rețea căzută"); c = open(); stays("la pornire, fără răspuns")
        down = { null }; c.family!!.start(NEW, "Ana"); c.settled(); c = open(); c.settled()
    }

    // Codul de aici, scris din nou cât serverul e întrebat al cui e rândul: răspunsul venit după aceea nu are voie să anuleze alegerea.
    @Test fun codeRetypedDuringTheCheckIsSent() {
        val c = inFamily(); rotatedElsewhere(); c.wake(); c.elsewhere(); pump(300)
        val hold = CountDownLatch(1); down = { if (lookup(it)) hold.await(8, TimeUnit.SECONDS); null }
        val n = calls("family_blobs").size; c.family!!.kick(); until("întrebarea") { calls("family_blobs").size == n + 1 }
        c.family!!.start(CODE, "Ana"); hold.countDown(); c.settled(); assertEquals(keys(CODE).h, blobs["u1"]!!.hash)
    }

    // Cheia se calculează o dată pe cod; codul schimbat între timp oprește calculul.
    @Test fun keyIsDerivedOncePerCode() {
        imported(state(shared("vac1111"), nt = QUIET)); val c = process(screen = false); c.go()
        val asked = CopyOnWriteArrayList<String>(); var stopped = false
        val f = FamilySync(c.app, c.supa, c.sync!!, c.scope, ctx.getSharedPreferences("alta", 0), c.config.fam, { emptyMap() }, { true }) { code ->
            asked += code
            if (code == CODE) try { Thread.sleep(20_000) } catch (e: InterruptedException) { stopped = true; throw e }
            keys(code)
        }
        f.start(CODE, "Ana"); until("calculul") { asked.size == 1 }; assertEquals(Status.Working, f.status.value)
        f.start(NEW, "Ana"); until("codul nou") { f.status.value == Status.Ready }; assertTrue(stopped); assertEquals(keys(NEW).h, blobs["u1"]!!.hash)
        c.edit { it.plus(shared("nou3333")) }; later(1_600); until("trimis") { packet(NEW).titles().size == 2 }; f.kick(); pump(200)
        assertEquals(listOf(CODE, NEW), asked.toList())
    }

    // ---- cine nu mai are voie nu mai primește nimic ----

    @Test fun lateAnswerOfOldCodeIsDropped() {
        other("u8", "Mama"); other("u9", "Tata", NEW); val c = inFamily(); assertEquals(listOf("Mama"), c.names())
        val hold = CountDownLatch(1); down = { if (it.method == "GET") hold.await(8, TimeUnit.SECONDS); null }
        val n = asked().size; c.family!!.kick(); until("cererea") { asked().size == n + 1 }
        c.family!!.start(NEW, "Ana"); assertEquals("imediat", emptyList<String>(), c.names()); assertEquals(Status.Working, c.family!!.status.value)
        val seen = mutableListOf<String>(); c.scope.launch { c.family!!.members.collect { l -> seen += l.map { it.name } } }
        pump(300); assertEquals("o singură cerere odată", n + 1, asked().size); hold.countDown()
        c.settled(); assertEquals(listOf("Tata"), c.names()); assertEquals(listOf("Tata"), seen); assertEquals(keys(NEW).h, blobs["u1"]!!.hash)
    }

    @Test fun rotateReplacesPacket() {
        other("u8", "Mama"); val c = inFamily(); c.waitFor { rotate() }
        val code = c.code()!!; assertNotEquals(CODE, code); assertEquals(10, code.length); assertEquals("Ana", (c.app.state.value["fam"] as JsonObject).text("who"))
        assertEquals(Status.Ready, c.family!!.status.value); assertEquals(emptyList<String>(), c.names())
        assertEquals(keys(code).h, blobs["u1"]!!.hash); assertEquals(listOf("vac1111"), packet(code).titles()); assertNull("nu se mai poate citi cu cel vechi", FamilyCrypto.decrypt(keys(CODE), blobs["u1"]!!.blob))
        assertFalse("nimic de șters", "DELETE" in asked())
    }

    // O trimitere veche, încă pe drum, nu are voie să ajungă după cea nouă sau după ștergere.
    @Test fun oldSendInFlightCannotComeBack() {
        val c = inFamily()
        for (leave in listOf(false, true)) {
            val hold = CountDownLatch(1); down = { if (it.method == "POST") hold.await(8, TimeUnit.SECONDS); null }
            val n = asked().size; c.edit { it.plus(shared("nou$leave")) }; later(1_600); until("pe drum") { asked().size == n + 1 }
            var done = false; c.scope.launch { if (leave) c.family!!.leave() else c.family!!.rotate(); done = true }
            pump(300); assertEquals("așteaptă", n + 1, asked().size); down = { null }; hold.countDown(); until("gata") { done }
            if (leave) assertNull(blobs["u1"]) else assertEquals(keys(c.code()!!).h, blobs["u1"]!!.hash)
        }
        quiet("și rămâne așa"); assertEquals(emptySet<String>(), noted())
    }

    // Refuzat de server, de exemplu prea mare: nu se încearcă la nesfârșit, iar cei cu codul vechi nu mai văd nimic.
    @Test fun refusedPacketDoesNotLoopOrLeaveTheOldOne() {
        val c = inFamily(); down = { if (it.method == "POST") 400 to """{"code":"23514"}""" else null }
        c.waitFor { rotate() }; assertEquals(Status.Failed, c.family!!.status.value); assertNull(blobs["u1"]); quiet("nu se reia singur", 1_800_000)
        down = { null }; c.wake(); c.settled(); assertEquals(keys(c.code()!!).h, blobs["u1"]!!.hash)
        // prea mare: nici nu pleacă
        val n = asked().count { it == "POST" }; c.edit { it.plus(shared("urias11", ""","n":"${"x".repeat(400_000)}"""")) }; later(1_600); c.failed()
        assertEquals(n, asked().count { it == "POST" }); assertNull(blobs["u1"])
    }

    @Test fun leaveDeletesPacketAndUnchecks() {
        other("u8", "Mama"); val c = inFamily(); c.waitFor { leave() }
        assertNull(blobs["u1"]); assertEquals(Status.Off, c.family!!.status.value); assertEquals(emptyList<String>(), c.names())
        for (s in listOf(c.app.state.value, StateStore(dir).load())) { assertEquals(JsonNull, s["fam"]); assertEquals(2, s["items"]!!.jsonArray.size); assertEquals(emptyList<String>(), ticked(s)) }
        assertEquals(emptySet<String>(), noted()); c.wake(); quiet("nimic după ieșire")
        // altă familie: nimic din ce se distribuia în cea veche
        c.family!!.start(NEW, "Ana"); c.settled(); assertEquals(emptyList<String>(), packet(NEW).titles())
    }

    @Test fun leaveOfflineDeletesLater() {
        var c = inFamily(); down = { 503 to "" }; c.waitFor { leave() }
        assertEquals(JsonNull, StateStore(dir).load()["fam"]); assertEquals(Status.Off, c.family!!.status.value); assertTrue("u1" in blobs); assertEquals(setOf("u1"), noted())
        val n = asked().size; later(59_000); pump(100); assertEquals(n, asked().size); later(1_100); until("reluat") { asked().size == n + 1 }
        c = open(); until("și după repornire") { asked().size == n + 2 }; pump(200); c.screens = 0
        down = { null }; later(60_100); until("șters, chiar fără ecran") { blobs.isEmpty() }; pump(200); assertEquals(emptySet<String>(), noted()); quiet("o singură dată", 600_000)
    }

    // Sesiunea a expirat: se iese din familie și așa, iar pachetul se șterge când același cont se conectează din nou.
    @Test fun leaveWithExpiredSessionDeletesAfterSignIn() {
        other("u8", "Mama"); val c = inFamily(); val vm = screen(c); val mine = refuse
        refuse = { r -> if ("/auth/v1/token" in r.path) 400 to """{"error_code":"refresh_token_not_found"}""" else if ("/rest/" in r.path) 401 to "" else mine(r) }
        c.wake(); until("expirat") { c.family!!.status.value == Status.NoAccount }; assertEquals(emptyList<String>(), c.names()); refuse = mine
        c.waitFor { leave() }; assertEquals(setOf("u1"), noted()); assertTrue("u1" in blobs)
        vm.account.open(); vm.account.age = true; vm.account.send(); until("codul") { vm.account.step == Step.Code && vm.account.busy == null }
        vm.account.code = "12345678"; vm.account.verify(); until("conectat") { c.sync!!.signedIn && vm.account.busy == null }; later(1_600)
        until("șters") { "u1" !in blobs && noted().isEmpty() }; assertNull(c.code())
    }

    // Între timp contul folosește familia pe alt telefon, cu alt cod: pachetul acela nu e al celui de aici.
    @Test fun lateDeleteSparesAnotherPhonesPacket() {
        val c = inFamily(); down = { 503 to "" }; c.waitFor { leave() }; other("u1", "Ana", NEW); down = { null }
        c.wake(); until("încheiat") { noted().isEmpty() }; assertEquals(keys(NEW).h, blobs["u1"]!!.hash); quiet("o singură dată", 600_000)
    }

    // Venit din aplicația veche nu se știe cu ce cod era pachetul: la ieșire se șterge oricare ar fi.
    @Test fun leaveAfterTheOldAppDeletesAnyPacket() {
        other("u1", "Ana", THIRD); down = { 503 to "" }; imported(state(shared("vac1111"), nt = QUIET, more = fam())); val c = open(); c.failed()
        c.waitFor { rotate() }; c.waitFor { leave() }; down = { null }; c.wake(); until("șters") { "u1" !in blobs }
    }

    // Altă familie înainte să se fi șters pachetul vechi: cel nou îi ia locul și nu mai e șters.
    @Test fun newFamilyCancelsTheOwedDelete() {
        val c = inFamily(); down = { 503 to "" }; c.waitFor { leave() }; down = { null }
        c.family!!.start(NEW, "Ana"); c.settled(); assertEquals(keys(NEW).h, blobs["u1"]!!.hash)
        quiet("rămâne", 600_000); open().settled(); assertEquals(keys(NEW).h, blobs["u1"]!!.hash)
    }

    // ---- contul ----

    private fun screen(c: AppCore): MainViewModel {
        val vm = ViewModelProvider(ViewModelStore(), viewModelFactory { initializer { MainViewModel(ctx, c) } })[MainViewModel::class.java]
        until("ecranul") { vm.loaded.value }; vm.account.open(); return vm
    }
    private fun twice(f: () -> Unit) { Thread.sleep(700); f(); Thread.sleep(700); f() } // confirmarea cere două atingeri rare
    private fun MainViewModel.connect(mail: String, fromCloud: Boolean) {
        account.open(); account.email = mail; account.age = true; account.send(); until("codul") { account.step == Step.Code && account.busy == null }
        account.code = "12345678"; account.verify(); until("alegerea") { account.step is Step.Choose && account.busy == null }
        account.pick(fromCloud); until("conectat") { sync.signedIn }
    }
    private fun linkedFamily(): AppCore {
        fcm = "true"; imported(state(shared("vac1111"), more = fam())); val c = open(); c.settled(); c.go(); until("legat") { c.push!!.active.value }; return c
    }

    // Pe site pachetul rămâne pe server; aici ceilalți nu îl mai văd, iar la reconectarea cu același cont se pune la loc.
    @Test fun signOutDeletesPacket() {
        other("u8", "Mama"); val c = linkedFamily(); val vm = screen(c); twice { vm.account.signOut() }
        until("deconectat") { c.supa.session.value == null && vm.account.busy == null }
        assertNull(blobs["u1"]); assertEquals(Status.NoAccount, c.family!!.status.value); assertEquals(emptyList<String>(), c.names()); assertEquals(CODE, c.code()); assertEquals(emptySet<String>(), noted())
        val order = server.requests.filterNot(::lookup).mapNotNull { r -> listOf("family_blobs?user_id", "fcm_tokens", "logout").firstOrNull { it in r.path } }
        assertEquals(setOf("family_blobs?user_id", "fcm_tokens"), order.take(2).toSet()); assertEquals("logout", order[2]); quiet("nimic fără cont")
        vm.connect("a@b.ro", fromCloud = true); assertEquals(CODE, c.code()); later(1_600); c.settled()
        assertEquals(listOf("vac1111"), packet().titles()); assertEquals(listOf("Mama"), c.names())
    }

    // Server mort: 5 secunde cu totul, nu câte 5 pentru fiecare; ștergerea rămasă o face pachetul nou al aceluiași cont.
    @Test fun signOutDoesNotWaitForADeadServer() {
        val c = linkedFamily(); val vm = screen(c); val hold = CountDownLatch(1); val mine = refuse
        refuse = { r -> if (r.method == "DELETE") { hold.await(20, TimeUnit.SECONDS); 503 to "" } else mine(r) }
        twice { vm.account.signOut() }; until("amândouă deodată") { calls("fcm_tokens").size == 1 && "DELETE" in asked() }; pump(200); assertEquals(0, calls("logout").size)
        later(5_000); until("deconectat") { c.supa.session.value == null && vm.account.busy == null }; hold.countDown(); refuse = mine
        assertTrue("u1" in blobs); assertEquals(setOf("u1"), noted()); assertEquals(emptyList<String>(), c.names())
        vm.connect("a@b.ro", fromCloud = false); assertEquals(CODE, c.code()); later(1_600); c.settled(); quiet("rămâne", 600_000); assertTrue("u1" in blobs)
    }

    // ---- sesiunea expirată: pachetul nu se poate șterge acum, dar nu se uită ----

    private fun expire(c: AppCore) {
        val mine = refuse
        refuse = { r -> if ("/auth/v1/token" in r.path) 400 to """{"error_code":"refresh_token_not_found"}""" else if ("/rest/" in r.path) 401 to "" else mine(r) }
        c.wake(); until("expirat") { c.family!!.status.value == Status.NoAccount }; refuse = mine
    }

    @Test fun signOutThenLeaveWithExpiredSessionDeletesLater() {
        val c = inFamily(); val vm = screen(c); expire(c); vm.account.open(); twice { vm.account.signOut() }; until("deconectat") { c.app.state.value["acct"] == JsonNull && vm.account.busy == null }
        c.waitFor { leave() }; assertTrue("u1" in blobs); assertNull(c.code())
        vm.connect("a@b.ro", fromCloud = true); later(1_600); until("șters") { "u1" !in blobs }; pump(200); assertEquals(emptySet<String>(), noted()); assertEquals(Status.Off, c.family!!.status.value)
    }

    @Test fun otherAccountAfterAnExpiredOneLeavesTheDeleteOwed() {
        val c = inFamily(); val vm = screen(c); expire(c); vm.connect("alt@b.ro", fromCloud = false); assertNull(c.code()); later(1_600); pump(200); assertTrue("al altuia, nu se poate șterge", "u1" in blobs)
        vm.account.open(); twice { vm.account.signOut() }; until("deconectat") { c.supa.session.value == null && vm.account.busy == null }
        screen(c).connect("a@b.ro", fromCloud = false); later(1_600); until("șters") { "u1" !in blobs }; pump(200); assertEquals(emptySet<String>(), noted())
    }

    private fun otherAccount(fromCloud: Boolean, expired: Boolean) {
        imported(state(shared("vac1111"), nt = QUIET, more = fam())); if (expired) SessionStore(File(dir, "session.bin")) { aesKey() }.save(null)
        val c = open(); val vm = screen(c)
        if (expired) assertEquals(Status.NoAccount, c.family!!.status.value) else { c.settled(); twice { vm.account.signOut() }; until("deconectat") { c.supa.session.value == null && vm.account.busy == null } }
        val n = asked().size; vm.connect("alt@b.ro", fromCloud); assertNull("familia primului cont", c.code()); until("fără familie") { c.family!!.status.value == Status.Off }
        c.edit { it.plus(item("altul22", "2027-04-01")) }; later(5_000); pump(200); assertEquals("nimic din contul nou", n, asked().size); assertNull(blobs["u2"])
        if (fromCloud) return // termenele lui, cu bifele lui
        c.family!!.start(NEW, "Dan"); c.settled(); assertEquals("nici la familia lui", emptyList<String>(), packet(NEW, "u2").titles())
    }
    @Test fun otherAccountDoesNotInheritFamily() = otherAccount(fromCloud = false, expired = false)
    @Test fun otherAccountWithItsAgendaDoesNotInheritFamily() = otherAccount(fromCloud = true, expired = false)
    @Test fun otherAccountAfterAnExpiredOneDoesNotInheritFamily() = otherAccount(fromCloud = false, expired = true)

    @Test fun deletedAccountForgetsFamily() {
        other("u8", "Mama"); val c = inFamily(); val vm = screen(c); val mine = refuse
        refuse = { r -> when {
            "delete-account" in r.path -> { blobs.remove("u1"); 200 to "{}" }
            "u1" !in blobs && "family_blobs" in r.path -> 401 to ""
            "grant_type" in r.path -> 400 to """{"error_code":"refresh_token_not_found"}"""
            else -> mine(r)
        } }
        twice { vm.account.delete() }; until("șters") { c.supa.session.value == null && vm.account.busy == null }
        for (s in listOf(c.app.state.value, StateStore(dir).load())) { assertEquals(JsonNull, s["fam"]); assertEquals(emptyList<String>(), ticked(s)) }
        assertEquals(Status.Off, c.family!!.status.value); assertEquals(emptyList<String>(), c.names()); c.wake(); quiet("nimic", 600_000); assertEquals(setOf("u8"), blobs.keys)
    }

    // „Șterge datele de pe telefon”: după ea nimeni nu mai are cu ce să șteargă pachetul.
    @Test @Config(shadows = [Wiper::class]) fun wipeDeletesPacketFirst() = try {
        val c = linkedFamily(); val left = mutableListOf<Pair<Boolean, Int>>(); Wiper.called = { left += ("u1" in blobs) to calls("fcm_tokens").size }
        Wiper.works = false; var back = false; c.scope.launch { c.wipe(); back = true }; until("refuzată") { back }; assertEquals(listOf(false to 1), left)
        until("pus la loc") { "u1" in blobs }
        Wiper.works = true; c.scope.launch { c.wipe() }; until("ștearsă") { left.size == 2 }; assertFalse(left[1].first); pump(300); assertNull("nu revine cât Android închide aplicația", blobs["u1"])
    } finally { Wiper.reset() }

    // ---- fără server ----

    @Test fun offlineRetries() {
        imported(state(shared("vac1111"), nt = QUIET)); val c = open(); assertEquals(Status.Off, c.family!!.status.value); down = { 503 to "" }
        until("pornirea") { calls("app_config").isNotEmpty() && calls("user_state").isNotEmpty() }; pump(500) // [AppCore.wake] citește și ea grupul la sfârșit
        c.family!!.start(CODE, "Ana"); c.failed(); assertEquals(CODE, c.code()); assertEquals(CODE, (StateStore(dir).load()["fam"] as JsonObject).text("code"))
        assertEquals(1, asked().size)
        for ((i, min) in listOf(1L, 2L, 4L, 5L).withIndex()) { later(min * 60_000 - 1_000); pump(100); assertEquals("$min", i + 1, asked().size); later(1_100); until("reluat") { asked().size == i + 2 }; pump(300) }
        c.wake(); until("la revenirea rețelei, imediat") { asked().size == 6 }; pump(300)
        other("u8", "Mama"); down = { null }; later(300_100); c.settled(); assertEquals(listOf("Mama"), c.names()); assertEquals(listOf("vac1111"), packet().titles())
        // o citire eșuată păstrează ce se știa
        down = { 503 to "" }; c.wake(); c.failed(); assertEquals(listOf("Mama"), c.names())
    }

    // Agenda care nu s-a putut uni cu contul poate avea bifat ce s-a debifat pe alt telefon.
    @Test fun packetWaitsForTheMergedAgenda() {
        imported(state(shared("vac1111"), shared("ramane2"), nt = QUIET, more = fam())); synchronized(this) { rev = 6; cloud = state(item("vac1111", "2027-03-20", ""","sh":false"""), shared("ramane2"), nt = QUIET) }
        val mine = refuse; refuse = { r -> if ("user_state" in r.path) 503 to "" else mine(r) }
        val c = open(); c.failed(); later(1_600); pump(300); assertEquals(emptyMap<String, Row>(), blobs.toMap())
        refuse = mine; later(60_100); c.settled(); assertEquals(listOf("ramane2"), packet().titles())
    }

    // Agenda refuzată mereu (prea mare): termenele celorlalți se citesc mai departe, iar un cod schimbat îl oprește imediat pe cel vechi.
    @Test fun refusedAgendaStillReadsAndRotates() {
        other("u8", "Mama"); var c = inFamily(); val mine = refuse; refuse = { r -> if ("user_state" in r.path && r.method == "PATCH") 413 to """{"code":"PT413"}""" else mine(r) }
        c.edit { it.plus(shared("nou3333")) }; later(1_600); c.failed(); c = open(); c.failed(); assertEquals(listOf("Mama"), c.names()); assertEquals("pachetul de dinainte", listOf("vac1111"), packet().titles())
        c.waitFor { rotate() }; assertNull("codul vechi nu mai merge", blobs["u1"]); assertEquals(Status.Failed, c.family!!.status.value); assertEquals(emptyList<String>(), c.names())
        refuse = mine; later(60_100); c.settled(); assertEquals(listOf("vac1111", "nou3333"), packet(c.code()!!).titles())
    }

    // Prima intrare de pe telefonul acesta, cu agenda refuzată: pachetul de pe server e al site-ului sau al altui telefon și rămâne până îl înlocuiește unul de aici.
    @Test fun firstJoinSparesAnotherPhonesPacket() {
        other("u1", "Ana"); other("u8", "Mama"); val mine = refuse; refuse = { r -> if ("user_state" in r.path && r.method == "PATCH") 413 to """{"code":"PT413"}""" else mine(r) }
        imported(state(shared("vac1111"), nt = QUIET)); val c = open(); c.edit { it.plus(shared("nou3333")) }; later(1_600); until("refuzată") { c.sync!!.info.value.status == SyncStatus.Failed }
        c.family!!.start(CODE, "Ana"); c.failed(); assertEquals(listOf("Mama"), c.names()); c.edit { it.plus(shared("nou4444")) }; later(1_600); pump(300)
        c.waitFor { leave() }; assertTrue("u1" in blobs); assertFalse("nimic de aici pe server", "DELETE" in asked()); assertEquals("nici de ținut minte", emptySet<String>(), noted())
    }

    // Limita serverului: o schimbare sau o revenire în aplicație nu trimit nimic până la reluare.
    @Test fun rateLimitIsNotBeaten() {
        val c = inFamily(); down = { 429 to """{"code":"PT429"}""" }; c.edit { it.plus(shared("nou3333")) }; later(1_600); c.failed()
        val n = calls("family_blobs").size; c.edit { it.plus(shared("nou4444")) }; c.wake(); later(50_000); pump(300); assertEquals(n, calls("family_blobs").size)
        down = { null }; later(10_100); c.settled(); assertEquals(3, packet().titles().size)
    }

    // ---- când nu pornește ----

    @Test fun flagOffDoesNothing() {
        flag = "false"; File(dir, "config.json").writeText("""{"app":{"flags":{"fam":false}}}""")
        imported(state(shared("vac1111"), nt = QUIET, more = fam())); val c = open()
        c.edit { it.plus(shared("nou3333")) }; c.wake(); later(5_000); pump(300); assertEquals(emptyList<String>(), asked()); assertEquals(Status.Off, c.family!!.status.value); assertEquals(CODE, c.code())
        // ce era deja trimis rămâne pe server cât familia e doar oprită din panou
        other("u1", "Ana"); val off = open(); off.wake(); later(5_000); pump(300); assertEquals(emptyList<String>(), asked()); assertTrue("u1" in blobs)
        flag = "true"; val on = open(); on.settled(); assertEquals(listOf("vac1111", "nou3333"), packet().titles())
    }

    // Alarma sau un mesaj de la server: agenda se unește cu contul, dar familia așteaptă un ecran.
    @Test fun backgroundProcessDoesNothing() {
        imported(state(shared("vac1111"), nt = """"push":false,"mail":true""", more = fam())); synchronized(this) { rev = 6; cloud = cloud.plus(shared("altul22")) }
        val c = process(screen = false); c.go(); until("agenda") { c.items().size == 2 }; later(10_000); c.family!!.kick(); pump(300); assertEquals(emptyList<String>(), asked())
        c.screens = 1; c.wake(); c.settled(); assertEquals(setOf("vac1111", "altul22"), packet().titles().toSet())
    }

    // ---- secretul ----

    @Test fun codeNeverLeavesPhone() {
        ShadowLog.clear(); imported(state(shared("vac1111"), nt = QUIET)); val c = open()
        down = { 400 to """{"code":"23514","message":"x"}""" }; c.family!!.start(" abcde-23456 ", ""); c.failed(); assertEquals(CODE, c.code()); assertEquals("Eu", (c.app.state.value["fam"] as JsonObject).text("who"))
        down = { null }; c.wake(); c.settled(); c.waitFor { rotate() }; val second = c.code()!!; c.edit { it.plus(shared("nou3333")) }; later(1_600); until("trimis") { packet(second).titles().size == 2 }
        val vm = screen(c); twice { vm.account.signOut() }; until("deconectat") { c.supa.session.value == null && vm.account.busy == null }; assertEquals(second, c.code())
        val files = ctx.dataDir.walk().filter { it.isFile && !it.name.startsWith("buzunar.v2.json") }.toList(); assertTrue(files.any { it.name == "sync-base.json" || it.name == "config.json" })
        for (secret in listOf(CODE, "abcde-23456", "ABCDE-23456", second, second.lowercase())) {
            assertFalse(server.requests.any { r -> secret in r.path || secret in r.body || r.headers.values.any { secret in it } })
            assertFalse(ShadowLog.getLogs().any { secret in it.msg.orEmpty() || secret in it.throwable?.stackTraceToString().orEmpty() })
            for (f in files) assertFalse(f.path, secret in f.readText(Charsets.ISO_8859_1))
            assertFalse(secret in "${c.family} ${c.family!!.status.value} ${ctx.getSharedPreferences("family", 0).all}")
        }
    }
}
