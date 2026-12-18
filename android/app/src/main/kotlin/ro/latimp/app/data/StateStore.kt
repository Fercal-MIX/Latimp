package ro.latimp.app.data

import androidx.core.util.AtomicFile
import java.io.File
import kotlinx.serialization.json.JsonObject
import ro.latimp.core.LtState

/** Starea în `buzunar.v2.json`; scriere atomică, deci o oprire la mijloc păstrează ultima versiune bună. */
open class StateStore(dir: File) {
    private val file = AtomicFile(File(dir, "buzunar.v2.json"))

    fun exists(): Boolean = file.baseFile.exists()

    /** Fișier ilizibil: se mută lângă el sub `.corrupt-<ms>` (nu se șterge), iar agenda pornește goală. */
    fun load(): JsonObject {
        if (!exists()) return LtState.fresh()
        val o = LtState.parseOrNull(file.readFully().decodeToString())
        if (o != null) return LtState.migrate(o)
        val f = file.baseFile
        File(f.parentFile, f.name + ".corrupt-" + System.currentTimeMillis()).let { if (!f.renameTo(it)) f.copyTo(it, overwrite = true) }
        return LtState.fresh()
    }

    open fun save(s: JsonObject) {
        val out = file.startWrite()
        try { out.write(LtState.encode(s).encodeToByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }
}
