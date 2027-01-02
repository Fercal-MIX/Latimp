package ro.latimp.app

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.LocalDate
import javax.crypto.SecretKey
import kotlin.time.measureTimedValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.attach.Attachments
import ro.latimp.app.attach.readPicked
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.ConfigCache
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.dropKeystoreKey
import ro.latimp.app.cloud.keystoreKey
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.family.FamilySync
import ro.latimp.app.free.WeatherStore
import ro.latimp.app.lock.Lock
import ro.latimp.app.lock.Reset
import ro.latimp.app.remind.FirebaseTokens
import ro.latimp.app.remind.Notifier
import ro.latimp.app.remind.ProbeTokens
import ro.latimp.app.remind.PushLink
import ro.latimp.app.remind.Scheduler
import ro.latimp.app.remind.TokenSource
import ro.latimp.app.remind.stopAutoInit
import ro.latimp.app.ui.roContext
import ro.latimp.core.Actions
import ro.latimp.core.Config
import ro.latimp.core.FamilyCrypto

open class LatimpApp : Application() {
    val core: AppCore by lazy { AppCore(this, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }

    /** Rulează înaintea furnizorului prin care pornește Firebase. */
    override fun attachBaseContext(base: Context) { super.attachBaseContext(base); if (!BuildConfig.FIREBASE) stopAutoInit(base) }
}

/**
 * Starea, sesiunea și sincronizarea, o singură dată pe proces: ecranul, alarmele și FCM lucrează pe aceleași obiecte. Totul pe firul principal, ca [AppState];
 * [scope] trăiește cât procesul. Constructorul nu citește nimic de pe disc: [supa], [config], [weather] și [sync] există abia după [ready].
 */
class AppCore(private val ctx: Application, internal val scope: CoroutineScope) {
    private val sessions = SessionStore(File(ctx.filesDir, "session.bin"), ::dropKeystoreKey, sessionKey)
    private val store = storeFor(ctx.filesDir)
    private val import = LegacyImport(ctx.filesDir, store, sessions)
    val app = AppState(store, import)
    lateinit var supa: Supa; private set
    lateinit var config: ConfigCache; private set
    /** Vremea automată din „Timp liber”; doar pe telefon. */
    lateinit var weather: WeatherStore; private set
    var sync: CloudSync? = null; private set
    /** Memento-urile de la server; ca [sync], există abia după [ready]. */
    var push: PushLink? = null; private set
    /** Familia; există abia când se poate și scrie. */
    var family: FamilySync? = null; private set
    /** Documentele atașate; ca [family]. */
    var attach: Attachments? = null; private set
    val notifier = Notifier(ctx) { app.state.value }
    val scheduler = Scheduler(ctx, this) { clock() }
    val widget = WidgetData(ctx, this) { clock() }
    val lock = Lock(ctx.filesDir, import, { elapsed() }) { clock().toEpochMilli() }
    val reset = Reset(this, { ctx.getSharedPreferences("lock", Context.MODE_PRIVATE) }, { elapsed() }) { clock().toEpochMilli() }

    /** Ecranele pornite. Numărate, nu un semn: la o redeschidere rapidă `onStop` al celui vechi vine după `onStart` al celui nou. */
    var screens = 0
    /** Fără ecran, o citire eșuată din cont nu se reia singură (o reia [wake], la revenire); ce e de trimis se reia oricum. */
    val visible get() = screens > 0

    private val starting = Mutex()
    private var complete = false // [supa], [config] și [sync] există și se poate scrie; `canWrite` singur vine înainte de [sync]

    /**
     * Preluarea și încărcarea, o singură dată pe proces, oricine o cere primul. `true` = starea e încărcată și se poate scrie.
     * Doar un ecran ([screen]) are voie să pornească preluarea (deschide un WebView). Din fundal, cât ea nu e gata, nu se încarcă, nu se scrie și nu se sincronizează nimic: `false`.
     * O preluare eșuată nu blochează pornirea, dar agenda nu se încarcă (nu se știe dacă are PIN); o reia următorul ecran deschis.
     * Se poate chema de pe orice fir: lucrează pe cel principal, în [scope], deci merge până la capăt și dacă cine a cerut-o dispare.
     */
    suspend fun ready(screen: Boolean = false): Boolean = scope.async(Dispatchers.Main.immediate) { starting.withLock { start(screen) } }.await()

