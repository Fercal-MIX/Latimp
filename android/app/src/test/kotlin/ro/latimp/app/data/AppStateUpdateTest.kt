package ro.latimp.app.data

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.latimp.core.Actions
import ro.latimp.core.LtState

class AppStateUpdateTest {
    @get:Rule val folder = TemporaryFolder()
    private val today = LocalDate.of(2026, 12, 16)
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0)

    private class Counting(dir: File) : StateStore(dir) { var saves = 0; override fun save(s: JsonObject) { saves++; super.save(s) } }

    private fun start(): Pair<AppState, Counting> {
        val st = Counting(folder.root)
        st.save(LtState.parse("""{"items":[{"id":"a","n":"A","g":"fac","d":"2026-12-16"},{"id":"b","n":"B","g":"fac","d":"2026-12-20"}]}"""))
        val li = LegacyImport(folder.root, st); li.apply(emptyMap()) // preluarea terminată
        val app = AppState(st, li); app.load(today); st.saves = 0
        return app to st
    }

    private fun item(s: JsonObject, id: String) = s["items"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == id }
    private fun d(s: JsonObject, id: String) = item(s, id)["d"]!!.jsonPrimitive.content
    private fun renewState(s: JsonObject, id: String): JsonObject = when (val r = Actions.renew(s, id, today, now)) {
        is Actions.Renewed.Moved -> r.state; is Actions.Renewed.Removed -> r.state
        is Actions.Renewed.OpenEdit -> r.state; is Actions.Renewed.NoOp -> r.state
    }

    @Test fun doubleTapRenewAppliesOnce() {
        val (app, st) = start()
        val before = d(app.state.value, "a")
        app.update { renewState(it, "a") }
        val once = d(app.state.value, "a")
        assertNotEquals(before, once)
        // `update` lucrează mereu pe starea curentă: a doua rulare pleacă de la data deja reînnoită (garda de 600 ms e în UI)
        app.update { renewState(it, "a") }
        val twice = d(app.state.value, "a")
        assertNotEquals(once, twice)
        assertEquals(2, st.saves)
    }

    @Test fun renewKeepsConcurrentChange() {
        val (app, _) = start()
        val stale = app.state.value // ce ar fi captat compoziția
        app.update { cur -> // altă schimbare: redenumește B
            val items = cur["items"]!!.jsonArray.map { e -> val o = e.jsonObject; if (o["id"]!!.jsonPrimitive.content == "b") JsonObject(o + ("n" to JsonPrimitive("B2"))) else o }
            JsonObject(cur + ("items" to kotlinx.serialization.json.JsonArray(items)))
        }
        app.update { renewState(it, "a") } // nu pleacă de la `stale`
        assertEquals("B2", item(app.state.value, "b")["n"]!!.jsonPrimitive.content)
        assertNotEquals(d(stale, "a"), d(app.state.value, "a"))
        assertEquals(app.state.value["items"], StateStore(folder.root).load()["items"])
    }

    @Test fun updateBlockedWhileImportPending() {
        val st = Counting(folder.root); val app = AppState(st, LegacyImport(folder.root, st)); app.load(today)
        assertFalse(app.canWrite.value)
        assertThrows(IllegalStateException::class.java) { app.update { it } }
        assertEquals(0, st.saves)
    }

    @Test fun updateNullDoesNotWrite() {
        val (app, st) = start(); val before = app.state.value
        assertNull(app.update { null })
        assertEquals(before, app.state.value); assertEquals(0, st.saves)
    }

    @Test fun updateSetsAtAndReturnsNewState() {
        val (app, _) = start()
        val r = app.update { renewState(it, "a") }!!
        assertEquals(app.state.value, r)
        assertTrue(r["at"]!!.jsonPrimitive.content.toDouble() > 0)
    }

    @Test fun failedUpdateKeepsStateAndRetries() {
        val st = object : StateStore(folder.root) { var fail = false; override fun save(s: JsonObject) { if (fail) throw java.io.IOException("disc plin"); super.save(s) } }
        st.save(LtState.parse("""{"items":[{"id":"a","g":"fac","d":"2026-12-16"}]}"""))
        val li = LegacyImport(folder.root, st); li.apply(emptyMap())
        val app = AppState(st, li); app.load(today)
        st.fail = true
        app.update { renewState(it, "a") }
        assertEquals(1, app.saveFailed.value)
        assertNotEquals("2026-12-16", d(app.state.value, "a")) // rămâne în memorie
        st.fail = false; app.onResume(today)
        assertEquals(d(app.state.value, "a"), d(StateStore(folder.root).load(), "a"))
    }

    // `store()` pe site: starea venită din cont își păstrează `at` și nu cere o trimitere.
    @Test fun adoptWritesWithoutTouchingAtOrCallingOnSaved() {
        val (app, st) = start(); var saved = 0; app.onSaved = { saved++ }
        val s = LtState.migrate(LtState.parse("""{"items":[{"id":"z"}],"at":77}"""))
        app.adopt(s)
        assertEquals(s, app.state.value); assertEquals(s, StateStore(folder.root).load())
        assertEquals(1, st.saves); assertEquals(0, saved)
    }

    @Test fun everySaveCallsOnSaved() {
        val (app, _) = start(); var saved = 0; app.onSaved = { saved++ }
        app.update { null }; assertEquals(0, saved)
        app.update { renewState(it, "a") }; assertEquals(1, saved)
        app.update { LtState.migrate(LtState.parse("""{"items":[{"id":"n1","g":"sub","c":"m","d":"2026-12-20"}]}""")) }; assertEquals(2, saved)
        app.onResume(today); assertEquals(2, saved)
        app.onResume(today.plusDays(9)); assertEquals(3, saved) // `roll` a schimbat ceva și s-a salvat
    }

    @Test fun adoptBlockedWhileImportPending() {
        val st = Counting(folder.root); val app = AppState(st, LegacyImport(folder.root, st)); app.load(today)
        assertThrows(IllegalStateException::class.java) { app.adopt(LtState.fresh()) }
        assertEquals(0, st.saves)
    }
}
