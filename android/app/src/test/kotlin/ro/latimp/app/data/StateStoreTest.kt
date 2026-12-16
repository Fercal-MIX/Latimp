package ro.latimp.app.data

import java.io.File
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.latimp.core.LtState

class StateStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val tmp get() = folder.root

    @Test fun loadWithoutFileGivesFresh() = assertEquals(LtState.fresh(), StateStore(tmp).load())

    @Test fun saveThenLoadRoundTrips() {
        val s = LtState.parse("""{"items":[{"id":"a","g":"sub","d":"2026-12-20","zz":1}]}""")
        StateStore(tmp).save(s); assertEquals(LtState.migrate(s), StateStore(tmp).load())
    }

    @Test fun corruptFileKeepsPreviousGood() {
        val st = StateStore(tmp); st.save(LtState.parse("""{"items":[{"id":"ok"}]}"""))
        File(tmp, "buzunar.v2.json.new").writeText("{rupt") // fișierul de lucru al AtomicFile: o scriere neterminată
        assertEquals("ok", StateStore(tmp).load()["items"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
    }

    // Revenirea în aplicație a doua zi: ziua nouă rulează din nou `roll` pe starea păstrată și salvează.
    @Test fun loadRolledRollsAgainOnLaterDayAndSaves() {
        val st = StateStore(tmp); st.save(LtState.parse("""{"items":[{"id":"s","g":"sub","c":"m","d":"2026-12-20"}]}"""))
        fun d(x: kotlinx.serialization.json.JsonObject) = x["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.content
        assertEquals("2026-12-20", d(st.loadRolled(java.time.LocalDate.of(2026, 12, 16))))
        assertEquals("2027-01-20", d(st.loadRolled(java.time.LocalDate.of(2026, 12, 25))))
        assertEquals("2027-01-20", d(StateStore(tmp).load())) // salvat
    }

    // Fișier stricat: se păstrează sub alt nume (nu se șterge), iar agenda pornește goală.
    @Test fun corruptStateIsQuarantinedNotErased() {
        for (bad in listOf("{rupt", "[1,2]")) {
            val dir = folder.newFolder(); File(dir, "buzunar.v2.json").writeText(bad)
            val st = StateStore(dir)
            assertEquals(LtState.fresh(), st.load())
            st.save(LtState.parse("""{"items":[{"id":"nou"}]}"""))
            val kept = dir.listFiles()!!.filter { it.name.startsWith("buzunar.v2.json.corrupt-") }
            assertEquals(1, kept.size); assertEquals(bad, kept[0].readText())
            assertEquals("nou", StateStore(dir).load()["items"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
        }
    }

    // Disc plin: reînnoirea datelor rămâne doar în memorie, aplicația nu cade; la pornirea următoare se reîncearcă.
    @Test fun loadRolledSurvivesFailedSave() {
        StateStore(tmp).save(LtState.parse("""{"items":[{"id":"s","g":"sub","c":"m","d":"2026-12-20"}]}"""))
        val failing = object : StateStore(tmp) { override fun save(s: kotlinx.serialization.json.JsonObject) { throw java.io.IOException("disc plin") } }
        val s = failing.loadRolled(java.time.LocalDate.of(2026, 12, 25))
        assertEquals("2027-01-20", s["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.content)
        assertEquals("2026-12-20", StateStore(tmp).load()["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.content) // pe disc, neschimbat
    }

    private val D = java.time.LocalDate.of(2026, 12, 16)
    private fun items(s: kotlinx.serialization.json.JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
    /** Un depozit care „pierde” scrierile (disc neterminat) și le numără. */
    private class Lossy(dir: File) : StateStore(dir) { var saves = 0; override fun save(s: kotlinx.serialization.json.JsonObject) { saves++ } }

    @Test fun saveBlockedWhileImportPending() {
        val st = StateStore(tmp); val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
        org.junit.Assert.assertFalse(app.canWrite.value)
        org.junit.Assert.assertThrows(IllegalStateException::class.java) { app.commit(LtState.parse("""{"items":[{"id":"a"}]}""")) }
        org.junit.Assert.assertFalse(st.exists())
    }

    @Test fun rollWhileImportPendingNeverWritesFile() {
        val st = Lossy(tmp); val app = AppState(st, LegacyImport(tmp, st)); app.load(D); app.onResume(D.plusDays(1))
        assertEquals(0, st.saves)
    }

    @Test fun commitSavesWithAtAfterImport() {
        val st = StateStore(tmp); LegacyImport(tmp, st).apply(emptyMap())
        val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
        app.commit(LtState.parse("""{"items":[{"id":"a"}]}"""))
        org.junit.Assert.assertTrue(StateStore(tmp).load()["at"]!!.jsonPrimitive.content.toLong() > 0)
        assertEquals(listOf("a"), items(app.state.value))
    }

    @Test fun resumeRollsInMemoryState() {
        val st = StateStore(tmp); LegacyImport(tmp, st).apply(emptyMap())
        val lossy = Lossy(tmp); val app = AppState(lossy, LegacyImport(tmp, lossy)); app.load(D)
        app.commit(LtState.parse("""{"items":[{"id":"n1","g":"sub","c":"m","d":"2026-12-20"}]}""")) // pe disc nu ajunge nimic
        app.onResume(D.plusDays(9))
        assertEquals(listOf("n1"), items(app.state.value))
        assertEquals("2027-01-20", app.state.value["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.content)
    }

    @Test fun resumeWritesOnlyWhenRollChangedSomething() {
        val st = StateStore(tmp); LegacyImport(tmp, st).apply(emptyMap())
        val lossy = Lossy(tmp); val app = AppState(lossy, LegacyImport(tmp, lossy)); app.load(D)
        val one = LtState.parse("""{"items":[{"id":"n1","g":"sub","c":"m","d":"2026-12-20"}]}""")
        app.commit(kotlinx.serialization.json.JsonObject(LtState.fresh() + ("items" to one["items"]!!))); assertEquals(1, lossy.saves)
        app.onResume(D); assertEquals(1, lossy.saves)
        app.onResume(D.plusDays(9)); assertEquals(2, lossy.saves)
    }
}