    private suspend fun start(screen: Boolean): Boolean {
        if (complete) return true
        if (!screen && import.needed()) return false
        try { import.run(File(ctx.applicationInfo.dataDir, "app_webview")) { readWeb(ctx) } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        if (sync != null && import.needed()) return false // eșuată din nou: rămân obiectele de la prima încercare
        val imported = !import.needed()
        if (imported) lock.load() // înaintea agendei: ea nu se arată până nu se știe dacă are PIN
        withContext(Dispatchers.IO) { // sesiunea și copiile se citesc după preluare
            supa = Supa(supaUrl, BuildConfig.SB_KEY, sessions, elapsed, System::currentTimeMillis)
            config = ConfigCache(ctx.filesDir, supa)
            weather = WeatherStore(ctx.filesDir, supa, import) { clock().toEpochMilli() }
        }
        if (imported) app.load(if (screen) LocalDate.now() else null)
        sync = CloudSync(app, supa, File(ctx.filesDir, "sync-base.json"), scope, System::currentTimeMillis, moveBase = import::moveBase, visible = { visible })
        push = PushLink(this, tokensFor(ctx), ctx.getSharedPreferences("fcm", Context.MODE_PRIVATE))
        complete = app.canWrite.value
        if (complete) {
            withContext(Dispatchers.IO) { notifier.takeOver(import::remindersOn); push!!.takeOver(import::pushToken) }
            family = FamilySync(app, supa, sync!!, scope, ctx.getSharedPreferences("family", Context.MODE_PRIVATE), config.fam, { typeNames(roContext(ctx)) }, { visible },
                derive = { code -> measureTimedValue { FamilyCrypto.derive(code) }.also { Log.i("LaTimp", "family key: ${it.duration.inWholeMilliseconds} ms") }.value }) // doar durata, niciodată codul
            attach = Attachments(app, supa, sync!!, scope, ctx.getSharedPreferences("attach", Context.MODE_PRIVATE), config.attachMax, { visible }) { readPicked(ctx.contentResolver, it) }
            notifier.ready()
            scheduler.start()
            widget.start()
        }
        return complete
    }

    /** Titlurile nu au voie pe ecranul principal: PIN pornit sau nu se știe încă. */
    internal fun locked(): Boolean = import.needed() || lock.on.value

    /** Sfârșitul sesiunii ([end]): întâi pleacă de pe server, împreună și cel mult 5 s, legătura cu memento-urile, pachetul familiei și documentele scoase din agendă. */
    internal suspend fun ending(end: suspend () -> Unit) {
        val family = family ?: return push!!.drop(emptyList(), end)
        attach!!.close { files -> family.close { push!!.drop(listOfNotNull(files, it), end) } }
    }

    /**
     * „Șterge datele de pe telefon”: sistemul golește tot ce ține aplicația, cu alarmele, permisiunile și WebView-ul din care s-ar prelua din nou datele vechi, și o închide.
     * Întâi telefonul iese de la memento-urile contului și din familie ([ending]): aplicația golită nu le-ar mai putea opri. Fără rețea se șterge oricum, după cel mult 5 s.
     * Se întoarce doar dacă sistemul a refuzat; atunci totul rămâne cum era. Se cheamă din [scope]: anulată la mijloc, ar lăsa widgetul gol.
     */
    internal suspend fun wipe() {
        widget.clear()
        ending {
            if (runCatching { ctx.getSystemService(ActivityManager::class.java).clearApplicationUserData() }.getOrDefault(false)) awaitCancellation() // procesul se oprește; până atunci telefonul nu se leagă la loc
        }
        widget.restore()
    }

    /** După [ready], când există un ecran: la pornire, la revenirea în prim-plan și la revenirea rețelei. */
    fun wake() {
        val sync = sync ?: return
        sync.kick()
        scope.launch {
            config.refresh()
            // `fxApply` (q8a) abia după sincronizare (reușită sau nu): altfel prețurile recalculate ar părea editate aici și ar acoperi ce s-a schimbat în cont
            sync.idle()
            if (app.canWrite.value) app.update { cur -> Actions.fxApply(cur, config.fx.value, Config.rl(config.rules.value)).takeIf { it !== cur } }
            push?.kick()
            family?.kick()
            attach?.kick()
        }
    }

    companion object {
        /** Cusătură pentru teste: ceasul memento-urilor. */
        internal var clock: () -> Instant = Instant::now
        /** Cusătură pentru teste: ceasul care merge și după ce ora telefonului se schimbă. */
        internal var elapsed: () -> Long = SystemClock::elapsedRealtime
        /** Cusătură pentru teste și pentru proba cu serverul fals: ele nu ajung la Firebase. */
        internal var tokensFor: (Context) -> TokenSource = { if (BuildConfig.FIREBASE) FirebaseTokens else ProbeTokens }
        /** Cusătură pentru teste: niciun test nu ajunge la serverul adevărat. */
        internal var supaUrl = BuildConfig.SB_URL
        /** Cusătură pentru teste: în JVM nu există Keystore. */
        internal var sessionKey: () -> SecretKey = ::keystoreKey
        /** Cusătură pentru teste: un depozit care eșuează la scriere. */
        internal var storeFor: (File) -> StateStore = { StateStore(it) }
        /** Cusătură pentru teste: în JVM nu există WebView adevărat. */
        internal var readWeb: suspend (Context) -> Map<String, String>? = { LegacyImport.readWebStorage(it) }
    }
}
