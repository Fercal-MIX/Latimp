package ro.latimp.app.family

import android.content.SharedPreferences
import androidx.core.content.edit
import java.security.SecureRandom
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.SupaError
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.app.cloud.busy
import ro.latimp.app.cloud.retryPause
import ro.latimp.app.data.AppState
import ro.latimp.core.Family
import ro.latimp.core.FamilyCrypto

/**
 * Familia (`famPush`, `famPull`, `famSetup`, `famLeave` din q7f, `famRotate` din q4b): un rând pe cont în `family_blobs`, criptat cu codul, și rândurile celor cu același cod.
 * Serverul vede doar amprenta codului și pachetul; ce vine de la ceilalți stă numai în memorie. Totul pe firul principal, ca [AppState].
 *
 * O singură cerere odată: una pornită nu se mai poate opri, iar o trimitere veche ajunsă după ștergere sau după cea cu codul nou ar aduce pachetul vechi înapoi.
 * De aceea orice schimbare de cod sau de cont se vede imediat aici ([observe]), dar serverul o află după cererea în lucru, iar răspunsul acesteia se aruncă ([same]).
 *
 * Doar un ecran ([visible]) pornește ceva; ce a rămas de trimis sau de șters se reia și fără el.
 *
 * [prefs], fără cod, ține trei lucruri: pentru fiecare cont, dacă poate avea un pachet pe server ([there]) și amprentele folosite de telefonul acesta ([own]); pentru codul din agendă, [mark].
 * - Fără familie în agendă, contul care poate avea un pachet îl șterge. Se șterg doar pachetele cu o amprentă de aici: altul e al unui alt telefon al contului.
 * - O trimitere necerută de om scrie doar peste nimic sau peste o amprentă de aici. Alta înseamnă că un alt telefon a schimbat codul: cel de aici e părăsit ([Status.Elsewhere]) și nu mai pleacă până nu alege omul unul.
 */
