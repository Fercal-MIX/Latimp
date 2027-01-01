package ro.latimp.app.remind

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.google.android.gms.tasks.Task
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import ro.latimp.app.AppCore
import ro.latimp.app.LatimpApp
import ro.latimp.app.agenda.truthy
import ro.latimp.app.cloud.SupaError
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.core.Reminders
import ro.latimp.core.Reminders.Reminder

/** Adresa telefonului la Firebase. */
interface TokenSource {
    suspend fun token(): String
    suspend fun delete()
}

/** [code]: numai un cod cunoscut. Mesajul primit de la Firebase nu merge mai departe: ar putea conține tokenul. */
class TokenError(val code: String) : Exception("Firebase $code")

/** Ce a primit serverul la ora [at]: [list], fără ce era până la [near], unde contează doar ce avea deja. */
internal class Accepted(private val list: List<Reminder>, private val at: Instant, private val near: Instant) {
    /** Cu ce avea sau trimisese deja, din [before]: cele trecute se țin minte o zi, iar cele cu termene, până trec termenele, ca „prea aproape” să nu plece din nou. */
    fun over(before: List<Reminder>): List<Reminder> {
        val today = at.atZone(ZoneId.systemDefault()).toLocalDate().toString()
        return before.filter { r -> r.at <= near && (r.at > at.minus(Duration.ofDays(1)) || r.items.any { it.due >= today }) } + list.filter { it.at > near }
    }
}

/**
 * Memento-urile de la server (q7p, q9n): îi trimite programul făcut de [Scheduler] și îi spune unde e telefonul. Totul pe firul principal, un singur lucru odată ([work]).
 *
 * Serverul are un singur program pe cont, făcut de cine a scris ultimul, și nu ne spune când îl înlocuiește altcineva sau când uită tokenul: ce am trimis se retrimite după [FRESH], oricum ar fi.
 *
 * Ordinea: agenda la zi cu contul, programul, abia apoi înregistrarea. Telefonul e [linked] după toate trei, iar [Scheduler] sună în continuare de aici ce nu e în evidența lui cu ce are serverul (`Book.sent`).
 * Când nu mai are voie să fie legat (oprit, deconectat, sesiune refuzată, oprit din panou), alarmele locale pornesc întâi, apoi pleacă tokenul: rândul de pe server și cel de la Firebase.
 *
 * [prefs]: tokenurile pe care serverul le poate avea ([TOKENS]), contul legat ([ACCOUNT]), o ștergere la Firebase încă nereușită ([WIPE]) și contul al cărui program l-am pus noi ([PLAN]).
 */
class PushLink(private val core: AppCore, private val tokens: TokenSource, private val prefs: SharedPreferences) {
    private class Plan(val list: List<Reminder>, val state: JsonObject, val at: Instant)
    private class Sent(val account: String, val list: List<Reminder>, val mail: Boolean, val accepted: Accepted, val at: Instant)

