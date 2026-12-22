package ro.latimp.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDate
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ro.latimp.app.account.AccountFlow
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.ConfigCache
import ro.latimp.app.cloud.SessionStore
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.dropKeystoreKey
import ro.latimp.app.cloud.keystoreKey
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.core.Actions
import ro.latimp.core.Config

/** Ține starea peste recrearea activității (rotire, temă, limbă): o scriere eșuată rămâne în memorie și se reîncearcă, preluarea nu pornește de două ori. */
class MainViewModel(private val ctx: Application, store: StateStore) : ViewModel() {
    private val sessions = SessionStore(File(ctx.filesDir, "session.bin"), ::dropKeystoreKey, sessionKey)
    private val import = LegacyImport(ctx.filesDir, store, sessions)
    val app = AppState(store, import)
    private val _loaded = MutableStateFlow(false)
    private val _today = MutableStateFlow(LocalDate.now())
    val loaded: StateFlow<Boolean> get() = _loaded
    // Există doar după [loaded]: sesiunea și copiile se citesc după preluarea datelor vechi.
    lateinit var supa: Supa; private set
    lateinit var config: ConfigCache; private set
    lateinit var sync: CloudSync; private set
    lateinit var account: AccountFlow; private set
    val today: StateFlow<LocalDate> get() = _today

    private val network = ctx.getSystemService(ConnectivityManager::class.java)
    private val online = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) { viewModelScope.launch { if (known) known = false else wake() } }
    }
    private var known = false // rețeaua de la pornire se anunță imediat după înregistrare: `wake` tocmai a rulat

    init {
        // O eroare la preluare nu blochează pornirea: se sare peste ea la această pornire (fără scrieri: „+” rămâne dezactivat).
        viewModelScope.launch {
            try { import.run(File(ctx.applicationInfo.dataDir, "app_webview")) { LegacyImport.readWebStorage(ctx) } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            withContext(Dispatchers.IO) {
                supa = Supa(supaUrl, BuildConfig.SB_KEY, sessions, System::currentTimeMillis)
                config = ConfigCache(ctx.filesDir, supa)
            }
            _today.value = LocalDate.now()
            app.load(_today.value)
            sync = CloudSync(app, supa, File(ctx.filesDir, "sync-base.json"), viewModelScope, System::currentTimeMillis, moveBase = import::moveBase)
            account = AccountFlow(app, supa, sync, viewModelScope, ctx.getSharedPreferences("account", Context.MODE_PRIVATE), System::currentTimeMillis)
            _loaded.value = true
            wake()
            runCatching {
                known = network?.activeNetwork != null
                network?.registerDefaultNetworkCallback(online)
            }
        }
    }

    override fun onCleared() { runCatching { network?.unregisterNetworkCallback(online) } }

    /** La pornire, la revenirea în prim-plan și la revenirea rețelei. */
    private fun wake() {
        sync.kick()
        viewModelScope.launch {
            config.refresh()
            // `fxApply` (q8a) abia după sincronizare (reușită sau nu): altfel prețurile recalculate ar părea editate aici și ar acoperi ce s-a schimbat în cont
            sync.idle()
            if (app.canWrite.value) app.update { cur -> Actions.fxApply(cur, config.fx.value, Config.rl(config.rules.value)).takeIf { it !== cur } }
        }
    }

    // La fiecare revenire în prim-plan ziua de azi și reînnoirea datelor se recalculează (aplicația poate rămâne deschisă peste noapte),
    // pe starea din memorie, nu pe cea de pe disc. Până se termină preluarea nu se citește nimic.
    fun onResume() {
        if (_loaded.value) { _today.value = LocalDate.now(); app.onResume(_today.value); wake() }
    }

    companion object {
        /** Cusătură pentru teste: niciun test nu ajunge la serverul adevărat. */
        internal var supaUrl = BuildConfig.SB_URL
        /** Cusătură pentru teste: în JVM nu există Keystore. */
        internal var sessionKey: () -> SecretKey = ::keystoreKey
    }
}
