package ro.latimp.app.lock

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.math.ceil
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ro.latimp.app.AppCore
import ro.latimp.app.R
import ro.latimp.app.account.Msg
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.cloud.SupaError

/**
 * „Am uitat PIN-ul” (`lockForgot`, `lockSend`, `lockVerify`, `lockWipe`, q5c): codul pe e-mailul contului sau ștergerea datelor de pe telefon.
 * O singură dată pe proces, în [AppCore] și în scope-ul lui: un cod folosit sau o ștergere confirmată se termină și dacă ecranul dispare. Pe firul principal, după [AppCore.ready].
 * [prefs] ține doar ora ultimului cod trimis: dacă aplicația e oprită cât se citește e-mailul, la redeschidere se ajunge la câmpul codului.
 */
class Reset(private val core: AppCore, prefs: () -> SharedPreferences, private val now: () -> Long) {
    enum class Step { ASK, CODE }

    var step by mutableStateOf<Step?>(null); private set // `null` = se cere PIN-ul
    var code by mutableStateOf("")
    /** Cu [Msg.n]: secundele până la alt cod. */
    var line by mutableStateOf<Msg?>(null); private set
    var busy by mutableStateOf(false); private set
    /** Prima apăsare pe „Șterge datele de pe telefon”. */
    var sure by mutableStateOf(false); private set
    private val said = Channel<Int>(Channel.BUFFERED)
    /** Mesajele pentru insulă. */
    val messages: Flow<Int> = said.receiveAsFlow()

    private val prefs by lazy(prefs)
    private val guard = TapGuard(now) // o atingere dublă din greșeală nu confirmă
    /** Adresa contului; `null` = fără cont. */
    val mail: String? get() = ((core.app.state.value["acct"] as? JsonObject)?.get("e") as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }

    fun open() {
        line = null; sure = false; code = ""
        step = if (mail != null && now() - prefs.getLong(SENT, 0) in 0 until CODE_MS) Step.CODE else Step.ASK
    }

    fun close() { step = null }

    fun send() {
        val to = mail ?: return
        val again = step == Step.CODE
        val wait = ceil((prefs.getLong(SENT, 0) + RESEND_MS - now()) / 1000.0).toInt()
        if (wait in 1..60) { line = Msg(0, wait); return } // mai mult = ceasul telefonului a fost dat înapoi
        run {
            try {
                core.supa.sendCode(to, create = false)
            } catch (e: SupaError) {
                return@run fail(when {
                    e.code == "captcha_failed" -> R.string.acc_captcha
                    e.status == 429 -> R.string.lock_code_many
                    e.status == 0 -> R.string.lock_code_offline
                    else -> R.string.lock_code_failed
                })
            }
            prefs.edit { putLong(SENT, now()) }
            code = ""
            if (step != null) step = Step.CODE // închisă între timp, rămâne închisă; [open] duce la cod
            if (again) line = Msg(R.string.lock_code_resent, bad = false)
        }
    }

    /** Întâi se știe al cui e codul, abia apoi se schimbă ceva: codul altui cont nu atinge nici sesiunea, nici PIN-ul. */
    fun verify() {
        val to = mail ?: return
        if (code.length < 6) return fail(R.string.acc_code_short)
        run {
            try {
                val owner = core.sync!!.owner()
                core.supa.verify(to, code) { if (owner != null) it.userId == owner else it.email.equals(to, ignoreCase = true) }
            } catch (e: SupaError) {
                return@run fail(if (e.status == 0) R.string.acc_check_offline else if (e.status == 429 || e.status >= 500) R.string.acc_check_failed else R.string.acc_code_bad)
            }
            if (runCatching { core.lock.clear() }.isFailure) return@run fail(R.string.lock_not_saved)
            code = ""; step = null
            prefs.edit { clear() }
            said.trySend(R.string.lock_cleared)
            core.wake() // cu sesiunea nouă, un cont expirat se sincronizează iar
        }
    }

    fun wipe() {
        if (busy || !guard.allow("wipe")) return
        if (!sure) { sure = true; line = null; return }
        run { if (!core.wipe()) { sure = false; fail(R.string.lock_wipe_failed) } } // reușită, sistemul închide aplicația
    }

    private fun fail(id: Int) { line = Msg(id) }

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; line = null
        core.scope.launch { try { block() } finally { busy = false } }
    }

    private companion object {
        const val SENT = "sent"
        const val RESEND_MS = 60_000L
        const val CODE_MS = 3_600_000L // cât e bun un cod Supabase, ca în `AccountFlow`
    }
}
