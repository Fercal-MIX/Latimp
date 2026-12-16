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
}
