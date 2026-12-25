package ro.latimp.app.lock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.util.AtomicFile
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.save
import ro.latimp.core.FamilyCrypto

/**
 * Blocarea cu PIN (q5c): PIN-ul, greșelile și dacă aplicația e blocată acum. O singură dată pe proces, în `AppCore`; se folosește de pe firul principal.
 * [clock] merge și când ora telefonului se schimbă și pornește de la zero odată cu telefonul; [wall] e ora telefonului, doar pentru pauza începută în aplicația veche.
 *
 * `lock.json` e necriptat, ca agenda de lângă el: o cheie Keystore pierdută ar ține afară pentru totdeauna pe cineva care își știe PIN-ul. Se scrie doar la schimbarea
 * PIN-ului sau a opțiunilor; greșelile stau separat, ca o scriere la fiecare încercare să nu-l poată strica.
 */
class Lock(dir: File, private val old: LegacyImport, private val clock: () -> Long, private val wall: () -> Long) {
    sealed interface Result {
        data object Ok : Result
        data object Wrong : Result
        data class Wait(val seconds: Long) : Result
        /** Fișierul nu se poate citi: nu se știe PIN-ul. */
        data object Unreadable : Result
    }

    /** Forma din `latimp.lock`: sarea, amprenta PIN-ului, amprenta sau fața, minutele până la blocare. */
    private class Pin(val s: String, val h: String, val b: Boolean, val t: Int)
    /** Greșelile din seria de acum, seriile, pauza în ms și momentul din [clock] de la care se măsoară. */
    private class Tries(val n: Int = 0, val k: Int = 0, val wait: Long = 0, val at: Long = 0)

    private val pinFile = AtomicFile(File(dir, "lock.json"))
    private val triesFile = AtomicFile(File(dir, "lock-tries.json"))
    private val one = Mutex()
    private var pin by mutableStateOf<Pin?>(null)
    private var unread = true
    private var tries = Tries()
    private var leftAt by mutableStateOf<Long?>(null)
    private val _on = MutableStateFlow(true)

    /** PIN pornit sau încă necunoscut: ce nu se poate citi înseamnă blocat. */
    val on: StateFlow<Boolean> get() = _on
    /** Nimic din agendă nu se arată până la un PIN corect. */
    var locked by mutableStateOf(true); private set
    /** Ferestrele nu desenează nimic: blocat sau, cu PIN, cât ecranul e oprit. La întoarcere Android le cere un cadru înainte ca [back] să hotărască dacă blochează. */
    val hidden: Boolean get() = locked || leftAt != null && on.value

    var bio: Boolean
        get() = pin?.b == true
        set(v) { pin?.let { put(Pin(it.s, it.h, v, it.t)) } }
    /** Minutele în fundal după care se cere PIN-ul. Aruncă dacă nu s-a putut salva, ca [bio], [set] și [clear]. */
    var after: Int
        get() = pin?.t ?: 0
        set(v) { require(v in AFTER); pin?.let { put(Pin(it.s, it.h, it.b, v)) } }

    /** După preluarea datelor vechi, înainte să se vadă ceva. Prima dată ia PIN-ul din copia aplicației vechi, apoi doar din fișierul lui. */
    suspend fun load() {
        val r = withContext(Dispatchers.IO) {
            runCatching {
                (if (pinFile.baseFile.exists()) readPin(pinFile.readFully().decodeToString(), own = true).also { tries = readTries(); endWait() } else takeOver())
                    // abia după ce e salvat dincoace: o amprentă de 4 cifre se dezleagă repede
                    .also { if (pinFile.baseFile.exists()) runCatching { old.dropLock() } }
            }
        }
        unread = r.isFailure; pin = r.getOrNull()
        _on.value = unread || pin != null; locked = _on.value
    }

    /** Nesalvat (disc plin), PIN-ul merge din memorie, iar copia rămâne pentru pornirea următoare. */
    private fun takeOver(): Pin? {
        val p = old.lock()?.let { readPin(it, own = false) }
        tries = Tries()
        if (p != null) old.lockTries()?.let(::json)?.let { o ->
            val k = o.num("k").toInt().coerceAtLeast(0)
            tries = Tries(o.num("n").toInt().coerceIn(0, MAX - 1), k, (o.num("t") - wall()).coerceIn(0, pause(k)), clock())
        }
        runCatching { writeTries(); writePin(p) }
        return p
    }

    /** `lockKey`: după 5 greșeli o pauză, dublată la fiecare serie, care rămâne și după repornirea aplicației. */
    suspend fun check(input: String): Result = one.withLock {
        if (unread) load()
        if (unread) return Result.Unreadable
        val p = pin
        if (p != null) {
            waiting().let { if (it > 0) return Result.Wait(it) }
            if (hash(input, p.s) != p.h) {
                val t = tries
                note(if (t.n + 1 < MAX) Tries(t.n + 1, t.k) else Tries(0, t.k + 1, pause(t.k + 1), clock()))
                return waiting().let { if (it > 0) Result.Wait(it) else Result.Wrong }
            }
            if (tries.n > 0 || tries.k > 0) note(Tries())
        }
        locked = false
        Result.Ok
    }

