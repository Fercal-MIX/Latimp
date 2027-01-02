package ro.latimp.app.account

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.IOException
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import ro.latimp.app.R
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.truthy
import ro.latimp.app.attach.Attachments
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.SupaError
import ro.latimp.app.cloud.SyncInfo
import ro.latimp.app.data.AppState
import ro.latimp.core.Family
import ro.latimp.core.Leisure
import ro.latimp.core.LtState
import ro.latimp.core.Sync

/** Ce arată foaia contului (`AC.m` din q5c). [Choose]: câte termene are fiecare parte. */
sealed interface Step {
    data object Start : Step
    data object Code : Step
    data object Me : Step
    /** Codul a fost acceptat, dar aplicația a fost oprită înainte de sfârșitul conectării: se încheie doar cu o atingere. */
    data object Resume : Step
    data class Choose(val cloud: Int, val phone: Int) : Step
}

/** Mesajul din foaie; [n] = secundele de așteptat, unde textul le cere, [bad] = eroare. */
data class Msg(@StringRes val id: Int, val n: Int = 0, val bad: Boolean = true)

/**
 * Contul (`sbSend`, `sbVerify`, `sbJoin`, `sbPick`, `acctOut`, `acctDel` din q7s). Stă în ViewModel, deci foaia supraviețuiește rotirii; totul rulează pe firul principal.
 *
 * Regula de siguranță: `acct` se scrie în agendă abia la sfârșitul conectării, iar [CloudSync] nu face nimic fără el. De la cod până la alegere (și dacă aplicația
 * e oprită între timp) există deci o sesiune fără `acct`: nu pleacă și nu se suprascrie nimic, iar [open] continuă conectarea de unde a rămas, fără să o încheie singură.
 *
 * [prefs] ține doar ce trebuie să treacă de oprirea aplicației: adresa și ora ultimului cod trimis (nu codul), și ora la care s-a cerut ștergerea contului, cât nu a venit un răspuns sigur.
 */
