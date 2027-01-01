package ro.latimp.app.cloud

import androidx.core.util.AtomicFile
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.data.save

/** Setările din panou (`cfgLoad`, `cntLoad`, `fxLoad` pe site), cu copie pe disc; pornește din copia preluată din aplicația veche. Constructorul citește de pe disc. */
class ConfigCache(dir: File, private val supa: Supa, private val now: () -> Long = System::currentTimeMillis) {
    private val file = AtomicFile(File(dir, "config.json"))
    private var rows: Map<String, JsonObject> = read() ?: LegacyImport(dir, StateStore(dir)).let { old ->
        mapOf("app" to "latimp.cfg", "content" to "latimp.cnt", "fx" to "latimp.fx").mapNotNull { (k, key) -> old.cachedObject(key)?.let { k to it } }.toMap()
    }
    private val lock = Mutex()
    private var readAt: Long? = null

    private val _fx = MutableStateFlow(rows["fx"])
    private val _content = MutableStateFlow(rows["content"])
    private val _rules = MutableStateFlow(rules())
    private val _mailRem = MutableStateFlow(mail())
    private val _fcm = MutableStateFlow(fcm())
    private val _fam = MutableStateFlow(fam())
    private val _attachMax = MutableStateFlow(attachMax())
    /** Cursul valutar; `null` fără copie. */
    val fx: StateFlow<JsonObject?> get() = _fx
    /** Conținutul din panou (ideile, provocarea, propunerile pentru liste), text nesigur; `null` fără copie. */
    val content: StateFlow<JsonObject?> get() = _content
    /** `content.rules`; `null` fără copie (atunci implicitele). */
    val rules: StateFlow<JsonObject?> get() = _rules
    /** `app.mail_rem.on`: serverul trimite memento-uri și pe e-mail. */
    val mailRem: StateFlow<Boolean> get() = _mailRem
    /** `app.flags.fcm`: memento-urile vin de la server; `null` = fără copie, nu se știe. */
    val fcm: StateFlow<Boolean?> get() = _fcm
    /** `app.flags.fam`: familia e pornită dacă nu scrie `false`, și fără copie. */
    val fam: StateFlow<Boolean> get() = _fam
    /** `app.plans.limits.attachments_max`: câte documente poate avea un termen; 3 dacă nu e un număr până la 20. */
    val attachMax: StateFlow<Int> get() = _attachMax

    /** Cel mult o citire reușită la 5 minute; o citire eșuată păstrează copia. */
    suspend fun refresh() {
        lock.withLock {
            if (readAt?.let { now() - it in 0 until FRESH_MS } == true) return
            val got = try { supa.rest("GET", "app_config?key=in.(app,content,fx)&select=key,value", null, null) } catch (_: SupaError) { return }
            val new = (got as? JsonArray).orEmpty().mapNotNull { r ->
                val o = r as? JsonObject ?: return@mapNotNull null
                val k = (o["key"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                (o["value"] as? JsonObject)?.takeIf { k != "fx" || ((it["EUR"] as? JsonPrimitive)?.doubleOrNull ?: 0.0) > 0 }?.let { k to it }
            }.toMap()
            if (new.isEmpty()) return
            readAt = now()
            rows = rows + new
            withContext(Dispatchers.IO) { write() }
            _fx.value = rows["fx"]; _content.value = rows["content"]; _rules.value = rules(); _mailRem.value = mail(); _fcm.value = fcm(); _fam.value = fam(); _attachMax.value = attachMax()
        }
    }

    private fun rules() = rows["content"]?.get("rules") as? JsonObject
    private fun mail() = (rows["app"]?.get("mail_rem") as? JsonObject)?.get("on") == JsonPrimitive(true)

    private fun fcm() = rows["app"]?.let { (it["flags"] as? JsonObject)?.get("fcm") == JsonPrimitive(true) }

    private fun fam() = (rows["app"]?.get("flags") as? JsonObject)?.get("fam") != JsonPrimitive(false)

    private fun attachMax() = (((rows["app"]?.get("plans") as? JsonObject)?.get("limits") as? JsonObject)?.get("attachments_max") as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 && it <= 20 }?.roundToInt() ?: 3

    private fun read(): Map<String, JsonObject>? = runCatching {
        (Json.parseToJsonElement(file.readFully().decodeToString()) as JsonObject).mapValues { it.value as JsonObject }
    }.getOrNull()

    /** O scriere eșuată lasă copia veche; valorile noi rămân în memorie. */
    private fun write() { runCatching { file.save(JsonObject(rows).toString().encodeToByteArray()) } }

    private companion object { const val FRESH_MS = 5 * 60_000L }
}
