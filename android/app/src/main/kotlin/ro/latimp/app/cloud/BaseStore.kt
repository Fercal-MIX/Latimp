package ro.latimp.app.cloud

import androidx.core.util.AtomicFile
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ro.latimp.app.data.save
import ro.latimp.core.Sync

/** Ultima versiune sincronizată, pe disc: `{uid, rev, s}`. */
class BaseStore(path: File) {
    private val file = AtomicFile(path)

    fun exists(): Boolean = file.baseFile.isFile

    /** `null` = fără bază pentru [uid] (lipsește, e a altcuiva sau conținutul e stricat). Aruncă dacă fișierul există, dar nu se poate citi acum. */
    fun load(uid: String): Sync.Base? {
        if (!exists()) return null
        val text = file.readFully().decodeToString()
        return runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            if ((o["uid"] as JsonPrimitive).content != uid) null else Sync.Base((o["rev"] as JsonPrimitive).content.toLong(), o["s"] as? JsonObject)
        }.getOrNull()
    }

    /** Al cui e baza; `null` dacă lipsește sau nu se poate citi. */
    fun owner(): String? = runCatching { ((Json.parseToJsonElement(file.readFully().decodeToString()) as JsonObject)["uid"] as JsonPrimitive).content }.getOrNull()

    /** Aruncă dacă baza nu a ajuns pe disc. */
    fun save(uid: String, b: Sync.Base) =
        file.save(buildJsonObject { put("uid", uid); put("rev", b.rev); put("s", b.s ?: JsonNull) }.toString().encodeToByteArray())

    fun delete() = file.delete()
}
