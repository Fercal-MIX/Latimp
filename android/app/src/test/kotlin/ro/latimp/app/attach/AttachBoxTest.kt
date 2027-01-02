package ro.latimp.app.attach

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ro.latimp.app.LatimpApp
import ro.latimp.app.MainActivity
import ro.latimp.app.agenda.item
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.remind.Notifier

/** Documentele din formular, eticheta de pe card și „Anulează”, prin aplicația întreagă. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h3000dp")
internal class AttachBoxTest : AttachHarness() {
    @get:Rule val rule = createEmptyComposeRule()
    private val core get() = (ctx as LatimpApp).core
    private var scenario: ActivityScenario<MainActivity>? = null
    @After fun close() { scenario?.close() }

    private fun settle() { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    private fun soon(what: String, c: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) { settle(); if (c()) return; if (System.nanoTime() > end) throw AssertionError("așteptat: $what; cereri ${server.requests.map { it.method + " " + it.path.substringBefore('?') }}"); Thread.sleep(5) }
    }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes(false).isNotEmpty()
    private fun shown(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    private fun visible(t: String) = rule.onAllNodes(SemanticsMatcher(t) { n -> listOfNotNull(n.config.getOrNull(SemanticsProperties.Text)?.joinToString(), n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()).any { t in it } }).fetchSemanticsNodes(false).isNotEmpty()
    private fun open() { scenario = ActivityScenario.launch(Intent(ctx, MainActivity::class.java)); soon("ecranul") { has("tab_agenda") } }
    private fun edit(id: String = "aaa1111") { scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, Intent(ctx, MainActivity::class.java).putExtra(Notifier.ITEM, id)) }; soon("formularul") { has("f_note") } }
    private fun click(tag: String) { time = time.plusSeconds(1); rule.onNodeWithTag(tag).performScrollTo().performClick(); settle() }
    private fun press(t: String) { rule.onNodeWithText(t).performScrollTo().performClick(); settle() }
    private fun type(tag: String, t: String) { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(t); settle() }
    private fun typed(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
    private fun island(t: String) = soon("insula: $t") { rule.onAllNodes(hasText(t) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty() }
    private fun saved() = core.app.state.value.item("aaa1111")
    private fun line() = rule.onNodeWithTag("att_line")

    private fun account(vararg ids: String) { ids.forEach { bucket["u1/$it"] = pdf() }; imported(state(item("aaa1111", "2099-03-20", if (ids.isEmpty()) "" else att(*ids)), item("bbb2222", "2099-03-21"))) }
    private fun noAccount(vararg ids: String) { LegacyImport(dir, StateStore(dir)).apply(mapOf("buzunar.v2" to JsonObject(state(item("aaa1111", "2099-03-20", if (ids.isEmpty()) "" else att(*ids))) + ("acct" to JsonNull)).toString())) }
    /** Ce întoarce aplicația de fișiere a sistemului. */
    private fun pick(uri: Uri) {
        click("att_add")
        scenario!!.onActivity { a ->
            val asked = shadowOf(a).nextStartedActivityForResult.intent; assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.action)
            assertEquals(listOf(PDF, "image/*"), asked.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.toList())
            shadowOf(a).receiveResult(asked, Activity.RESULT_OK, Intent().setData(uri))
        }
        settle()
    }
    private fun browser(): List<String> = generateSequence { shadowOf(ctx).nextStartedActivity }.filter { it.action == Intent.ACTION_VIEW }.map { it.dataString!! }.toList()

    @Test fun draftKeptWhileAttaching() {
        account(); open(); edit(); assertTrue(shown("PDF sau poză, cel mult 3, sub 5 MB.")); type("f_note", "notat")
        pick(file(SECRET, PDF, pdf())); soon("atașat") { has("att_0") }; line().assertTextEquals("Document atașat"); rule.onNodeWithTag("att_0").assertTextEquals(SECRET).assertHeightIsAtLeast(48.dp)
        assertEquals("notat", typed("f_note")); assertFalse("notat" in saved().toString()); assertEquals(1, saved()!!.docs().size)
        press("Salvează"); assertEquals("notat", saved()!!.text("note")); assertEquals(1, saved()!!.docs().size)
        edit(); assertFalse("mesajul vechi", has("att_line")); type("f_note", "altceva"); click("att_del_0"); assertFalse(has("att_0")); assertEquals("altceva", typed("f_note")); press("Renunță"); assertEquals("notat", saved()!!.text("note")); assertEquals(0, saved()!!.docs().size)
    }

    // Cu formularul închis sau ecranul refăcut, încărcarea se termină, iar mesajul vine în insulă.
    @Test fun uploadOutlivesTheForm() {
        account(); open(); edit(); val gate = CountDownLatch(1); storage = { r -> if (isUpload(r)) keep(r).also { gate.await(20, TimeUnit.SECONDS) } else null }
        pick(file(SECRET, PDF, pdf())); line().assertTextEquals("Se încarcă…"); press("Renunță"); scenario!!.recreate(); settle(); assertEquals(0, saved()!!.docs().size)
        gate.countDown(); soon("atașat") { saved()!!.docs().size == 1 }; island("Document atașat")
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun refusalIsSaidInTheForm() {
        account(); open(); edit(); pick(file(SECRET, "text/plain", "ceva".toByteArray())); soon("mesajul") { shown("Alege un PDF sau o imagine.") }; assertTrue(has("att_add")); press("Renunță"); pump(100); assertFalse(shown("Alege un PDF sau o imagine."))
    }

    /** Android a refăcut ecranul cât era deschisă aplicația de fișiere: alegerea ajunge la ecranul nou, unde nu mai e niciun formular deschis. */
    private fun pickWhileRecreated() {
        account(); open(); edit(); click("att_add"); var code = 0; scenario!!.onActivity { code = shadowOf(it).nextStartedActivityForResult.requestCode }
        scenario!!.recreate(); settle(); assertFalse(has("f_note"))
        scenario!!.onActivity { assertTrue(it.activityResultRegistry.dispatchResult(code, Activity.RESULT_OK, Intent().setData(file(SECRET, PDF, pdf())))) }; settle()
    }
    // Alegerea așteaptă formularul termenului ei, fiindcă `EditSheet` stă sub `key(draft)`: fără el, documentul ar ajunge la primul formular deschis.
    @Test fun latePickNeverLandsOnAnotherItem() {
        pickWhileRecreated(); edit("bbb2222"); pump(300); settle(); assertEquals(0, core.app.state.value.item("bbb2222")!!.docs().size); assertEquals(0, saved()!!.docs().size); assertTrue(bucket.isEmpty())
        press("Renunță"); edit(); soon("atașat la al lui") { saved()!!.docs().size == 1 }; assertEquals(0, core.app.state.value.item("bbb2222")!!.docs().size); assertEquals(1, bucket.size)
    }
    @Test fun latePickForTheSameItemAttachesOnce() {
        pickWhileRecreated(); edit(); soon("atașat") { saved()!!.docs().size == 1 }; press("Renunță"); scenario!!.recreate(); settle(); edit(); pump(300); settle(); assertEquals(1, saved()!!.docs().size); assertEquals(1, bucket.size)
    }

    @Test fun newItemSaysLater() {
        account(); open(); rule.onNodeWithContentDescription("Adaugă un termen").performClick(); settle(); rule.onNodeWithTag("add_zi").performClick(); settle()
        assertTrue(shown("Poți atașa polița sau contractul după ce salvezi termenul.")); assertFalse(has("att_add"))
    }

    // ---- deschiderea ----

    @Test fun opensSignedLinkInBrowser() {
        account(A1); open(); edit(); browser(); click("att_0"); var got = emptyList<String>(); soon("browserul") { got = got + browser(); got.isNotEmpty() }
        assertEquals(listOf("${server.url}/storage/v1/object/sign/attachments/u1/$A1?token=t"), got); assertEquals("""{"expiresIn":120}""", calls("/sign/").single().body)
    }
    @Test fun offlineOpenSaysSo() {
        account(A1); open(); edit(); storage = { 0 to "" }; browser(); click("att_0"); soon("mesajul") { shown("Documentul se deschide doar cu internet.") }; assertEquals(emptyList<String>(), browser())
    }
    // Review Focus 3: alt cont pe același telefon vede câte documente sunt, dar cere doar din dosarul lui.
    @Test fun otherAccountCannotOpen() {
        account(A1); signIn("u2"); who = "u2"; open(); rule.onNode(hasContentDescription("Documente atașate: 1") and hasAnyAncestor(hasTestTag("card_aaa1111")), useUnmergedTree = true).assertExists()
        edit(); browser(); click("att_0"); soon("mesajul") { shown("Nu am putut deschide documentul.") }; assertEquals(emptyList<String>(), browser())
        assertEquals(listOf("/storage/v1/object/sign/attachments/u2/$A1"), calls("/sign/").map { it.path })
    }

    // Telefonul fără browser.
    @Test fun saysWhenNothingCanOpenIt() {
        account(A1); open(); edit(); shadowOf(ctx).checkActivities(true); click("att_0"); soon("mesajul") { shown("Nu ai nicio aplicație care să deschidă documentul.") }
    }
    // Un termen readus de o schimbare mai veche de pe alt telefon, după ce fișierul lui s-a șters: se spune și se poate scoate.
    @Test fun missingFileSaysSoAndCanBeRemoved() {
        account(A1); bucket.clear(); open(); edit(); browser(); click("att_0"); soon("mesajul") { shown("Nu am putut deschide documentul.") }; assertEquals(emptyList<String>(), browser())
        click("att_del_0"); assertEquals(0, saved()!!.docs().size); later(10_100); soon("fără notiță") { owed().isEmpty() }
    }

    // ---- contul ----

    private fun signIn() {
        type("acc_email", "a@b.ro"); rule.onNodeWithTag("acc_age").performScrollTo().performClick(); click("acc_send"); soon("foaia codului") { has("acc_code") }
        type("acc_code", "12345678"); click("acc_verify")
    }
    // Ce era doar în agenda din cont dispare odată cu ea; ce e și pe telefon rămâne.
    @Test fun keepingThePhoneAgendaDropsCloudFiles() {
        bucket["u1/$A1"] = pdf(); bucket["u1/$A2"] = pdf(); cloud = state(item("aaa1111", "2099-03-20", att(A1)), item("ccc3333", "2099-03-22", att(A2)))
        noAccount(A1); open(); edit(); click("att_sign_in"); signIn(); soon("alegerea") { has("acc_use_phone") }; assertEquals(0, erased().size); click("acc_use_phone")
        soon("șters") { bucket.keys == setOf("u1/$A1") && owed().isEmpty() }; assertEquals("""{"prefixes":["u1/$A2"]}""", erased().single().body); assertFalse(A2 in cloud.toString()); assertTrue(A1 in cloud.toString())
        val order = server.requests.map { it.method }; assertTrue("întâi agenda", order.indexOf("PATCH") in 0 until order.indexOf("DELETE"))
    }
    // Un fișier ajuns pe server după golirea dosarului ar rămâne acolo fără stăpân. Confirmarea cere 600 ms adevărate între atingeri.
    @Test fun accountDeletionWaitsForTheUpload() {
        account(); open(); edit(); val gate = CountDownLatch(1); storage = { r -> if (isUpload(r)) { gate.await(20, TimeUnit.SECONDS); keep(r) } else null }
        pick(file(SECRET, PDF, pdf())); soon("pe drum") { server.requests.any(::isUpload) }; press("Renunță"); rule.onNodeWithTag("tab_more").performClick(); settle()
        click("acc_open"); click("acc_del"); pump(700); click("acc_del"); pump(300); settle(); assertEquals(0, calls("delete-account").size)
        gate.countDown(); soon("șters") { calls("delete-account").size == 1 && core.app.state.value["acct"] == JsonNull }; assertTrue(bucket.isEmpty()); assertEquals(0, saved()!!.docs().size)
    }

    @Test fun signedOutOffersSignIn() {
        noAccount(); open(); edit(); assertTrue(shown("Documentele se păstrează în contul tău, ca să le ai pe orice telefon.")); assertFalse(has("att_add")); type("f_note", "notat")
        click("att_sign_in"); assertTrue(shown("Conectează-te ca să atașezi documente. Le găsești apoi pe orice telefon."))
        signIn(); soon("conectat") { core.sync!!.signedIn && !has("acc_code") }
        soon("înapoi în formular") { has("att_add") }; assertEquals("notat", typed("f_note")); rule.mainClock.advanceTimeBy(1000); settle(); assertFalse("întrebarea despre notificări așteaptă formularul", has("prm_later"))
    }
    // Agenda din cont o înlocuiește pe cea de pe telefon, cu tot cu termenul din formularul deschis: „Salvează” nu are ce salva și o spune.
    @Test fun saveSaysTheItemIsGone() {
        cloud = state(item("ccc3333", "2099-03-22")); noAccount(); open(); edit(); type("f_note", "notat")
        click("att_sign_in"); signIn(); soon("alegerea") { has("acc_use_cloud") }; click("acc_use_cloud"); soon("agenda din cont") { saved() == null && !has("acc_use_cloud") }
        assertEquals("notat", typed("f_note")); val before = core.app.state.value["items"]; press("Salvează")
        assertTrue(shown("Termenul nu mai e în agendă, deci nu se poate salva.")); assertEquals("notat", typed("f_note")); assertEquals(before, core.app.state.value["items"]); press("Renunță"); assertFalse(has("f_note"))
    }
    // Contul șters și-a luat fișierele: termenele nu le mai promit, iar telefonul nu mai are ce șterge de pe server.
    @Test fun deletedAccountLeavesNoPromises() {
        account(A1); open(); rule.onNodeWithTag("tab_more").performClick(); settle(); click("acc_open"); click("acc_del"); pump(700); click("acc_del"); soon("șters") { core.app.state.value["acct"] == JsonNull }
        assertFalse("att" in saved()!!); assertEquals("2099-03-20", saved()!!.text("d")); assertEquals(emptySet<String>(), owed())
    }
    // Fără răspuns la cererea de ștergere contul poate exista încă: termenele își păstrează documentele și după deconectare.
    @Test fun unsureDeletionKeepsDocuments() {
        account(A1); val normal = refuse; refuse = { r -> if ("delete-account" in r.path) 0 to "" else normal(r) }
        open(); rule.onNodeWithTag("tab_more").performClick(); settle(); click("acc_open"); click("acc_del"); pump(700); click("acc_del"); soon("mesajul") { shown("Nu am primit confirmarea ștergerii") }
        click("acc_out"); pump(700); click("acc_out"); soon("deconectat") { core.app.state.value["acct"] == JsonNull }; assertEquals(listOf(A1), saved()!!.docs().map { it.id })
    }
    @Test fun signedOutWithDocumentsSaysWhere() {
        noAccount(A1); open(); edit(); assertTrue(shown("Documentele atașate le vezi după ce te conectezi la cont.")); assertFalse(shown(SECRET))
        click("att_sign_in"); click("acc_cancel"); assertTrue(has("f_note"))
    }

    // ---- cardul și „Anulează” ----

    @Test fun tagOnCard() {
        account(A1, A2); open()
        fun tag(card: String, t: String) = rule.onNode(hasContentDescription(t) and hasAnyAncestor(hasTestTag("card_$card")), useUnmergedTree = true)
        tag("aaa1111", "Documente atașate: 2").assertExists(); rule.onNode(hasContentDescription("Documente atașate", substring = true) and hasAnyAncestor(hasTestTag("card_bbb2222")), useUnmergedTree = true).assertDoesNotExist()
        edit(); pick(file("c.pdf", PDF, pdf())); soon("al treilea") { has("att_2") }; assertFalse("lista e plină", has("att_add"))
        time = time.plusSeconds(1); val tap = rule.onNodeWithTag("att_del_0").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!; rule.runOnUiThread { tap(); tap() }; settle(); assertEquals("o atingere dublă scoate unul", 2, saved()!!.docs().size); assertTrue(has("att_add"))
    }

    private fun deleteItem() { press("Șterge"); press("Apasă din nou ca să ștergi"); rule.mainClock.advanceTimeBy(300); settle(); assertEquals(null, saved()); assertEquals(setOf(A1), owed()) }
    @Test fun deletedItemDeletesFilesAfterUndo() {
        account(A1); open(); edit(); deleteItem(); assertTrue(shown("Anulează")); later(4_000); pump(100); assertEquals(1, bucket.size)
        rule.mainClock.advanceTimeBy(6000); later(6_100); soon("șters") { bucket.isEmpty() && owed().isEmpty() }
    }
    // După ieșirea din cont „Anulează” ar aduce înapoi un termen cu documente șterse deja.
    private fun undoGoesWith(button: String) {
        account(A1); open(); edit(); deleteItem(); rule.onNodeWithTag("tab_more").performClick(); settle(); click("acc_open"); click(button); pump(700); assertTrue("încă pe ecran", shown("Anulează"))
        click(button); soon("ieșit") { core.app.state.value["acct"] == JsonNull }; settle(); assertFalse(shown("Anulează")); assertEquals(null, saved())
    }
    @Test fun signOutClosesUndo() = undoGoesWith("acc_out")
    @Test fun accountDeletionClosesUndo() = undoGoesWith("acc_del")
    @Test fun undoKeepsFiles() {
        account(A1); open(); edit(); deleteItem(); rule.onNodeWithText("Anulează").performClick(); rule.mainClock.advanceTimeBy(500); settle(); assertEquals(listOf(A1), saved()!!.docs().map { it.id })
        later(10_100); soon("fără notiță") { owed().isEmpty() }; assertEquals(1, bucket.size); assertEquals(0, erased().size)
    }

    // ---- ce nu are voie să se vadă ----

    private fun leaveAndReturn() { scenario!!.moveToState(Lifecycle.State.CREATED); settle(); scenario!!.moveToState(Lifecycle.State.RESUMED); settle(); soon("blocat") { has("lock") } }
    @Test fun hiddenWhileLocked() {
        account(A1); open(); var done = false; core.scope.launch { core.lock.set("7391"); done = true }; soon("PIN") { done }; edit(); assertTrue(visible(SECRET))
        val gate = CountDownLatch(1); storage = { r -> keep(r).also { gate.await(20, TimeUnit.SECONDS) } }; browser(); click("att_0"); soon("cerut") { calls("/sign/").isNotEmpty() }
        leaveAndReturn(); assertFalse(visible(SECRET) || visible("Documente atașate")); gate.countDown(); pump(300); settle(); assertEquals("nu se deschide peste ecranul blocat", emptyList<String>(), browser())
        core.lock.unlock(); soon("deblocat") { visible(SECRET) }
        val out = Bundle(); scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, out) }; assertFalse(SECRET in out.toString() || A1 in out.toString())
    }

    @Test @Config(qualifiers = "en-w360dp-h3000dp") @GraphicsMode(GraphicsMode.Mode.NATIVE) fun englishTexts() {
        account(A1); open(); rule.onNode(hasContentDescription("Attached documents: 1") and hasAnyAncestor(hasTestTag("card_aaa1111")), useUnmergedTree = true).assertExists(); edit()
        for (t in listOf("Attached documents", "Remove", "Choose a file", "PDF or photo, at most 3, under 5 MB. Cover ID numbers and other data you don't want to keep.")) assertTrue(t, shown(t))
        storage = { 0 to "" }; click("att_0"); soon("mesajul") { shown("The document opens only with the internet.") }; storage = { null }; shadowOf(ctx).checkActivities(true); click("att_0"); soon("fără aplicație") { shown("You have no app that can open the document.") }; shadowOf(ctx).checkActivities(false)
        pick(file("a.txt", "text/plain", "ceva".toByteArray())); soon("refuzul") { shown("Choose a PDF or an image.") }; pick(file("a.pdf", PDF, pdf(5_000_001))); soon("mărimea") { shown("The file is over 5 MB.") }
    }
}
