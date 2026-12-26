package ro.latimp.app.cloud

import android.os.Build
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import ro.latimp.app.BuildConfig
import ro.latimp.app.data.AppState
import ro.latimp.core.Sync

private const val MINUTE = 60_000L

/** Pauza după [failures] eșecuri la rând: 1, 2, 4, apoi 5 minute; ce e de trimis rămâne pe telefon. */
internal fun retryPause(failures: Int): Long = (MINUTE shl failures.coerceAtMost(3)).coerceAtMost(5 * MINUTE)

/** Limita de cereri a serverului. */
internal val SupaError.busy get() = status == 429 || code == "PT429"

/** [Connecting] = înainte de prima verificare; [Expired] = există cont, dar sesiunea lui nu mai e valabilă. */
enum class SyncStatus { None, Connecting, Checking, Saved, Failed, Expired }

/** [at]: ultima copie reușită (ms), 0 = niciuna de la pornire. */
data class SyncInfo(val status: SyncStatus, val at: Long)

/**
 * `sbPull`/`sbPush` din q7s: agenda din [app] și rândul din `user_state`, după numărul de versiune al serverului (`rev`), nu după ceas.
 * Totul rulează pe firul lui [scope] (cel principal, ca [AppState]); rețeaua și discul bazei stau pe `Dispatchers.IO`. O singură sincronizare odată.
 *
 * Ordinea la scriere: întâi starea, apoi baza. Oprirea între ele repetă unirea (același rezultat); invers, termenele venite din cont ar părea șterse aici.
 */