    private val _active = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)
    /** Memento-urile vin de la server pe acest telefon. */
    val active: StateFlow<Boolean> get() = _active
    /** De ce nu s-a legat telefonul: un cod, fără token. */
    val error: StateFlow<String?> get() = _error

    private var plan: Plan? = null // ultimul program, starea și ora ([now]) din care e făcut
    private var sent: Sent? = null // primit de server în acest proces
    private var registered: Pair<String, Instant>? = null // contul înregistrat în acest proces și când
    private var job: Job? = null
    private var again = false
    private var refreshing = false
    private var closing = false

    /** Contul conectat, același cu al agendei. */
    val account: String? get() = core.supa.session.value?.userId?.takeIf { core.sync?.signedIn == true }
    private fun asked(k: String) = truthy((core.app.state.value["nt"] as? JsonObject)?.get(k))
    private val known: Set<String> get() = prefs.getStringSet(TOKENS, null).orEmpty()
    /** Blocate din setările Androidului, serverul le-ar socoti primite: telefonul nu se leagă, iar unul legat se dezleagă. */
    private val wanted get() = account != null && core.notifier.wanted && core.notifier.allowed
    /** Setările din panou necunoscute încă (`null`) nu leagă telefonul, dar nici nu-l dezleagă. */
    private val linkable get() = wanted && core.config.fcm.value == true
    private val keeps get() = wanted && core.config.fcm.value != false

    /** Serverul trimite pe acest telefon memento-urile pe care le are de la el (`Book.sent` din [Scheduler]). */
    val linked: Boolean get() = keeps && prefs.getString(ACCOUNT, null) == account
    /** Programul are cui să-i folosească pe server: notificările (și ale altor telefoane) sau e-mailul. */
    val sharing: Boolean get() = account != null && (asked("push") || asked("mail"))
    /** Programul primit de server în acest proces. */
    internal val accepted: Accepted? get() = sent?.takeIf { it.account == account }?.accepted

    /** `latimp.fcm`, o singură dată: cu sesiunea preluată, telefonul e deja înregistrat, iar serverul are programul aplicației vechi. Fără sesiune, tokenul doar se șterge. */
    fun takeOver(old: () -> String?) {
        if (prefs.contains(TAKEN)) return
        runCatching(old).onSuccess { t ->
            prefs.edit { putBoolean(TAKEN, true); if (t != null) { putStringSet(TOKENS, setOf(t)); putString(ACCOUNT, core.supa.session.value?.userId) } }
        }
    }

    /** Ora serverului: după ea se face programul trimis, ca ceasul greșit al telefonului să nu-l atingă. Cât nu se știe (niciun răspuns în acest proces sau fără antetul `Date`), ora telefonului. */
    val now: Instant get() = core.supa.serverNow ?: AppCore.clock()
    private fun List<Reminder>.ahead() = now.let { t -> filter { it.at > t } }
    private fun fresh(at: Instant) = Duration.between(at, now).let { !it.isNegative && it < FRESH }
    private val enrolled get() = registered.let { it != null && it.first == account && fresh(it.second) }
    private fun delivered(list: List<Reminder>): Boolean {
        val s = sent?.takeIf { it.account == account && fresh(it.at) } ?: return !sharing && prefs.getString(PLAN, null) != account // golit doar dacă l-am pus noi
        return s.mail == asked("mail") && s.list.ahead() == list.ahead()
    }

    /** Mai e ceva de făcut pentru [list]. */
    fun unfinished(list: List<Reminder>): Boolean =
        prefs.contains(WIPE) && !linkable || known.isNotEmpty() && !keeps || account != null && (!delivered(list) || linkable && !enrolled)

    /** După cât se reia, cu aplicația închisă: repede cât serverul mai poate trimite pe un telefon care sună și singur, zilnic cât e legat sau a rămas ceva de făcut. */
    fun pause(list: List<Reminder>): Duration =
        if (prefs.contains(WIPE) && !linkable) Duration.ofHours(1) else if (linked || unfinished(list)) Duration.ofDays(1) else Scheduler.WINDOW

    /** Programul refăcut din [state], de la ora [at] încolo. */
    fun follow(list: List<Reminder>, state: JsonObject, at: Instant) {
        plan = Plan(list, state, at)
        _active.value = linked
        if (!linkable) _error.value = null
        if (!refreshing) kick()
    }

    /** Face ce a rămas de făcut; o eroare se reia la următoarea chemare (revenire, rețea, schimbare, alarmă). */
    fun kick() {
        if (closing || !unfinished(plan?.list ?: return)) return
        if (job?.isActive == true) { again = true; return }
        job = core.scope.launch(Dispatchers.Main) { // nu `immediate`: [job] trebuie să existe înainte să înceapă
            do { again = false; try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { failed(e) } } while (again)
        }
    }

    /** „Încearcă din nou”. */
    fun retry() { _error.value = null; kick() }

    /** Așteaptă să se termine ce e în lucru. */
    suspend fun idle() { job?.join() }

    /** Firebase a dat alt token: cel vechi nu mai primește nimic, deci până la înregistrare sună de aici. */
    fun renew(token: String) {
        if (token in known || !prefs.contains(ACCOUNT)) return
        registered = null
        prefs.edit { remove(ACCOUNT) }
    }

    /** Sfârșitul sesiunii ([end]): rândul de pe server se șterge înainte, cât mai avem voie, dar cel mult [DROP_MS], în același timp cu [others]; tokenul de la Firebase, după. */
    suspend fun drop(others: List<Job>, end: suspend () -> Unit) {
        closing = true
        job?.cancel()
        try {
            val row = if (account != null && known.isNotEmpty()) {
                registered = null
                core.scope.launch { known.forEach { remove(it) } } // separat: o cerere pornită nu se poate opri la mijloc
            } else null
            withTimeoutOrNull(DROP_MS) { row?.join(); others.joinAll() }
            end()
        } finally { closing = false; kick() }
    }

    // ---- lucrul ----

    private suspend fun work() {
        if (!core.visible) core.config.refresh() // cu ecran o face [AppCore.wake]; fără, oprirea din panou nu ar ajunge la un telefon cu aplicația închisă
        val uid = account
        if (known.isNotEmpty() && !keeps) {
            val old = known
            prefs.edit { remove(TOKENS); remove(ACCOUNT); putBoolean(WIPE, true) }
            registered = null
            refresh() // alarmele de aici, înainte de rețea
            if (uid != null) old.forEach { remove(it) }
        }
        if (prefs.contains(WIPE) && !linkable) wipe()
        if (uid != account) { again = true; return }
        if (uid == null) { sent = null; registered = null; return }
        if (delivered(plan!!.list) && (!linkable || enrolled) || !inStep(uid)) return
        if (!delivered(plan!!.list)) send(uid)
        if (linkable && !enrolled) register(uid)
        if (!delivered(plan!!.list)) again = true // programul s-a schimbat între timp; unul care nu s-a putut calcula rămâne cel dinainte, deci nu se repetă nimic
    }

    /** Programul e din starea de acum și de la ora de acum: primul dintr-un proces e făcut după ora telefonului, înainte de orice răspuns. */
    private fun current() = plan!!.let { it.state === core.app.state.value && Duration.between(it.at, now).abs() < Duration.ofMinutes(1) }

    /**
     * Programul pleacă doar dintr-o agendă la zi cu contul, altfel ar șterge memento-urile puse de alt telefon. De aceea agenda se aduce, se unește și se scrie și fără ecran;
     * ce a rămas netrimis pleacă și el. Datele nu se reînnoiesc însă aici niciodată: asta o face doar un ecran (`AppState.onResume`).
     */
    private suspend fun inStep(uid: String): Boolean {
        val sync = core.sync!!
        sync.idle()
        if (!core.visible || sync.info.value.status != SyncStatus.Saved) { sync.kick(); sync.idle() }
        if (account != uid) { again = true; return false } // sesiune refuzată: telefonul se dezleagă
        if (sync.info.value.status != SyncStatus.Saved) { explain("server: sync"); return false }
        if (!current()) refresh()
        return current()
    }

    private suspend fun send(uid: String) {
        val p = plan!!; val list = p.list; val mail = asked("mail"); val near = now.plus(KEPT)
        val taken = (core.supa.rpc("set_reminders", buildJsonObject { put("p", JsonArray(list.map { r ->
            buildJsonObject { put("at", r.at.toString()); put("title", r.title); put("body", r.body); put("tag", r.tag); put("mail", mail) }
        })) }) as? JsonPrimitive)?.intOrNull ?: 0
        // Câte rânduri a pus. Toate: programul întreg e al lui. Mai puține: peste plafonul lui restul nu are cine să le trimită, iar din următoarele minute le-a păstrat pe cele vechi;
        // acestea scad și ele numărul, atunci ultimele sună și de aici, până la trimiterea următoare.
        sent = Sent(uid, list, mail, if (taken == list.size) Accepted(list, p.at, p.at) else Accepted(list.take(taken), p.at, near), now)
        prefs.edit { if (list.isEmpty()) remove(PLAN) else putString(PLAN, uid) }
        refresh()
    }

    private suspend fun register(uid: String) {
        val t = withTimeoutOrNull(TOKEN_MS) { tokens.token() } ?: throw TokenError("TIMEOUT")
        if (t !in known) { // înainte de cerere: orice s-ar întâmpla cu ea, știm ce e de șters
            val was = linked
            prefs.edit { putStringSet(TOKENS, known + t); remove(ACCOUNT) }
            if (was) refresh() // cel vechi nu mai primește nimic
        }
        core.supa.rpc("register_fcm", buildJsonObject { put("p_token", t); put("p_platform", "android"); put("p_lang", if (core.notifier.english) "en" else "ro") })
        prefs.edit { putString(ACCOUNT, uid); remove(WIPE) }
        registered = uid to now
        _error.value = null
        refresh() // de aici tac alarmele acoperite de server
        for (old in known - t) if (remove(old)) prefs.edit { putStringSet(TOKENS, known - old) }
    }

    private suspend fun remove(token: String): Boolean =
        try { core.supa.rest("DELETE", "fcm_tokens?token=eq.${URLEncoder.encode(token, "UTF-8")}", null, null); true } catch (_: SupaError) { false }

    /** Fără rețea nu merge; [WIPE] rămâne și se reia. Fără tokenul de la Firebase, serverul nu mai are unde trimite, chiar dacă rândul lui a rămas. */
    private suspend fun wipe() {
        try { withTimeoutOrNull(TOKEN_MS) { tokens.delete(); true } ?: return } catch (e: CancellationException) { throw e } catch (_: Exception) { return }
        prefs.edit { remove(WIPE) }
        refresh()
    }

    /** Programul refăcut acum, cu ce s-a schimbat aici. */
    private suspend fun refresh() {
        refreshing = true
        try { core.scope.launch { core.scheduler.fire() }.join() } finally { refreshing = false } // separat: [drop] nu are voie să o oprească la mijloc
    }

    private fun failed(e: Exception) {
        if (e is SupaError && account == null) again = true // refuzată chiar la această cerere
        explain(when (e) {
            is TokenError -> "Firebase: ${e.code}"
            is SupaError -> "server: " + if (e.status == 0) "offline" else listOfNotNull(e.status, e.code).joinToString(" ")
            else -> tokenError(e).let { "Firebase: ${it.code}" }
        })
    }

    private fun explain(why: String) {
        Log.w(TAG, "not finished: $why")
        if (linkable && !linked) _error.value = why
    }

    private companion object {
        const val TAG = "PushLink"
        const val TOKENS = "tokens"
        const val ACCOUNT = "account"
        const val WIPE = "wipe"
        const val PLAN = "plan"
        const val TAKEN = "taken"
        const val TOKEN_MS = 30_000L
        const val DROP_MS = 5_000L
        /** Puțin sub o zi, ca alarma zilnică să le găsească sigur vechi. */
        val FRESH: Duration = Duration.ofHours(23)
        /** Cele 10 minute în care serverul păstrează rândurile pe care le are, plus drumul cererii. */
        val KEPT: Duration = Duration.ofMinutes(11)
    }
}

