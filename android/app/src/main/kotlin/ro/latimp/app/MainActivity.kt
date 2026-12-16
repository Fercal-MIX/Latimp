package ro.latimp.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.Agenda

class MainActivity : ComponentActivity() {
    private var state by mutableStateOf<JsonObject?>(null)

    // Reînnoirea automată a datelor (`roll`) se salvează dacă a schimbat ceva.
    private fun load(store: StateStore) {
        val loaded = store.load()
        val s = Agenda.roll(loaded, LocalDate.now())
        if (s != loaded) store.save(s)
        state = s
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Până se termină preluarea se vede doar fundalul ferestrei.
        val store = StateStore(filesDir)
        val import = LegacyImport(filesDir, store)
        if (import.needed()) lifecycleScope.launch {
            // O eroare la preluare nu blochează pornirea: se sare peste ea la această pornire.
            try { import.apply(LegacyImport.readWebStorage(this@MainActivity)) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            load(store)
        } else load(store)
        setContent { LtTheme { state?.let { Shell(it, LocalDate.now()) } } }
    }
}
