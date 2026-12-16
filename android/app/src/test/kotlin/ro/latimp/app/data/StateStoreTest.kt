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
}
