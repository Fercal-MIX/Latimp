package ro.latimp.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ro.latimp.app.data.AppState
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell

class MainActivity : ComponentActivity() {
    private var loaded by mutableStateOf(false)
    private var today by mutableStateOf(LocalDate.now())
    private lateinit var app: AppState

    // La fiecare revenire în prim-plan ziua de azi și reînnoirea datelor se recalculează (aplicația poate rămâne deschisă peste noapte),
    // pe starea din memorie, nu pe cea de pe disc. Până se termină preluarea (loaded == false) nu se citește nimic.
    override fun onResume() {
        super.onResume()
        if (loaded) { today = LocalDate.now(); app.onResume(today) }
    }

    private fun load() {
        today = LocalDate.now()
        app.load(today)
        loaded = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Până se termină preluarea se vede doar fundalul ferestrei.
        val store = StateStore(filesDir)
        val import = LegacyImport(filesDir, store)
        app = AppState(store, import)
        if (import.needed()) lifecycleScope.launch {
            // O eroare la preluare nu blochează pornirea: se sare peste ea la această pornire (fără scrieri: „+” rămâne dezactivat).
            try { import.apply(LegacyImport.readWebStorage(this@MainActivity)) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            load()
        } else load()
        setContent {
            LtTheme {
                if (loaded) {
                    val state by app.state.collectAsState()
                    val canWrite by app.canWrite.collectAsState()
                    // Disc plin: starea rămâne în memorie și se reîncearcă la următoarea salvare.
                    Shell(state, today, canWrite) { try { app.commit(it) } catch (_: IOException) { } }
                }
            }
        }
    }
}
