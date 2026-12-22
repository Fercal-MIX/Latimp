package ro.latimp.app

import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ro.latimp.app.cloud.FakeServer
import ro.latimp.app.data.StateStore
import ro.latimp.core.LtState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainViewModelTest {
    private val server = FakeServer().apply { reply = { 200 to """[{"key":"fx","value":{"EUR":5.5}},{"key":"content","value":{"rules":{"near":9}}}]""" } }
    @get:Rule val rule = run {
        MainActivity.storeFor = { dir -> StateStore(dir).also { it.save(LtState.parse("""{"at":1,"items":[{"id":"e","g":"sub","n":"Euro","cu":"EUR","pa":10,"p":1,"c":"m","d":"2099-01-10"}]}""")) } }
        MainViewModel.supaUrl = server.url
        createAndroidComposeRule<MainActivity>()
    }
    @After fun reset() { MainActivity.storeFor = { StateStore(it) }; MainViewModel.supaUrl = BuildConfig.SB_URL; server.close() }

    // Fără cont: setările vin de pe server, cursul nou recalculează prețul în lei, agenda nu pleacă nicăieri.
    @Test fun configFromServerReachesAgenda() {
        val vm = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        // răspunsurile de pe alte fire ajung în bucla principală, pe care Robolectric o rulează doar la cerere
        fun until(c: () -> Boolean) = rule.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); c() }
        until { vm.loaded.value && vm.config.fx.value != null }
        fun price() = vm.app.state.value["items"]!!.jsonArray[0].jsonObject["p"]!!.jsonPrimitive.content.toDouble()
        until { price() == 55.0 }
        assertEquals("9", vm.config.rules.value!!["near"]!!.jsonPrimitive.content)
        assertTrue(server.requests.toList().all { it.path.startsWith("/rest/v1/app_config") })
    }
}
