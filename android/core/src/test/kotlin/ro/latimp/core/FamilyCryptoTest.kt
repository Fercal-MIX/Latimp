package ro.latimp.core

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class FamilyCryptoTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/family.json")!!.readText()).jsonObject
    private fun s(k: String) = fx[k]!!.jsonPrimitive.content
    private val keys by lazy { FamilyCrypto.derive(s("code")) }

    @Test fun normalizedCodeMatchesWeb() {
        assertEquals(s("code"), FamilyCrypto.normCode(s("raw")))
        assertEquals("BC123", FamilyCrypto.normCode(" ăbc-12 3é "))
    }

    @Test fun hashMatchesWeb() = assertEquals(s("h"), keys.h)

    @Test fun decryptsWebCiphertext() = assertEquals(s("plain"), FamilyCrypto.decrypt(keys, s("ct")))

    @Test fun encryptsByteIdenticalToWeb() =
        assertEquals(s("ct"), FamilyCrypto.encrypt(keys, s("plain"), Base64.getDecoder().decode(s("iv"))))

    @Test fun randomIvRoundTripAndTamper() {
        val p = s("plain")
        val a = FamilyCrypto.encrypt(keys, p)
        assertEquals(p, FamilyCrypto.decrypt(keys, a))
        assertNotEquals(a, FamilyCrypto.encrypt(keys, p))
        val raw = Base64.getDecoder().decode(a)
        raw[raw.size - 1] = (raw[raw.size - 1].toInt() xor 1).toByte()
        assertNull(FamilyCrypto.decrypt(keys, Base64.getEncoder().encodeToString(raw)))
    }

    // Codul schimbat cât se calculează cheia: calculul se oprește, nu merge degeaba până la capăt.
    @Test fun deriveStopsWhenInterrupted() {
        Thread.currentThread().interrupt()
        assertThrows(InterruptedException::class.java) { FamilyCrypto.derive(s("code")) }
    }

    @Test fun wrongCodeOrCorruptDataReturnsNull() {
        val k = FamilyCrypto.derive("ZZZZZ99999")
        assertNull(FamilyCrypto.decrypt(k, s("ct")))
        assertNull(FamilyCrypto.decrypt(keys, "AAAA"))
        assertNull(FamilyCrypto.decrypt(k, "%%%"))
        assertNull(FamilyCrypto.decrypt(keys, ""))
    }
}
