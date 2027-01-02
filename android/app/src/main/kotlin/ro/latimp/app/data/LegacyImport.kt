package ro.latimp.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.util.AtomicFile
import androidx.webkit.WebViewAssetLoader
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ro.latimp.app.cloud.BaseStore
import ro.latimp.app.cloud.Session
import ro.latimp.app.cloud.SessionStore
import ro.latimp.core.LtState
import ro.latimp.core.Sync

/** Preluarea `localStorage` al aplicației Capacitor (origine `https://localhost`); datele din WebView nu se șterg. */
class LegacyImport(private val dir: File, private val store: StateStore, private val sessions: SessionStore? = null) {
    private val dump = AtomicFile(File(dir, "legacy-localstorage.json"))
    private val done = File(dir, "legacy-import.done")

    fun needed(): Boolean = !done.exists()

    /** Copia salvată a unei chei `localStorage` (din `legacy-localstorage.json`) ca obiect JSON; `null` dacă lipsește sau nu se poate citi. */
    fun cachedObject(key: String): JsonObject? = runCatching {
        (readDump()[key] as? JsonPrimitive)?.contentOrNull?.let { Json.parseToJsonElement(it) as? JsonObject }
    }.getOrNull()

    /** `latimp.ln`: notificările erau pornite pe acest telefon în aplicația veche. Aruncă dacă există copia, dar nu se poate citi acum. */
    fun remindersOn(): Boolean = old("latimp.ln") == "1"

    /** `latimp.fcm`: tokenul cu care aplicația veche primea memento-urile de la server. Aruncă la fel. */
    fun pushToken(): String? = old("latimp.fcm")?.ifEmpty { null }

    /** `latimp.lock`: PIN-ul aplicației vechi, `null` = nu avea. Aruncă la fel. */
    fun lock(): String? = old(LOCK)

    /** `latimp.lkf`: greșelile și pauza începută. Aruncă la fel. */
    fun lockTries(): String? = old(LOCK_TRIES)

    /** Amândouă ies din copie. */
    fun dropLock() = drop(LOCK, LOCK_TRIES)

    /** `latimp.wx`: vremea automată din aplicația veche, pornită (cu locul) sau „Nu acum”. */
    fun weather(): JsonObject? = cachedObject(WEATHER)

    /** Iese din copie: acolo e și locul. */
    fun dropWeather() = drop(WEATHER)

    private fun drop(vararg keys: String) {
        if (!dump.baseFile.isFile) return
        val o = readDump()
        if (keys.any { it in o }) writeDump(JsonObject(o - keys.toSet()))
    }

    private fun old(key: String): String? = if (dump.baseFile.isFile) (readDump()[key] as? JsonPrimitive)?.contentOrNull else null

    /**
     * Pornirea: o instalare nouă (nu există [webDir], directorul WebView al aplicației) nu are ce prelua, deci se marchează gata fără WebView;
     * altfel [read] (citirea din WebView). Fără asta un WebView lipsă sau lent ar lăsa aplicația doar-citire la fiecare pornire.
     */
    suspend fun run(webDir: File, read: suspend () -> Map<String, String>?) {
        if (needed()) apply(if (webDir.exists()) read() else emptyMap())
        withContext(Dispatchers.IO) { moveSession() } // și la cine a preluat datele cu o versiune mai veche
    }

    private fun readDump() = Json.parseToJsonElement(dump.readFully().decodeToString()) as JsonObject

    private fun writeDump(o: JsonObject) = dump.save(Json.encodeToString(JsonObject.serializer(), o).encodeToByteArray())

    /**
     * Baza de sincronizare a aplicației vechi (`latimp.sbase:<uid>`) trece în [bases], pentru utilizatorul conectat, și iese din copie. Se cheamă înaintea primei sincronizări:
     * fără bază, termenele vechi de aici ar suprascrie ce s-a schimbat în cont și ar readuce ce s-a șters. O bază existentă nu e înlocuită.
     * Aruncă dacă baza există, dar nu se poate citi sau scrie acum: copia rămâne, iar sincronizarea nu are voie să pornească.
     */
    fun moveBase(uid: String, bases: BaseStore) {
        if (!dump.baseFile.isFile) return
        val text = dump.readFully().decodeToString()
        val o = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return
        val keys = o.keys.filter { it.startsWith(SBASE) }
        if (keys.isEmpty()) return
        // după o deconectare baza veche nu mai e valabilă; una stricată nu conta nici în aplicația veche
        if (sessions?.wasCleared() != true && !bases.exists()) (o[SBASE + uid] as? JsonPrimitive)?.contentOrNull?.let(::oldBase)?.let { bases.save(uid, it) }
        runCatching { writeDump(JsonObject(o - keys.toSet())) } // rămasă în copie, baza veche tot nu o înlocuiește pe cea scrisă
    }