class CloudSync(
    private val app: AppState, private val supa: Supa, baseFile: File, private val scope: CoroutineScope, private val now: () -> Long,
    private val pause: suspend (Long) -> Unit = { delay(it) }, // injectabil în teste
    private val moveBase: (uid: String, BaseStore) -> Unit = { _, _ -> }, // baza aplicației vechi, `LegacyImport.moveBase`; rulează înaintea primei citiri a bazei
    private val visible: () -> Boolean = { true }, // fără ecran se reia doar trimiterea; o citire eșuată așteaptă următorul [kick]
) {
    /** [Saving] apare doar când trimiterea durează; o urmează [Saved] sau [Ended] (fără mesaj). [Busy] = serverul cere o pauză. */
    enum class Event { Saving, Saved, Ended, Busy }

    private val _info = MutableStateFlow(SyncInfo(SyncStatus.Connecting, 0))
    val info: StateFlow<SyncInfo> get() = _info
    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 16)
    val events: SharedFlow<Event> get() = _events

    /** Serverul a citit sau a scris rândul contului, deci contul există; primește ora la care a plecat cererea. O sincronizare fără cerere sau fără rând nu îl cheamă. */
    var onRow: ((Long) -> Unit)? = null

    private var outcome = SyncStatus.Checking
    private var syncedAt = 0L
    private var failures = 0
    private var busyAt: Long? = null

    private var timer: Job? = null
    private var retry: Job? = null
    private val running = MutableStateFlow(false)
    private var kicked = false // cereri venite cât rulează o sincronizare
    private var saved = false

    private val bases = BaseStore(baseFile)
    private var base: Pair<String, Sync.Base>? = null // al cui e și ce conține
    private var baseUnsaved = false
    private val disk = Mutex() // scrierile bazei, în ordine

    init {
        app.onSaved = { flushBase(); schedule() }
        scope.launch { combine(app.state, supa.session) { _, _ -> }.collect { publish() } }
    }

    /** La pornire, la revenirea în prim-plan și la revenirea rețelei: aduce ce e nou și trimite ce a rămas netrimis. */
    fun kick() = run(pull = true)

    /** Așteaptă să se termine sincronizarea pornită, reușită sau nu; fără una în lucru întoarce imediat. */
    suspend fun idle() { running.first { !it } }

    /** Rândul din cont (`rev`, agenda); `null` dacă nu există. Aruncă [SupaError] dacă nu se poate citi. */
    suspend fun remote(): Pair<Long, JsonObject>? {
        val uid = supa.session.value?.userId ?: throw SupaError(401, null)
        val rows = supa.rest("GET", "user_state?user_id=eq.$uid&select=state,rev", null, null) as? JsonArray ?: throw SupaError(200, null)
        val row = rows.firstOrNull() as? JsonObject ?: return null
        return (rev(rows) ?: throw SupaError(200, null)) to (row["state"] as? JsonObject ?: throw SupaError(200, null)) // un rând fără agendă nu e o agendă goală
    }

    /** Există deja o versiune sincronizată de pe acest telefon cu utilizatorul conectat? Aruncă dacă nu se poate citi acum. */
    suspend fun hasBase(): Boolean = supa.session.value?.let { base(it.userId).rev != 0L } ?: false

    /** Sesiunea e a contului din agendă și încă valabilă. */
    val signedIn: Boolean get() = session() != null

    /** Id-ul contului din agendă; cu sesiunea pierdută, cel al ultimei versiuni sincronizate. Fără cont în agendă (o conectare neîncheiată), cel al sesiunii. `null` = nu se știe. */
    suspend fun owner(): String? = if (app.state.value["acct"] !is JsonObject) supa.session.value?.userId else session()?.userId ?: base?.first ?: disk.withLock { withContext(Dispatchers.IO) { bases.owner() } }

    /** `sbKeep`, pentru utilizatorul conectat acum; ora copiei și eșecurile erau ale celui dinainte. */
    fun keepBase(b: Sync.Base) { supa.session.value?.let { reset(); keep(it.userId, b); publish() } }

    private fun reset() { retry?.cancel(); outcome = SyncStatus.Checking; syncedAt = 0; failures = 0 }

    /** La deconectare: uită baza și încercările programate. */
    fun clear() {
        timer?.cancel(); reset()
        base = null
        writeBase()
        publish()
    }

    /** Sesiunea contului din agendă. Altă adresă decât `acct.e` = alt cont: agenda nu pleacă acolo. */
    private fun session(): Session? {
        val acct = app.state.value["acct"] as? JsonObject ?: return null
        val e = (acct["e"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return supa.session.value?.takeIf { e.isEmpty() || it.email.isEmpty() || it.email.equals(e, ignoreCase = true) }
    }

    private fun userId() = session()?.userId?.takeIf { app.canWrite.value }

    /** Contul s-a schimbat cât timp se aștepta: răspunsul nu mai privește agenda de acum. */
    private fun ensure(uid: String) { if (userId() != uid) throw SupaError(401, null) }

    private fun publish() {
        _info.value = when {
            app.state.value["acct"] !is JsonObject -> SyncInfo(SyncStatus.None, 0)
            session() == null -> SyncInfo(SyncStatus.Expired, 0)
            else -> SyncInfo(outcome, syncedAt)
        }
    }

    /** `writer(…, 1200)`: la 1,2 s după ultima salvare; o salvare din timpul unei trimiteri cere încă una după ea. */
    private fun schedule() {
        timer?.cancel()
        timer = scope.launch { pause(SAVE_MS); run(pull = false) }
    }

    private fun run(pull: Boolean) {
        val uid = userId() ?: return
        if (running.value) { if (pull) kicked = true else saved = true; return }
        running.value = true
        scope.launch {
            var pullNow = pull
            do { // un `kick` din timpul cererii citește din nou (răspunsul ei poate fi vechi), iar [idle] nu se termină între ele
                kicked = false
                try { sync(uid, pullNow) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed(uid, e) }
                pullNow = true
            } while (kicked && userId() == uid)
            running.value = false
            val push = saved
            saved = false
            if (kicked) kick() else if (push) schedule() // `kicked` aici: s-a schimbat contul
        }
    }

    private suspend fun sync(uid: String, pull: Boolean) {
        val b = base(uid)
        var fetch = pull || b.rev == 0L || (failures > 0 && Sync.same(app.state.value, b.s)) // o citire eșuată se reia
        repeat(ROUNDS) {
            if ((fetch && !pull(uid)) || push(uid)) {
                if (syncedAt == 0L) syncedAt = now()
                outcome = SyncStatus.Saved; failures = 0; retry?.cancel()
                return publish()
            }
            fetch = true
        }
        throw SupaError(409, null) // versiunea e refuzată mereu: pauză, nu buclă
    }

    /** `true` = e ceva de trimis. Unirea pornește de la starea din momentul răspunsului. */
    private suspend fun pull(uid: String): Boolean {
        val asked = now()
        val row = remote()
        val b = base(uid)
        ensure(uid)
        if (row != null) onRow?.invoke(asked)
        if (row == null) { if (b.rev != 0L) keep(uid, Sync.Base(0, null)); return true }
        val local = app.state.value
        val p = Sync.pulled(local, b, row.first, row.second, now()) ?: return !Sync.same(local, b.s)
        app.adopt(p.state)
        keep(uid, p.base)
        syncedAt = now()
        return p.push
    }

    /** Agenda diferă de [b] (sau nu a fost trimisă niciodată); una nesalvată niciodată nu se trimite. */
    private fun unsent(b: Sync.Base): Boolean {
        val s = app.state.value
        return ((s["at"] as? JsonPrimitive)?.doubleOrNull ?: 0.0) != 0.0 && (b.rev == 0L || !Sync.same(s, b.s))
    }

    /** `false` = între timp serverul a primit altă versiune, deci întâi se citește. */
    private suspend fun push(uid: String): Boolean {
        val b = base(uid)
        ensure(uid)
        if (!unsent(b)) return true
        val sent = Sync.up(app.state.value)
        val body = buildJsonObject {
            if (b.rev == 0L) put("user_id", uid)
            put("state", sent); put("schema_ver", 2); put("device", DEVICE)
        }
        val asked = now()
        var shown = false
        val slow = scope.launch { pause(SLOW_MS); shown = true; _events.tryEmit(Event.Saving) }
        var rev: Long? = null
        try {
            rev = rev(
                if (b.rev == 0L) supa.rest("POST", "user_state?select=rev", body, RETURN)
                else supa.rest("PATCH", "user_state?user_id=eq.$uid&rev=eq.${b.rev}&select=rev", body, RETURN),
            )
        } catch (e: SupaError) {
            if (b.rev != 0L || e.code != "23505") throw e // 23505: alt telefon a făcut rândul
        } finally {
            slow.cancel()
            if (shown) _events.tryEmit(if (rev != null) Event.Saved else Event.Ended)
        }
        ensure(uid)
        if (rev == null) return false
        onRow?.invoke(asked)
        keep(uid, Sync.Base(rev, sent))
        syncedAt = now()
        return true
    }

    private fun failed(uid: String, e: Exception) {
        if (userId() != uid) return
        outcome = SyncStatus.Failed
        publish()
        val wait = retryPause(failures++)
        retry?.cancel()
        retry = scope.launch { pause(wait); if (visible() || base?.let { it.first == uid && unsent(it.second) } == true) run(pull = false) } // fără o bază citită nu se știe ce e de trimis
        if (e is SupaError && e.busy && busyAt?.let { now() - it < MINUTE } != true) {
            busyAt = now()
            _events.tryEmit(Event.Busy)
        }
    }

    private fun rev(rows: Any?): Long? = (((rows as? JsonArray)?.firstOrNull() as? JsonObject)?.get("rev") as? JsonPrimitive)?.longOrNull

    // ---- baza: ultima versiune sincronizată, a cui e ea ----

    private suspend fun base(uid: String): Sync.Base {
        base?.let { if (it.first == uid) return it.second }
        val read = withContext(Dispatchers.IO) { moveBase(uid, bases); bases.load(uid) } // o eroare de disc oprește sincronizarea: unirea fără baza care există ar pierde date
        base?.let { if (it.first == uid) return it.second } // pusă între timp de [keepBase]
        return (read ?: Sync.Base(0, null)).also { base = uid to it }
    }

    private fun keep(uid: String, b: Sync.Base) {
        base = uid to Sync.Base(b.rev, b.s?.let(Sync::up))
        baseUnsaved = true
        flushBase()
    }

    /** Baza așteaptă starea: cu o stare mai veche pe disc (scriere eșuată), la repornire diferența ar părea o schimbare făcută aici. */
    private fun flushBase() { if (baseUnsaved && !app.unsaved) writeBase() }

    private fun writeBase() {
        baseUnsaved = false
        val b = base
        // o scriere eșuată lasă baza veche: unirea se repetă la pornirea următoare
        scope.launch { disk.withLock { withContext(Dispatchers.IO) { runCatching { if (b == null) bases.delete() else bases.save(b.first, b.second) } } } }
    }

    private companion object {
        const val SAVE_MS = 1_200L
        const val SLOW_MS = 700L
        const val ROUNDS = 3
        const val RETURN = "return=representation"
        val DEVICE = "LaTimp ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MODEL}".take(80)
    }
}
