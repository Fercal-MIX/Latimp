package ro.latimp.app.data

import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.core.Agenda
import ro.latimp.core.LtState

/**
 * Singurul drum de scriere a stării. Cât timp preluarea datelor vechi nu s-a terminat nu se scrie nimic (un fișier nou ar masca datele vechi),
 * iar la revenirea în aplicație se rulează `Agenda.roll` pe starea din memorie, nu pe cea de pe disc.
 */
class AppState(private val store: StateStore, private val import: LegacyImport) {
    private val _state = MutableStateFlow(LtState.fresh())
    private val _canWrite = MutableStateFlow(false)
    val state: StateFlow<JsonObject> get() = _state
    val canWrite: StateFlow<Boolean> get() = _canWrite

    /** După preluare (sau după ce a eșuat): citește de pe disc o singură dată. */
    fun load(today: LocalDate) {
        _canWrite.value = !import.needed()
        _state.value = store.load()
        onResume(today)
    }

    /** Ca `save()` din q2.html: `at` = momentul scrierii. Starea din memorie se schimbă întâi, deci o eroare de disc nu o pierde. */
    fun commit(newState: JsonObject) {
        check(_canWrite.value) { "preluarea datelor vechi nu s-a terminat" }
        persist(newState)
    }

    /** `if(ch&&S.at)save()` din q3a.html: se scrie doar dacă `roll` a schimbat ceva și starea a mai fost salvată (nu o stare nouă, goală). */
    fun onResume(today: LocalDate) {
        val cur = _state.value
        val rolled = Agenda.roll(cur, today)
        if (rolled == cur) return
        if (_canWrite.value && ((cur["at"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0) != 0.0) try { persist(rolled) } catch (_: IOException) { } // disc plin: persist a pus deja starea în memorie
        else _state.value = rolled
    }

    private fun persist(s: JsonObject) {
        val n = JsonObject(s + ("at" to JsonPrimitive(System.currentTimeMillis())))
        _state.value = n
        store.save(n)
    }
}
