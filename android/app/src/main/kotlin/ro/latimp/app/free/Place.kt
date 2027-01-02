package ro.latimp.app.free

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ro.latimp.app.R
import ro.latimp.app.agenda.str
import ro.latimp.app.cloud.Supa
import ro.latimp.app.cloud.SupaError

private const val FIX_MS = 15_000L // ca `timeout` și `maximumAge` de pe site
private const val OLD_NS = 3_600_000_000_000L
private const val POLL_MS = 1_500L

/** De ce nu avem locul: ce i se spune omului și ce scrie pe butonul care rezolvă ([Place.solve]). */
internal enum class NoPlace(@StringRes val text: Int, @StringRes val button: Int) {
    REFUSED(R.string.place_refused, R.string.place_again),
    BLOCKED(R.string.place_blocked, R.string.ntf_open_settings),
    OFF(R.string.place_off, R.string.ntf_open_settings),
    NONE(R.string.place_none, R.string.place_again),
}

/** [busy] = se întreabă sau se caută acum. [ask] pornește totul și se cheamă doar dintr-o apăsare. */
internal class Place(val busy: Boolean, val problem: NoPlace?, val ask: () -> Unit, val solve: () -> Unit)

/**
 * Locul aproximativ, pentru vreme și pentru locurile din apropiere: permisiunea, căutarea și refuzurile. Nimic nu pornește singur; la plecarea din ecran sau din aplicație căutarea se oprește.
 * [onPlace] îl primește deja rotunjit la 1/[perDegree] de grad (10 pentru vreme, 100 pentru locuri): forma exactă nu iese de aici și nu se scrie nicăieri.
 * O cerere închisă fără răspuns arată la fel ca una refuzată definitiv, ca la notificări; setările merg în ambele cazuri.
 */
@Composable
internal fun rememberPlace(perDegree: Int, onPlace: (lat: Double, lon: Double) -> Unit): Place {
    val ctx = LocalContext.current; val activity = LocalActivity.current; val scope = rememberCoroutineScope(); val found by rememberUpdatedState(onPlace)
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<NoPlace?>(null) }
    val job = remember { arrayOfNulls<Job>(1) }; val sent = remember { booleanArrayOf(false) } // trimis la setări
    fun allowed() = ContextCompat.checkSelfPermission(ctx, ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun on() = ctx.getSystemService(LocationManager::class.java)?.let(LocationManagerCompat::isLocationEnabled) == true
    fun round(x: Double) = Math.round(x * perDegree) / perDegree.toDouble()
    fun fail(p: NoPlace) { problem = p; busy = false }
    fun look() {
        busy = true // răspunsul poate veni la un ecran refăcut cât întreba telefonul
        if (!on()) return fail(NoPlace.OFF)
        job[0] = scope.launch(Dispatchers.Main, CoroutineStart.UNDISPATCHED) { // altfel, oprită înainte să înceapă, ar rămâne „se caută”
            try { val l = locate(ctx); if (l == null) problem = NoPlace.NONE else found(round(l.latitude), round(l.longitude)) } finally { busy = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) look() else fail(if (activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, ACCESS_COARSE_LOCATION)) NoPlace.REFUSED else NoPlace.BLOCKED)
    }
    LifecycleResumeEffect(Unit) {
        // întors din setări: revine butonul obișnuit, iar căutarea cere tot o apăsare; și nerezolvat, fiindcă „Întreabă de fiecare dată” nu se vede de aici
        if (sent[0] || (problem == NoPlace.BLOCKED && allowed()) || (problem == NoPlace.OFF && on())) { problem = null; sent[0] = false }
        onPauseOrDispose { job[0]?.cancel() }
    }
    val ask = { if (!busy) { busy = true; problem = null; if (allowed()) look() else permission.launch(ACCESS_COARSE_LOCATION) } }
    return Place(busy, problem, ask) {
        when (problem) {
            NoPlace.BLOCKED -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            NoPlace.OFF -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            else -> null
        }.let { i -> if (i == null) ask() else runCatching { ctx.startActivity(i); sent[0] = true } }
    }
}

/** Ultimul loc știut, dacă e din ultima oră, altfel primul aflat în 15 secunde; `null` = niciunul. Merge și fără serviciile Google. */
@SuppressLint("MissingPermission") // cerută în [rememberPlace]; luată între timp, ajunge tot la `null`
private suspend fun locate(ctx: Context): Location? {
    val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
    // sub Android 12, cu permisiunea aproximativă răspunde doar rețeaua; GPS-ul o cere pe cea exactă
    val sources = (listOf(LocationManager.NETWORK_PROVIDER) + if (Build.VERSION.SDK_INT >= 31) listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER) else emptyList())
        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    fun age(l: Location) = SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos
    sources.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.filter { age(it) in 0..OLD_NS }.minByOrNull(::age)?.let { return it }
    return withTimeoutOrNull(FIX_MS) { channelFlow { for (s in sources) launch { now(ctx, lm, s)?.let { send(it) } } }.firstOrNull() }
}

@SuppressLint("MissingPermission")
private suspend fun now(ctx: Context, lm: LocationManager, source: String): Location? = suspendCancellableCoroutine { c ->
    val stop = CancellationSignal(); c.invokeOnCancellation { stop.cancel() }
    runCatching { LocationManagerCompat.getCurrentLocation(lm, source, stop, ContextCompat.getMainExecutor(ctx)) { if (c.isActive) c.resume(it) } }.onFailure { if (c.isActive) c.resume(null) }
}

/** `wx_start`, `wx_poll` (și `near_…`): serverul caută singur, iar aici se întreabă la 1,5 s, de cel mult [tries] ori. `null` = n-a mers, oricare ar fi motivul. Se oprește odată cu cine o cheamă. */
internal suspend fun Supa.area(what: String, lat: Double, lon: Double, tries: Int): JsonObject? {
    val at = buildJsonObject { put("p_lat", lat); put("p_lon", lon) }
    return try {
        var r = rpc("${what}_start", at) as? JsonObject; var n = 0
        while (r?.str("status") == "wait" && n++ < tries) { delay(POLL_MS); r = rpc("${what}_poll", at) as? JsonObject }
        r?.takeIf { it.str("status") == "ok" }?.get("data") as? JsonObject
    } catch (_: SupaError) { null }
}
