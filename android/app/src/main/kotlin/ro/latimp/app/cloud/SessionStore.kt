package ro.latimp.app.cloud

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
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
        /** Forma Supabase (răspunsul serverului și `latimp.auth`). [nowSec], la răspunsurile serverului: expirarea se socotește din `expires_in`
         *  după ceasul telefonului, ca un ceas decalat să nu facă un token nou să pară expirat. */
        internal fun from(o: JsonObject, nowSec: Long? = null): Session? {
            fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            fun num(k: String) = (o[k] as? JsonPrimitive)?.longOrNull
            val user = o["user"] as? JsonObject ?: return null
            val exp = nowSec?.let { now -> num("expires_in")?.let { now + it } } ?: num("expires_at") ?: return null
            return Session(o.str("access_token") ?: return null, o.str("refresh_token") ?: return null, exp, user.str("id") ?: return null, user.str("email") ?: "")
        }
    }
}

/** Sesiunea criptată AES-GCM: IV (12 octeți) urmat de textul cifrat. [dropKey] șterge o cheie care nu mai poate fi folosită, ca [key] să facă alta. */
class SessionStore(path: File, private val dropKey: () -> Unit = {}, private val key: () -> SecretKey) {
    private val file = AtomicFile(path)
    private val cleared = File(path.path + ".cleared")

    /** A fost vreodată ștearsă sesiunea (deconectare)? Atunci o copie veche nu mai are voie să reconecteze. */
    fun wasCleared(): Boolean = cleared.exists()

    /** Există o sesiune pe disc, chiar dacă [load] nu o poate citi acum? */
    fun exists(): Boolean = file.baseFile.isFile

    /** `null` = deconectat. Un eșec trecător (Keystore ocupat) păstrează fișierul; se șterge doar conținutul care sigur nu se poate citi. */
    fun load(): Session? {
        val bytes = runCatching { file.readFully() }.getOrNull() ?: return null
        if (bytes.size < IV + TAG) return discard()
        val plain = try {
            val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG * 8, bytes, 0, IV)) }
            c.doFinal(bytes, IV, bytes.size - IV)
        } catch (_: AEADBadTagException) {
            return discard()
        } catch (_: Exception) {
            return null
        }
        return runCatching { Session.from(Json.parseToJsonElement(plain.decodeToString()) as JsonObject) }.getOrNull() ?: discard()
    }

    private fun discard(): Session? { file.delete(); return null }

    /** Aruncă dacă sesiunea nu a ajuns pe disc. */
    fun save(s: Session?) {
        if (s == null) { file.delete(); runCatching { cleared.createNewFile() }; return }
        val c = try {
            encryptor()
        } catch (e: Exception) {
            if (e !is KeyPermanentlyInvalidatedException && e !is UnrecoverableKeyException) throw e
            dropKey()
            encryptor()
        }
        val bytes = c.iv + c.doFinal(s.toJson().toString().encodeToByteArray())
        val out = file.startWrite()
        try { out.write(bytes); out.fd.sync(); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
        // finishWrite doar notează în jurnal o redenumire eșuată
        if (!file.readFully().contentEquals(bytes)) throw IOException("session not saved")
    }

    // fără IV dat de noi: Keystore cere unul generat de el, nou la fiecare scriere
    private fun encryptor() = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
        const val TAG = 16
    }
}

private const val ALIAS = "latimp.session"
private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

/** Pentru [SessionStore], în aplicația reală (netestat în JVM, ca [keystoreKey]). */
fun dropKeystoreKey() = keystore().deleteEntry(ALIAS)

/** Cheia aplicației reale, din Android Keystore (netestată în JVM: acolo nu există Keystore). */
fun keystoreKey(): SecretKey {
    return keystore().getKey(ALIAS, null) as SecretKey? ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
        )
        generateKey()
    }
}
