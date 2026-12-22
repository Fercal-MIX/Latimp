package ro.latimp.app.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.util.AtomicFile
import java.io.File
import java.time.Instant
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
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.data.save
import ro.latimp.core.Agenda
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

    /** `later()` (q9n): programul se reface la 1,5 s după ultima cerere. Pe firul principal. */
    fun refresh() {
        wait?.cancel()
        wait = core.scope.launch { delay(1500); core.scope.launch { fire() } } // separat: o cerere nouă nu oprește la mijloc o refacere începută
    }

    /** La ieșirea din aplicație: ce aștepta cele 1,5 s se face acum, fiindcă procesul poate fi oprit imediat (glisat din Recente). */
    fun finishWaiting() { if (wait?.isActive == true) { wait?.cancel(); core.scope.launch { fire() } } }

    /**
     * Arată ce a ajuns la termen în ultimele 24 de ore (o dată), reface programul și pune alarma următoare. Nicio eroare nu lasă telefonul fără alarmă.
     * Agenda doar o citește: rulează și fără ecran, când ora telefonului poate fi greșită. `false` = preluarea din aplicația veche nu s-a făcut: nu s-a atins nimic.
     */
    suspend fun fire(): Boolean = withContext(Dispatchers.Main.immediate) { lock.withLock {
        try { run() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "reminders failed", e); true }
    } }

    private suspend fun run(): Boolean {
        val t = now(); val zone = ZoneId.systemDefault()
        val retry = t.plus(15, ChronoUnit.MINUTES)
        if (core.notifier.here) arm(retry) // cea care a sunat e consumată, iar procesul poate fi oprit oricând până la alarma adevărată
        val ready = try { core.ready() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "state not loaded", e); null }
        if (ready == false) return false
        val old = (book ?: withContext(Dispatchers.IO) { load() }.also { onDisk = it } ?: Book(zone)).inZone(zone)
        if (!(if (ready == true) core.notifier.wanted else core.notifier.here)) {
            alarms.cancel(alarm)
            keep(old.copy(plan = emptyList()))
            return true
        }
        val recent = old.plan.filter { it.at > t.minus(1, ChronoUnit.DAYS) }
        val allowed = core.notifier.allowed
        val saved = core.app.state.value; var state = saved
        val step = try {
            if (ready == null) null else {
                state = withContext(Dispatchers.Default) { Agenda.roll(saved, t.atZone(zone).toLocalDate()) } // reînnoirea rămâne aici; o scrie doar un ecran
                val p = Planner(state, zone, Config.rl(core.config.rules.value), typeNames(core.notifier.texts()), core.notifier.english)
                withContext(Dispatchers.Default) { p.step(recent, t, old.shown, allowed) }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "plan failed", e); null }
        // fără calcul: programul salvat, din care iese doar ce se vede direct în stare că nu mai e; se reîncearcă cel târziu mâine
        val (due, next) = step ?: recent.filter { ready == null || stillThere(state, it, zone) }.partition { it.at <= t }.let { (d, n) -> d.filter { allowed && !seen(it, zone, old.shown) } to n }
        // întâi arătat, apoi notat: un proces oprit între ele repetă memento-ul, nu îl pierde
        val (done, failed) = due.partition { r -> runCatching { core.notifier.show(r) }.onFailure { Log.w(TAG, "not shown", it) }.isSuccess }
        val latest = t.plus(if (step == null) 1 else 30, ChronoUnit.DAYS) // programul acoperă 60 de zile: și când e gol, se reface singur înainte să apară ceva în el
        arm(minOf(next.firstOrNull()?.at ?: latest, if (failed.isEmpty()) latest else retry))
        keep(Book(zone, failed + next, old.shown.plusMarks(done, zone)))
        return true
    }

    /** Până la Android 11 alarma exactă nu cere permisiune, ca în aplicația veche; de la 12 ar arunca fără ea, iar cea inexactă poate întârzia până la o oră. */
    private fun arm(at: Instant) {
        runCatching {
            if (Build.VERSION.SDK_INT < 31) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), alarm)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), alarm)
        }.onFailure { Log.w(TAG, "alarm not set", it) }
    }

    /** Memoria e cea bună: o eroare de disc nu arată memento-ul de două ori cât trăiește procesul. */
    private suspend fun keep(b: Book) {
        book = b
        if (b != onDisk) withContext(Dispatchers.IO) { runCatching { file.save(encode(b).encodeToByteArray()) } }.onSuccess { onDisk = b }.onFailure { Log.w(TAG, "plan not saved", it) }
    }

    /** `null` dacă lipsește sau e stricat; în jurnal fără mesajul erorii, care ar conține textul memento-urilor. */
    private fun load(): Book? = if (!file.baseFile.exists()) null else runCatching { decode(file.readFully().decodeToString()) }.onFailure { Log.w(TAG, "saved plan unreadable: ${it.javaClass.simpleName}") }.getOrNull()

    companion object {
        const val FIRE = "ro.latimp.app.REMIND"
        private const val TAG = "Scheduler"
    }
}

/** Fus schimbat: aceeași oră locală, în fusul nou. */
private fun Book.inZone(to: ZoneId) = if (to == zone) this else copy(zone = to, plan = plan.map { if (fixed(it.tag)) it else it.copy(at = it.at.atZone(zone).toLocalDateTime().atZone(to).toInstant()) }.sortedBy { it.at })

// ---- pe disc ----

private fun encode(b: Book): String = JsonObject(mapOf(
    "zone" to JsonPrimitive(b.zone.id),
    "plan" to JsonArray(b.plan.map { r -> JsonObject(mapOf(
        "at" to JsonPrimitive(r.at.toString()), "title" to JsonPrimitive(r.title), "body" to JsonPrimitive(r.body), "tag" to JsonPrimitive(r.tag), "late" to JsonPrimitive(r.late),
        "items" to JsonArray(r.items.map { JsonArray(listOf(JsonPrimitive(it.id), JsonPrimitive(it.due), JsonPrimitive(it.late))) }),
    )) }),
    "shown" to JsonArray(b.shown.map(::JsonPrimitive)),
)).toString()

private fun decode(s: String): Book {
    val o = Json.parseToJsonElement(s).jsonObject
    return Book(ZoneId.of(o["zone"]!!.jsonPrimitive.content), o["plan"]!!.jsonArray.map { e ->
        val r = e.jsonObject
        fun t(k: String) = r[k]!!.jsonPrimitive
        Reminder(Instant.parse(t("at").content), t("title").content, t("body").content, t("tag").content, t("late").boolean,
            r["items"]!!.jsonArray.map { i -> i.jsonArray.let { Item(it[0].jsonPrimitive.content, it[1].jsonPrimitive.content, it[2].jsonPrimitive.boolean) } })
    }, o["shown"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet())
}
