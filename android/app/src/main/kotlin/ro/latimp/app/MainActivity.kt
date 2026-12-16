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
import ro.latimp.app.data.loadRolled

class MainActivity : ComponentActivity() {
    private var state by mutableStateOf<JsonObject?>(null)
    private var today by mutableStateOf(LocalDate.now())
    private lateinit var store: StateStore

    // La fiecare revenire în prim-plan ziua de azi și reînnoirea datelor se recalculează (aplicația poate rămâne deschisă peste noapte).
    // Până se termină preluarea (state == null) nu se citește nimic.
    override fun onResume() {
        super.onResume()
        if (state != null) refresh()
    }

    private fun refresh() {
        today = LocalDate.now()
        state = store.loadRolled(today)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Până se termină preluarea se vede doar fundalul ferestrei.
        store = StateStore(filesDir)
        val import = LegacyImport(filesDir, store)
        if (import.needed()) lifecycleScope.launch {
            // O eroare la preluare nu blochează pornirea: se sare peste ea la această pornire.
            try { import.apply(LegacyImport.readWebStorage(this@MainActivity)) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            refresh()
        } else refresh()
        setContent { LtTheme { state?.let { Shell(it, today) } } }
    }
}
