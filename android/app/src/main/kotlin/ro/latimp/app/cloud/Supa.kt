package ro.latimp.app.cloud

import android.os.SystemClock
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** [status] 0 = fără rețea (sau cerere care nu a putut pleca). Fără cauză și fără corp: acolo pot fi tokenuri. */
class SupaError(val status: Int, val code: String?) : IOException("Supabase $status ${code.orEmpty()}")

/** Client pentru adresele folosite din Supabase. Constructorul citește sesiunea de pe disc: se creează în afara firului principal și după preluarea datelor vechi. */
class Supa(private val url: String, private val key: String, private val store: SessionStore, private val elapsed: () -> Long = SystemClock::elapsedRealtime, private val now: () -> Long) {
    @Volatile private var clock: Long? = null // ora serverului minus [elapsed], din antetul `Date`
    /** Ora serverului după ultimul răspuns; `null` până la primul. Nu depinde de ora telefonului, care se poate schimba între timp. */
    val serverNow: Instant? get() = clock?.let { Instant.ofEpochMilli(it + elapsed()) }

    private val state = MutableStateFlow(store.load())
    val session: StateFlow<Session?> = state
    private val lock = Mutex() // orice schimbare a sesiunii

    // shortcut: cererea de cod pleacă fără token CAPTCHA, ca pe site când verificarea nu merge;
    // înainte de a porni CAPTCHA în Supabase, aplicația are nevoie de widget (după lansare, ramura captcha-diag).
    // [create] = `false`: doar pentru un cont care există deja.
    suspend fun sendCode(email: String, create: Boolean = true): Unit = io {
        auth("otp", buildJsonObject { put("email", email); putJsonObject("data") {}; put("create_user", create); putJsonObject("gotrue_meta_security") {} })
    }

    /** [accept] hotărăște, după utilizatorul codului, dacă sesiunea lui o înlocuiește pe cea de aici; altfel nu se schimbă nimic și se aruncă. */
    suspend fun verify(email: String, code: String, accept: (Session) -> Boolean = { true }): Session = io {
        withContext(NonCancellable) { // codul e de unică folosință
            lock.withLock {
                val r = auth("verify", buildJsonObject { put("email", email); put("token", code); put("type", "email"); putJsonObject("gotrue_meta_security") {} })
                toSession(r).also { if (!accept(it)) throw SupaError(403, "other_user") }.also(::set)
            }
        }
    }

    /** Ca `signOut` de pe site: [localOnly] închide pe server doar sesiunea aceasta, altfel toate. Local se deconectează și dacă serverul nu răspunde. */
    suspend fun signOut(localOnly: Boolean): Unit = withContext(NonCancellable + Dispatchers.IO) { // și dacă ecranul dispare între timp
        if (state.value != null) {
            try { authorized("POST", "/auth/v1/logout?scope=${if (localOnly) "local" else "global"}", null, AUTH_VERSION) } catch (_: SupaError) { }
        }
        lock.withLock { set(null) }
    }

    /** După ștergerea contului: serverul a închis deja sesiunile, deci aici doar se uită, fără rețea. */
    suspend fun forget(): Unit = withContext(NonCancellable + Dispatchers.IO) { lock.withLock { set(null) } }

    /** [path] e relativ la `/rest/v1/`, cu parametrii deja codați. */
    suspend fun rest(method: String, path: String, body: JsonElement?, prefer: String?): JsonElement =
        io { authorized(method, "/rest/v1/$path", body?.bytes(), prefer?.let { mapOf("Prefer" to it) }.orEmpty()) }

    suspend fun rpc(name: String, body: JsonElement): JsonElement = io { authorized("POST", "/rest/v1/rpc/$name", body.bytes()) }

    suspend fun function(name: String, body: JsonElement): JsonElement = io { authorized("POST", "/functions/v1/$name", body.bytes()) }

    // ---- Storage, coșul `attachments`: [path] = `<user_id>/<id>` ----

    suspend fun upload(path: String, file: ByteArray, type: String) { storage("POST", "$BUCKET/$path", file, mapOf("Content-Type" to type, "x-upsert" to "false")) }

    suspend fun erase(paths: List<String>) { storage("DELETE", BUCKET, buildJsonObject { putJsonArray("prefixes") { paths.forEach { add(it) } } }.bytes()) }

    /** Adresa cu care fișierul se deschide și fără cont, [seconds] secunde. */
    suspend fun signed(path: String, seconds: Int): String {
        val r = storage("POST", "sign/$BUCKET/$path", buildJsonObject { put("expiresIn", seconds) }.bytes())
        return url + "/storage/v1" + (((r as? JsonObject)?.get("signedURL") as? JsonPrimitive)?.takeIf { it.isString && it.content.startsWith("/object/sign/") }?.content ?: throw SupaError(200, null))
    }

