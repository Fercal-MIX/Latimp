package ro.latimp.app.account

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentDialog
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.cloud.Req
import ro.latimp.app.cloud.Session
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.aesKey
import ro.latimp.app.cloud.allowPatch
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.remind.Notifier
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

private val TODAY = LocalDate.of(2026, 12, 22)
private const val EMAIL = "ana@b.ro"
private const val CODE = "12345678"
private const val UNCONFIRMED = "Nu am primit confirmarea ștergerii. Verifică internetul și încearcă din nou."
private const val UNSURE = "Ai cerut ștergerea contului, dar confirmarea nu a ajuns. Contul e probabil șters. Apasă „Deconectează-te” ca să închei și pe acest telefon. Dacă te conectezi din nou, agenda se salvează iar într-un cont."

/** Contul, prin ecranul Mai mult, cu un server local în locul celui adevărat. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w400dp-h2400dp")
class AccountTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private val key = aesKey()
    @Volatile private var time = 1_800_000_000_000L
    private val baseFile get() = File(folder.root, "sync-base.json")

    @Volatile private var rev = 0L // 0 = fără rând
    @Volatile private var cloud = LtState.fresh()
    /** Răspunsul serverului în locul celui obișnuit; `null` = răspunde normal. */
    @Volatile private var refuse: (Req) -> Pair<Int, String>? = { null }

    private fun answer(r: Req): Pair<Int, String> = refuse(r) ?: synchronized(this) {
        when {
            r.path.startsWith("/auth/v1/verify") ->
                if (body(r)["token"]!!.jsonPrimitive.content != CODE) 403 to """{"error_code":"otp_expired"}"""
                else 200 to """{"access_token":"acc","refresh_token":"ref","expires_in":36000,"user":{"id":"u1","email":"$EMAIL"}}"""
            r.path.startsWith("/auth/") || r.path.startsWith("/functions/") -> 200 to "{}"
            r.method == "GET" -> 200 to if (rev == 0L) "[]" else """[{"state":$cloud,"rev":$rev}]"""
            r.method == "PATCH" -> if (!r.path.contains("rev=eq.$rev&")) 200 to "[]" else { cloud = body(r)["state"]!!.jsonObject; rev++; 200 to """[{"rev":$rev}]""" }
            else -> { cloud = body(r)["state"]!!.jsonObject; rev = 1; 201 to """[{"rev":1}]""" }
        }
    }
    private fun body(r: Req) = Json.parseToJsonElement(r.body).jsonObject
    private fun calls(path: String) = synchronized(server.requests) { server.requests.filter { it.path.contains(path) } }
    private fun writes() = calls("user_state").filter { it.method != "GET" }

    private fun item(id: String) = JsonObject(mapOf("id" to JsonPrimitive(id), "g" to JsonPrimitive("fac"), "n" to JsonPrimitive(id), "d" to JsonPrimitive("2030-01-10")))
    private fun agenda(vararg ids: String, more: Map<String, JsonElement> = emptyMap()) =
        JsonObject(LtState.fresh() + mapOf("items" to JsonArray(ids.map(::item)), "at" to JsonPrimitive(1000)) + more)
    private val acct = "acct" to Json.parseToJsonElement("""{"p":"email","e":"$EMAIL","n":"","at":1,"v":true}""")
    private fun ids(s: JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }.toSet()
    private fun JsonObject.plusItem(id: String) = JsonObject(this + ("items" to JsonArray(this["items"]!!.jsonArray + item(id))))
    private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.content
    private fun disk() = StateStore(folder.root).load()

    private inner class Phone {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val app = StateStore(folder.root).let { AppState(it, LegacyImport(folder.root, it).also { i -> i.apply(emptyMap()) }) }.also { it.load(TODAY) }
        val supa = Supa(server.url, "pub-key", SessionStore(File(folder.root, "session.bin")) { key }) { time }
        // salvările cer trimiterea imediat; mesajul „Se salvează…” și reîncercările nu vin
        val sync = CloudSync(app, supa, baseFile, scope, { time }, { if (it != 1_200L) awaitCancellation() })
        val flow = AccountFlow(app, supa, sync, scope, prefs) { time }
        val state get() = app.state.value
        val notifier = if (bell) Notifier(RuntimeEnvironment.getApplication()) { app.state.value } else null
    }
    private var bell = false // cu notificările telefonului
    private var phone by mutableStateOf<Phone?>(null)
    private var shown = false
    private var ui by mutableStateOf(0)
    private val restore by lazy { StateRestorationTester(rule) }
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("account", Context.MODE_PRIVATE)

    /** Aplicația pornită cu [local] pe disc, pe fila Mai mult; fără [local] = repornire cu ce a rămas pe disc; [sameUi] = Android a oprit procesul și reface ecranul. */
    private fun start(local: JsonObject? = null, session: Session? = null, sameUi: Boolean = false): Phone {
        phone?.scope?.cancel()
        if (local != null) { StateStore(folder.root).save(local); if (session != null) SessionStore(File(folder.root, "session.bin")) { key }.save(session) }
        val p = Phone(); phone = p; if (!sameUi) ui++
        if (!shown) restore.setContent {
            LtTheme { phone?.let { x -> key(ui) { val s by x.app.state.collectAsState(); Shell(s, TODAY, onUpdate = x.app::update, clock = { time }, account = x.flow, mailRem = true, notifier = x.notifier) } } }
        }
        shown = true
        settle(50)
        if (!sameUi) rule.onNodeWithTag("tab_more").performClick()
        return p
    }
    private fun idle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    private fun until(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (true) {
            idle(); if (c()) return
            if (System.nanoTime() > end) throw AssertionError("așteptat: $what; pas ${phone?.flow?.step}, mesaj ${phone?.flow?.line}, cereri ${server.requests.map { it.method + " " + it.path }}")
            Thread.sleep(5)
        }
    }
    /** Destul cât o cerere în plus să ajungă la serverul local. */
    private fun settle(ms: Long = 200) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { idle(); Thread.sleep(5) } }
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performClick(); idle() }
    private fun type(tag: String, t: String) { rule.onNodeWithTag(tag).performTextReplacement(t); idle() }
    /** A doua atingere a unei confirmări, după fereastra gărzii de atingere dublă. */
    private fun tapAgain(tag: String) { time += 700; tap(tag) }
    private fun back() { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed(); until("foaia închisă") { phone!!.flow.step == null } }
    /** Mesajul din foaie, eroare sau nu. */
    private fun error(t: String) { until("mesajul din foaie „$t”") { phone!!.flow.line != null && phone!!.flow.busy == null }; rule.onNodeWithTag("acc_line").assertTextEquals(t) }
    private fun message(t: String) = until("mesajul „$t”") { rule.onAllNodes(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    private fun toCode() { tap("acc_open"); type("acc_email", EMAIL); if (!phone!!.flow.age) tap("acc_age"); tap("acc_send"); until("foaia cu codul") { phone!!.flow.step == Step.Code } }
    private fun enterCode(code: String = CODE) { type("acc_code", code); tap("acc_verify") }
    private fun signedIn() = until("conectat") { phone!!.flow.step == null && phone!!.state["acct"] is JsonObject && phone!!.flow.busy == null }
    private fun chooser() = until("alegerea") { phone!!.flow.step is Step.Choose && phone!!.flow.busy == null }
    private fun session() = Session("acc", "ref", time / 1000 + 36_000, "u1", EMAIL)

    @Before fun open() { allowPatch(); server.reply = ::answer }
    @After fun stop() { phone?.scope?.cancel(); server.close() }

    @Test fun ageConfirmationIsRequiredOnce() {
        val p = start(agenda("a"))
        rule.onNodeWithText("Creează un cont sau conectează-te").assertExists()
        tap("acc_open"); type("acc_email", " Ana@B.ro "); tap("acc_send")
        error("Ca să-ți faci cont, confirmă că ai cel puțin 16 ani.")
        settle(); assertEquals(0, server.requests.size); assertEquals(null, disk().text("age16"))
        tap("acc_age"); tap("acc_send"); until("foaia cu codul") { p.flow.step == Step.Code }
        assertEquals(EMAIL, body(calls("otp").single()).text("email")) // adresa normalizată
        assertEquals("$time", disk().text("age16"))
        p.flow.close(); time += 61_000
        tap("acc_open"); tap("acc_other"); rule.onNodeWithTag("acc_age").assertIsOn()
        type("acc_email", EMAIL); tap("acc_send"); until("a doua cerere") { calls("otp").size == 2 }
        assertEquals("${time - 61_000}", disk().text("age16")) // data primei confirmări rămâne
    }

    // `needAcct` (q7y): fără cont, comutatorul de e-mail deschide foaia contului, cu motivul.
    @Test fun emailRemindersNeedAnAccount() {
        val p = start(agenda("a"))
        rule.onNodeWithTag("ntf_open").performScrollTo(); tap("ntf_open"); rule.onNodeWithTag("nt_mail").performScrollTo(); tap("nt_mail")
        assertEquals(Step.Start, p.flow.step); rule.onNodeWithText("Ca să primești memento-uri pe e-mail, ai nevoie de un cont. Le trimitem la adresa lui.").assertExists()
        assertEquals(null, (p.state["nt"] as JsonObject).text("mail"))
        p.flow.close(); idle(); rule.onNodeWithTag("ntf_back").performScrollTo(); tap("ntf_back"); tap("acc_open")
        rule.onNodeWithText("Opțional. Cu un cont îți regăsești agenda pe orice telefon.").assertExists()
    }

    @Test fun badEmailIsRejected() {
        start(agenda("a")); tap("acc_open"); tap("acc_age")
        for (bad in listOf("", "ana", "ana@b", "a na@b.ro", "@b.ro")) { type("acc_email", bad); tap("acc_send"); error("Adresa de e-mail nu arată corect.") }
        settle(); assertEquals(0, server.requests.size)
        for ((status, text) in listOf(429 to "Ai cerut prea multe e-mailuri. Încearcă din nou peste un minut.", 0 to "Nu am putut trimite e-mailul. Verifică internetul.", 500 to "Nu am putut trimite e-mailul. Verifică adresa și încearcă din nou.")) {
            refuse = { status to "" }; type("acc_email", EMAIL); tap("acc_send"); error(text) // un e-mail netrimis nu pornește pauza de 60 s
        }
    }

    @Test fun resendWaitsSixtySeconds() {
        start(agenda("a")); toCode()
        rule.onNodeWithText("Am trimis un e-mail la $EMAIL. Scrie aici codul din el. Linkul din e-mail conectează doar site-ul, nu aplicația. Verifică și dosarul Spam.").assertExists()
        tap("acc_resend"); error("Poți cere alt e-mail peste 60 secunde.")
        time += 45_500; tap("acc_resend"); error("Poți cere alt e-mail peste 15 secunde.")
        tap("acc_other"); tap("acc_send"); error("Poți cere alt e-mail peste 15 secunde.") // și de pe foaia cu adresa, care o păstrează
        assertEquals(1, calls("otp").size)
        time += 14_500; tap("acc_send"); until("a doua") { calls("otp").size == 2 && phone!!.flow.step == Step.Code && phone!!.flow.busy == null }
        time += 60_000; tap("acc_resend"); error("Am trimis un e-mail nou"); assertEquals(3, calls("otp").size)
    }

    @Test fun codeSignsInAndAdoptsCloudAgenda() {
        rev = 5; cloud = agenda("srv", "srv2")
        val p = start(agenda(more = mapOf("fam" to JsonPrimitive("COD-SECRET")))); toCode()
        enterCode("123"); error("Codul are cel puțin 6 cifre."); assertEquals(0, calls("verify").size)
        enterCode("111111"); error("Codul nu e bun sau a expirat. Cere alt cod.")
        enterCode("1234 5678"); signedIn(); message("Ești conectat. Agenda din cont a fost adusă.")
        until("trimis") { p.sync.info.value.at != 0L && rev == 6L } // pleacă doar vârsta confirmată aici
        for (s in listOf(p.state, disk(), cloud)) { assertEquals(setOf("srv", "srv2"), ids(s)); assertEquals("$time", s.text("age16")) }
        assertEquals(JsonNull, p.state["fam"]) // codul familiei era al altui cont sau al niciunuia, ca pe site
        assertFalse(server.requests.any { it.body.contains("COD-SECRET") })
        assertEquals("""{"p":"email","e":"$EMAIL","n":"","at":$time,"v":true}""", p.state["acct"].toString())
        rule.onNodeWithText("e-mail · $EMAIL").assertExists(); rule.onNodeWithText("Copie salvată în cont, acum").assertExists()
    }

    @Test fun bothAgendasAskToChoose() {
        rev = 5; cloud = agenda("srv", "srv2")
        var p = start(agenda("a")); toCode(); enterCode(); chooser()
        rule.onNodeWithText("În cont: 2 termene. Pe acest telefon: 1 termen. Alege ce păstrezi.").assertExists()
        tap("acc_use_cloud"); signedIn(); message("Ești conectat. Agenda din cont a fost adusă."); settle()
        assertEquals(setOf("srv", "srv2"), ids(p.state)); assertEquals(setOf("srv", "srv2"), ids(disk())); assertEquals(setOf("srv", "srv2"), ids(cloud))
        // același început, cealaltă alegere
        SessionStore(File(folder.root, "session.bin")) { key }.save(null); baseFile.delete(); rev = 5; cloud = agenda("srv", "srv2")
        p = start(agenda("a")); time += 60_000; toCode(); enterCode(); chooser()
        tap("acc_use_phone"); signedIn(); message("Ești conectat. Agenda de pe telefon a fost salvată în cont.")
        until("trimis") { rev == 6L }
        assertEquals(setOf("a"), ids(p.state)); assertEquals(setOf("a"), ids(cloud))
    }

    @Test fun nothingIsPushedBeforeChoice() {
        rev = 5; cloud = agenda("srv")
        var p = start(agenda("a")); toCode(); enterCode(); chooser()
        p.app.update { it.plusItem("b") }; p.sync.kick(); settle()
        assertEquals(0, writes().size); assertFalse(baseFile.exists())
        // aplicația oprită înainte de alegere: la repornire tot nu pleacă nimic, iar conectarea se termină fără alt cod
        p = start(); p.app.update { it.plusItem("c") }; p.sync.kick(); settle()
        assertEquals(0, writes().size); assertEquals(setOf("a", "b", "c"), ids(p.state)); assertEquals(setOf("srv"), ids(cloud)); assertNull(p.flow.step)
        tap("acc_open"); chooser(); assertEquals(Step.Choose(1, 3), p.flow.step); assertEquals(1, calls("verify").size)
        tap("acc_use_cloud"); signedIn(); settle()
        assertEquals(setOf("srv"), ids(p.state)); assertEquals(setOf("srv"), ids(cloud))
    }

    // Contul e încă în agendă, dar fără o versiune sincronizată cu el: nici sesiunea nouă, nici repornirea nu au voie să trimită înainte de alegere.
    @Test fun expiredAccountWithoutBaseWaitsForChoice() {
        rev = 5; cloud = agenda("srv")
        var p = start(agenda("a", more = mapOf(acct))); toCode(); enterCode(); chooser()
        p.app.update { it.plusItem("b") }; p.sync.kick(); settle(); assertEquals(0, writes().size)
        p = start(); p.app.update { it.plusItem("c") }; p.sync.kick(); settle(); assertEquals(0, writes().size)
        tap("acc_open"); chooser(); tap("acc_use_phone"); signedIn(); until("trimis") { rev == 6L }
        assertEquals(setOf("a", "b", "c"), ids(cloud))
    }

    @Test fun closingChoiceCancelsSignIn() {
        rev = 5; cloud = agenda("srv")
        for (before in listOf(agenda("a"), agenda("a", more = mapOf(acct)))) {
            time += 60_000; server.requests.clear()
            val p = start(before); toCode(); enterCode(); chooser()
            back(); until("anulat") { p.supa.session.value == null && p.flow.busy == null }
            assertNull(p.flow.step); assertTrue(calls("logout").single().path.endsWith("scope=local"))
            p.sync.kick(); settle(); assertEquals(0, writes().size); assertEquals(5L, rev)
            for (s in listOf(p.state, disk())) { assertEquals(setOf("a"), ids(s)); assertEquals(before["acct"], s["acct"]) }
            assertFalse(baseFile.exists())
        }
    }

    // Codul a fost bun, dar agenda din cont nu s-a putut citi: nu înseamnă „cont gol”; a doua atingere continuă fără alt cod.
    @Test fun failedReadIsNotAnEmptyAccount() {
        rev = 5; cloud = agenda("srv")
        val p = start(agenda("a")); toCode()
        refuse = { if (it.path.contains("user_state")) 503 to "" else null }
        enterCode(); error("Nu am putut verifica codul. Încearcă din nou.")
        refuse = { if (it.path.contains("user_state")) 0 to "" else null }
        tap("acc_verify"); error("Nu am putut verifica codul. Verifică internetul.")
        p.sync.kick(); settle(); assertEquals(0, writes().size); assertNull(p.state["acct"] as? JsonObject)
        refuse = { null }; tap("acc_verify"); chooser(); assertEquals(1, calls("verify").size)
    }

    // În cont nu e niciun termen, dar e o mașină: cele două părți se unesc, nu se înlocuiesc.
    @Test fun accountWithoutTermsIsMerged() {
        rev = 5; cloud = agenda(more = mapOf("cars" to Json.parseToJsonElement("""[{"id":"k1","n":"Dacia"}]""")))
        val p = start(agenda("a")); toCode(); enterCode(); signedIn(); message("Ești conectat. Agenda se salvează în cont.")
        until("trimis") { rev == 6L }
        for (s in listOf(p.state, cloud)) { assertEquals(setOf("a"), ids(s)); assertEquals(1, s["cars"]!!.jsonArray.size) }
    }

    // ---- „Timp liber” la conectare: cu termene într-o singură parte nu se întreabă nimic, deci nu are voie să dispară nimic ----

    /** O idee, ceva dintr-o listă, luna [month] și o persoană, toate cu numele [n]; ideea „Comună” și persoana „ana” sunt în ambele părți. */
    private fun leisure(n: String, month: String, on: Boolean, person: String = "") = mapOf(
        "saved" to """[{"t":"Comună","d":"$n","ts":2},{"t":"$n","d":"","ts":1}]""", "tl" to """[{"id":"$n","k":"film","n":"$n","dn":false}]""",
        "ch" to """{"on":$on,"m":{"$month":{"t":"$n","d":""},"2026-01":{"t":"$n","d":""}}}""", "ppl" to """{"ana":{"n":"$n"},"$n":{"n":"$n"$person}}""",
    ).mapValues { Json.parseToJsonElement(it.value) }
    private fun JsonObject.list(k: String, name: String) = this[k]!!.jsonArray.map { it.jsonObject.text(name) }
    private fun bothSides(s: JsonObject, wins: String) { // [wins]: partea care rămâne unde amândouă au același element
        assertEquals(listOf("Comună", "Cont", "Telefon"), s.list("saved", "t").map { it!! }.sorted()); assertEquals(wins, s["saved"]!!.jsonArray[0].jsonObject.text("d"))
        assertEquals(setOf("Cont", "Telefon"), s.list("tl", "n").toSet()); assertEquals("pornită într-o parte", "true", s["ch"]!!.jsonObject.text("on"))
        assertEquals(mapOf("2026-01" to wins, "2026-10" to "Cont", "2026-11" to "Telefon"), s["ch"]!!.jsonObject["m"]!!.jsonObject.mapValues { it.value.jsonObject.text("t") })
        assertEquals(mapOf("ana" to wins, "Cont" to "Cont", "Telefon" to "Telefon"), s["ppl"]!!.jsonObject.mapValues { it.value.jsonObject.text("n") })
    }

    @Test fun signInAddsThePhonesIdeasToTheAccount() {
        rev = 5; cloud = agenda("srv", more = leisure("Cont", "2026-10", false))
        val car = "cars" to Json.parseToJsonElement("""[{"id":"k1","n":"Dacia"}]""")
        val p = start(agenda(more = leisure("Telefon", "2026-11", true, ""","gifts":[{"t":"Carte","sh":true}]""") + car)); toCode(); enterCode(); signedIn(); message("Ești conectat. Agenda din cont a fost adusă.")
        until("trimis") { rev == 6L }
        for (s in listOf(p.state, disk(), cloud)) { bothSides(s, "Cont"); assertEquals(setOf("srv"), ids(s)); assertEquals(listOf("Dacia"), s.list("cars", "n")); assertFalse("ce se distribuia în altă familie nu trece la aceasta", "\"sh\"" in "$s") }
    }

    @Test fun signInAddsTheAccountsIdeasToThePhone() {
        rev = 5; cloud = agenda(more = leisure("Cont", "2026-10", true, ""","gifts":[{"t":"Inel","sh":true}]"""))
        val other = "fam" to Json.parseToJsonElement("""{"c":"COD-SECRET","e":"alt@b.ro"}""")
        val p = start(agenda("a", more = leisure("Telefon", "2026-11", false, ""","gifts":[{"t":"Carte","sh":true}]""") + other)); toCode(); enterCode(); signedIn(); message("Ești conectat. Agenda se salvează în cont.")
        until("trimis") { rev == 6L }
        for (s in listOf(p.state, disk(), cloud)) { bothSides(s, "Telefon"); assertEquals(setOf("a"), ids(s)); assertEquals("doar cadoul contului rămâne distribuit", listOf(true, false), listOf("Cont", "Telefon").map { "\"sh\"" in "${s["ppl"]!!.jsonObject[it]}" }) }
    }

    // Fără niciun termen, agenda din cont și cea de pe telefon sunt aceeași: ce s-a schimbat cât era deconectat nu se întoarce la loc.
    @Test fun changesMadeWhileSignedOutSurvive() {
        rev = 5; cloud = agenda(more = leisure("Cont", "2026-10", true)); start(LtState.fresh()); val p = signIn(); until("adus") { p.state.list("tl", "n") == listOf("Cont") && p.sync.info.value.at != 0L }; signOut()
        val edit = mapOf("tl" to """[{"id":"Cont","k":"film","n":"Schimbat","dn":true}]""", "ppl" to """{"ana":{"n":"Ana","gifts":[{"t":"Carte"}]}}""").mapValues { Json.parseToJsonElement(it.value) }
        p.app.update { JsonObject(it + edit) }; signIn(); until("trimis") { cloud.list("tl", "n") == listOf("Schimbat") }
        for (s in listOf(p.state, disk(), cloud)) { assertEquals(edit["tl"], s["tl"]); assertEquals(edit["ppl"]!!.jsonObject["ana"], s["ppl"]!!.jsonObject["ana"]); assertEquals("ce e doar în cont rămâne", "Cont", s["ppl"]!!.jsonObject["Cont"]!!.jsonObject.text("n")); assertEquals(listOf("Comună", "Cont"), s.list("saved", "t")) }
    }

    @Test fun emptyPhoneWipesNothingFromTheAccount() {
        val set = mapOf("bud" to """{"fun":300}""", "theme" to "\"dark\"", "pro" to "true", "nt" to """{"d":14,"h":"08:00","rep":false,"n":3,"i":7,"day":false,"wk":true}""", "ref" to "\"R1\"", "nh" to """["x"]""").mapValues { Json.parseToJsonElement(it.value) }
        rev = 5; cloud = agenda(more = leisure("Cont", "2026-10", true) + set); val was = cloud
        val p = start(LtState.fresh()); toCode(); enterCode(); signedIn(); until("trimis") { rev == 6L }
        for (s in listOf(p.state, disk(), cloud)) for (k in listOf("saved", "tl", "ch", "ppl") + set.keys) assertEquals(k, was[k], s[k])
    }

    // ---- memento-urile contului, pe un telefon care nu le are pornite ----

    private val reminders = "nt" to Json.parseToJsonElement("""{"d":7,"h":"09:00","push":true,"ask":"2026-01-01"}""")
    private fun question(): Boolean { rule.mainClock.advanceTimeBy(1000); idle(); return rule.onAllNodes(hasTestTag("prm_later")).fetchSemanticsNodes().isNotEmpty() }
    private fun signIn(): Phone { time += 60_000; toCode(); enterCode(); signedIn(); return phone!! }
    private fun signOut() { tap("acc_open"); tap("acc_out"); tapAgain("acc_out"); until("deconectat") { phone!!.state["acct"] == JsonNull && phone!!.flow.busy == null } }

    @Test fun newPhoneIsAskedOnceAfterSignIn() {
        bell = true; rev = 5; cloud = agenda("srv", more = mapOf(reminders))
        start(agenda()); assertFalse(question()); val p = signIn(); assertTrue(question())
        rule.onNodeWithText("Vrei să-ți amintim la timp?").assertExists(); rule.onNodeWithText("În contul tău memento-urile sunt pornite, dar pe acest telefon sunt oprite.").assertExists()
        restore.emulateSavedInstanceStateRestore(); assertTrue("rămâne la rotire", question())
        tap("prm_later"); assertFalse(question()); restore.emulateSavedInstanceStateRestore(); assertFalse(question())
        assertEquals("2026-01-01", (p.state["nt"] as JsonObject).text("ask")); assertFalse(p.notifier!!.here); signOut()
        p.app.update { JsonObject(it + ("items" to JsonArray(emptyList()))) }; signIn(); assertFalse("refuzată o dată pe acest telefon", question())
        start(); assertFalse(question())
    }

    /** Memento-uri pornite din Notificări: întrebarea n-a fost pusă niciodată în acest cont. */
    private val neverAsked = "nt" to Json.parseToJsonElement("""{"d":7,"h":"09:00","push":true}""")
    private fun Phone.clear() { app.update { JsonObject(it + ("items" to JsonArray(emptyList()))) }; idle() }
    private fun taxPack(p: Phone) { tap("fis_pack"); assertTrue(ids(p.state).isNotEmpty()) }

    @Test fun questionAfterSignInIsNotRepeatedByTheFirstItem() {
        bell = true; rev = 5; cloud = agenda("srv", more = mapOf(neverAsked))
        start(agenda()); val p = signIn(); assertTrue(question()); tap("prm_later"); assertFalse(question())
        p.clear(); tap("tab_agenda"); tap("tab_agenda"); tap("nav_f_fis"); taxPack(p); assertFalse("a doua oară", question())
        until("și contul știe") { !(cloud["nt"] as JsonObject).text("ask").isNullOrEmpty() }
    }
    // Contul fără termene se unește cu telefonul abia după mesaj: la conectare nu se întreabă nimic, iar primul termen întreabă o singură dată.
    @Test fun emptyAccountIsAskedOnceByTheFirstItem() {
        bell = true; rev = 5; cloud = agenda(more = mapOf(neverAsked))
        start(agenda()); val p = signIn(); assertFalse(question())
        tap("tab_agenda"); tap("tab_agenda"); tap("nav_f_fis"); taxPack(p); assertTrue(question()); tap("prm_later")
        p.clear(); taxPack(p); assertFalse(question())
    }

    @Test fun phoneWithRemindersOnIsNotAsked() {
        bell = true; rev = 5; cloud = agenda("srv", more = mapOf(reminders))
        val p = start(agenda()); p.notifier!!.here = true; signIn(); assertFalse(question())
        signOut(); p.notifier.here = false; p.app.update { JsonObject(it + ("items" to JsonArray(emptyList()))) }; signIn(); assertFalse("oprite de utilizator pe acest telefon", question())
    }

    @Test fun accountWithoutRemindersDoesNotAsk() {
        bell = true; rev = 5; cloud = agenda("srv"); start(agenda()); signIn(); assertFalse(question())
    }

    @Test fun signOutKeepsAgenda() {
        rev = 5; cloud = agenda("a")
        baseFile.writeText("""{"uid":"u1","rev":5,"s":$cloud}""")
        val p = start(agenda("a", more = mapOf(acct)), session()); until("conectat") { p.sync.info.value.at == 0L && p.supa.session.value != null }
        tap("acc_open"); rule.onNodeWithText("Contul tău").assertExists(); rule.onNodeWithText(EMAIL).assertExists()
        tap("acc_out"); settle(); assertEquals(0, calls("logout").size)
        rule.onNodeWithTag("acc_out").assertTextEquals("Apasă din nou ca să te deconectezi"); tapAgain("acc_out")
        message("Te-ai deconectat. Agenda rămâne pe acest telefon.")
        assertNull(p.supa.session.value); assertNull(p.flow.step); assertTrue(calls("logout").single().path.endsWith("scope=global"))
        for (s in listOf(p.state, disk())) { assertEquals(setOf("a"), ids(s)); assertEquals(JsonNull, s["acct"]) }
        until("baza uitată") { !baseFile.exists() }
        rule.onNodeWithText("Doar pe acest telefon. Cu un cont o regăsești pe orice telefon.").assertExists()
        toCode(); enterCode(); chooser() // o conectare nouă întreabă din nou
    }

    @Test fun deleteNeedsTwoTapsAndExplainsActiveSubscription() {
        rev = 5; cloud = agenda("a")
        val more = mapOf(acct, "fam" to JsonPrimitive("COD"), "stats" to JsonPrimitive(true), "inv" to Json.parseToJsonElement("""{"h":"srv","was":false}"""), "pro" to JsonPrimitive(true))
        val p = start(agenda("a", more = more), session())
        tap("acc_open"); tap("acc_out"); tap("acc_del"); settle(); assertEquals(0, calls("delete-account").size)
        rule.onNodeWithTag("acc_out").assertTextEquals("Deconectează-te"); rule.onNodeWithTag("acc_del").assertTextEquals("Apasă din nou: contul se șterge")
        for ((r, text) in listOf(
            (409 to """{"error":"active_subscription"}""") to "Ai un abonament activ. Anulează-l întâi din magazin, apoi șterge contul.",
            (409 to """{"error":"active_subscription_web"}""") to "Ai un abonament activ. Anulează întâi reînnoirea din foaia Control, apoi șterge contul.",
            (500 to "") to "Nu am putut șterge contul. Încearcă din nou.", (0 to "") to UNCONFIRMED,
        )) { refuse = { if (it.path.contains("delete-account")) r else null }; tapAgain("acc_del"); error(text); assertEquals(acct.second, p.state["acct"]) }
        refuse = { null }; tapAgain("acc_del"); message("Contul a fost șters. Agenda rămâne doar pe acest telefon.")
        assertNull(p.supa.session.value); assertNull(p.flow.step)
        for (s in listOf(p.state, disk())) {
            assertEquals(setOf("a"), ids(s)); for (k in listOf("acct", "fam", "inv")) assertEquals(k, JsonNull, s[k])
            assertEquals("false", s.text("stats")); assertEquals("false", s.text("pro"))
        }
        assertEquals("Bearer acc", calls("delete-account").last().header("Authorization"))
    }

    @Test fun expiredSessionOffersSignInAgain() {
        val old = agenda("a", "b"); baseFile.writeText("""{"uid":"u1","rev":5,"s":$old}"""); rev = 6; cloud = agenda("a", "srv") // alt telefon: fără b, cu srv
        val p = start(agenda("a", "b", "loc", more = mapOf(acct)))
        rule.onNodeWithText("Conectarea a expirat. Conectează-te din nou.").assertExists()
        tap("acc_open"); assertEquals(Step.Start, p.flow.step); assertEquals(EMAIL, p.flow.email)
        tap("acc_age"); tap("acc_send"); until("foaia cu codul") { p.flow.step == Step.Code }
        enterCode("111111"); error("Codul nu e bun sau a expirat. Cere alt cod."); assertEquals(acct.second, disk()["acct"])
        enterCode(); signedIn(); until("unit") { rev == 7L } // aceeași agendă, deja sincronizată: se unește, fără să întrebe
        for (s in listOf(p.state, cloud)) assertEquals(setOf("a", "srv", "loc"), ids(s))
    }

    @Test fun doubleTapSendsOnce() {
        val p = start(agenda("a")); var hold = CountDownLatch(1)
        refuse = { hold.await(5, TimeUnit.SECONDS); null }
        tap("acc_open"); type("acc_email", EMAIL); tap("acc_age")
        p.flow.send(); p.flow.send(); idle(); rule.onNodeWithTag("acc_send").assertTextEquals("Se trimite…"); tap("acc_send"); settle()
        assertEquals(1, calls("otp").size); hold.countDown(); until("foaia cu codul") { p.flow.step == Step.Code && p.flow.busy == null }
        hold = CountDownLatch(1); type("acc_code", CODE)
        p.flow.verify(); p.flow.verify(); idle(); rule.onNodeWithTag("acc_verify").assertTextEquals("Se verifică…"); tap("acc_verify"); settle()
        assertEquals(1, calls("verify").size); hold.countDown(); signedIn(); settle(); assertEquals(1, calls("verify").size)
    }

    // ---- runda 1 de la verificare ----

    private val signedInMore = mapOf(acct, "fam" to JsonPrimitive("COD"), "stats" to JsonPrimitive(true))
    private fun checkLeft(p: Phone, cleaned: Boolean) {
        assertNull(p.supa.session.value); assertNull(p.flow.step)
        for (s in listOf(p.state, disk())) { assertEquals(setOf("a"), ids(s)); assertEquals(JsonNull, s["acct"]); assertEquals(if (cleaned) JsonNull else JsonPrimitive("COD"), s["fam"]) }
        until("baza uitată") { !baseFile.exists() }
        p.app.update { it.plusItem("b") }; p.sync.kick(); settle(); assertEquals(0, writes().size)
    }
    private fun gone(r: Req): Pair<Int, String>? = when { // contul nu mai există pe server
        r.path.contains("delete-account") -> 401 to """{"error":"unauthorized"}"""
        r.path.contains("grant_type=refresh_token") -> 400 to """{"error_code":"refresh_token_not_found"}"""
        r.path.contains("user_state") -> 401 to ""
        else -> null
    }

    @Test fun expiredAccountCanBeSignedOut() {
        val a = agenda("a", more = signedInMore); baseFile.writeText("""{"uid":"u1","rev":5,"s":$a}""")
        val p = start(a)
        tap("acc_open"); rule.onNodeWithTag("acc_out").assertTextEquals("Deconectează-te"); tap("acc_out")
        rule.onNodeWithTag("acc_out").assertTextEquals("Apasă din nou ca să te deconectezi"); tapAgain("acc_out")
        message("Te-ai deconectat. Agenda rămâne pe acest telefon."); checkLeft(p, cleaned = false)
        rule.onNodeWithText("Creează un cont sau conectează-te").assertExists()
        tap("acc_open"); rule.onNodeWithTag("acc_out").assertDoesNotExist() // fără cont nu are ce deconecta
    }

    // Contul s-a șters pe server, dar răspunsul s-a pierdut.
    @Test fun lostDeleteAnswerCanBeFinishedHere() {
        val p = start(agenda("a", more = signedInMore), session())
        refuse = { if (it.path.contains("delete-account")) 0 to "" else null }
        tap("acc_open"); tap("acc_del"); tapAgain("acc_del"); error(UNCONFIRMED); assertEquals(acct.second, p.state["acct"])
        refuse = ::gone; tapAgain("acc_del"); until("sesiunea refuzată") { p.supa.session.value == null }; error(UNSURE)
        assertEquals(Step.Start, p.flow.step); assertEquals(acct.second, p.state["acct"])
        tap("acc_out"); tapAgain("acc_out"); message("Te-ai deconectat. Agenda rămâne pe acest telefon."); checkLeft(p, cleaned = true)
        assertEquals(0, calls("otp").size)
    }

    // Aplicația a fost oprită cât aștepta răspunsul la ștergere.
    @Test fun deleteInterruptedByKillCanBeFinishedHere() {
        var p = start(agenda("a", more = signedInMore), session()); val hold = CountDownLatch(1)
        refuse = { if (it.path.contains("delete-account")) { hold.await(30, TimeUnit.SECONDS); 0 to "" } else gone(it) } // aplicația oprită nu mai primește răspunsul
        tap("acc_open"); tap("acc_del"); tapAgain("acc_del"); until("cererea") { calls("delete-account").size == 1 }
        p = start(); p.sync.kick(); until("sesiunea refuzată") { p.supa.session.value == null }; settle()
        rule.onNodeWithText("Conectarea a expirat. Conectează-te din nou.").assertExists()
        tap("acc_open"); error(UNSURE); tap("acc_out"); tapAgain("acc_out"); until("deconectat") { p.flow.step == null }; checkLeft(p, cleaned = true); hold.countDown()
    }

    // Prima încercare găsește sesiunea deja refuzată: nu s-a șters nimic, deci nu se spune că da.
    @Test fun deleteWithRevokedSessionAsksToSignIn() {
        val p = start(agenda("a", more = signedInMore), session()); refuse = ::gone
        tap("acc_open"); tap("acc_del"); tapAgain("acc_del"); until("sesiunea refuzată") { p.supa.session.value == null }
        error("Conectarea a expirat. Conectează-te din nou."); assertEquals(Step.Start, p.flow.step)
        back(); tap("acc_open"); assertNull(p.flow.line)
    }

    @Test fun fastDoubleTapDoesNotConfirm() {
        start(agenda("a", more = signedInMore), session()); tap("acc_open")
        for (tag in listOf("acc_del", "acc_out")) { tap(tag); time += 200; tap(tag); time += 200; tap(tag) }
        settle(); assertEquals(0, server.requests.size)
        time += 700; tap("acc_out"); until("deconectat") { calls("logout").size == 1 }
    }

    // Conectat cu alt cont decât cel expirat: întreabă, iar codul familiei celuilalt cont nu rămâne lângă agenda acestuia.
    @Test fun differentAccountAsksAndDropsFamilyCode() {
        val old = Json.parseToJsonElement("""{"p":"email","e":"vechi@b.ro","n":"","at":1,"v":true}"""); rev = 5; cloud = agenda("srv")
        val a = agenda("a", more = mapOf("acct" to old, "fam" to JsonPrimitive("COD"))); baseFile.writeText("""{"uid":"u0","rev":9,"s":$a}""")
        val p = start(a); toCode(); enterCode(); chooser(); p.sync.kick(); settle(); assertEquals(0, writes().size)
        assertTrue(baseFile.readText().contains("u0"))
        tap("acc_use_cloud"); signedIn(); until("baza nouă") { baseFile.readText().contains("\"u1\"") }
        for (s in listOf(p.state, disk())) { assertEquals(setOf("srv"), ids(s)); assertEquals(JsonNull, s["fam"]) }
    }

    @Test fun sameAccountKeepsFamilyCode() {
        rev = 5; cloud = agenda("srv")
        val p = start(agenda("a", more = mapOf(acct, "fam" to JsonPrimitive("COD")))); toCode(); enterCode(); chooser()
        tap("acc_use_cloud"); signedIn(); assertEquals("COD", p.state.text("fam")); settle(); assertFalse(server.requests.any { it.body.contains("COD") })
    }

    @Test fun closingWhileSendingDoesNotReopen() {
        val p = start(agenda("a")); val hold = CountDownLatch(1); refuse = { hold.await(5, TimeUnit.SECONDS); null }
        tap("acc_open"); type("acc_email", EMAIL); tap("acc_age"); tap("acc_send"); back(); hold.countDown()
        until("trimis") { p.flow.busy == null }; settle(); assertNull(p.flow.step)
        tap("acc_open"); assertEquals(Step.Code, p.flow.step); assertEquals(EMAIL, p.flow.email); assertEquals(1, calls("otp").size) // codul trimis e încă bun
    }

    private val expiredAgenda get() = agenda("a", more = mapOf(acct))
    private fun baseFor(a: JsonObject) = baseFile.writeText("""{"uid":"u1","rev":5,"s":$a}""")
    /** Conectarea s-a anulat: fără sesiune, cu agenda și contul de dinainte, iar o nouă atingere pe cont nu încheie nimic singură. */
    private fun checkCancelled(p: Phone, before: JsonObject) {
        until("anulat") { p.flow.busy == null && p.supa.session.value == null }; p.sync.kick(); settle()
        for (s in listOf(p.state, disk())) { assertEquals(setOf("a"), ids(s)); assertEquals(before["acct"], s["acct"]) }
        rule.onNodeWithText(if (before["acct"] is JsonObject) "Conectarea a expirat. Conectează-te din nou." else "Creează un cont sau conectează-te").assertExists()
        if (p.flow.step == null) tap("acc_open")
        settle(); assertEquals(Step.Start, p.flow.step); assertEquals(0, writes().size); assertEquals(1, calls("verify").size)
    }

    @Test fun closingDuringVerifyOrReadCancelsSignIn() {
        for ((before, path) in listOf(agenda("a") to "verify", agenda("a") to "user_state", expiredAgenda to "verify", expiredAgenda to "user_state")) for (empty in listOf(true, false)) {
            time += 61_000; server.requests.clear(); rev = if (empty) 0 else 5; cloud = agenda("srv")
            val p = start(before); val hold = CountDownLatch(1); refuse = { if (it.path.contains(path)) hold.await(5, TimeUnit.SECONDS); null }
            toCode(); enterCode(); until("cererea") { calls(path).size == 1 }; back(); hold.countDown()
            checkCancelled(p, before); assertFalse(baseFile.exists()); assertTrue(calls("logout").single().path.endsWith("scope=local"))
        }
    }

    // Contul expirat, cu o bază bună: conectarea din nou nu întreabă, deci închiderea trebuie să o oprească și aici.
    @Test fun closingDuringVerifyKeepsExpiredAccountWithBase() {
        baseFor(expiredAgenda); rev = 6; cloud = agenda("a", "srv")
        val p = start(expiredAgenda); val hold = CountDownLatch(1); refuse = { if (it.path.contains("verify")) hold.await(5, TimeUnit.SECONDS); null }
        toCode(); enterCode(); until("cererea") { calls("verify").size == 1 }; back(); hold.countDown()
        checkCancelled(p, expiredAgenda); assertTrue(baseFile.exists())
    }

    // Redeschisă cât cererea veche e în lucru: foaia nouă nu reia conectarea la care s-a renunțat.
    @Test fun reopeningDuringVerifyDoesNotReviveSignIn() {
        val p = start(agenda("a")); val hold = CountDownLatch(1); refuse = { if (it.path.contains("verify")) hold.await(5, TimeUnit.SECONDS); null }
        toCode(); enterCode(); until("cererea") { calls("verify").size == 1 }; back(); tap("acc_open"); hold.countDown()
        checkCancelled(p, agenda("a"))
    }

    // Aplicația oprită după ce codul a fost acceptat: agenda pleacă doar după o atingere pe „Conectează-te”.
    @Test fun killedSignInUploadsOnlyAfterTap() {
        var held = false; refuse = { if (it.path.contains("user_state") && !held) { held = true; Thread.sleep(3_000) }; null } // cont gol
        start(agenda("a")); toCode(); enterCode(); until("citirea") { calls("user_state").size == 1 }
        var p = start(sameUi = true) // ecranul refăcut de Android redeschide foaia
        until("pasul de încheiere") { p.flow.step == Step.Resume && p.flow.busy == null }; p.sync.kick(); settle()
        rule.onNodeWithText("Codul pentru $EMAIL a fost acceptat, dar conectarea nu s-a încheiat. Dacă te conectezi, agenda de pe telefon se salvează în cont. Dacă ai deja una doar în cont, o aducem pe telefon.").assertExists()
        assertEquals(0, writes().size); assertNull(p.state["acct"] as? JsonObject)
        back(); checkCancelled(p, agenda("a"))
        // și cu un cont expirat, a cărui bază e încă pe telefon; întâi fără rețea
        baseFor(expiredAgenda); server.requests.clear(); p = start(agenda("a"), session())
        refuse = { if (it.path.contains("user_state")) 503 to "" else null }
        tap("acc_open"); error("Nu am putut verifica codul. Încearcă din nou."); assertEquals(Step.Resume, p.flow.step)
        refuse = { null }; tap("acc_resume"); signedIn(); until("trimis") { rev == 1L }
        assertEquals(setOf("a"), ids(cloud)); assertEquals(0, calls("verify").size)
    }

    // Tot după oprire, dar cu termene doar în cont: agenda lui vine și ea abia după atingere.
    @Test fun killedSignInAdoptsCloudOnlyAfterTap() {
        rev = 5; cloud = agenda("srv"); val p = start(agenda(), session())
        tap("acc_open"); until("pasul de încheiere") { p.flow.step == Step.Resume && p.flow.busy == null }; settle(); assertEquals(emptySet<String>(), ids(p.state))
        tap("acc_resume"); signedIn(); assertEquals(setOf("srv"), ids(p.state))
    }

    // Serverul a închis sesiunea între cod și sfârșit: foaia revine la adresă, nu rămâne pe o atingere care nu mai poate reuși.
    @Test fun refusedSessionReturnsToTheAddress() {
        refuse = ::gone; val p = start(agenda("a"), session())
        tap("acc_open"); error("Conectarea a expirat. Conectează-te din nou."); assertEquals(Step.Start, p.flow.step)
        assertNull(p.supa.session.value); assertNull(p.state["acct"] as? JsonObject)
    }

    @Test fun sessionClosedDuringChoiceDoesNotSignIn() {
        rev = 5; cloud = agenda("srv")
        val p = start(agenda("a")); toCode(); enterCode(); chooser()
        runBlocking { p.supa.forget() }
        tap("acc_use_phone"); error("Conectarea a expirat. Conectează-te din nou."); assertEquals(Step.Start, p.flow.step)
        assertNull(p.state["acct"] as? JsonObject); assertEquals(setOf("a"), ids(p.state)); assertEquals(0, writes().size); assertFalse(baseFile.exists())
    }

    // La fel, dar foaia se închide fără nicio alegere: contul expirat rămâne în agendă, altfel următoarea conectare cu el ar întreba ce agendă rămâne.
    @Test fun closingRefusedChoiceKeepsExpiredAccount() {
        val old = agenda("a", "loc", more = mapOf(acct)); baseFile.writeText("""{"uid":"u1","rev":5,"s":${agenda("a")}}"""); rev = 6; cloud = agenda("a", "srv")
        val p = start(old); refuse = { if (it.path.contains("/verify")) 200 to """{"access_token":"acc","refresh_token":"ref","expires_in":36000,"user":{"id":"u2","email":"alt@b.ro"}}""" else null }
        tap("acc_open"); type("acc_email", "alt@b.ro"); tap("acc_age"); tap("acc_send"); until("foaia cu codul") { p.flow.step == Step.Code }; enterCode(); chooser()
        runBlocking { p.supa.forget() }; back()
        for (s in listOf(p.state, disk())) { assertEquals(acct.second, s["acct"]); assertEquals(setOf("a", "loc"), ids(s)) }
        refuse = { null }; time += 61_000; tap("acc_open"); assertEquals(EMAIL, p.flow.email); toCodeAgain(); enterCode(); signedIn(); until("unit") { rev == 7L }
        for (s in listOf(p.state, cloud)) assertEquals(setOf("a", "loc", "srv"), ids(s))
    }
    private fun toCodeAgain() { if (!phone!!.flow.age) tap("acc_age"); tap("acc_send"); until("foaia cu codul") { phone!!.flow.step == Step.Code && phone!!.flow.busy == null } }

    // O ștergere cerută fără rețea și abandonată: contul s-a sincronizat mai târziu, deci există.
    @Test fun laterSyncForgetsAbandonedDelete() {
        val a = agenda("a", more = signedInMore); baseFor(a); rev = 5; cloud = a
        val p = start(a, session()); refuse = { if (it.path.contains("delete-account")) 0 to "" else null }
        tap("acc_open"); tap("acc_del"); tapAgain("acc_del"); error(UNCONFIRMED); back()
        p.sync.kick(); until("citit") { calls("user_state").size == 1 }; settle(); assertFalse(prefs.all.isEmpty()) // prea devreme: serverul poate lucra încă la ștergere
        time += 11 * 60_000; p.app.update { it }; settle(); assertFalse(prefs.all.isEmpty()) // nimic de trimis, nicio cerere: nu dovedește nimic
        p.sync.kick(); until("uitat") { prefs.all.isEmpty() }
        refuse = ::gone; p.sync.kick(); until("sesiunea refuzată") { p.supa.session.value == null }
        tap("acc_open"); assertNull(p.flow.line); tap("acc_out"); tapAgain("acc_out"); until("deconectat") { p.flow.step == null }; checkLeft(p, cleaned = false)
    }

    // Ștergere fără răspuns, apoi deconectare înainte ca sesiunea să fie refuzată: în același proces și după repornire.
    @Test fun signOutAfterUnansweredDeleteCleansUp() {
        for (killed in listOf(false, true)) {
            var p = start(agenda("a", more = signedInMore), session()); refuse = { if (it.path.contains("delete-account")) 0 to "" else null }
            tap("acc_open"); tap("acc_del"); tapAgain("acc_del"); error(UNCONFIRMED)
            if (killed) { p = start(); tap("acc_open"); assertEquals(Step.Me, p.flow.step) }
            tap("acc_out"); tapAgain("acc_out"); until("deconectat") { p.flow.step == null && p.flow.busy == null }; checkLeft(p, cleaned = true)
            time += 1_000
        }
    }

    // Android oprește aplicația cât utilizatorul citește e-mailul; pe disc rămân doar adresa și ora trimiterii.
    @Test fun codeStepSurvivesProcessDeath() {
        start(agenda("a")); toCode(); time += 20_000
        assertEquals(setOf<Any?>(EMAIL, time - 20_000), prefs.all.values.toSet())
        var p = start(sameUi = true); until("foaia cu codul") { p.flow.step == Step.Code }
        assertEquals(EMAIL, p.flow.email); tap("acc_resend"); error("Poți cere alt e-mail peste 40 secunde.")
        enterCode(); signedIn(); assertEquals(1, calls("otp").size); assertTrue(prefs.all.isEmpty())
    }

    @Test fun oldCodeIsForgotten() {
        start(agenda("a")); toCode(); time += 3_600_000
        val p = start(); assertNull(p.flow.step); tap("acc_open"); assertEquals(Step.Start, p.flow.step)
    }

    @Test fun choiceSurvivesActivityRecreation() {
        rev = 5; cloud = agenda("srv")
        val p = start(agenda("a")); toCode(); enterCode(); chooser()
        restore.emulateSavedInstanceStateRestore(); settle()
        assertEquals(Step.Choose(1, 1), p.flow.step); assertEquals("u1", p.supa.session.value?.userId); assertEquals(0, calls("logout").size)
        tap("acc_use_phone"); signedIn(); until("trimis") { rev == 6L }; assertEquals(setOf("a"), ids(cloud))
    }

    @Test fun signOutDuringPushDropsAnswer() {
        val a = agenda("a", more = mapOf(acct)); rev = 5; cloud = a; baseFile.writeText("""{"uid":"u1","rev":5,"s":$a}""")
        val p = start(a, session()); val hold = CountDownLatch(1); refuse = { if (it.method == "PATCH") hold.await(5, TimeUnit.SECONDS); null }
        p.app.update { it.plusItem("b") }; until("trimiterea") { writes().size == 1 }
        tap("acc_open"); tap("acc_out"); tapAgain("acc_out"); until("deconectat") { p.supa.session.value == null && p.flow.busy == null }
        hold.countDown(); until("primit") { rev == 6L }; settle()
        assertFalse(baseFile.exists()); assertEquals(setOf("a", "b"), ids(disk())); assertEquals(JsonNull, disk()["acct"])
    }
}