class AccountFlow(private val app: AppState, private val supa: Supa, private val sync: CloudSync, private val scope: CoroutineScope, private val prefs: SharedPreferences,
    private val ending: suspend (suspend () -> Unit) -> Unit = { it() }, // în jurul sfârșitului sesiunii: `AppCore.ending`, ca memento-urile contului să nu mai vină pe acest telefon și familia să nu mai vadă ce distribuia
    private val files: Attachments? = null,
    private val now: () -> Long,
) {
    enum class Confirm { Out, Delete }

    var step by mutableStateOf<Step?>(null); private set // `null` = foaia e închisă
    var email by mutableStateOf("")
    var code by mutableStateOf("")
    var age by mutableStateOf(false)
    var why by mutableIntStateOf(R.string.acc_why); private set
    var line by mutableStateOf<Msg?>(null); private set
    /** Cererea în lucru, ca text pentru butonul principal; cât timp există, nicio altă atingere nu trimite nimic. */
    var busy by mutableStateOf<Int?>(null); private set
    /** Prima atingere pe „Deconectează-te” sau „Șterge contul”. */
    var confirm by mutableStateOf<Confirm?>(null); private set

    val info: StateFlow<SyncInfo> get() = sync.info
    private val said = Channel<Int>(Channel.BUFFERED) // un mesaj venit în timpul rotirii așteaptă ecranul nou
    /** Mesajele pentru insulă. */
    val messages: Flow<Int> = said.receiveAsFlow()

    private var nextAt = 0L // `SBT`: când se poate cere alt e-mail
    private var before: JsonElement? = null // contul expirat, pus înapoi dacă noua conectare se anulează
    private var choice: Pair<Long, JsonObject>? = null
    private var closed = false // foaia a fost închisă cât cererea era în lucru, chiar dacă a fost redeschisă între timp
    private val guard = TapGuard(now) // o atingere dublă din greșeală nu confirmă

    init {
        // Contul s-a sincronizat mult după cererea de ștergere, deci nu s-a șters. Mai devreme nu e sigur: serverul poate lucra încă la ea.
        sync.onRow = { asked -> if (deleting() && asked - prefs.getLong(DELETING, 0) > DELETE_MS) prefs.edit { remove(DELETING) } }
    }

    private fun acct() = app.state.value["acct"] as? JsonObject
    private fun JsonElement?.mail() = ((this as? JsonObject)?.get("e") as? JsonPrimitive)?.contentOrNull.orEmpty()
    /** Codul a fost acceptat pentru [email], dar conectarea nu s-a încheiat. */
    private fun pending() = unfinished() && supa.session.value?.email.equals(email, ignoreCase = true)
    /** Între codul acceptat și sfârșitul conectării. */
    private fun unfinished() = acct() == null && supa.session.value != null
    /** S-a cerut ștergerea contului și nu a venit un răspuns sigur. */
    private fun deleting() = prefs.contains(DELETING)
    /** Contul de acum e chiar cel expirat de pe telefon. */
    private fun sameAccount() = before != null && before.mail().equals(supa.session.value?.email, ignoreCase = true)
    /** Un cont a cărui sesiune nu mai e valabilă: se poate doar deconecta sau conecta din nou. */
    val expired: Boolean get() = acct() != null && !sync.signedIn

    /** [why]: de ce e nevoie de cont, când foaia vine din altă parte (`needAcct`). */
    fun open(@StringRes why: Int = R.string.acc_why) {
        if (!app.canWrite.value) return
        this.why = why
        val acct = acct()
        line = null; confirm = null; code = ""
        age = truthy(app.state.value["age16"])
        email = (acct?.mail() ?: supa.session.value?.email).orEmpty()
        step = if (acct != null && !expired) Step.Me else Step.Start
        if (step == Step.Me) return
        // oprită între cod și alegere; cu o cerere în lucru, conectarea tocmai se anulează
        if (pending() && busy == null) { step = Step.Resume; return run(R.string.sync_checking) { join(ask = true) } }
        if (expired && deleting()) { line = Msg(R.string.acc_del_unsure, bad = false); return }
        val sent = prefs.getLong(SENT, 0)
        if (now() - sent in 0 until CODE_MS) { email = prefs.getString(ADDRESS, null) ?: return; nextAt = sent + RESEND_MS; step = Step.Code } // codul trimis e încă bun
    }

    /** „Altă adresă”. */
    fun back() { line = null; confirm = null; step = Step.Start; forgetCode() }

    /** Închisă înainte de sfârșitul conectării, foaia o anulează, imediat sau când se termină cererea în lucru ([run]). */
    fun close() {
        step = null
        if (busy != null) closed = true else if (unfinished()) run(R.string.sync_checking) { cancel() } else { choice = null; restore() } // sesiune refuzată cu alegerea deschisă: nu mai e nimic de anulat, dar contul expirat trebuie pus la loc
    }

    /** Sesiunea se încheie; agenda și contul expirat rămân cum erau. */
    private suspend fun cancel() {
        choice = null
        supa.signOut(localOnly = true)
        restore()
        if (step != null) step = Step.Start // redeschisă între timp; codul a fost folosit
    }

    /** „Conectează-te” din [Step.Resume]. */
    fun resume() = run(R.string.sync_checking) { join() }

    /** Cererea codului; [again] = „Trimite alt e-mail”. */
    fun send(again: Boolean = false) {
        if (busy != null) return
        if (!again) {
            email = email.trim().lowercase()
            if (!EMAIL.matches(email)) return fail(R.string.acc_bad_email)
            // GDPR art. 8 (România: 16 ani): se păstrează doar data confirmării
            if (!age) return fail(R.string.acc_age_needed)
            app.update { s -> if (!truthy(s["age16"])) JsonObject(s + ("age16" to JsonPrimitive(now()))) else null }
        }
        if (pending()) return run(R.string.sync_checking) { join(ask = true) }
        val wait = ceil((nextAt - now()) / 1000.0).toInt()
        if (wait in 1..60) return fail(R.string.acc_wait, wait) // mai mult = ceasul telefonului a fost dat înapoi
        val to = email // foaia poate fi redeschisă cât se trimite
        run(R.string.acc_sending) {
            try {
                supa.sendCode(to)
            } catch (e: SupaError) {
                return@run fail(when {
                    e.code == "captcha_failed" -> R.string.acc_captcha
                    e.status == 429 -> R.string.acc_too_many
                    e.status == 0 -> R.string.acc_send_offline
                    else -> R.string.acc_send_failed
                })
            }
            prefs.edit { putString(ADDRESS, to); putLong(SENT, now()) }
            email = to
            nextAt = now() + RESEND_MS
            code = ""
            if (step != null) step = Step.Code // închisă între timp, rămâne închisă; [open] duce la cod
            if (again) say(Msg(R.string.acc_resent, bad = false))
        }
    }

    fun verify() {
        if (busy != null) return
        if (pending()) return run(R.string.sync_checking) { join() }
        if (code.length < 6) return fail(R.string.acc_code_short)
        run(R.string.sync_checking) {
            // și un cont expirat iese din agendă înainte de sesiunea nouă, altfel sincronizarea ar porni înaintea alegerii
            val expired = acct()
            if (expired != null) { before = expired; app.adopt(without(app.state.value)) }
            try {
                supa.verify(email, code)
            } catch (e: SupaError) {
                if (expired != null) restore()
                return@run fail(if (e.status == 0) R.string.acc_check_offline else if (e.status == 429 || e.status >= 500) R.string.acc_check_failed else R.string.acc_code_bad)
            }
            forgetCode()
            join()
        }
    }

    /**
     * `sbJoin`: ce agendă rămâne. Un cont expirat, conectat din nou cu aceeași adresă și sincronizat deja de pe acest telefon, nu întreabă: cele două părți se unesc față de ultima
     * versiune comună, ca la orice sincronizare. O citire eșuată nu înseamnă „cont gol” (pe site da): conectarea rămâne neîncheiată și se poate relua.
     * Dacă foaia a fost închisă între timp, nu se încheie nimic. [ask]: utilizatorul nu tocmai a cerut conectarea, deci sfârșitul ei așteaptă o atingere în [Step.Resume].
     */
    private suspend fun join(ask: Boolean = false) {
        if (closed) return
        val row = try {
            if (sameAccount() && sync.hasBase()) { if (!closed) { if (ask) step = Step.Resume else finish(R.string.acc_in_saved) }; return }
            sync.remote()
        } catch (e: IOException) {
            if (supa.session.value == null) return refused()
            if (closed) return
            return fail(if ((e as? SupaError)?.status == 0) R.string.acc_check_offline else R.string.acc_check_failed)
        }
        if (closed) return
        val cloud = Sync.realCount(row?.second)
        val here = Sync.realCount(app.state.value)
        when {
            row != null && cloud > 0 && here > 0 -> { choice = row; step = Step.Choose(cloud, here) }
            ask -> step = Step.Resume
            // Fără termene în cont: prima sincronizare unește. Baza e starea nouă, nu nimic: altfel și ce nu s-a atins niciodată pe telefon ar acoperi ce e în cont. La același element câștigă telefonul: cine s-a deconectat, a schimbat ceva și s-a conectat la loc nu-și pierde schimbarea. Site-ul înlocuiește aici tot ce e în cont.
            row == null || cloud == 0 -> { val s = phone(); finish(R.string.acc_in_saved, Sync.Base(0, LtState.fresh()), if (row == null) s else JsonObject(s + Leisure.joined(s, row.second))) }
            else -> takeCloud(row)
        }
    }

    /** `sbPick`. „Păstrează agenda de pe telefon”: baza e cea din cont, deci diferențele pleacă toate de aici. */
    fun pick(fromCloud: Boolean) {
        val row = choice ?: return
        if (supa.session.value == null) return refused() // închisă cât alegerea era deschisă: nu s-ar mai salva nimic
        if (fromCloud) takeCloud(row, join = false) else { files?.replaced(row.second); finish(R.string.acc_in_phone, Sync.Base(row.first, row.second)) }
    }

    /** Serverul a închis sesiunea înainte de sfârșitul conectării: se ia de la capăt, cu adresa. */
    private fun refused() {
        restore()
        if (closed) return
        choice = null; step = Step.Start
        say(Msg(R.string.sync_expired))
    }

    /** Agenda din cont, cu data confirmării vârstei de aici și, cu [join], cu ce s-a scris pe telefon fără niciun termen. Codul familiei (cheia de criptare, nu ajunge în cont) rămâne doar la același cont: altfel termenele acestuia ar ajunge la familia celuilalt. */
    private fun takeCloud(row: Pair<Long, JsonObject>, join: Boolean = true) {
        val s = app.state.value
        val p = Sync.pulled(JsonObject(mapOf("fam" to (s["fam"]?.takeIf { sameAccount() || it.mail().equals(supa.session.value?.email, ignoreCase = true) } ?: JsonNull))), Sync.Base(-1, null), row.first, row.second, now())!! // `null` doar la aceeași versiune
        val confirmed = s["age16"]?.takeIf { !truthy(p.state["age16"]) }
        val added: Map<String, JsonElement> = if (join) Leisure.joined(p.state, if (p.state["fam"] is JsonObject) s else Family.left(s)) else emptyMap() // fără cod, nici bifele familiei de dinainte nu trec
        finish(R.string.acc_in_cloud, p.base, JsonObject(p.state + added + listOfNotNull(confirmed?.let { "age16" to it })))
    }

    private fun address() = supa.session.value?.email.orEmpty().ifEmpty { email }.lowercase()
    /** Agenda de pe telefon, cum poate ajunge în contul conectat: familia altui cont nu trece la acesta. */
    private fun phone() = app.state.value.let { s -> val owner = s["fam"].mail(); if (owner.isEmpty() || owner.equals(address(), ignoreCase = true)) s else Family.left(s) }

    /** `sbDone`: de aici sincronizarea e pornită. Fără [base] rămâne cea de pe telefon. */
    private fun finish(@StringRes msg: Int, base: Sync.Base? = null, state: JsonObject = phone()) {
        val e = address()
        val acct = buildJsonObject { put("p", "email"); put("e", e); put("n", ""); put("at", now()); put("v", true) }
        app.update { JsonObject(state + ("acct" to acct)) }
        base?.let(sync::keepBase)
        before = null; choice = null; step = null
        prefs.edit { clear() }
        said.trySend(msg)
        sync.kick()
    }

    /** Merge și cu sesiunea expirată. După o ștergere rămasă fără răspuns termină și curățenia ei, oricare ar fi starea sesiunii. */
    fun signOut() {
        if (!confirmed(Confirm.Out)) return
        val deleted = deleting()
        run(R.string.sync_checking) { withContext(NonCancellable) { ending { supa.signOut(localOnly = false) }; leave(R.string.acc_signed_out, deleted) } } // confirmată, se termină și dacă ecranul dispare
    }

    fun delete() {
        if (!confirmed(Confirm.Delete)) return
        if (expired) return open() // expirată cât foaia era deschisă
        val asked = deleting() // o încercare de dinainte a rămas fără răspuns
        run(R.string.sync_checking) {
            if (files?.stop() == false) return@run fail(R.string.acc_del_failed)
            prefs.edit(commit = true) { putLong(DELETING, now()) } // pe disc înaintea cererii: aplicația poate fi oprită până vine răspunsul
            try {
                supa.function("delete-account", JsonObject(emptyMap()))
            } catch (e: SupaError) {
                val refused = supa.session.value == null
                // contul există sigur: fie funcția a refuzat, fie sesiunea era deja închisă la prima încercare
                if (e.status == 409 || e.code == "delete_failed" || (refused && !asked)) prefs.edit { remove(DELETING) }
                if (refused) {
                    if (step != null) open()
                    return@run say(if (asked) Msg(R.string.acc_del_unsure, bad = false) else Msg(R.string.sync_expired))
                }
                return@run fail(when {
                    e.code == "active_subscription" -> R.string.acc_del_store
                    e.code == "active_subscription_web" -> R.string.acc_del_web
                    e.status == 0 -> R.string.acc_del_offline
                    else -> R.string.acc_del_failed
                })
            }
            withContext(NonCancellable) { ending { supa.forget() }; app.adopt(withoutDocs(app.state.value)); leave(R.string.acc_deleted, deleted = true) }
        }
    }

    private fun confirmed(c: Confirm): Boolean {
        if (busy != null || !guard.allow(c.name)) return false
        line = null
        return (confirm == c).also { confirm = c }
    }

    /** După încheierea sesiunii, altfel o sincronizare în lucru ar scrie baza la loc. */
    private fun leave(@StringRes msg: Int, deleted: Boolean) {
        app.update { s ->
            JsonObject(buildMap {
                putAll(if (deleted) Family.left(s) else without(s))
                put("acct", JsonNull)
                if (deleted) {
                    put("stats", JsonPrimitive(false))
                    (s["inv"] as? JsonObject)?.let { put("inv", JsonNull); put("pro", JsonPrimitive(truthy(it["was"]))) } // accesul prin invitație era al contului
                }
            })
        }
        sync.clear()
        prefs.edit { clear() }
        step = null
        said.trySend(msg)
    }

    /** Contul șters sigur: fișierele nu mai există. Prin `adopt`, ca să nu rămână notate pentru ștergere la un cont care nu mai e. */
    private fun withoutDocs(s: JsonObject) = (s["items"] as? JsonArray)?.let { a -> JsonObject(s + ("items" to JsonArray(a.map { if (it is JsonObject) JsonObject(it - "att") else it }))) } ?: s

    /** Fără cont în agendă. Codul familiei rămâne, dar ține minte al cui e (`e`, adresa): alt cont nu îl moștenește. */
    private fun without(s: JsonObject): JsonObject {
        val fam = s["fam"] as? JsonObject; val e = s["acct"].mail()
        val kept = if (fam == null || e.isEmpty()) s else JsonObject(s + ("fam" to JsonObject(fam + ("e" to JsonPrimitive(e)))))
        return JsonObject(kept + ("acct" to JsonNull))
    }

    private fun setAcct(a: JsonElement) = app.adopt(JsonObject(app.state.value + ("acct" to a)))
    private fun restore() { before?.let(::setAcct); before = null }
    private fun forgetCode() = prefs.edit { remove(ADDRESS); remove(SENT) }

    /** În foaie, pentru că sub ea insula e întunecată; dacă foaia a fost închisă între timp, în insulă. */
    private fun say(m: Msg) { if (step == null) said.trySend(m.id) else line = m }
    private fun fail(@StringRes id: Int, n: Int = 0) = say(Msg(id, n))

    private fun run(@StringRes label: Int, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label; line = null; closed = false
        scope.launch { try { block(); if (closed && unfinished()) cancel() } finally { busy = null } }
    }

    private companion object {
        const val RESEND_MS = 60_000L
        const val CODE_MS = 3_600_000L // cât e bun un cod Supabase, dacă nu e schimbat în proiect; un cod refuzat se cere din nou
        const val ADDRESS = "email"
        const val SENT = "sent"
        const val DELETING = "deletingAt" // ora cererii
        const val DELETE_MS = 600_000L // mai mult decât poate rula funcția de ștergere
        val EMAIL = Regex("^[^\\s@]{1,64}@[^\\s@]{1,190}\\.[a-z]{2,}$") // `EMRE` (q5c)
    }
}