class FamilySync(
    private val app: AppState, private val supa: Supa, private val sync: CloudSync, private val scope: CoroutineScope, private val prefs: SharedPreferences,
    private val on: StateFlow<Boolean>, // `ConfigCache.fam`
    private val names: () -> Map<String, String>, // numele tipurilor în română, ca pe site, oricare ar fi limba telefonului
    private val visible: () -> Boolean,
    private val derive: (String) -> FamilyCrypto.Keys = FamilyCrypto::derive, // injectabil în teste
) {
    /** [Off] = fără familie (sau oprită din panou); [NoAccount] = are cod, dar nu e conectat; [Working] = codul e nou și grupul nu s-a citit încă; [Failed] ține până la următoarea reușită;
     * [Elsewhere] = codul a fost schimbat pe alt telefon al contului; ține, și peste repornire și fără rețea, până se alege aici un cod ([start], [rotate]) sau serverul îl are iar pe cel de aici. */
    enum class Status { Off, NoAccount, Working, Ready, Failed, Elsewhere }

    private val _members = MutableStateFlow(emptyList<Family.Member>())
    private val _status = MutableStateFlow(Status.Off)
    /** Ceilalți din grup, la ultima citire. */
    val members: StateFlow<List<Family.Member>> get() = _members
    val status: StateFlow<Status> get() = _status

    private var mine: Pair<String?, String?> = null to null // contul și codul pentru care sunt [members], [status] și [sent]
    private var seen: JsonObject? = null // agenda ultimei priviri
    private var sent: String? = null // pachetul de pe server, necriptat; `null` = nu se știe
    private var keys: Pair<String, FamilyCrypto.Keys>? = null
    private var pull = true // grupul e de citit

    private var job: Job? = null
    private var again = false
    private var timer: Job? = null
    private var retry: Job? = null
    private var failures = 0
    private var held = false // serverul a cerut o pauză: până la reluare nu pleacă nimic
    private var closing = false

    init { scope.launch { combine(app.state, supa.session, on) { _, _, _ -> }.collect { observe() } } }

    /** Contul conectat, același cu al agendei. */
    private val account: String? get() = supa.session.value?.userId?.takeIf { app.canWrite.value && sync.signedIn }
    private val fam: JsonObject? get() = app.state.value["fam"] as? JsonObject
    // shortcut: familia e deschisă tuturor, deși e funcție Control (`family`); `gate` vine la etapa 6, cu abonamentele
    private val code: String? get() = if (on.value) (fam?.get("code") as? JsonPrimitive)?.contentOrNull?.ifEmpty { null } else null
    private fun same(uid: String, code: String) = account == uid && this.code == code

    private fun there(uid: String) = prefs.contains(ROW + uid)
    /** Amprentele cu care telefonul acesta a trimis sau a încercat să trimită; cu [ANY], pachetul poate fi al aplicației vechi, cu orice amprentă. */
    // shortcut: mulțimea nu se golește; la peste o sută de coduri schimbate, adresa ștergerii ar fi prea lungă
    private fun own(uid: String) = prefs.getStringSet(OWN + uid, null).orEmpty()
    private fun own(uid: String, hashes: Set<String>, there: Boolean) {
        if (own(uid) != hashes || there(uid) != there) prefs.edit(commit = true) { putStringSet(OWN + uid, hashes); if (there) putBoolean(ROW + uid, true) else remove(ROW + uid) }
    }
    /** Codul din agendă: [CHOSEN] = ales aici și încă neajuns la server, trece peste orice; [LOST] = părăsit; `null` = cel obișnuit. */
    private var mark: String? get() = prefs.getString(MARK, null); set(v) { if (mark != v) prefs.edit(commit = true) { putString(MARK, v) } }
    /** Codul de aici e părăsit, oricare ar fi [status]: deconectat de la cont, acesta e [Status.NoAccount]. Se schimbă doar odată cu codul sau cu [status]. */
    val lost: Boolean get() = mark == LOST

    // ---- din ecran ----

    /** La deschidere, la revenire și la revenirea rețelei: citește grupul și trimite ce a rămas netrimis. */
    fun kick() { if (visible()) { pull = true; run() } }

    /** Creare și intrare: [code] cum l-a scris omul, 10 caractere după curățare. Fără internet codul rămâne valabil, iar trimiterea se reia. */
    fun start(code: String, who: String) {
        choose(JsonObject(mapOf("code" to JsonPrimitive(FamilyCrypto.normCode(code)), "who" to name(who))))
    }

    fun rename(who: String) { fam?.let { save(JsonObject(it + ("who" to name(who)))) } }

    /** Cod nou: rândul contului e unul singur, deci pachetul nou îl înlocuiește pe cel vechi. Se întoarce după ce serverul a răspuns sau încercarea a eșuat. */
    suspend fun rotate() {
        choose(JsonObject((fam ?: return) + ("code" to JsonPrimitive(Family.newCode(SecureRandom())))))
        job?.join()
    }

    /** Familia pleacă de pe telefon imediat; pachetul, când răspunde serverul. Se întoarce ca [rotate]. */
    suspend fun leave() {
        if (!app.canWrite.value) return
        app.update(Family::left)
        observe(); run(); job?.join()
    }

    private fun choose(fam: JsonObject) {
        mark = CHOSEN
        save(fam)
        observe()
        sent = null // și același cod, scris din nou, se trimite
        run()
    }

    private fun save(fam: JsonObject) { if (app.canWrite.value) app.update { JsonObject(it + ("fam" to fam)) } }
    private fun name(who: String) = JsonPrimitive(who.trim().take(30).ifEmpty { "Eu" })

    /**
     * În jurul sfârșitului sesiunii sau al golirii telefonului: pachetul se șterge cât mai avem voie. Ștergerea merge separat și ajunge la [block], care hotărăște cât o așteaptă;
     * neterminată, se ține minte pentru acest cont. Pe site pachetul rămâne pe server și ceilalți îl văd mai departe.
     */
    suspend fun close(block: suspend (Job?) -> Unit) {
        closing = true
        timer?.cancel(); job?.cancel()
        val uid = account; val before = job; var gone: Job? = null
        if (uid != null && there(uid)) {
            gone = scope.launch {
                withContext(NonCancellable) { before?.join() }
                try { remove(uid) } catch (_: SupaError) { }
            }
            job = gone
        }
        try { block(gone) } finally { gone?.cancel(); closing = false; sent = null; observe(); kick() }
    }

    // ---- lucrul ----

    /** Alt cod sau alt cont: ce era al celui dinainte dispare imediat. Altă schimbare a agendei: peste 1,5 s se vede dacă pachetul diferă. */
    private fun observe() {
        val now = account to code
        if (now == mine && app.state.value === seen) return
        seen = app.state.value
        if (now != mine) {
            mine = now
            _members.value = emptyList(); sent = null; pull = true; failures = 0
            _status.value = if (now.second == null) Status.Off else if (now.first == null) Status.NoAccount else if (mark == LOST) Status.Elsewhere else Status.Working
        }
        val uid = now.first ?: return
        if (closing) return
        // un cod ales aici nu vine din aplicația veche: pachetul de pe server poate fi doar al altui telefon sau al site-ului
        if (fam != null && !there(uid)) own(uid, own(uid).ifEmpty { if (mark == CHOSEN) emptySet() else setOf(ANY) }, there = true)
        if (!visible() || fam != null && now.second == null || fam == null && !there(uid)) return
        timer?.cancel()
        timer = scope.launch { delay(SEND_MS); run() }
    }

    private fun run() {
        timer?.cancel() // ce aștepta el pleacă acum sau la reluare
        if (closing || held) return
        if (job?.isActive == true) { again = true; return }
        val before = job?.takeUnless { it.isCompleted } // oprită, dar cu o cerere pe drum
        job = scope.launch(start = CoroutineStart.LAZY) { // [job] trebuie să existe înainte să înceapă
            withContext(NonCancellable) { before?.join() }
            do {
                again = false
                val uid = account; val code = code
                try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (account == uid && this@FamilySync.code == code) failed(e) else again = true }
            } while (again && !held)
        }
        job?.start()
    }

    private suspend fun work() {
        sync.idle()
        val uid = account ?: return
        if (fam == null) { if (there(uid)) remove(uid); return settled() }
        val code = code ?: return settled() // oprită din panou: ce e pe server rămâne
        if (keys?.first != code) keys = derived()
        val k = keys?.second
        if (k == null || keys?.first != code || !same(uid, code)) { again = true; return }
        val ready = packet() == sent || inStep()
        if (!same(uid, code)) { again = true; return }
        if (!ready) {
            if (mark == CHOSEN && there(uid)) remove(uid) // măcar codul vechi nu mai merge din clipa asta
            read(uid, code, k)
            throw SupaError(0, null)
        }
        val packet = packet()
        val fresh = packet != sent
        if (fresh && !send(uid, code, k, packet)) return
        if (fresh || pull) {
            pull = false
            // rândul nostru lipsește: alt telefon cu același cont a ieșit din cont sau din familie; fără el serverul nu ne arată grupul
            if (!read(uid, code, k) && !fresh) { if (!send(uid, code, k, packet)) return; read(uid, code, k) }
        }
        if (!same(uid, code)) { again = true; return }
        _status.value = Status.Ready
        settled()
    }

    private fun settled() { failures = 0; retry?.cancel() }

    private fun packet() = Family.payload(app.state.value, names()).toString()

    /** Pachetul se face doar dintr-o agendă la zi cu contul: una veche ar distribui din nou ce s-a debifat pe alt telefon. */
    private suspend fun inStep(): Boolean {
        if (sync.info.value.status != SyncStatus.Saved) { sync.kick(); sync.idle() }
        return sync.info.value.status == SyncStatus.Saved
    }

    /** Cheia codului de acum; dacă el se schimbă între timp, calculul se oprește și începe al celui nou. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun derived() = app.state.map { code }.distinctUntilChanged().mapLatest { c -> c?.let { it to runInterruptible(Dispatchers.Default) { derive(it) } } }.first()

    /** `false` = nu s-a trimis: s-a schimbat codul sau contul între timp ([again]) sau codul de aici e părăsit ([Status.Elsewhere]). */
    private suspend fun send(uid: String, code: String, k: FamilyCrypto.Keys, packet: String): Boolean {
        val blob = withContext(Dispatchers.Default) { FamilyCrypto.encrypt(k, packet) }
        if (!same(uid, code)) { again = true; return false }
        if (mark != CHOSEN) {
            val row = supa.rest("GET", "family_blobs?user_id=eq.$uid&select=group_hash", null, null) as? JsonArray ?: throw SupaError(200, null)
            if (!same(uid, code) || mark == CHOSEN) { again = true; return false } // ales din nou între timp, chiar același cod
            val hash = row.firstOrNull()?.text("group_hash")
            if (hash != k.h && (mark == LOST || hash != null && hash !in own(uid))) {
                mark = LOST
                own(uid, own(uid) + k.h, there = true)
                _members.value = emptyList(); sent = null; _status.value = Status.Elsewhere
                settled()
                return false
            }
        }
        own(uid, own(uid) + k.h, there = true) // înaintea cererii: răspunsul ei se poate pierde
        try {
            if (blob.length > MAX) throw SupaError(413, null) // limita tabelului
            val row = buildJsonObject { put("user_id", uid); put("group_hash", k.h); put("blob", blob); put("updated_at", Instant.now().toString()) }
            supa.rest("POST", "family_blobs?on_conflict=user_id", row, "resolution=merge-duplicates")
        } catch (e: SupaError) {
            // pe server a rămas unul mai vechi, poate cu termene debifate de atunci sau pentru codul dinainte
            if (e.refused && account == uid) remove(uid)
            throw e
        }
        if (!same(uid, code)) { again = true; return false }
        own(uid, own(uid) - ANY, there = true)
        mark = null
        sent = packet
        return true
    }

    /** `false` = rândul nostru nu e în grup. */
    private suspend fun read(uid: String, code: String, k: FamilyCrypto.Keys): Boolean {
        val rows = (supa.rest("GET", "family_blobs?group_hash=eq.${k.h}&select=user_id,blob", null, null) as? JsonArray ?: throw SupaError(200, null)).filterIsInstance<JsonObject>()
        val others = withContext(Dispatchers.Default) { rows.filter { it.text("user_id") != uid }.mapNotNull { r -> FamilyCrypto.decrypt(k, r.text("blob"))?.let { Family.member(r.text("user_id"), it) } } }
        if (!same(uid, code)) { again = true; return true }
        _members.value = others
        return rows.any { it.text("user_id") == uid }
    }

    private fun JsonElement.text(key: String) = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private suspend fun remove(uid: String) {
        val own = own(uid)
        // fără nicio amprentă, de aici nu a plecat nimic: rândul, dacă există, nu e al nostru
        if (own.isNotEmpty()) supa.rest("DELETE", "family_blobs?user_id=eq.$uid" + if (ANY in own) "" else "&group_hash=in.(${own.joinToString(",")})", null, null)
        sent = null
        if (supa.session.value?.userId == uid) own(uid, own - ANY, there = false) // sesiune încheiată între timp: cererea a plecat fără cont și nu a șters nimic
    }

    private fun failed(e: Exception) {
        pull = true
        if (account == null) return
        if (code != null) _status.value = if (mark == LOST) Status.Elsewhere else Status.Failed
        retry?.cancel()
        if (e is SupaError && e.refused) return // același pachet ar fi refuzat la fel; se reia la o schimbare sau la revenirea în aplicație
        held = e is SupaError && e.busy
        val wait = retryPause(failures++)
        retry = scope.launch { delay(wait); held = false; if (visible() || unsent()) run() }
    }

    private fun unsent(): Boolean = account?.let { uid -> if (fam == null) there(uid) else code != null && packet() != sent } == true

    private val SupaError.refused get() = status in 400..499 && status != 401 && !busy

    private companion object {
        const val SEND_MS = 1_500L
        const val MAX = 400_000
        const val ROW = "row."
        const val OWN = "own."
        const val ANY = "*"
        const val MARK = "mark"
        const val CHOSEN = "chosen"
        const val LOST = "lost"
    }
}
