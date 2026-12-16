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
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell

class MainActivity : ComponentActivity() {
    private var ready by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Până se termină preluarea se vede doar fundalul ferestrei.
        val import = LegacyImport(filesDir, StateStore(filesDir))
        if (import.needed()) lifecycleScope.launch {
            // O eroare la preluare nu blochează pornirea: se sare peste ea la această pornire.
            try { import.apply(LegacyImport.readWebStorage(this@MainActivity)) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            ready = true
        } else ready = true
        setContent { LtTheme { if (ready) Shell() } }
    }
}
