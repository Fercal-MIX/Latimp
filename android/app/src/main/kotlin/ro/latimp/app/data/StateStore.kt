package ro.latimp.app.data

import androidx.core.util.AtomicFile
import java.io.File
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import ro.latimp.core.Agenda
import ro.latimp.core.LtState

/** Starea în `buzunar.v2.json`; scriere atomică, deci o oprire la mijloc păstrează ultima versiune bună. */
class StateStore(dir: File) {
    private val file = AtomicFile(File(dir, "buzunar.v2.json"))

    fun exists(): Boolean = file.baseFile.exists()

    fun load(): JsonObject =
        if (!exists()) LtState.fresh() else LtState.migrate(LtState.parse(file.readFully().decodeToString()))

    fun save(s: JsonObject) {
        val out = file.startWrite()
        try { out.write(LtState.encode(s).encodeToByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }
}

/** Starea citită, cu datele recurente aduse la zi (`Agenda.roll`); se salvează doar dacă s-a schimbat ceva. */
fun StateStore.loadRolled(today: LocalDate): JsonObject {
    val loaded = load()
    val s = Agenda.roll(loaded, today)
    if (s != loaded) save(s)
    return s
}
