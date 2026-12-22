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


    // AtomicFile.finishWrite doar notează în jurnal o redenumire eșuată: salvarea trebuie să arunce, ca baza de sincronizare să nu treacă înaintea stării.
    @Test fun saveThatDidNotLandThrows() {
        File(tmp, "buzunar.v2.json/x").mkdirs()
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { StateStore(tmp).save(LtState.fresh()) }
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

    private val D = java.time.LocalDate.of(2026, 12, 16)
    private fun items(s: kotlinx.serialization.json.JsonObject) = s["items"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
    /** Un depozit care „pierde” scrierile (disc neterminat) și le numără. */
    private class Lossy(dir: File) : StateStore(dir) { var saves = 0; override fun save(s: kotlinx.serialization.json.JsonObject) { saves++ } }

    @Test fun saveBlockedWhileImportPending() {
        val st = StateStore(tmp); val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
        org.junit.Assert.assertFalse(app.canWrite.value)
        org.junit.Assert.assertThrows(IllegalStateException::class.java) { app.update { LtState.parse("""{"items":[{"id":"a"}]}""") } }
        org.junit.Assert.assertFalse(st.exists())
    }

    // Expunerea reală: o oprire între store.save și marcajul „done” lasă un fișier cu at != 0 cât `needed()` e încă adevărat.
    // Fără verificarea canWrite din onResume, rularea ar scrie (saves == 1) și ar masca datele vechi.
    @Test fun rollWhileImportPendingNeverWritesFile() {
        StateStore(tmp).save(kotlinx.serialization.json.JsonObject(LtState.fresh() + mapOf(
            "items" to LtState.parse("""{"items":[{"id":"s","g":"sub","c":"m","d":"2026-12-20"}]}""")["items"]!!,
            "at" to kotlinx.serialization.json.JsonPrimitive(1))))
        val st = Lossy(tmp); val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
        org.junit.Assert.assertFalse(app.canWrite.value)
        app.onResume(D.plusDays(9))
        assertEquals("2027-01-20", app.state.value["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.content) // rulat în memorie
        assertEquals(0, st.saves)
    }

    /** Depozit care aruncă [error] cât `fail` e adevărat. */
    private class Flaky(dir: File, val error: Exception) : StateStore(dir) { var fail = true; var saves = 0; override fun save(s: kotlinx.serialization.json.JsonObject) { if (fail) throw error; saves++ } }

    @Test fun failedCommitKeepsStateReportsAndRetriesOnResume() {
        listOf<Exception>(java.io.IOException("disc plin"), SecurityException("refuzat")).forEach { err ->
            val st = Flaky(tmp, err); LegacyImport(tmp, st).apply(emptyMap())
            val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
            app.update { LtState.parse("""{"items":[{"id":"a"}]}""") }
            assertEquals(1, app.saveFailed.value); assertEquals(listOf("a"), items(app.state.value)) // în memorie, cu mesaj
            st.fail = false; app.onResume(D)
            assertEquals(1, st.saves); assertEquals(1, app.saveFailed.value) // reîncercat, a reușit
            app.onResume(D); assertEquals(1, st.saves) // nimic de scris a doua oară
        }
    }

    @Test fun failedCommitRetriedByNextCommit() {
        val st = Flaky(tmp, java.io.IOException("disc plin")); LegacyImport(tmp, st).apply(emptyMap())
        val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
        app.update { LtState.parse("""{"items":[{"id":"a"}]}""") }; st.fail = false
        app.update { LtState.parse("""{"items":[{"id":"a"},{"id":"b"}]}""") }
        assertEquals(1, st.saves); assertEquals(1, app.saveFailed.value)
    }

    @Test fun commitSavesWithAtAfterImport() {
        val st = StateStore(tmp); LegacyImport(tmp, st).apply(emptyMap())
        val app = AppState(st, LegacyImport(tmp, st)); app.load(D)
        app.update { LtState.parse("""{"items":[{"id":"a"}]}""") }
        org.junit.Assert.assertTrue(StateStore(tmp).load()["at"]!!.jsonPrimitive.content.toLong() > 0)
        assertEquals(listOf("a"), items(app.state.value))
    }

    @Test fun resumeRollsInMemoryState() {
        val st = StateStore(tmp); LegacyImport(tmp, st).apply(emptyMap())
        val lossy = Lossy(tmp); val app = AppState(lossy, LegacyImport(tmp, lossy)); app.load(D)
        app.update { LtState.parse("""{"items":[{"id":"n1","g":"sub","c":"m","d":"2026-12-20"}]}""") } // pe disc nu ajunge nimic
        app.onResume(D.plusDays(9))
        assertEquals(listOf("n1"), items(app.state.value))
        assertEquals("2027-01-20", app.state.value["items"]!!.jsonArray[0].jsonObject["d"]!!.jsonPrimitive.content)
    }

    @Test fun resumeWritesOnlyWhenRollChangedSomething() {
        val st = StateStore(tmp); LegacyImport(tmp, st).apply(emptyMap())
        val lossy = Lossy(tmp); val app = AppState(lossy, LegacyImport(tmp, lossy)); app.load(D)
        val one = LtState.parse("""{"items":[{"id":"n1","g":"sub","c":"m","d":"2026-12-20"}]}""")
        app.update { kotlinx.serialization.json.JsonObject(LtState.fresh() + ("items" to one["items"]!!)) }; assertEquals(1, lossy.saves)
        app.onResume(D); assertEquals(1, lossy.saves)
        app.onResume(D.plusDays(9)); assertEquals(2, lossy.saves)
    }
}
