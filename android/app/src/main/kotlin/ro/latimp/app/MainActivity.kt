package ro.latimp.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import ro.latimp.app.data.StateStore
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels { viewModelFactory { initializer { MainViewModel(application, storeFor(application.filesDir)) } } }

    override fun onResume() { super.onResume(); vm.onResume() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Până se termină preluarea se vede doar fundalul ferestrei.
        setContent {
            LtTheme {
                val loaded by vm.loaded.collectAsState()
                if (loaded) {
                    val state by vm.app.state.collectAsState()
                    val today by vm.today.collectAsState()
                    val canWrite by vm.app.canWrite.collectAsState()
                    val failed by vm.app.saveFailed.collectAsState()
                    Shell(state, today, canWrite, failed, onUpdate = { vm.app.update(it) }, rules = vm.rules, fx = vm.fx) { vm.app.commit(it) }
                }
            }
        }
    }

    companion object {
        /** Cusătură pentru teste: un depozit care eșuează la scriere. */
        internal var storeFor: (File) -> StateStore = { StateStore(it) }
    }
}
