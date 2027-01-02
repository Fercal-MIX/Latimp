package ro.latimp.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ro.latimp.app.account.AccountFlow
import ro.latimp.app.family.FamilyText
import ro.latimp.app.first.FirstText
import ro.latimp.app.free.FreeText
import ro.latimp.app.inbox.InboxText

/** Starea ecranului, peste recrearea activității (limbă, mărimea textului): ziua de azi, foaia contului și urmărirea rețelei. Datele stau în [AppCore]. */
class MainViewModel(ctx: Application, private val core: AppCore) : ViewModel() {
    private val _loaded = MutableStateFlow(false)
    private val _today = MutableStateFlow(LocalDate.now())
    val loaded: StateFlow<Boolean> get() = _loaded
    val today: StateFlow<LocalDate> get() = _today
    val app get() = core.app
    // Există doar după [loaded].
    val config get() = core.config
    val sync get() = core.sync!!
    lateinit var account: AccountFlow; private set
    /** Termenul cerut prin atingerea unei notificări, până îl deschide ecranul; aici trece peste rotire și peste încărcarea stării. */
    val openItem = MutableStateFlow<String?>(null)
    val inbox = InboxText()
    val familyText = FamilyText()
    val firstText = FirstText()
    val freeText = FreeText()

    private val network = ctx.getSystemService(ConnectivityManager::class.java)
    private val online = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) { viewModelScope.launch { if (known) known = false else core.wake() } }
    }
    private var known = false // rețeaua de la pornire se anunță imediat după înregistrare: `wake` tocmai a rulat

    init {
        // `Main`, nu `Main.immediate`: cu starea deja încărcată, rulează după `onResume` al activității, altfel agenda s-ar cere de două ori
        viewModelScope.launch(Dispatchers.Main) {
            core.ready(screen = true)
            account = AccountFlow(app, core.supa, sync, viewModelScope, ctx.getSharedPreferences("account", Context.MODE_PRIVATE), core::ending, core.attach, now = System::currentTimeMillis)
            _today.value = LocalDate.now()
            app.onResume(_today.value) // starea poate fi încărcată din altă zi
            _loaded.value = true
            core.wake()
            runCatching {
                known = network?.activeNetwork != null
                network?.registerDefaultNetworkCallback(online)
            }
        }
    }

    override fun onCleared() { runCatching { network?.unregisterNetworkCallback(online) } }

    // La fiecare revenire în prim-plan ziua de azi și reînnoirea datelor se recalculează (aplicația poate rămâne deschisă peste noapte),
    // pe starea din memorie, nu pe cea de pe disc. Până se termină preluarea nu se citește nimic.
    fun onResume() {
        if (_loaded.value) { _today.value = LocalDate.now(); app.onResume(_today.value); core.wake(); core.scheduler.refresh() }
    }
}