    /** Doar cu sesiune: fără ea, serverul ar răspunde la ștergere că a mers, fără să șteargă nimic. */
    private suspend fun storage(method: String, path: String, body: ByteArray, headers: Map<String, String> = emptyMap()): JsonElement =
        io { if (path != "") throw SupaError(0, null); if (state.value == null) throw SupaError(401, null); authorized(method, "/storage/v1/object/$path", body, headers) }

    private fun JsonElement.bytes() = toString().encodeToByteArray()

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun auth(path: String, body: JsonElement): JsonElement = send("POST", "/auth/v1/$path", body.bytes(), key, AUTH_VERSION)

    private fun toSession(r: JsonElement) = (r as? JsonObject)?.let { Session.from(it, now() / 1000) } ?: throw SupaError(200, null)

    private fun set(s: Session?) {
        // shortcut: dacă salvarea eșuează, fișierul vechi (token rotit sau alt cont) se șterge, sesiunea rămâne doar în memorie
        // și la pornirea următoare aplicația e deconectată; dacă se întâmplă des pe telefoane, se reîncearcă salvarea.
        try { store.save(s) } catch (_: Exception) { runCatching { store.save(null) } }
        state.value = s
    }

    /** Sesiunea cu token bun; [stale] = tokenul refuzat cu 401. Un singur refresh chiar dacă pornesc mai multe cereri. */
    private suspend fun current(stale: String? = null): Session? = withContext(NonCancellable) { // refresh tokenul e de unică folosință
        lock.withLock {
            val s = state.value ?: return@withLock null
            // cu [stale], un token diferit înseamnă că altă cerere l-a reîmprospătat deja
            if (if (stale != null) s.access != stale else s.exp - now() / 1000 > 60) return@withLock s
            try {
                toSession(auth("token?grant_type=refresh_token", buildJsonObject { put("refresh_token", s.refresh) })).also(::set)
            } catch (e: SupaError) {
                if (e.status in listOf(400, 401, 403)) set(null)
                throw e
            }
        }
    }

    private suspend fun authorized(method: String, path: String, body: ByteArray?, headers: Map<String, String> = emptyMap()): JsonElement {
        val started = state.value ?: return send(method, path, body, key, headers)
        // sesiune încheiată sau alt cont între timp: cererea nu pleacă (nici anonim, nici în numele altcuiva)
        fun Session?.same() = this?.takeIf { it.userId == started.userId } ?: throw SupaError(401, null)
        val s = current().same()
        return try {
            send(method, path, body, s.access, headers)
        } catch (e: SupaError) {
            if (e.status != 401 && e.code != "AccessDenied") throw e // Storage refuză un token expirat cu 400 și acest cod
            send(method, path, body, current(stale = s.access).same().access, headers)
        }
    }

    private fun send(method: String, path: String, body: ByteArray?, token: String, headers: Map<String, String>): JsonElement {
        var status = 0
        try {
            val c = URL(url + path).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false // antetele cu token nu pleacă în altă parte
            c.requestMethod = method
            c.setRequestProperty("apikey", key)
            c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) c.setRequestProperty("Content-Type", "application/json")
            headers.forEach(c::setRequestProperty)
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body) }
            }
            status = c.responseCode
            c.date.let { if (it > 0) clock = it - elapsed() }
            val ok = status in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (!ok) throw SupaError(status, errorCode(text))
            return if (text.isBlank()) JsonNull else Json.parseToJsonElement(text)
        } catch (e: SupaError) {
            throw e
        } catch (e: Exception) {
            // mesajul excepției poate conține corpul răspunsului sau antetul cu token; corp pierdut la un 2xx = fără rețea
            throw SupaError(if (e is IOException && status in 200..299) 0 else status, null)
        }
    }

    /** GoTrue: `error_code` sau `code`; PostgREST și Storage: `code`; Edge Functions: `error`. Numai coduri scurte, ca un token să nu ajungă în mesaj. */
    private fun errorCode(text: String): String? {
        val o = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return null
        return listOf("error_code", "code", "error").firstNotNullOfOrNull { k ->
            (o[k] as? JsonPrimitive)?.takeIf { it.isString && CODE.matches(it.content) }?.content
        }
    }

    private companion object {
        const val BUCKET = "attachments"
        val AUTH_VERSION = mapOf("X-Supabase-Api-Version" to "2024-01-01")
        val CODE = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
