package ro.latimp.app.cloud

import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore

class ConfigCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private var time = 1_000_000_000_000L
    private val key = aesKey()
    private val supa by lazy { Supa(server.url, "pub-key", SessionStore(File(folder.root, "session.bin")) { key }) { time } }
    private fun cache() = ConfigCache(folder.root, supa) { time }
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject
    private fun legacy() = LegacyImport(folder.root, StateStore(folder.root)).apply(mapOf("latimp.fx" to """{"EUR":4.9}""", "latimp.cnt" to """{"rules":{"near":1}}"""))
    private val rows = """[{"key":"app","value":{"prices":{}}},{"key":"content","value":{"rules":{"near":2}}},{"key":"fx","value":{"EUR":5.1,"at":"2026-12-22"}}]"""

    @After fun stop() = server.close()

    @Test fun startsFromImportedCopy() {
        assertNull(cache().fx.value); assertNull(cache().rules.value)
        legacy()
        assertEquals(obj("""{"EUR":4.9}"""), cache().fx.value); assertEquals(obj("""{"near":1}"""), cache().rules.value)
    }

    @Test fun refreshReplacesCopyAndSurvivesRestart() {
        legacy(); server.reply = { 200 to rows }
        val c = cache(); runBlocking { c.refresh() }
        assertEquals("/rest/v1/app_config?key=in.(app,content,fx)&select=key,value", server.requests.single().path)
        for (x in listOf(c, cache())) { assertEquals(obj("""{"EUR":5.1,"at":"2026-12-22"}"""), x.fx.value); assertEquals(obj("""{"near":2}"""), x.rules.value) }
    }

    @Test fun contentExposedFromCache() {
        assertNull(cache().content.value); legacy(); assertEquals(obj("""{"rules":{"near":1}}"""), cache().content.value)
        server.reply = { 200 to """[{"key":"content","value":{"fallback_ideas":["Acasă | Puzzle"],"challenge":{"month":"2027-01"}}}]""" }
        val c = cache(); runBlocking { c.refresh() }
        for (x in listOf(c, cache())) assertEquals(obj("""{"fallback_ideas":["Acasă | Puzzle"],"challenge":{"month":"2027-01"}}"""), x.content.value)
    }

    // `mailAv` (q7y): doar `true` adevărat pornește memento-urile pe e-mail.
    @Test fun mailRemindersFollowTheSwitch() {
        assertFalse(cache().mailRem.value)
        for ((on, want) in listOf("true" to true, "false" to false, "\"true\"" to false, "1" to false)) {
            server.reply = { 200 to """[{"key":"app","value":{"mail_rem":{"on":$on}}}]""" }
            val c = cache(); runBlocking { c.refresh() }
            for (x in listOf(c, cache())) assertEquals(on, want, x.mailRem.value)
        }
    }

    // `CFG.flags.fcm===true`; fără nicio copie nu se știe (`null`), ceea ce nu înseamnă oprit.
    @Test fun serverRemindersFollowTheFlag() {
        assertNull(cache().fcm.value)
        for ((on, want) in listOf("true" to true, "false" to false, "\"true\"" to false)) {
            server.reply = { 200 to """[{"key":"app","value":{"flags":{"fcm":$on}}}]""" }
            val c = cache(); runBlocking { c.refresh() }
            for (x in listOf(c, cache())) assertEquals(on, want, x.fcm.value)
        }
        server.reply = { 200 to """[{"key":"app","value":{}}]""" }; assertEquals(false, cache().also { runBlocking { it.refresh() } }.fcm.value)
    }

    // `CFG.flags.fam!==false`: pornită și fără copie.
    @Test fun familyFollowsTheFlag() {
        assertTrue(cache().fam.value)
        for ((on, want) in listOf("false" to false, "true" to true, "\"false\"" to true)) {
            server.reply = { 200 to """[{"key":"app","value":{"flags":{"fam":$on}}}]""" }
            val c = cache(); runBlocking { c.refresh() }
            for (x in listOf(c, cache())) assertEquals(on, want, x.fam.value)
        }
    }

    // `lim` (q7x): un număr până la 20, altfel 3.
    @Test fun attachmentLimitFollowsThePanel() {
        assertEquals(3, cache().attachMax.value)
        for ((v, want) in listOf("5" to 5, "\"2\"" to 2, "1.6" to 2, "20" to 20, "21" to 3, "0" to 3, "-1" to 3, "null" to 3, "\"multe\"" to 3)) {
            server.reply = { 200 to """[{"key":"app","value":{"plans":{"limits":{"attachments_max":$v}}}}]""" }
            val c = cache(); runBlocking { c.refresh() }
            for (x in listOf(c, cache())) assertEquals(v, want, x.attachMax.value)
        }
    }

    @Test fun configFailureKeepsCache() {
        legacy(); val c = cache()
        for (r in listOf(503 to "", 200 to "nu e json", 200 to "[]", 200 to "{}", 200 to """[{"key":"fx","value":{"EUR":0}},{"key":"content","value":null}]""")) {
            server.reply = { r }
            runBlocking { c.refresh() }
            time += 600_000
            for (x in listOf(c, cache())) { assertEquals(obj("""{"EUR":4.9}"""), x.fx.value); assertEquals(obj("""{"near":1}"""), x.rules.value) }
        }
        assertEquals(5, server.requests.size)
    }

    @Test fun refreshIsLimitedToFiveMinutesUnlessItFailed() {
        val c = cache()
        server.reply = { 503 to "" }; runBlocking { c.refresh() }
        server.reply = { 200 to rows }; runBlocking { c.refresh(); c.refresh() }
        assertEquals(2, server.requests.size)
        time += 299_000; runBlocking { c.refresh() }; assertEquals(2, server.requests.size)
        time += 2_000; runBlocking { c.refresh() }; assertEquals(3, server.requests.size)
    }
}
