package ro.latimp.app.remind

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.with

/** `pushState`, `pushOn`, `pushOff` și `pushTest` din aplicația de acum (q9n), pentru rândul „Pe telefon”, prima întrebare și linia din formular. */
internal class PhoneSwitch(
    val push: PushState, val turnOn: () -> Unit, val turnOff: () -> Unit, val openSettings: () -> Unit, val test: () -> Unit,
    /** Ultima cerere a fost refuzată, dar Android mai poate întreba: pentru foile care acoperă insula. */
    val declined: Boolean = false,
    /** Memento-urile vin de la server pe acest telefon; altfel [why] = de ce nu s-a legat ([PushLink.error]). */
    val server: Boolean = false, val why: String? = null, val retry: () -> Unit = {},
)

/**
 * Pornirea scrie preferința telefonului și `nt.push`. Oprirea atinge doar telefonul. Deviere: site-ul scrie și `nt.push=false`, care ajunge în cont și oprește pe tăcute celelalte telefoane.
 * Permisiunea se cere doar la [PhoneSwitch.turnOn]. Refuzată, rândul duce la setările telefonului; la revenire starea se citește din nou, iar dacă între timp e permisă, pornirea cerută se încheie singură.
 * O cerere închisă fără răspuns arată la fel ca una refuzată definitiv (Android nu le deosebește); setările merg în ambele cazuri.
 */
@Composable
internal fun rememberPhoneSwitch(notifier: Notifier?, push: PushLink?, state: JsonObject, enabled: Boolean, onNt: ((JsonObject) -> JsonObject) -> Unit, onPlan: () -> Unit, note: (Int) -> Unit): PhoneSwitch {
    if (notifier == null) return remember { PhoneSwitch(PushState.On, {}, {}, {}, {}) }
    val ctx = LocalContext.current; val activity = LocalActivity.current
    var refused by rememberSaveable { mutableStateOf(false) }
    var declined by remember { mutableStateOf(false) }
    var read by remember { mutableIntStateOf(0) } // preferința și setările telefonului nu se pot urmări: se citesc din nou după fiecare schimbare și revenire
    val now = remember(state, read, refused) { notifier.state().let { if (it == PushState.Off && refused) PushState.Denied else it } }
    val set: (Boolean) -> Unit = { on ->
        refused = false; declined = false
        notifier.here = on
        if (on) onNt { it.with("push", JsonPrimitive(true)) }
        onPlan(); read++ // `nt.push` putea fi deja pornit din cont: atunci starea nu se schimbă și programul trebuie cerut
        note(if (on) R.string.ntf_on else R.string.ntf_off)
    }
    val setNow by rememberUpdatedState(set)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok && notifier.allowed) setNow(true)
        else {
            refused = ok || activity == null || !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            declined = !refused
            note(if (refused) R.string.ntf_blocked else R.string.ntf_not_on)
        }
    }
    LifecycleResumeEffect(notifier) {
        read++
        if (refused && notifier.granted && notifier.allowed) setNow(true)
        onPauseOrDispose { }
    }
    return PhoneSwitch(now,
        turnOn = {
            declined = false
            if (enabled) when {
                !notifier.granted -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                notifier.allowed -> set(true)
                else -> { refused = true; note(R.string.ntf_blocked) }
            }
        },
        turnOff = { if (enabled) set(false) },
        openSettings = {
            val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            runCatching { ctx.startActivity(i) }
        },
        test = { note(if (now != PushState.On) R.string.ntf_test_off else if (runCatching { notifier.test() }.isSuccess) R.string.ntf_test_sent else R.string.ntf_test_failed) },
        declined = declined, server = push?.active?.collectAsState()?.value == true, why = push?.error?.collectAsState()?.value,
        retry = { note(R.string.ntf_link_trying); push?.retry() },
    )
}
