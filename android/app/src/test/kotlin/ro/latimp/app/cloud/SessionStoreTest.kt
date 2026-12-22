package ro.latimp.app.cloud

import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal fun aesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

class SessionStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "session.bin")
    private val s = Session("access-secret", "refresh-secret", 1234, "u1", "a@b.ro")

    @Test fun sessionRoundTripsEncrypted() {
        val k = aesKey(); val store = SessionStore(file) { k }
        store.save(s)
        val first = file.readBytes()
        for (plain in listOf("access-secret", "refresh-secret", "a@b.ro")) assertFalse(first.decodeToString().contains(plain))
        assertEquals(s, SessionStore(file) { k }.load())
        store.save(s)
        assertFalse(first.contentEquals(file.readBytes())) // IV nou
        store.save(null)
        assertFalse(file.exists()); assertNull(store.load())
    }

    @Test fun unreadableSessionIsDropped() {
        SessionStore(file, aesKey().let { k -> { k } }).save(s)
        val other = aesKey()
        assertNull(SessionStore(file) { other }.load()); assertFalse(file.exists())
        file.writeText("x")
        assertNull(SessionStore(file) { other }.load()); assertFalse(file.exists())
    }

    // Keystore indisponibil acum: deconectat, dar fișierul rămâne pentru data viitoare.
    @Test fun unavailableKeyKeepsFile() {
        val k = aesKey(); SessionStore(file) { k }.save(s)
        assertNull(SessionStore(file) { error("keystore") }.load()); assertTrue(file.exists())
    }

    @Test fun toStringHasNoTokens() {
        assertFalse(s.toString().contains("secret"))
    }

    // Keystore ocupat: cheia se obține, dar Cipher.init eșuează. Sesiunea nu se pierde.
    @Test fun passingCipherFailureKeepsFile() {
        val k = aesKey(); SessionStore(file) { k }.save(s)
        assertNull(SessionStore(file) { SecretKeySpec(ByteArray(5), "AES") }.load())
        assertEquals(s, SessionStore(file) { k }.load())
    }

    // AtomicFile.finishWrite doar notează în jurnal o redenumire eșuată.
    @Test fun saveThatDidNotLandThrows() {
        File(file, "x").mkdirs()
        val k = aesKey()
        assertTrue(runCatching { SessionStore(file) { k }.save(s) }.isFailure)
    }
}
