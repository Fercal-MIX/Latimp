package ro.latimp.app.cloud

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** [exp] în secunde, ca `expires_at` de la Supabase. */
data class Session(val access: String, val refresh: String, val exp: Long, val userId: String, val email: String) {
    override fun toString() = "Session(userId=$userId, exp=$exp)"

    internal fun toJson(): JsonObject = buildJsonObject {
        put("access_token", access); put("refresh_token", refresh); put("expires_at", exp)
        putJsonObject("user") { put("id", userId); put("email", email) }
    }

    companion object {
        /** Forma Supabase (răspunsul serverului și `latimp.auth`); [nowSec] completează `expires_at` din `expires_in`. */
        internal fun from(o: JsonObject, nowSec: Long? = null): Session? {
            fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            fun num(k: String) = (o[k] as? JsonPrimitive)?.longOrNull
            val user = o["user"] as? JsonObject ?: return null
            val exp = num("expires_at") ?: nowSec?.let { now -> num("expires_in")?.let { now + it } } ?: return null
            return Session(o.str("access_token") ?: return null, o.str("refresh_token") ?: return null, exp, user.str("id") ?: return null, user.str("email") ?: "")
        }
    }
}

/** Sesiunea criptată AES-GCM: IV (12 octeți) urmat de textul cifrat. */
class SessionStore(file: File, private val key: () -> SecretKey) {
    private val file = AtomicFile(file)

    /** `null` = deconectat. Cheie indisponibilă: fișierul rămâne; fișier care nu se decriptează: se șterge. */
    fun load(): Session? {
        val bytes = runCatching { file.readFully() }.getOrNull() ?: return null
        val k = runCatching(key).getOrNull() ?: return null
        val s = runCatching {
            val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, bytes, 0, IV)) }
            Session.from(Json.parseToJsonElement(c.doFinal(bytes, IV, bytes.size - IV).decodeToString()) as JsonObject)
        }.getOrNull()
        if (s == null) file.delete()
        return s
    }

    fun save(s: Session?) {
        if (s == null) return file.delete()
        // fără IV dat de noi: Keystore cere unul generat de el, nou la fiecare scriere
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = c.iv + c.doFinal(s.toJson().toString().encodeToByteArray())
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

/** Cheia aplicației reale, din Android Keystore (netestată în JVM: acolo nu există Keystore). */
fun keystoreKey(): SecretKey {
    val alias = "latimp.session"
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return ks.getKey(alias, null) as SecretKey? ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
        )
        generateKey()
    }
}
