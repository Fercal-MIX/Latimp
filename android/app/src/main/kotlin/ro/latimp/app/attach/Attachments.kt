package ro.latimp.app.attach

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ro.latimp.app.R
import ro.latimp.app.account.Msg
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.mapItem
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.with
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.SupaError
import ro.latimp.app.cloud.SyncInfo
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.app.cloud.retryPause
import ro.latimp.app.data.AppState
import ro.latimp.app.ui.UNDO_MS

internal class Doc(val id: String, val name: String)

private val HEX = Regex("[0-9a-f]{32}")
/** Documentele termenului (`att`), fără cele cu un id care nu poate fi un fișier. */
internal fun JsonObject.docs(): List<Doc> = (this["att"] as? JsonArray).orEmpty().mapNotNull { a -> (a as? JsonObject)?.str("id")?.takeIf(HEX::matches)?.let { Doc(it, a.str("n").orEmpty()) } }
private fun JsonObject.files(): Set<String> = (this["items"] as? JsonArray).orEmpty().flatMap { (it as? JsonObject)?.docs().orEmpty() }.mapTo(HashSet()) { it.id }

/**
 * Documentele atașate (`attAdd`, `attDel`, `attOpen`, q3c și q7x): fișierele stau în coșul `attachments`, în dosarul contului, iar lista lor în termen. Totul pe firul principal, ca [AppState].
 *
 * Ce nu mai e în agendă nu are voie să rămână pe server. De aceea fiecare fișier se notează în [prefs], pe cont, înainte de încărcare și înainte de a ieși din agendă ([dropped], orice l-ar scoate),
 * iar notița se șterge abia când agenda, la zi cu contul, îl are, sau după ce serverul l-a șters. Oprirea aplicației, lipsa rețelei sau sfârșitul sesiunii lasă notița, iar [kick] o reia.
 * Un termen șters pe alt telefon ajunge aici prin `AppState.adopt`: fișierele lui le șterge telefonul acela.
 */
