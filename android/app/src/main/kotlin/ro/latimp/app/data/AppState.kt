package ro.latimp.app.data

import android.util.Log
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

    /**
     * După preluare: citește de pe disc. Cu ea eșuată nu se cheamă (nu se știe dacă datele au PIN): rămâne agenda goală, în care nu se poate scrie.
     * [today] `null` = din fundal: datele nu se reînnoiesc (un ceas greșit ar muta abonamentele și le-ar trimite în cont); o face ecranul, prin [onResume].
     */
    fun load(today: LocalDate?) {
        _state.value = store.load(setAside = today != null)
        _canWrite.value = !import.needed() // după citire: dacă ea aruncă, nu se poate scrie peste ce e pe disc
        if (today != null) onResume(today)
    }

    /** Se incrementează la fiecare scriere eșuată (UI-ul arată mesajul). Starea rămâne în memorie și scrierea se reîncearcă la următoarea salvare sau revenire în aplicație. */
    val saveFailed: StateFlow<Int> get() = _saveFailed
    private val _saveFailed = MutableStateFlow(0)
    private var dirty = false
    /** Ultima scriere a eșuat: pe disc e o stare mai veche decât cea din memorie. */
    val unsaved: Boolean get() = dirty

    /** Chemat după fiecare salvare ([update], reînnoirea din [onResume]), nu și după [adopt]. */
    var onSaved: (() -> Unit)? = null

    /** Ca [onSaved], dar înainte de scriere: starea de acum și cea nouă. */
    var onChange: ((JsonObject, JsonObject) -> Unit)? = null

    /**
     * Orice schimbare făcută de utilizator: `f` primește starea curentă din memorie (nu o copie din compoziție), deci nu se pierde ce s-a schimbat între timp (altă atingere, [adopt]).
     * Ca `save()` din q2.html: `at` = momentul scrierii, memoria întâi, deci o eroare de disc nu pierde nimic. `null` = fără schimbare și fără scriere. Se apelează de pe firul principal.
     */
    fun update(f: (JsonObject) -> JsonObject?): JsonObject? {
        check(_canWrite.value) { "preluarea datelor vechi nu s-a terminat" }
        val next = f(_state.value) ?: return null
        persist(next)
        return _state.value
    }

    /** Ca `store()` de pe site, pentru starea venită din cont: se scrie așa cum e, fără să schimbe `at` și fără [onSaved]. */
    fun adopt(s: JsonObject) {
        check(_canWrite.value) { "preluarea datelor vechi nu s-a terminat" }
        write(s)
    }

    /** `if(ch&&S.at)save()` din q3a.html: se scrie doar dacă `roll` a schimbat ceva și starea a mai fost salvată (nu o stare nouă, goală); sau dacă o scriere anterioară a eșuat. */
    fun onResume(today: LocalDate) {
        val cur = _state.value
        val rolled = Agenda.roll(cur, today)
        val hadAt = ((cur["at"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0) != 0.0
        if (_canWrite.value && (dirty || (rolled != cur && hadAt))) persist(rolled)
        else if (rolled != cur) _state.value = rolled
    }

    private fun persist(s: JsonObject) {
        onChange?.invoke(_state.value, s)
        write(JsonObject(s + ("at" to JsonPrimitive(System.currentTimeMillis()))))
        onSaved?.invoke()
    }

    private fun write(n: JsonObject) {
        _state.value = n
        try { store.save(n); dirty = false } catch (e: Exception) { Log.w(TAG, "save failed", e); dirty = true; _saveFailed.value++ } // orice eroare de scriere (disc plin, SecurityException): fără blocare, cu mesaj și reîncercare
    }

    private companion object { const val TAG = "AppState" }
}
