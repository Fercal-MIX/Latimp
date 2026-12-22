package ro.latimp.app.account

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import ro.latimp.app.R
import ro.latimp.app.agenda.truthy
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.SupaError
import ro.latimp.app.cloud.SyncInfo
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.app.data.AppState
import ro.latimp.core.Sync

/** Ce arată foaia contului (`AC.m` din q5c). [Choose]: câte termene are fiecare parte. */
sealed interface Step {
    data object Start : Step
    data object Code : Step
    data object Me : Step
    data class Choose(val cloud: Int, val phone: Int) : Step
}

/** Un mesaj din resurse; [n] = secundele de așteptat, unde textul le cere. */
data class Msg(@StringRes val id: Int, val n: Int = 0)

/**
 * Contul (`sbSend`, `sbVerify`, `sbJoin`, `sbPick`, `acctOut`, `acctDel` din q7s). Stă în ViewModel, deci foaia supraviețuiește rotirii; totul rulează pe firul principal.
 *
 * Regula de siguranță: `acct` se scrie în agendă abia la sfârșitul conectării, iar [CloudSync] nu face nimic fără el. De la cod până la alegere (și dacă aplicația
 * e oprită între timp) există deci o sesiune fără `acct`: nu pleacă și nu se suprascrie nimic, iar [open] continuă conectarea de unde a rămas.
 */
class AccountFlow(private val app: AppState, private val supa: Supa, private val sync: CloudSync, private val scope: CoroutineScope, private val prefs: SharedPreferences, private val now: () -> Long) {
    enum class Confirm { Out, Delete }

    var step by mutableStateOf<Step?>(null); private set // `null` = foaia e închisă
    var email by mutableStateOf("")
    var code by mutableStateOf("")
    var age by mutableStateOf(false)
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

    private fun acct() = app.state.value["acct"] as? JsonObject
    private fun JsonElement?.mail() = ((this as? JsonObject)?.get("e") as? JsonPrimitive)?.contentOrNull.orEmpty()
    /** Codul a fost acceptat pentru [email], dar conectarea nu s-a încheiat. */
    private fun pending() = acct() == null && supa.session.value?.email.equals(email, ignoreCase = true)

    fun open() {
        if (!app.canWrite.value) return
        val acct = acct()
        line = null; confirm = null; code = ""
        age = truthy(app.state.value["age16"])
        email = (acct?.mail() ?: supa.session.value?.email).orEmpty()
        step = if (acct != null && sync.info.value.status != SyncStatus.Expired) Step.Me else Step.Start
        if (pending()) run(R.string.sync_checking) { join() }
    }

    /** „Altă adresă”. */
    fun back() { line = null; step = Step.Start }

