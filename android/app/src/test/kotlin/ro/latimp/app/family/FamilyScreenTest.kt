package ro.latimp.app.family

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.cloud.Req
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.aesKey
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.remind.FcmHarness
import ro.latimp.app.remind.Notifier
import ro.latimp.core.Family
import ro.latimp.core.FamilyCrypto
import ro.latimp.core.LtState

private const val CODE = "ABCDE23456"
private const val SHOWN = "ABCDE-23456"
private const val ALONE = "Nu e nimeni altcineva în familie acum."
private const val CHECK = "Dacă ai primit codul de la cineva, verifică-l cu acea persoană."
private const val CHARS = "Codurile făcute de LaTimp nu au literele I și O, nici cifrele 0 și 1."
private const val LENGTH = "Codul are 10 caractere, de exemplu XXXXX-XXXXX."
private const val WHY = "Pentru familie ai nevoie de un cont, ca să vă găsiți unii pe alții."
private const val OFFLINE = "Nu am putut trimite sau citi termenele acum. Încercăm din nou, cel târziu când revii în aplicație."
private const val SIGNED_OUT = "Nu ești conectat la cont. Conectează-te din Mai mult, ca să trimiți termenele și să le vezi pe ale celorlalți."
private const val CHECKBOX = "Distribuie cu familia (se văd doar titlul și data)"