    /** Senzorul telefonului a recunoscut persoana ([bioCheck]): ca după un PIN corect, greșelile se iau de la capăt (pe site rămân). Merge și în timpul pauzei, ca acolo. */
    fun unlock() {
        if (tries.n > 0 || tries.k > 0) { tries = Tries(); runCatching { writeTries() } }
        locked = false
    }

    /** Secundele rămase din pauză. */
    fun waiting(): Long = tries.let { ((it.wait - (clock() - it.at)).coerceIn(0, it.wait) + 999) / 1000 }

    suspend fun set(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.hex()
        put(Pin(salt, hash(pin, salt), bio, after))
    }

    fun clear() {
        put(null)
        tries = Tries(); runCatching { writeTries() }
        unread = false; locked = false
    }

    /** Ecranul nu se mai vede. */
    fun leave() { leftAt = clock(); endWait() }

    /** O pauză terminată se șterge: după repornirea telefonului ar părea neterminată și ar lua-o de la capăt. */
    private fun endWait() { if (tries.wait > 0 && waiting() == 0L) { tries = Tries(tries.n, tries.k); runCatching { writeTries() } } }

    /** A trecut timpul ales de la [leave]. */
    fun shouldLock(): Boolean = on.value && leftAt.let { it != null && clock() - it >= after * 60_000L }

    /** Ecranul se vede din nou. */
    fun back() { if (shouldLock()) locked = true; leftAt = null }

    private fun put(p: Pin?) { writePin(p); pin = p; _on.value = p != null }

    /**
     * Fără anulare: ecranul refăcut chiar atunci nu șterge o greșeală.
     * shortcut: pe un disc plin greșelile stau doar în memorie, deci fiecare oprire a aplicației dă alte 5 încercări (cel mult 2000 de porniri); ca pe site. De blocat fără scriere, dacă se folosește vreodată.
     */
    private suspend fun note(t: Tries) { tries = t; withContext(NonCancellable + Dispatchers.IO) { runCatching { writeTries() } } }

    private suspend fun hash(pin: String, salt: String) = withContext(Dispatchers.Default) { FamilyCrypto.pbkdf2(pin.toByteArray(), salt.toByteArray(), 150_000).hex() }

    private fun json(s: String) = runCatching { Json.parseToJsonElement(s) as JsonObject }.getOrNull()
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }?.toLong() ?: 0
    private fun AtomicFile.write(vararg v: Pair<String, JsonPrimitive>) = save(JsonObject(mapOf(*v)).toString().encodeToByteArray())

    /**
     * `lockGet`. [own]: din fișierul de aici, unde `{}` = fără PIN. Din aplicația veche nu se ia amprenta sau fața (`b`): rândul ei nu mergea acolo, iar aici pornirea cere o verificare.
     * Aruncă la orice altceva decât un PIN întreg; textul nu ajunge în eroare.
     */
    private fun readPin(s: String, own: Boolean): Pin? {
        val o = json(s) ?: error("lock unreadable")
        if (own && o.isEmpty()) return null
        val salt = o.str("s"); val h = o.str("h")
        if (salt == null || h == null || !Regex("[0-9a-f]{32}").matches(salt) || !Regex("[0-9a-f]{64}").matches(h)) error("lock unreadable")
        return Pin(salt, h, own && o.str("b") == "true", o.num("t").toInt().takeIf { it in AFTER } ?: 0)
    }

    private fun writePin(p: Pin?) =
        if (p == null) pinFile.save("{}".encodeToByteArray()) else pinFile.write("s" to JsonPrimitive(p.s), "h" to JsonPrimitive(p.h), "b" to JsonPrimitive(p.b), "t" to JsonPrimitive(p.t))

    /** Un fișier stricat al greșelilor nu ține pe nimeni afară: PIN-ul se cere oricum. */
    private fun readTries(): Tries {
        val o = runCatching { json(triesFile.readFully().decodeToString()) }.getOrNull() ?: return Tries()
        val t = Tries(o.num("n").toInt().coerceIn(0, MAX - 1), o.num("k").toInt().coerceAtLeast(0), o.num("w").coerceIn(0, HOUR), o.num("at"))
        if (clock() >= t.at) return t
        tries = Tries(t.n, t.k, t.wait, clock()) // telefon repornit: ceasul a luat-o de la zero, la fel și pauza
        runCatching { writeTries() }
        return tries
    }

    private fun writeTries() = tries.let { triesFile.write("n" to JsonPrimitive(it.n), "k" to JsonPrimitive(it.k), "w" to JsonPrimitive(it.wait), "at" to JsonPrimitive(it.at)) }

    companion object {
        val AFTER = listOf(0, 1, 5)
        private const val MAX = 5
        private const val HOUR = 3_600_000L
        /** 30 s după prima serie, apoi dublu, până la o oră. */
        private fun pause(k: Int): Long = if (k < 1) 0 else minOf(HOUR, 30_000L shl (k - 1).coerceAtMost(7))
        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    }
}