    private fun oldBase(raw: String): Sync.Base? = runCatching {
        val b = Json.parseToJsonElement(raw) as JsonObject
        // cu implicitele completate, ca starea de pe telefon: o cheie nouă nu e o schimbare făcută aici
        Sync.Base((b["rev"] as JsonPrimitive).content.toLong(), Sync.up(LtState.migrate(b["s"] as JsonObject)))
    }.getOrNull()?.takeIf { it.rev > 0 }

    /** Sesiunea site-ului trece în [sessions] și iese din copie; dacă salvarea criptată eșuează, copia rămâne pentru pornirea următoare. */
    private fun moveSession() {
        val sessions = sessions ?: return
        val o = runCatching { readDump() }.getOrNull() ?: return
        val raw = (o[AUTH] as? JsonPrimitive)?.contentOrNull ?: return
        val s = runCatching { Session.from(Json.parseToJsonElement(raw) as JsonObject) }.getOrNull() ?: return
        // o sesiune deja salvată e mai nouă decât copia (chiar dacă acum nu se poate citi), iar după o deconectare copia nu mai reconectează
        if (!sessions.wasCleared() && sessions.load() == null && !sessions.exists() && runCatching { sessions.save(s) }.isFailure) return
        writeDump(JsonObject(o - AUTH))
    }

    /** Reluabilă: marcajul se scrie ultimul, iar starea Kotlin existentă nu e suprascrisă niciodată. `null` = citire eșuată: nu scrie nimic, se reîncearcă la pornirea următoare. */
    fun apply(dump: Map<String, String>?) {
        if (dump == null) return
        if (dump.isNotEmpty()) writeDump(JsonObject(dump.mapValues { JsonPrimitive(it.value) }))
        val s = dump[LtState.KEY]
        // valoare ilizibilă: fără fișier de stare (ar masca datele); copia din legacy-localstorage.json rămâne
        val o = s?.let { LtState.parseOrNull(it) }
        if (o != null && !store.exists()) store.save(o)
        done.writeText("1")
    }

    companion object {
        private const val PAGE = "https://localhost/legacy/blank.html"
        private const val AUTH = "latimp.auth"
        private const val SBASE = "latimp.sbase:"
        private const val LOCK = "latimp.lock"
        private const val LOCK_TRIES = "latimp.lkf"
        private const val WEATHER = "latimp.wx"

        /** Citește `localStorage` dintr-un WebView invizibil; `null` la eroare sau după 5 secunde. Se apelează pe firul principal. */
        @SuppressLint("SetJavaScriptEnabled")
        suspend fun readWebStorage(context: Context): Map<String, String>? = withTimeoutOrNull(5000) {
            suspendCancellableCoroutine { cont ->
                val ctx = context.applicationContext
                val loader = WebViewAssetLoader.Builder().setDomain("localhost").setHttpAllowed(false)
                    .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(ctx)).build()
                val web = WebView(ctx)
                var closed = false
                fun finish(r: Map<String, String>?) { if (cont.isActive) cont.resume(r); if (!closed) { closed = true; web.destroy() } }
                web.settings.javaScriptEnabled = true
                web.settings.domStorageEnabled = true
                web.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = loader.shouldInterceptRequest(r.url)
                    override fun onPageFinished(v: WebView, url: String) {
                        v.evaluateJavascript("JSON.stringify(Object.fromEntries(Object.entries(localStorage)))") { raw ->
                            finish(try {
                                val o = Json.parseToJsonElement(Json.parseToJsonElement(raw).let { (it as JsonPrimitive).content }) as JsonObject
                                o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
                            } catch (_: Exception) { null })
                        }
                    }
                    override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) finish(null) }
                }
                cont.invokeOnCancellation { if (!closed) { closed = true; web.destroy() } }
                web.loadUrl(PAGE)
            }
        }
    }
}
