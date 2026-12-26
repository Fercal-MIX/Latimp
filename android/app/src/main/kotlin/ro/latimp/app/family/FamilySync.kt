package ro.latimp.app.family

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.cloud.Supa
import ro.latimp.app.data.AppState
import ro.latimp.core.Family
import ro.latimp.core.FamilyCrypto

/** Ciot: testele se compilează și pică. */
@Suppress("unused", "UNUSED_PARAMETER")
class FamilySync(app: AppState, supa: Supa, sync: CloudSync, scope: CoroutineScope, prefs: SharedPreferences, on: StateFlow<Boolean>, names: () -> Map<String, String>, visible: () -> Boolean, derive: (String) -> FamilyCrypto.Keys = FamilyCrypto::derive) {
    enum class Status { Off, NoAccount, Working, Ready, Failed }
    val members: StateFlow<List<Family.Member>> = MutableStateFlow(emptyList())
    val status: StateFlow<Status> = MutableStateFlow(Status.Off)
    fun kick() { }
    fun start(code: String, who: String) { }
    fun rename(who: String) { }
    suspend fun rotate() { }
    suspend fun leave() { }
}