    /** Închisă înainte de sfârșitul conectării (și fără o cerere în lucru), foaia o anulează: sesiunea se încheie, agenda și contul expirat rămân cum erau. */
    fun close() {
        step = null
        if (busy == null && acct() == null && supa.session.value != null) run(R.string.sync_checking) { choice = null; supa.signOut(localOnly = true); restore() }
    }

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
        if (pending()) return run(R.string.sync_checking) { join() }
        val wait = ceil((nextAt - now()) / 1000.0).toInt()
        if (wait in 1..60) return fail(R.string.acc_wait, wait) // mai mult = ceasul telefonului a fost dat înapoi
        run(R.string.acc_sending) {
            try {
                supa.sendCode(email)
            } catch (e: SupaError) {
                return@run fail(when {
                    e.code == "captcha_failed" -> R.string.acc_captcha
                    e.status == 429 -> R.string.acc_too_many
                    e.status == 0 -> R.string.acc_send_offline
                    else -> R.string.acc_send_failed
                })
            }
            nextAt = now() + 60_000
            code = ""; step = Step.Code
            if (again) said.trySend(R.string.acc_resent)
        }
    }

    fun verify() {
        if (busy != null) return
        if (pending()) return run(R.string.sync_checking) { join() }
        if (code.length < 6) return fail(R.string.acc_code_short)
        run(R.string.sync_checking) {
            // și un cont expirat iese din agendă înainte de sesiunea nouă, altfel sincronizarea ar porni înaintea alegerii
            val expired = acct()
            if (expired != null) { before = expired; setAcct(JsonNull) }
            try {
                supa.verify(email, code)
            } catch (e: SupaError) {
                if (expired != null) restore()
                return@run fail(if (e.status == 0) R.string.acc_check_offline else if (e.status == 429 || e.status >= 500) R.string.acc_check_failed else R.string.acc_code_bad)
            }
            join()
        }
    }

    /**
     * `sbJoin`: ce agendă rămâne. Un cont expirat, conectat din nou cu aceeași adresă și sincronizat deja de pe acest telefon, nu întreabă: cele două părți se unesc față de ultima
     * versiune comună, ca la orice sincronizare. O citire eșuată nu înseamnă „cont gol” (pe site da): conectarea rămâne neîncheiată și se poate relua.
     */
    private suspend fun join() {
        val row = try {
            if (before != null && before.mail().equals(supa.session.value?.email, ignoreCase = true) && sync.hasBase()) return finish(R.string.acc_in_saved)
            sync.remote()
        } catch (e: IOException) {
            if (supa.session.value == null) restore()
            return fail(if ((e as? SupaError)?.status == 0) R.string.acc_check_offline else R.string.acc_check_failed)
        }
        val cloud = Sync.realCount(row?.second)
        val phone = Sync.realCount(app.state.value)
        when {
            // Fără termene în cont: baza goală face ca prima sincronizare să unească. Site-ul înlocuiește aici tot ce e în cont, deci și mașinile.
            row == null || cloud == 0 -> finish(R.string.acc_in_saved, Sync.Base(0, null))
            phone == 0 -> takeCloud(row)
            else -> { choice = row; step = Step.Choose(cloud, phone) }
        }
    }

    /** `sbPick`. „Păstrează agenda de pe telefon”: baza e cea din cont, deci diferențele pleacă toate de aici. */
    fun pick(fromCloud: Boolean) {
        val row = choice ?: return
        if (fromCloud) takeCloud(row) else finish(R.string.acc_in_phone, Sync.Base(row.first, row.second))
    }

    /** Agenda din cont, cu ce e doar al acestui telefon: codul familiei (cheia de criptare, nu ajunge în cont) și data confirmării vârstei. */
    private fun takeCloud(row: Pair<Long, JsonObject>) {
        val s = app.state.value
        val p = Sync.pulled(JsonObject(mapOf("fam" to (s["fam"] ?: JsonNull))), Sync.Base(-1, null), row.first, row.second, now())!! // `null` doar la aceeași versiune
        val confirmed = s["age16"]?.takeIf { !truthy(p.state["age16"]) }
        finish(R.string.acc_in_cloud, p.base, if (confirmed == null) p.state else JsonObject(p.state + ("age16" to confirmed)))
    }

    /** `sbDone`: de aici sincronizarea e pornită. Fără [base] rămâne cea de pe telefon. */
    private fun finish(@StringRes msg: Int, base: Sync.Base? = null, state: JsonObject? = null) {
        val e = supa.session.value?.email.orEmpty().ifEmpty { email }.lowercase()
        val acct = buildJsonObject { put("p", "email"); put("e", e); put("n", ""); put("at", now()); put("v", true) }
        app.update { cur -> JsonObject((state ?: cur) + ("acct" to acct)) }
        base?.let(sync::keepBase)
        before = null; choice = null; step = null
        said.trySend(msg)
        sync.kick()
    }

    fun signOut() {
        if (!confirmed(Confirm.Out)) return
        run(R.string.sync_checking) {
            supa.signOut(localOnly = false)
            leave(R.string.acc_signed_out) { JsonObject(it + ("acct" to JsonNull)) }
        }
    }

    fun delete() {
        if (!confirmed(Confirm.Delete)) return
        if (supa.session.value == null) return open() // expirată cât foaia era deschisă
        run(R.string.sync_checking) {
            try {
                supa.function("delete-account", JsonObject(emptyMap()))
            } catch (e: SupaError) {
                return@run fail(when {
                    e.code == "active_subscription" -> R.string.acc_del_store
                    e.code == "active_subscription_web" -> R.string.acc_del_web
                    e.status == 0 -> R.string.acc_del_offline
                    else -> R.string.acc_del_failed
                })
            }
            supa.signOut(localOnly = true)
            leave(R.string.acc_deleted) { s ->
                JsonObject(buildMap {
                    putAll(s)
                    put("acct", JsonNull); put("fam", JsonNull); put("stats", JsonPrimitive(false))
                    (s["inv"] as? JsonObject)?.let { put("inv", JsonNull); put("pro", JsonPrimitive(truthy(it["was"]))) } // accesul prin invitație era al contului
                })
            }
        }
    }

    private fun confirmed(c: Confirm): Boolean {
        if (busy != null) return false
        line = null
        return (confirm == c).also { confirm = c }
    }

    /** După încheierea sesiunii, altfel o sincronizare în lucru ar scrie baza la loc. */
    private fun leave(@StringRes msg: Int, f: (JsonObject) -> JsonObject) {
        app.update(f)
        sync.clear()
        step = null
        said.trySend(msg)
    }

    private fun setAcct(a: JsonElement) = app.adopt(JsonObject(app.state.value + ("acct" to a)))
    private fun restore() { before?.let(::setAcct); before = null }

    /** Eroarea apare în foaie; dacă foaia a fost închisă între timp, în insulă. */
    private fun fail(@StringRes id: Int, n: Int = 0) { if (step == null) said.trySend(id) else line = Msg(id, n) }

    private fun run(@StringRes label: Int, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label; line = null
        scope.launch { try { block() } finally { busy = null } }
    }

    private companion object {
        val EMAIL = Regex("^[^\\s@]{1,64}@[^\\s@]{1,190}\\.[a-z]{2,}$") // `EMRE` (q5c)
    }
}
