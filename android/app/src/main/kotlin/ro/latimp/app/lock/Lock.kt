package ro.latimp.app.lock

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ro.latimp.app.data.LegacyImport

/** Blocarea cu PIN: forma, fără reguli. */
class Lock(dir: File, old: LegacyImport, clock: () -> Long, wall: () -> Long) {
    sealed interface Result {
        data object Ok : Result
        data object Wrong : Result
        data class Wait(val seconds: Long) : Result
        data object Unreadable : Result
    }

    val on: StateFlow<Boolean> = MutableStateFlow(false)
    val locked = false
    var bio = false
    var after = 0
    suspend fun load() { }
    suspend fun check(input: String): Result = Result.Wrong
    suspend fun set(pin: String) { }
    fun clear() { }
}
