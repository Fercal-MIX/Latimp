package ro.latimp.app.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.util.AtomicFile
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ro.latimp.app.AppCore
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.truthy
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.data.save
import ro.latimp.core.AgendaView
import ro.latimp.core.Config
import ro.latimp.core.Reminders
import ro.latimp.core.Reminders.Item
import ro.latimp.core.Reminders.Reminder

/** Ce s-a programat (cu fusul în care s-a calculat) și ce s-a arătat deja pe acest telefon. Pe disc, ca alarma să sune și după oprirea procesului. */
private data class Book(val zone: ZoneId, val plan: List<Reminder> = emptyList(), val shown: Set<String> = emptySet())

/** Memento-urile locale: o singură alarmă, pentru cel mai apropiat. Când sună, arată ce a ajuns la termen și starea mai cere, apoi o pune pe următoarea. */
class Scheduler(private val ctx: Context, private val core: AppCore, private val now: () -> Instant = Instant::now) {
    private val file by lazy { AtomicFile(File(ctx.filesDir, "remind.json")) }
    private val alarms get() = ctx.getSystemService(AlarmManager::class.java)
    private val alarm get() = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ReminderReceiver::class.java).setAction(FIRE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private val lock = Mutex()
    private var book: Book? = null
    private var onDisk: Book? = null
    private var wait: Job? = null

    /** Din [AppCore], după încărcare: orice schimbare a stării (și cele venite din cont, care nu trec prin `onSaved`) sau a regulilor din panou reface programul. */
    fun start() { core.scope.launch { merge(core.app.state, core.config.rules).collect { refresh() } } }

    /** `later()` (q9n): programul se reface la 1,5 s după ultima cerere. */
    fun refresh() {
        wait?.cancel()
        wait = core.scope.launch { delay(1500); core.scope.launch { fire() } } // separat: o cerere nouă nu oprește la mijloc o refacere începută
    }

    /**
     * Arată ce a ajuns la termen în ultimele 24 de ore (o dată), reface programul și pune alarma următoare. Nicio eroare nu lasă telefonul fără alarmă.
     * `false` = preluarea din aplicația veche nu s-a făcut: nu s-a atins nimic.
     */
    suspend fun fire(): Boolean = withContext(Dispatchers.Main.immediate) { lock.withLock { run() } }

    private suspend fun run(): Boolean = true

    companion object {
        const val FIRE = "ro.latimp.app.REMIND"
        private const val TAG = "Scheduler"
    }
}
