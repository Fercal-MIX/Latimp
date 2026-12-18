package ro.latimp.app

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore

/** Ține starea peste recrearea activității (rotire, temă, limbă): o scriere eșuată rămâne în memorie și se reîncearcă, preluarea nu pornește de două ori. */
class MainViewModel(private val ctx: Application, store: StateStore) : ViewModel() {
    private val import = LegacyImport(ctx.filesDir, store)
    val app = AppState(store, import)
    private val _loaded = MutableStateFlow(false)
    private val _today = MutableStateFlow(LocalDate.now())
    val loaded: StateFlow<Boolean> get() = _loaded
    val today: StateFlow<LocalDate> get() = _today

    init {
        // O eroare la preluare nu blochează pornirea: se sare peste ea la această pornire (fără scrieri: „+” rămâne dezactivat).
        viewModelScope.launch {
            try { import.run(File(ctx.applicationInfo.dataDir, "app_webview")) { LegacyImport.readWebStorage(ctx) } } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            _today.value = LocalDate.now()
            app.load(_today.value)
            _loaded.value = true
        }
    }

    // La fiecare revenire în prim-plan ziua de azi și reînnoirea datelor se recalculează (aplicația poate rămâne deschisă peste noapte),
    // pe starea din memorie, nu pe cea de pe disc. Până se termină preluarea nu se citește nimic.
    fun onResume() {
        if (_loaded.value) { _today.value = LocalDate.now(); app.onResume(_today.value) }
    }
}
