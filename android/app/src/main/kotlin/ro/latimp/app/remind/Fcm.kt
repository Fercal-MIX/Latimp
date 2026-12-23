package ro.latimp.app.remind

import android.content.SharedPreferences
import com.google.android.gms.tasks.Task
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.AppCore
import ro.latimp.core.Reminders.Reminder

/** Adresa telefonului la Firebase. */
interface TokenSource {
    suspend fun token(): String
    suspend fun delete()
}

/** [code]: numai un cod cunoscut. Mesajul primit de la Firebase nu merge mai departe: ar putea conține tokenul. */
class TokenError(val code: String) : Exception("Firebase $code")

class PushLink(private val core: AppCore, private val tokens: TokenSource, private val prefs: SharedPreferences) {
    val active: StateFlow<Boolean> = MutableStateFlow(false)
    val error: StateFlow<String?> = MutableStateFlow(null)
    fun follow(list: List<Reminder>, state: JsonObject) { }
    fun kick() { }
    fun retry() { }
    fun renew(token: String) { }
    suspend fun idle() { }
    suspend fun drop(end: suspend () -> Unit) = end()
}

/** Firebase, fără Analytics. Oprește și pornirea automată a tokenului, pe care aplicația veche o lăsa pornită. */
internal object FirebaseTokens : TokenSource {
    override suspend fun token(): String = call { it.token } ?: throw TokenError("EMPTY")
    override suspend fun delete() { call { it.deleteToken() } }

    private suspend fun <T> call(what: (FirebaseMessaging) -> Task<T>): T? = suspendCancellableCoroutine { c ->
        fun fail(e: Throwable?) { if (c.isActive) c.resumeWithException(tokenError(e)) }
        try {
            what(FirebaseMessaging.getInstance().apply { isAutoInitEnabled = false }).addOnCompleteListener { t -> if (!t.isSuccessful) fail(t.exception) else if (c.isActive) c.resume(t.result) }
        } catch (e: Exception) { fail(e) }
    }
}

/** Compilarea pentru proba pe emulator (`-PsbUrl`): serverul fals primește un token fals. */
internal object ProbeTokens : TokenSource {
    override suspend fun token() = "proba-token-fals-0123456789"
    override suspend fun delete() { }
}

private val CODES = listOf("MISSING_INSTANCEID_SERVICE", "SERVICE_NOT_AVAILABLE", "AUTHENTICATION_FAILED", "FIS_AUTH_ERROR", "TOO_MANY_REGISTRATIONS", "INVALID_SENDER")
/** [PushLink.error] pe un telefon fără serviciile Google. */
internal const val NO_GOOGLE = "Firebase: MISSING_INSTANCEID_SERVICE"

/** Din tot lanțul de cauze rămâne un cod cunoscut sau numele erorii. */
internal fun tokenError(e: Throwable?): TokenError {
    val text = generateSequence(e) { it.cause }.take(5).joinToString { it.message.orEmpty() }
    return TokenError(CODES.firstOrNull { it in text } ?: e?.javaClass?.simpleName ?: "?")
}

class PushService : FirebaseMessagingService()
