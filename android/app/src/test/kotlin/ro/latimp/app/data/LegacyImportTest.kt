package ro.latimp.app.data

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.cloud.Session
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.aesKey
import ro.latimp.core.LtState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LegacyImportTest {
    @get:Rule val folder = TemporaryFolder()
    private val tmp get() = folder.root

    @Test fun emptyLegacyMarksDone() {
        val li = LegacyImport(tmp, StateStore(tmp)); li.apply(emptyMap())
        assertFalse(li.needed()); assertFalse(StateStore(tmp).exists())
    }

    @Test fun legacyStateIsAdoptedOnce() {
        val li = LegacyImport(tmp, StateStore(tmp))
        li.apply(mapOf("buzunar.v2" to """{"items":[{"id":"n","n":"Netflix"}]}""", "sb-x-auth-token" to "t"))
        assertEquals("Netflix", StateStore(tmp).load()["items"]!!.jsonArray[0].jsonObject["n"]!!.jsonPrimitive.content)
        assertEquals("t", Json.parseToJsonElement(File(tmp, "legacy-localstorage.json").readText()).jsonObject["sb-x-auth-token"]!!.jsonPrimitive.content)
    }

    @Test fun importIsIdempotent() {
        val st = StateStore(tmp); st.save(LtState.parse("""{"items":[{"id":"nou"}]}"""))
        val li = LegacyImport(tmp, st)
        li.apply(mapOf("buzunar.v2" to """{"items":[{"id":"vechi"}]}"""))
        assertFalse(li.needed())
        assertEquals("nou", st.load()["items"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
    }

    @Test fun failedReadDoesNotMarkDone() {
        val li = LegacyImport(tmp, StateStore(tmp)); li.apply(null)
        assertTrue(li.needed()); assertFalse(File(tmp, "legacy-localstorage.json").exists())
    }

    // Valoare veche ilizibilă: nu se creează stare goală (ar masca datele), dar se păstrează copia și marcajul.
    @Test fun unparsableLegacyStateCreatesNoStateFile() {
        for (bad in listOf("{rupt", "[1]")) {
            val dir = folder.newFolder(); val st = StateStore(dir); val li = LegacyImport(dir, st)
            li.apply(mapOf("buzunar.v2" to bad, "latimp.proba" to "1"))
            assertFalse(st.exists()); assertFalse(li.needed())
            assertEquals("1", Json.parseToJsonElement(File(dir, "legacy-localstorage.json").readText()).jsonObject["latimp.proba"]!!.jsonPrimitive.content)
        }
    }

    // Instalare nouă: nu există director WebView, deci nu e nimic de preluat și nu se pornește niciun WebView (altfel un WebView lipsă sau lent ar lăsa aplicația doar-citire la nesfârșit).
    @Test fun freshInstallSkipsWebViewAndMarksDone() {
        var read = false
        val li = LegacyImport(tmp, StateStore(tmp))
        runBlocking { li.run(File(tmp, "app_webview")) { read = true; null } }
        assertFalse(read); assertFalse(li.needed())
    }

    @Test fun existingWebViewDirIsRead() {
        val web = folder.newFolder("app_webview"); var read = false
        val li = LegacyImport(tmp, StateStore(tmp))
        runBlocking { li.run(web) { read = true; mapOf("buzunar.v2" to """{"items":[{"id":"n","n":"Netflix"}]}""") } }
        assertTrue(read); assertFalse(li.needed())
        assertEquals("Netflix", StateStore(tmp).load()["items"]!!.jsonArray[0].jsonObject["n"]!!.jsonPrimitive.content)
    }

    @Test fun failedReadWithWebViewDirStaysPending() {
        val web = folder.newFolder("app_webview")
        val li = LegacyImport(tmp, StateStore(tmp))
        runBlocking { li.run(web) { null } }
        assertTrue(li.needed())
    }

    private val auth = """{"access_token":"acc","refresh_token":"ref","expires_at":1234,"user":{"id":"u1","email":"a@b.ro"}}"""
    private fun dumpText() = File(tmp, "legacy-localstorage.json").readText()

    // Și la cine a preluat deja datele cu o versiune mai veche (marcajul există, sesiunea e încă în copie).
    @Test fun legacySessionMovesAndLeavesNoCopy() {
        LegacyImport(tmp, StateStore(tmp)).apply(mapOf("latimp.auth" to auth, "latimp.proba" to "1"))
        val k = aesKey(); val sessions = SessionStore(File(tmp, "session.bin")) { k }
        runBlocking { LegacyImport(tmp, StateStore(tmp), sessions).run(File(tmp, "app_webview")) { null } }
        assertEquals(Session("acc", "ref", 1234, "u1", "a@b.ro"), sessions.load())
        assertFalse(dumpText().contains("latimp.auth")); assertFalse(dumpText().contains("ref\""))
        assertEquals("1", Json.parseToJsonElement(dumpText()).jsonObject["latimp.proba"]!!.jsonPrimitive.content)
    }

    @Test fun failedSessionSaveKeepsLegacyCopy() {
        LegacyImport(tmp, StateStore(tmp)).apply(mapOf("latimp.auth" to auth))
        val sessions = SessionStore(File(tmp, "session.bin")) { error("keystore") }
        runBlocking { LegacyImport(tmp, StateStore(tmp), sessions).run(File(tmp, "app_webview")) { null } }
        assertTrue(dumpText().contains("latimp.auth"))
    }

    // Copia rămasă (scriere întreruptă) nu suprascrie o sesiune mai nouă.
    @Test fun leftoverCopyDoesNotReplaceNewerSession() {
        LegacyImport(tmp, StateStore(tmp)).apply(mapOf("latimp.auth" to auth))
        val k = aesKey(); val sessions = SessionStore(File(tmp, "session.bin")) { k }
        val newer = Session("acc2", "ref2", 9999, "u1", "a@b.ro"); sessions.save(newer)
        runBlocking { LegacyImport(tmp, StateStore(tmp), sessions).run(File(tmp, "app_webview")) { null } }
        assertEquals(newer, sessions.load()); assertFalse(dumpText().contains("latimp.auth"))
    }

    // Keystore ocupat la citire, apoi bun: sesiunea de pe disc, mai nouă, nu e înlocuită de copie.
    @Test fun passingLoadFailureDoesNotLetCopyReplaceSession() {
        LegacyImport(tmp, StateStore(tmp)).apply(mapOf("latimp.auth" to auth))
        val k = aesKey(); val file = File(tmp, "session.bin"); val newer = Session("acc2", "ref2", 9999, "u2", "b@b.ro")
        SessionStore(file) { k }.save(newer)
        var busy = true
        val sessions = SessionStore(file) { if (busy) { busy = false; error("keystore") } else k }
        runBlocking { LegacyImport(tmp, StateStore(tmp), sessions).run(File(tmp, "app_webview")) { null } }
        assertEquals(newer, sessions.load())
    }

    @Test fun unverifiedSessionSaveKeepsLegacyCopy() {
        LegacyImport(tmp, StateStore(tmp)).apply(mapOf("latimp.auth" to auth))
        File(tmp, "session.bin/x").mkdirs()
        val k = aesKey(); val sessions = SessionStore(File(tmp, "session.bin")) { k }
        runBlocking { LegacyImport(tmp, StateStore(tmp), sessions).run(File(tmp, "app_webview")) { null } }
        assertTrue(dumpText().contains("latimp.auth"))
    }

    @Test fun leftoverCopyDoesNotSignBackInAfterSignOut() {
        LegacyImport(tmp, StateStore(tmp)).apply(mapOf("latimp.auth" to auth))
        val k = aesKey(); val sessions = SessionStore(File(tmp, "session.bin")) { k }
        sessions.save(Session("acc2", "ref2", 9999, "u1", "a@b.ro")); sessions.save(null)
        runBlocking { LegacyImport(tmp, StateStore(tmp), sessions).run(File(tmp, "app_webview")) { null } }
        assertNull(sessions.load()); assertFalse(dumpText().contains("latimp.auth"))
    }
}
