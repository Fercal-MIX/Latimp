package ro.latimp.app.lock

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import ro.latimp.app.R

/**
 * Telefonul are o amprentă sau o față înregistrată, bună pentru fereastra sistemului (Android 9+).
 * Clasa 2 (`BIOMETRIC_WEAK`) sau mai bună: blocarea ascunde ecranul și nu decriptează nimic, deci clasa 3 n-ar apăra în plus, dar ar lăsa pe dinafară fața pe cele mai multe telefoane.
 */
@Suppress("DEPRECATION", "MissingPermission") // sub Android 11 există doar acestea; permisiunea e în manifest
internal fun bioAvailable(ctx: Context): Boolean = runCatching {
    when {
        Build.VERSION.SDK_INT >= 30 -> ctx.getSystemService(BiometricManager::class.java).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT >= 29 -> ctx.getSystemService(BiometricManager::class.java).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT >= 28 -> ctx.getSystemService(android.hardware.fingerprint.FingerprintManager::class.java).hasEnrolledFingerprints()
        else -> false
    }
}.getOrDefault(false)

/** `bioCheck` (q7y), cu fereastra sistemului. `false` = renunțare, trei refuzuri sau un senzor care nu merge: rămâne PIN-ul. `null` = a închis-o Android, de obicei la ieșirea din aplicație. Anulată, închide fereastra. */
internal suspend fun bioCheck(ctx: Context): Boolean? = if (!bioAvailable(ctx)) false else suspendCancellableCoroutine { cont ->
    val signal = CancellationSignal(); var refused = 0
    fun end(ok: Boolean?) { if (cont.isActive) cont.resume(ok) }
    cont.invokeOnCancellation { signal.cancel() }
    runCatching {
        BiometricPrompt.Builder(ctx).setTitle(ctx.getString(R.string.lock_bio_title)).setNegativeButton(ctx.getString(R.string.lock_bio_pin), ctx.mainExecutor) { _, _ -> end(false) }
            .apply { if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(BIOMETRIC_WEAK) }.build()
            .authenticate(signal, ctx.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = end(true)
                override fun onAuthenticationFailed() { if (++refused == 3) { end(false); signal.cancel() } }
                override fun onAuthenticationError(code: Int, text: CharSequence?) = end(if (code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) null else false)
            })
    }.onFailure { end(false) }
}
