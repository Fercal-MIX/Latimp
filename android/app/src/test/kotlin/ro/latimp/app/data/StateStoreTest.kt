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
}
