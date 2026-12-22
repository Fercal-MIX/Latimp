package ro.latimp.app.data

import androidx.core.util.AtomicFile
import java.io.File
import java.io.IOException
import kotlinx.serialization.json.JsonObject
import ro.latimp.core.LtState

/** Starea în `buzunar.v2.json`; scriere atomică, deci o oprire la mijloc păstrează ultima versiune bună. */
open class StateStore(dir: File) {
    private val file = AtomicFile(File(dir, "buzunar.v2.json"))

    fun exists(): Boolean = file.baseFile.exists()

    /** Fișier ilizibil: se mută lângă el sub `.corrupt-<ms>` (nu se șterge), iar agenda pornește goală. Din fundal ([setAside] = `false`) rămâne neatins și se aruncă: altfel ar părea o agendă goală, cu notificările oprite. */
    open fun load(setAside: Boolean = true): JsonObject {
        if (!exists()) return LtState.fresh()
        val o = LtState.parseOrNull(file.readFully().decodeToString())
        if (o != null) return LtState.migrate(o)
        if (!setAside) throw IOException("unreadable state")
        val f = file.baseFile
        File(f.parentFile, f.name + ".corrupt-" + System.currentTimeMillis()).let { if (!f.renameTo(it)) f.copyTo(it, overwrite = true) }
        return LtState.fresh()
    }

    /** Aruncă dacă starea nu a ajuns pe disc. */
    open fun save(s: JsonObject) = file.save(LtState.encode(s).encodeToByteArray())
}