/** Ecranele Familiei, prin aplicația întreagă, cu tabelul `family_blobs` ținut de serverul local. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp")
internal class FamilyScreenTest : FcmHarness() {
    @get:Rule val rule = createEmptyComposeRule()
    private val core get() = (ctx as LatimpApp).core
    private var scenario: ActivityScenario<MainActivity>? = null

    private val blobs: MutableMap<String, Pair<String, String>> = ConcurrentHashMap() // contul → amprenta și pachetul
    @Volatile private var down = false
    @Volatile private var flag = "true"
    private val derived = ConcurrentHashMap<String, FamilyCrypto.Keys>()
    private fun keys(code: String) = derived.getOrPut(code) { FamilyCrypto.derive(code) }

    private fun table(r: Req): Pair<Int, String> = when (r.method) {
        "POST" -> { json(r.body).let { blobs[it.text("user_id")] = it.text("group_hash") to it.text("blob") }; 201 to "" }
        "DELETE" -> { blobs.remove("u1"); 204 to "" }
        else -> if ("?user_id=eq.u1&" in r.path) 200 to (blobs["u1"]?.let { """[{"group_hash":"${it.first}"}]""" } ?: "[]") else 200 to blobs.filter { (_, x) -> "group_hash=eq.${x.first}&" in r.path }.map { (id, x) -> """{"user_id":"$id","blob":"${x.second}"}""" }.toString()
    }
    private fun other(user: String, name: String, vararg items: Pair<String, LocalDate>, code: String = CODE) {
        val it = items.joinToString(",") { (n, d) -> """{"n":"$n","d":"$d","t":"prog","g":"per","rep":0,"a":0}""" }
        blobs[user] = keys(code).h to FamilyCrypto.encrypt(keys(code), """{"w":"$name","it":[$it],"gc":[]}""")
    }

    @Before fun family() {
        fcm = "false"
        refuse = { r ->
            when {
                "family_blobs" in r.path -> if (down) 503 to "" else table(r)
                "app_config" in r.path -> 200 to """[{"key":"app","value":{"flags":{"fcm":false,"fam":$flag}}}]"""
                r.path.startsWith("/auth/v1/otp") -> 200 to "{}"
                r.path.startsWith("/auth/v1/verify") -> 200 to """{"access_token":"acc","refresh_token":"r2","expires_in":36000,"user":{"id":"u1","email":"a@b.ro"}}"""
                else -> null
            }
        }
    }
    @After fun close() { scenario?.close() }

    // ---- aplicația ----

    private fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    private fun soon(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) { settle(); if (c()) return; if (System.nanoTime() > end) throw AssertionError("așteptat: $what; familia ${core.family?.status?.value}, contul ${core.supa.session.value != null}, cereri ${server.requests.map { it.method + " " + it.path.substringBefore('?') }}"); Thread.sleep(5) }
    }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes(false).isNotEmpty()
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    private fun open(i: Intent = Intent(ctx, MainActivity::class.java)) { scenario = ActivityScenario.launch(i); soon("ecranul") { has("tab_agenda") } }
    private fun send(i: Intent) { scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, i) }; settle() }
    private fun edit(id: String) = send(Intent(ctx, MainActivity::class.java).putExtra(Notifier.ITEM, id))
    /** Fiecare atingere e la o secundă după cealaltă: o atingere dublă nu confirmă. */
    private fun click(tag: String) { time = time.plusSeconds(1); rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
    private fun press(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }
    private fun type(tag: String, t: String) { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(t); settle() }
    private fun typed(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
    private fun more() { rule.onNodeWithTag("tab_more").performClick(); settle() }
    private fun sheet() { more(); click("fam_open") }
    private fun until(t: String) = soon("textul „$t”") { shown(t) }
    private fun island(t: String) = soon("insula: $t") { rule.onAllNodes(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty() }
    private fun items() = core.app.state.value["items"]!!.jsonArray.map { it.jsonObject }
    private fun code() = (core.app.state.value["fam"] as? JsonObject)?.text("code")
    private fun who() = (core.app.state.value["fam"] as JsonObject).text("who")
    private fun packet() = json(FamilyCrypto.decrypt(keys(code()!!), blobs["u1"]!!.second)!!)

    private val netflix = """{"id":"net1111","g":"sub","t":"sub","n":"Netflix","p":40,"c":"m","d":"2099-03-22","sh":true}"""
    private fun account(more: String = "") = imported(state(item("den1111", "2099-03-20"), item("vac2222", "2099-03-21", ""","sh":true"""), json(netflix), more = more))
    private fun inFamily() = account(""","fam":{"code":"$CODE","who":"Ana"}""")
    private fun noAccount(more: String = "") {
        val s = LtState.migrate(json("""{"at":1,"onb":true,"nt":{"push":true,"ask":"x"},"items":[${item("den1111", "2099-03-20")}]$more}"""))
        cloud = LtState.fresh(); LegacyImport(dir, StateStore(dir)).apply(mapOf("latimp.ln" to "1", "buzunar.v2" to s.toString()))
    }

    // ---- fără familie ----

    @Test fun createShowsCode() {
        account(); open(); more(); assertTrue(shown("Împarte termenele alese cu cei apropiați.")); assertFalse(has("fam_card")); click("fam_open")
        assertTrue(shown("Creezi un cod și îl dai celor apropiați.")); type("fam_who", " Ana "); click("fam_create")
        soon("codul") { has("fam_code_box") }; val c = code()!!; assertEquals(10, c.length); assertEquals("Ana", who()); rule.onNodeWithTag("fam_code_box").assertTextEquals(Family.format(c))
        until(ALONE); assertTrue(shown(CHECK)); assertFalse("codul e făcut aici", shown(CHARS)); assertTrue(shown("Cum e protejat")); assertEquals("Ana", packet().text("w"))
        // de spus omului: ce pățește familia la ieșirea din cont
        assertTrue(shown("Când ieși din cont, termenele tale dispar de la ceilalți și revin când te conectezi cu același cont. Rămân la vedere dacă, de exemplu, nu ai internet sau folosești contul și pe alt telefon ori pe site. Dacă te conectezi cu alt cont, codul se șterge de pe telefon."))
        assertTrue(shown("Aceleași termene sunt și în agenda din contul tău, salvată fără această criptare.")); assertFalse("agenda o putem citi", shown("nici noi"))
        press("Închide"); assertFalse(has("fam_code_box")); assertTrue(has("fam_card")); assertTrue(shown("Încă nu a distribuit nimeni un termen.")); assertTrue(shown("1 persoană"))
        assertFalse("codul nu apare pe card", shown(Family.format(c)) || shown(c))
        click("fam_manage"); assertTrue(shown(Family.format(c)))
    }

    // Bifele stau în agendă, codul nu: la o familie nouă, ce era bifat pleacă imediat.
    @Test fun earlierTicksAreAnnounced() {
        val text = "Ce ai bifat deja pentru familie se distribuie imediat ce creezi un cod sau intri cu unul."
        account(); open(); sheet(); assertTrue(shown(text)); click("fam_create"); soon("codul") { has("fam_code_box") }; assertFalse(shown(text))
        core.scope.launch { core.family!!.leave() }; soon("fără familie") { has("fam_create") }; assertFalse("nimic bifat", shown(text))
    }

    @Test fun joinNormalizesCode() {
        other("u8", "Mama"); account(); open(); sheet()
        for ((i, t) in listOf("abcde23456", " Abcde - 23456 ", "a b c d e 2 3 4 5 6", "Intră în familia mea din LaTimp cu codul $SHOWN.").withIndex()) {
            type("fam_who", "Ana"); type("fam_code", t); click("fam_join"); assertEquals(t, CODE, code())
            until("Mai este o persoană în familie."); assertFalse(shown(ALONE) || shown(CHECK)); rule.onNodeWithTag("fam_code_box").assertTextEquals(SHOWN)
            if (i == 0) { other("u9", "Tata"); core.family!!.kick(); until("Mai sunt 2 persoane în familie."); blobs.remove("u9") }
            core.scope.launch { core.family!!.leave() }; soon("fără familie") { has("fam_code") && "u1" !in blobs }
        }
    }

    @Test fun wrongLengthIsExplained() {
        account(); open(); sheet(); type("fam_who", "Ana")
        for (t in listOf("", "abcd-23", "ABCDE-234567", "Intră în familia mea din LaTimp")) {
            type("fam_code", t); assertFalse("mesajul vechi pleacă la scris", shown(LENGTH) && t != ""); click("fam_join"); assertTrue(t, shown(LENGTH)); assertEquals(null, code()); assertEquals("Ana", typed("fam_who"))
        }
        assertEquals(0, calls("family_blobs").size)
    }

    // A doua apăsare cu același cod: un nod nou, ca TalkBack să-l anunțe iar; pe un ecran mic, eroarea se aduce la vedere.
    @Test @Config(qualifiers = "ro-w320dp-h470dp") fun wrongLengthIsAnnouncedAgainAndVisible() {
        account(); open(); sheet(); type("fam_code", "abcd-23"); click("fam_join"); rule.mainClock.advanceTimeBy(1000); settle()
        val first = rule.onNodeWithText(LENGTH).assertIsDisplayed().fetchSemanticsNode().id
        click("fam_join"); rule.mainClock.advanceTimeBy(1000); settle(); assertNotEquals(first, rule.onNodeWithText(LENGTH).assertIsDisplayed().fetchSemanticsNode().id)
    }

    // Un cod greșit nu dă eroare: serverul nu știe care coduri există. Omul trebuie să afle că e singur.
    @Test fun aloneAfterJoinIsExplained() {
        other("u8", "Mama", code = "ABCDE23456"); down = true; account(); open(); sheet()
        type("fam_code", "ABCDE-234O6"); click("fam_join"); assertEquals("ABCDE234O6", code())
        assertFalse("nu se știe încă", shown(ALONE)); down = false; later(60_100); until(ALONE); assertTrue(shown(CHECK)); assertTrue(shown(CHARS))
        core.scope.launch { core.family!!.leave() }; soon("fără familie") { has("fam_code") }
        type("fam_code", "ABCDE-23457"); click("fam_join"); until(ALONE); assertTrue(shown(CHECK)); assertFalse(shown(CHARS))
    }

    // ---- contul ----

    private fun signIn() {
        type("acc_email", "a@b.ro"); rule.onNodeWithTag("acc_age").performScrollTo().performClick(); click("acc_send"); soon("foaia codului") { has("acc_code") }
        type("acc_code", "12345678"); click("acc_verify"); soon("conectat") { core.sync!!.signedIn && !has("acc_code") }
    }

    @Test fun noAccountOpensSignInAndReturns() {
        noAccount(); open(); sheet(); assertTrue(shown(WHY)); assertFalse(has("fam_create"))
        signIn(); soon("foaia Familiei") { has("fam_create") }
    }

    // Conectat din rândul contului, după ce renunțase la Familie: nu se deschide nimic.
    @Test fun givingUpSignInForgetsFamily() {
        noAccount(); open(); sheet(); click("acc_cancel"); assertFalse(has("fam_create")); click("acc_open"); assertFalse(shown(WHY)); signIn(); pump(200); settle(); assertFalse(has("fam_create"))
    }

    @Test fun existingCodeNeedsNoAccount() {
        noAccount(""","fam":{"code":"$CODE","who":"Ana"}"""); open(); more(); click("fam_manage")
        rule.onNodeWithTag("fam_code_box").assertTextEquals(SHOWN); assertTrue(shown(SIGNED_OUT)); assertFalse(shown(ALONE))
    }

    // Sesiunea a expirat: pachetul e încă pe server, deci foaia nu are voie să spună că ceilalți nu văd nimic.
    @Test fun expiredSessionSaysNothingAboutOthers() {
        inFamily(); SessionStore(File(dir, "session.bin")) { aesKey() }.save(null); open(); more(); assertTrue(shown(SIGNED_OUT)); click("fam_manage"); assertTrue(has("fam_code_box")); assertTrue(shown(SIGNED_OUT)); assertFalse(shown("nu îți văd"))
    }

    @Test fun expiredSessionAsksToSignIn() {
        account(); SessionStore(File(dir, "session.bin")) { aesKey() }.save(null); open(); sheet(); assertTrue(shown(WHY)); assertTrue(has("acc_email")); assertFalse(has("fam_create"))
    }

    // ---- cu familie ----

    @Test fun rotateNeedsSecondPress() {
        other("u8", "Mama"); inFamily(); open(); more(); click("fam_manage"); until("Mai este o persoană în familie.")
        val again = "Apasă din nou: codul nou trebuie scris de ceilalți și de tine, pe celelalte telefoane și pe site"
        click("fam_rotate"); assertEquals(CODE, code()); rule.onNodeWithTag("fam_rotate").assertTextEquals(again)
        click("fam_leave"); rule.onNodeWithTag("fam_rotate").assertTextEquals("Schimbă codul"); assertEquals(CODE, code())
        click("fam_rotate"); rule.onNodeWithTag("fam_leave").assertTextEquals("Ieși din familie"); rule.onNodeWithTag("fam_rotate").performClick(); settle(); assertEquals("atingere dublă", CODE, code())
        click("fam_rotate"); assertNotEquals(CODE, code()); rule.onNodeWithTag("fam_code_box").assertTextEquals(Family.format(code()!!)); assertTrue(shown("Codul s-a schimbat. Trimite-l din nou celor din familie."))
        rule.onNodeWithTag("fam_rotate").assertTextEquals("Schimbă codul"); until(ALONE); assertEquals(keys(code()!!).h, blobs["u1"]!!.first)
    }

    // O atingere peste câteva ore nu are voie să scoată telefonul din familie.
    @Test fun leavingTheAppOrTypingDisarms() {
        inFamily(); open(); more(); click("fam_manage")
        fun armed(tag: String) = assertTrue(rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].first().text.startsWith("Apasă din nou"))
        for ((tag, label) in listOf("fam_leave" to "Ieși din familie", "fam_rotate" to "Schimbă codul")) {
            click(tag); armed(tag); scenario!!.moveToState(Lifecycle.State.CREATED); settle(); scenario!!.moveToState(Lifecycle.State.RESUMED); settle(); rule.onNodeWithTag(tag).assertTextEquals(label)
            click(tag); armed(tag); type("fam_who", "Ana $tag"); rule.onNodeWithTag(tag).assertTextEquals(label)
        }
        assertEquals(CODE, code())
    }

    // „Apasă din nou…” ține două rânduri; ca pe site, sunt centrate.
    @Test fun longButtonIsCentered() {
        inFamily(); open(); more(); click("fam_manage"); click("fam_rotate")
        val l = mutableListOf<TextLayoutResult>(); rule.onNodeWithText("Apasă din nou: codul nou", substring = true, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(l)
        assertEquals(TextAlign.Center, l.single().layoutInput.style.textAlign)
    }

    // Fără rețea: foaia nu așteaptă serverul.
    @Test fun leaveNeedsSecondPress() {
        inFamily(); open(); down = true; more(); click("fam_manage"); click("fam_leave"); rule.onNodeWithTag("fam_leave").assertTextEquals("Apasă din nou ca să ieși: termenele se debifează pe toate dispozitivele tale"); assertEquals(CODE, code())
        click("fam_leave"); assertEquals(JsonNull, core.app.state.value["fam"]); assertFalse(has("fam_leave")); assertTrue(has("fam_open")); island("Ai ieșit din familie. Ce ai distribuit dispare de la ceilalți când ai internet și ești conectat."); assertTrue(items().none { "sh" in it })
    }

    @Test fun nameIsSavedOnceWhenDone() {
        inFamily(); open(); more(); click("fam_manage"); assertEquals("Ana", typed("fam_who")); type("fam_who", "Bunica "); assertEquals("cât se scrie", "Ana", who())
        press("Închide"); assertEquals("Bunica", who()); click("fam_manage"); assertEquals("Bunica", typed("fam_who")); type("fam_who", ""); press("Închide"); assertEquals("Eu", who())
    }

    @Test fun failedStateIsExplained() {
        other("u8", "Mama"); down = true; account(); open(); sheet(); type("fam_code", CODE); click("fam_join"); until(OFFLINE); rule.onNodeWithTag("fam_code_box").assertTextEquals(SHOWN); assertFalse(shown(ALONE))
        press("Închide"); assertTrue("nici cardul nu spune că nu e nimeni", shown(OFFLINE)); assertFalse(shown("Încă nu a distribuit nimeni") || shown("1 persoană"))
        down = false; later(60_100); click("fam_manage"); until("Mai este o persoană în familie."); assertFalse(shown(OFFLINE)); assertTrue("u1" in blobs)
    }

    // Codul schimbat pe alt telefon al aceluiași cont se scrie chiar aici, fără să se iasă din familie.
    @Test fun codeChangedElsewhereIsEnteredHere() {
        val new = "QWERT98765"; val text = "Codul de familie a fost schimbat pe alt telefon al tău sau pe site."
        other("u8", "Mama"); other("u9", "Tata", code = new); inFamily(); open(); more(); click("fam_manage"); until("Mai este o persoană în familie."); assertFalse(has("fam_code"))
        other("u1", "Ana", code = new); core.family!!.kick(); until(text); assertFalse(shown(ALONE) || shown("Mai este o persoană")); assertTrue(has("fam_code"))
        assertFalse("codul vechi ar chema oameni în familia părăsită", has("fam_code_box") || has("fam_copy") || visible(SHOWN))
        click("fam_leave"); type("fam_code", "QWERT"); rule.onNodeWithTag("fam_leave").assertTextEquals("Ieși din familie"); click("fam_join"); assertTrue(shown(LENGTH)); assertEquals(CODE, code())
        type("fam_code", "qwert-98765"); click("fam_join"); assertEquals(new, code()); assertEquals("Ana", who()); assertEquals("true", items().first { it.text("id") == "vac2222" }.text("sh"))
        until("Mai este o persoană în familie."); assertFalse(shown(text) || has("fam_code")); assertEquals(listOf("vac2222"), packet()["it"]!!.jsonArray.map { it.jsonObject.text("n") })
        press("Închide"); other("u1", "Ana", code = "MNPRS45678"); core.family!!.kick(); until(text) // și pe card
    }

    // Codul părăsit nu se arată nici după ce sesiunea a expirat; unul ales atunci, da.
    @Test fun givenUpCodeStaysHiddenSignedOut() {
        inFamily(); open(); more(); click("fam_manage"); until(ALONE); other("u1", "Ana", code = "QWERT98765"); core.family!!.kick(); until("Codul de familie a fost schimbat")
        val mine = refuse; refuse = { r -> if ("/auth/v1/token" in r.path) 400 to """{"error_code":"refresh_token_not_found"}""" else if ("/rest/" in r.path) 401 to "" else mine(r) }
        core.family!!.kick(); until(SIGNED_OUT); assertFalse(has("fam_code_box") || has("fam_copy") || visible(SHOWN))
        click("fam_rotate"); click("fam_rotate"); assertNotEquals(CODE, code()); rule.onNodeWithTag("fam_code_box").assertTextEquals(Family.format(code()!!)); assertTrue(has("fam_copy"))
    }

    @Test fun copyIsMarkedSensitive() {
        inFamily(); open(); more(); click("fam_manage"); click("fam_copy")
        val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("Intră în familia mea din LaTimp cu codul $SHOWN.", clip.getItemAt(0).text.toString()); assertTrue(clip.description.extras.getBoolean("android.content.extra.IS_SENSITIVE")); assertTrue(shown("Invitația a fost copiată"))
    }

    @Test fun cardShowsSixRows() {
        val today = LocalDate.now()
        other("u8", "Mama", *Array(5) { "Vizita $it" to today.plusDays(20L - it) }); other("u9", "Tata", "RCA" to today.plusDays(2), "ITP" to today.plusDays(3), "Târziu" to today.plusDays(300))
        inFamily(); open(); more(); soon("rândurile") { has("fam_row") }
        val rows = rule.onAllNodesWithTag("fam_row").fetchSemanticsNodes().map { n -> n.config[SemanticsProperties.Text].first().text }
        assertEquals(listOf("Tata · RCA", "Tata · ITP", "Mama · Vizita 4", "Mama · Vizita 3", "Mama · Vizita 2", "Mama · Vizita 1"), rows); assertTrue(shown("3 persoane")); assertFalse(shown(SHOWN))
    }

    // ---- formularul și cardul din Agendă ----

    @Test fun checkboxOnlyWithFamily() {
        account(); open(); edit("den1111"); assertTrue(has("f_note")); assertFalse(has("f_sh")); press("Renunță"); assertFalse(shown("distribuit"))
        core.family!!.start(CODE, "Ana"); settle(); edit("net1111"); assertTrue(has("f_note")); assertFalse("la abonamente", has("f_sh")); press("Renunță")
        edit("vac2222"); rule.onNodeWithTag("f_sh").assertIsOn(); press("Renunță")
        edit("den1111"); assertTrue(shown(CHECKBOX)); rule.onNodeWithTag("f_sh").assertIsOff(); click("f_sh"); press("Salvează")
        assertEquals("true", items().first { it.text("id") == "den1111" }.text("sh")); later(1_600); soon("trimis") { "u1" in blobs && packet()["it"]!!.jsonArray.map { it.jsonObject.text("n") }.toSet() == setOf("den1111", "vac2222") }
    }

    @Test fun subscriptionLosesShare() {
        inFamily(); open(); send(Intent(Intent.ACTION_SEND).setClass(ctx, MainActivity::class.java).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Factura Enel, total de plată 214,37 lei, scadentă 15.12.2099"))
        press("Modifică"); click("f_sh"); rule.onNodeWithTag("f_sh").assertIsOn(); press("Abonamente"); assertFalse(has("f_sh")); press("Facturi"); rule.onNodeWithTag("f_sh").assertIsOn(); press("Abonamente"); press("Salvează")
        val x = items().last(); assertEquals("sub", x.text("g")); assertEquals("false", x.text("sh"))
    }

    // Fără căsuță, formularul nu are voie să schimbe ce nu arată.
    @Test fun shareSurvivesAnEditWithoutTheCheckbox() {
        account(); open(); fun sh() = items().first { it.text("id") == "vac2222" }.text("sh")
        fun save(note: String) { edit("vac2222"); assertFalse(has("f_sh")); type("f_note", note); press("Salvează"); assertEquals(note, items().first { it.text("id") == "vac2222" }.text("note")); assertEquals("true", sh()) }
        save("fără familie"); core.family!!.start(CODE, "Ana"); switch(false); save("oprită din panou")
    }

    @Test fun sharedTagOnCard() {
        inFamily(); open()
        fun tag(id: String) = rule.onAllNodes(hasText("distribuit") and hasAnyAncestor(hasTestTag("meta_$id")), useUnmergedTree = true).fetchSemanticsNodes(false).size
        assertEquals(1, tag("vac2222")); assertEquals(0, tag("den1111")); assertEquals("un abonament nu pleacă niciodată", 0, tag("net1111"))
    }

    // ---- ce nu are voie să se vadă ----

    private fun lock(on: Boolean) { var done = false; core.scope.launch { if (on) core.lock.set("7391") else core.lock.clear(); done = true }; soon("PIN") { done } }
    private fun leaveAndReturn() { scenario!!.moveToState(Lifecycle.State.CREATED); settle(); scenario!!.moveToState(Lifecycle.State.RESUMED); settle(); soon("blocat") { has("lock") } }
    private fun visible(t: String) = rule.onAllNodes(SemanticsMatcher(t) { n -> listOfNotNull(n.config.getOrNull(SemanticsProperties.Text)?.joinToString(), n.config.getOrNull(SemanticsProperties.EditableText)?.text, n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()).any { t in it } }).fetchSemanticsNodes(false).isNotEmpty()

    @Test fun hiddenWhileLocked() {
        account(); open(); lock(true); sheet(); type("fam_who", "Bunica"); type("fam_code", "secretcod")
        scenario!!.recreate(); settle(); soon("după rotire") { has("fam_who") }; assertEquals("Bunica", typed("fam_who")); assertEquals("secretcod", typed("fam_code"))
        val saved = Bundle(); scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, saved) }
        assertTrue("$saved", "MORE" in saved.toString()); assertFalse("secretcod" in saved.toString() || "Bunica" in saved.toString())
        leaveAndReturn(); assertFalse(visible("Bunica") || visible("secretcod") || visible("Familie"))
        core.lock.unlock(); soon("deblocat") { has("fam_who") }; assertEquals("Bunica", typed("fam_who")); assertEquals("secretcod", typed("fam_code"))
        type("fam_code", CODE); click("fam_join"); soon("codul") { has("fam_code_box") }; type("fam_who", "Mătușa"); leaveAndReturn(); assertFalse(visible(SHOWN) || visible("Mătușa") || visible("Familie"))
        core.lock.unlock(); soon("deblocat") { has("fam_who") }; assertEquals("Mătușa", typed("fam_who")); assertTrue(visible(SHOWN))
    }

    // Codul stă doar pe telefon: „Am uitat PIN-ul” trebuie să spună că se pierde.
    @Test fun wipeSaysCodeIsLost() {
        val lost = "Codul de familie nu e salvat în cont, deci se pierde și el. Îl poți cere din nou cuiva din familie."
        account(); open(); lock(true); leaveAndReturn(); click("lock_forgot"); assertTrue(shown("Ce e deja salvat în cont rămâne acolo.")); assertFalse(shown(lost)); click("lock_back")
        core.family!!.start(CODE, "Ana"); click("lock_forgot"); assertTrue(shown(lost)); assertFalse(visible(SHOWN))
    }

    // Textul partajat și notificarea atinsă așteaptă foaia, ca la orice formular.
    @Test fun sheetIsNotReplaced() {
        account(); open(); sheet(); type("fam_who", "Ana"); edit("den1111"); assertFalse(has("f_note")); assertEquals("Ana", typed("fam_who")); press("Închide"); assertTrue(has("f_note"))
    }

    @Test fun flagOffHidesFamily() {
        flag = "false"; File(dir, "config.json").writeText("""{"app":{"flags":{"fam":false}}}"""); inFamily(); open()
        assertFalse(shown("distribuit")); edit("den1111"); assertTrue(has("f_note")); assertFalse(has("f_sh")); press("Renunță"); more(); assertTrue(has("money_block")); assertFalse(has("fam_open") || has("fam_card") || shown("Familie"))
    }

    /** Funcția pornită sau oprită din panou, cu aplicația deschisă. */
    private fun switch(on: Boolean) { soon("setările citite") { calls("app_config").isNotEmpty() }; pump(200); (core.config.fam as MutableStateFlow<Boolean>).value = on; settle() }

    // Oprită din panou cu foaia deschisă sau în timpul conectării cerute de ea: la repornire nu apare singură.
    @Test fun switchedOffSheetStaysClosed() {
        account(); open(); sheet(); assertTrue(has("fam_create")); switch(false); assertFalse(has("fam_create")); switch(true); assertFalse(has("fam_create")); assertTrue(has("fam_open"))
    }
    @Test fun switchedOffDuringSignInStaysClosed() {
        noAccount(); open(); sheet(); assertTrue(shown(WHY)); switch(false); signIn(); pump(200); settle(); switch(true); assertFalse(has("fam_create")); assertTrue(has("fam_open"))
    }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTroubles() {
        inFamily(); open(); more(); click("fam_manage"); until("No one else is in the family right now."); assertTrue(shown("If someone gave you the code, check it with them."))
        assertTrue(shown("When you sign out, your dates disappear for the others and come back when you sign in with the same account. They stay visible if, for example, you're offline or also use the account on another phone or on the site. If you sign in with another account, the code is removed from this phone."))
        down = true; core.family!!.kick(); until("Couldn't send or load the dates right now. We'll try again, at the latest when you come back to the app.")
        lock(true); leaveAndReturn(); click("lock_forgot"); assertTrue(shown("The family code isn't saved in your account, so it is lost too. You can ask someone in the family for it again."))
    }
    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishSignedOut() {
        noAccount(""","fam":{"code":"$CODE","who":"Ana"}"""); open(); more(); assertTrue(shown("You're not signed in. Sign in from More to send your dates and see the others' dates."))
    }

    @Test @Config(qualifiers = "en-w360dp-h2400dp") fun englishTexts() {
        val today = LocalDate.now(); other("u8", "Mama", "RCA" to today.plusDays(2)); account(); open(); assertFalse(shown("shared")); sheet()
        assertTrue(shown("What you already ticked for the family is shared as soon as you create a code or join with one."))
        for (t in listOf("Family", "You create a code and give it to people close to you.", "What do others call you?", "Create the family code", "Already have a code?", "Join a family")) assertTrue(t, shown(t))
        click("fam_join"); assertTrue(shown("The code has 10 characters, for example XXXXX-XXXXX.")); type("fam_code", CODE); click("fam_join"); until("There is one more person in the family.")
        for (t in listOf("Your family code. Give it only to people you trust.", "Copy invitation", "How it's protected", "Change code", "Leave the family", "What you share is encrypted on the phone with the family code, and the code never reaches the server. The same dates are also in the agenda in your account, saved without this encryption.")) assertTrue(t, shown(t))
        click("fam_rotate"); assertTrue(shown("Tap again: the new code must be entered by the others and by you, on your other phones and on the site")); click("fam_leave"); assertTrue(shown("Tap again to leave: your dates get unticked on all your devices"))
        other("u1", "Ana", code = "QWERT98765"); core.family!!.kick(); until("The family code was changed on another phone of yours or on the site. Enter the new code on this phone too, to see your family again.")
        other("u1", "Ana"); core.family!!.kick(); until("There is one more person in the family.")
        press("Close"); assertTrue(shown("2 people")); assertTrue(shown("Manage")); rule.onNodeWithTag("tab_agenda").performClick(); settle(); assertTrue(shown("shared")); edit("vac2222"); assertTrue(shown("Share with family (only the title and date are visible)"))
    }
}
