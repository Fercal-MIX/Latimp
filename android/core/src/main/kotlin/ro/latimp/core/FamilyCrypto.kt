package ro.latimp.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Criptarea Familiei, identică cu derive/encr/decr din site (src/parts/q4b.html). */
@OptIn(ExperimentalEncodingApi::class)
object FamilyCrypto {
    private const val ITER = 120000

    class Keys(val key: ByteArray, val h: String)

    fun normCode(c: String): String = c.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    // Propriu: PBKDF2WithHmacSHA256 lipsește sub API 26, iar minSdk e 24. Un singur bloc (32 octeți), RFC 8018.
    fun pbkdf2(pass: ByteArray, salt: ByteArray, iterations: Int = ITER): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(pass, "HmacSHA256")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val t = u.copyOf()
        repeat(iterations - 1) {
            if (Thread.interrupted()) throw InterruptedException() // codul s-a schimbat între timp
            u = mac.doFinal(u)
            for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
        }
        return t
    }

    fun derive(code: String): Keys {
        val p = code.toByteArray()
        return Keys(
            pbkdf2(p, "buzunar-fam-k1".toByteArray()),
            pbkdf2(p, "buzunar-fam-h1".toByteArray()).joinToString("") { "%02x".format(it) },
        )
    }

    private fun cipher(mode: Int, k: Keys, iv: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(k.key, "AES"), GCMParameterSpec(128, iv)) }

    fun encrypt(k: Keys, json: String): String = encrypt(k, json, ByteArray(12).also { SecureRandom().nextBytes(it) })

    // IV fix doar pentru testele cu oracolul site-ului; un IV refolosit strică AES-GCM.
    internal fun encrypt(k: Keys, json: String, iv: ByteArray): String =
        Base64.encode(iv + cipher(Cipher.ENCRYPT_MODE, k, iv).doFinal(json.toByteArray()))

    fun decrypt(k: Keys, b64: String): String? = try {
        val u = Base64.decode(b64)
        String(cipher(Cipher.DECRYPT_MODE, k, u.copyOfRange(0, 12)).doFinal(u, 12, u.size - 12))
    } catch (e: Exception) { null }
}
