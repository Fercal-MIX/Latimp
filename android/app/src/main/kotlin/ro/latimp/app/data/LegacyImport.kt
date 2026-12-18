package ro.latimp.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ro.latimp.core.LtState

/** Preluarea `localStorage` al aplicației Capacitor (origine `https://localhost`); datele din WebView nu se șterg. */
class LegacyImport(private val dir: File, private val store: StateStore) {
    private val dump = File(dir, "legacy-localstorage.json")
    private val done = File(dir, "legacy-import.done")

    fun needed(): Boolean = !done.exists()

    /** Copia salvată a unei chei `localStorage` (din `legacy-localstorage.json`) ca obiect JSON; `null` dacă lipsește sau nu se poate citi. */
    fun cachedObject(key: String): JsonObject? = runCatching {
        ((Json.parseToJsonElement(dump.readText()) as JsonObject)[key] as? JsonPrimitive)?.contentOrNull?.let { Json.parseToJsonElement(it) as? JsonObject }
    }.getOrNull()

    /**
     * Pornirea: o instalare nouă (nu există [webDir], directorul WebView al aplicației) nu are ce prelua, deci se marchează gata fără WebView;
     * altfel [read] (citirea din WebView). Fără asta un WebView lipsă sau lent ar lăsa aplicația doar-citire la fiecare pornire.
     */
    suspend fun run(webDir: File, read: suspend () -> Map<String, String>?) {
        if (needed()) apply(if (webDir.exists()) read() else emptyMap())
    }

    /** Reluabilă: marcajul se scrie ultimul, iar starea Kotlin existentă nu e suprascrisă niciodată. `null` = citire eșuată: nu scrie nimic, se reîncearcă la pornirea următoare. */
    fun apply(dump: Map<String, String>?) {
        if (dump == null) return
        if (dump.isNotEmpty()) this.dump.writeText(Json.encodeToString(JsonObject.serializer(), JsonObject(dump.mapValues { JsonPrimitive(it.value) })))
        val s = dump[LtState.KEY]
        // valoare ilizibilă: fără fișier de stare (ar masca datele); copia din legacy-localstorage.json rămâne
        val o = s?.let { LtState.parseOrNull(it) }
        if (o != null && !store.exists()) store.save(o)
        done.writeText("1")
    }

    companion object {
        private const val PAGE = "https://localhost/legacy/blank.html"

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