/** Mesajele Firebase. Cu aplicația închisă, notificarea o afișează Android singur, iar atingerea ei pornește [ro.latimp.app.MainActivity] cu datele mesajului. */
class PushService : FirebaseMessagingService() {
    private val core get() = (application as LatimpApp).core

    /** Înainte de orice mesaj, și cu preluarea din aplicația veche încă nefăcută: altfel notificarea ar cădea în canalul „Miscellaneous”. */
    override fun onCreate() { super.onCreate(); runCatching { core.notifier.channel() } }

    override fun onNewToken(token: String) = work { it.renew(token); core.scheduler.fire(); it.idle() }

    /** Doar cu aplicația deschisă. Telefonul nelegat sună singur, deci un mesaj întârziat ar fi al doilea. */
    override fun onMessageReceived(m: RemoteMessage) = work { link ->
        val n = m.notification
        if (n != null && link.linked) core.notifier.show(Reminder(AppCore.clock(), (n.title ?: "LaTimp").take(120), n.body.orEmpty().take(300), (n.tag ?: "fcm").take(60)))
    }

    /** Pe firul serviciului, cu așteptare: după ce metoda se termină, Android poate opri procesul. */
    private fun work(block: suspend (PushLink) -> Unit) {
        runBlocking {
            withTimeoutOrNull(WAIT_MS) {
                core.scope.launch {
                    try { if (core.ready()) core.push?.let { block(it) } } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("PushService", e.javaClass.simpleName) }
                }.join()
            }
        }
    }
}