class Attachments(
    private val app: AppState, private val supa: Supa, private val sync: CloudSync, private val scope: CoroutineScope, private val prefs: SharedPreferences,
    val limit: StateFlow<Int>, // `ConfigCache.attachMax`
    private val visible: () -> Boolean,
    private val read: (Uri) -> Picked, // pe un fir de lucru
) {
    /** Termenul al cărui document se încarcă; unul singur odată. */
    var sending by mutableStateOf<String?>(null); private set
    /** Ultimul mesaj și termenul lui, pentru formular. */
    var line by mutableStateOf<Pair<String, Msg>?>(null); private set
    private val said = Channel<Pair<String, Msg>>(Channel.BUFFERED)
    /** Cum s-a terminat o încărcare, și cu formularul închis. */
    val messages: Flow<Pair<String, Msg>> = said.receiveAsFlow()
    val info: StateFlow<SyncInfo> get() = sync.info

    private var current: String? = null // fișierul care se încarcă: notat, dar încă nu se șterge
    private val kept = HashMap<String, Any>() // scoase de curând din agendă, „Anulează” le poate aduce înapoi; cu semnul ultimei scoateri
    private var upload: Job? = null
    private var job: Job? = null
    private var again = false
    private var retry: Job? = null
    private var failures = 0
    private var closing = false
    private var mine: String? = null

    init {
        app.onChange = ::dropped
        scope.launch { combine(app.state, supa.session) { _, _ -> }.collect { observe() } }
    }

    /** Contul conectat, același cu al agendei. */
    private val account: String? get() = supa.session.value?.userId?.takeIf { app.canWrite.value && sync.signedIn }

    private fun owed(uid: String) = prefs.getStringSet(OWED + uid, null).orEmpty()
    private fun owed(uid: String, ids: Set<String>) { if (ids != owed(uid)) prefs.edit(commit = true) { if (ids.isEmpty()) remove(OWED + uid) else putStringSet(OWED + uid, ids) } }
    private fun due(uid: String) = owed(uid) - kept.keys - setOfNotNull(current)

    private fun observe() {
        val uid = account
        if (uid == mine) return
        mine = uid
        if (uid != null) { prefs.edit { putString(OWNER, uid) }; kick() }
    }

    /** Înainte de orice scriere făcută aici. Deconectat, fișierele sunt ale ultimului cont. */
    private fun dropped(before: JsonObject, after: JsonObject) {
        if (before["items"] === after["items"]) return
        val gone = before.files() - after.files()
        val uid = account ?: prefs.getString(OWNER, null)
        if (gone.isEmpty() || uid == null) return
        owed(uid, owed(uid) + gone)
        val last = Any()
        gone.forEach { kept[it] = last }
        scope.launch { delay(KEEP_MS); kept.values.removeAll { it === last }; kick() } // scoase din nou între timp, așteaptă cât cere ultima scoatere
    }

    /** „Păstrează agenda de pe telefon”: ce era doar în [cloud] dispare din cont la prima trimitere, fără să fi fost vreodată în agenda de aici. */
    fun replaced(cloud: JsonObject) {
        val uid = supa.session.value?.userId ?: return
        owed(uid, owed(uid) + (cloud.files() - app.state.value.files()))
    }

    /** Înainte de ștergerea contului: o încărcare terminată după golirea dosarului ar lăsa un fișier fără stăpân. O cerere plecată nu se poate opri, deci se așteaptă; `false` = durează prea mult. */
    suspend fun stop(): Boolean = withTimeoutOrNull(STOP_MS) { upload?.cancelAndJoin(); true } ?: false

    // ---- din formular ----

    /** La deschiderea formularului: un mesaj de data trecută nu mai privește pe nimeni. */
    fun hush() { if (sending == null) line = null }
    fun say(item: String, m: Msg) { line = item to m }

    /** Merge până la capăt și dacă formularul sau ecranul dispare. */
    fun add(item: String, uri: Uri) {
        val uid = account
        if (uid == null || sending != null) return
        sending = item; line = null
        upload = scope.launch {
            try {
                val m = try { send(uid, item, uri) } catch (e: Refused) { Msg(e.why) } catch (e: SupaError) { Msg(if (e.status == 0) R.string.att_failed_offline else R.string.att_failed) }
                say(item, m); said.trySend(item to m)
            } finally { current = null; sending = null; kick() }
        }
    }

    // shortcut: `can("attachments")` vine la etapa 6, cu abonamentele; până atunci documentele sunt deschise tuturor
    private suspend fun send(uid: String, item: String, uri: Uri): Msg {
        val max = limit.value
        fun JsonObject.room() = docs().size < max
        if (app.state.value.item(item)?.room() == false) return Msg(if (max == 1) R.string.att_max_one else R.string.att_max, max)
        val f = withContext(Dispatchers.IO) { read(uri) }
        if (account != uid || closing) return Msg(R.string.att_failed)
        val id = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        current = id
        owed(uid, owed(uid) + id)
        supa.upload("$uid/$id", f.bytes, f.type)
        // termenul șters, contul schimbat sau ieșirea din el între timp: fișierul rămâne notat și se șterge
        if (account != uid || closing || app.state.value.item(item)?.room() != true) return Msg(R.string.att_failed)
        val doc = buildJsonObject { put("id", id); put("n", f.name); put("t", if (f.type == PDF) "pdf" else "img") }
        app.update { cur -> cur.mapItem(item) { it.with("att", JsonArray((it["att"] as? JsonArray).orEmpty() + doc)) } }
        return Msg(R.string.att_done, bad = false)
    }

    /** „Scoate”. */
    fun remove(item: String, id: String) {
        line = null
        app.update { cur ->
            if (cur.item(item)?.docs().orEmpty().none { it.id == id }) null
            else cur.mapItem(item) { x -> x.with("att", JsonArray((x["att"] as JsonArray).filterNot { (it as? JsonObject)?.str("id") == id })) }
        }
    }

    /** Adresa de deschis în browser, bună 120 de secunde. Dosarul e al contului conectat: documentul altui cont nu se găsește. */
    suspend fun address(id: String): String = supa.signed("${account ?: throw SupaError(401, null)}/$id", 120)

    // ---- ștergerea de pe server ----

    /** La deschidere, la revenire și la revenirea rețelei. */
    fun kick() {
        if (closing) return
        if (job?.isActive == true) { again = true; return }
        job = scope.launch(Dispatchers.Main) { do { again = false; work() } while (again) } // nu `immediate`: [job] trebuie să existe înainte să înceapă
    }

    /** Hotărăște agenda la zi cu contul: una veche sau încă neunită ar șterge documentul unui termen care există. */
    private suspend fun work() {
        val uid = account ?: return
        if (due(uid).isEmpty()) return
        try {
            sync.kick(); sync.idle()
            if (account != uid) return
            if (sync.info.value.status != SyncStatus.Saved || app.unsaved) throw SupaError(0, null)
            owed(uid, owed(uid) - due(uid).intersect(app.state.value.files()))
            val gone = due(uid)
            if (gone.isNotEmpty()) supa.erase(gone.map { "$uid/$it" })
            if (account == uid) owed(uid, owed(uid) - gone)
            failures = 0
        } catch (_: SupaError) {
            retry?.cancel()
            retry = scope.launch { delay(retryPause(failures++)); if (visible()) kick() }
        }
    }

    /** În jurul sfârșitului sesiunii sau al golirii telefonului: se șterge ce a rămas, cât mai avem voie; [block] hotărăște cât așteaptă. O încărcare neterminată nu mai intră în agendă. */
    suspend fun close(block: suspend (Job?) -> Unit) {
        closing = true
        retry?.cancel()
        kept.clear() // după ieșire, „Anulează” nu mai are ce aduce înapoi, iar după golire notița s-ar pierde
        val uid = account
        val gone = if (uid == null || sending == null && due(uid).isEmpty()) null else { val before = job; scope.launch { upload?.join(); before?.join(); work() } }
        try { block(gone) } finally { gone?.cancel(); closing = false; kick() }
    }

    private companion object {
        const val OWED = "owed."
        const val OWNER = "owner"
        const val KEEP_MS = 2 * UNDO_MS // mai mult decât ține „Anulează”
        const val STOP_MS = 60_000L
    }
}