/** Cât ține Android de obicei treaz un receptor sau un mesaj, cu o rezervă. */
internal const val WAIT_MS = 8_000L

/** Firebase, fără Analytics. Oprește și pornirea automată a tokenului, pe care aplicația veche o lăsa pornită. */
internal object FirebaseTokens : TokenSource {
    override suspend fun token(): String = call { it.token } ?: throw TokenError("EMPTY")
    override suspend fun delete() { call { it.deleteToken() } }

    private suspend fun <T> call(what: (FirebaseMessaging) -> Task<T>): T? = suspendCancellableCoroutine { c ->
        fun fail(e: Throwable?) { if (c.isActive) c.resumeWithException(tokenError(e)) }
        try {
            what(FirebaseMessaging.getInstance().apply { isAutoInitEnabled = false }).addOnCompleteListener { t -> if (!t.isSuccessful) fail(t.exception) else if (c.isActive) c.resume(t.result) }
        } catch (e: Exception) { fail(e) }
    }
}

/** Compilarea pentru proba pe emulator (`-PsbUrl`): serverul fals primește un token fals. */
internal object ProbeTokens : TokenSource {
    override suspend fun token() = "proba-token-fals-0123456789"
    override suspend fun delete() { }
}

/** Unde ține biblioteca Firebase pornirea automată a tokenului (`FirebaseMessaging.isAutoInitEnabled`). */
internal const val AUTO_INIT_FILE = "com.google.firebase.messaging"
internal const val AUTO_INIT = "auto_init"

/** Pentru proba pe emulator, înaintea bibliotecii: setarea salvată de aplicația veche ar porni-o singură, cu un token adevărat. */
internal fun stopAutoInit(ctx: Context) { ctx.getSharedPreferences(AUTO_INIT_FILE, Context.MODE_PRIVATE).edit(commit = true) { putBoolean(AUTO_INIT, false) } }

private val CODES = listOf("MISSING_INSTANCEID_SERVICE", "SERVICE_NOT_AVAILABLE", "AUTHENTICATION_FAILED", "FIS_AUTH_ERROR", "TOO_MANY_REGISTRATIONS", "INVALID_SENDER")
/** [PushLink.error] pe un telefon fără serviciile Google. */
internal const val NO_GOOGLE = "Firebase: MISSING_INSTANCEID_SERVICE"

/** Din tot lanțul de cauze rămâne un cod cunoscut sau numele erorii. */
internal fun tokenError(e: Throwable?): TokenError {
    val text = generateSequence(e) { it.cause }.take(5).joinToString { it.message.orEmpty() }
    return TokenError(CODES.firstOrNull { it in text } ?: e?.javaClass?.simpleName ?: "?")
}
