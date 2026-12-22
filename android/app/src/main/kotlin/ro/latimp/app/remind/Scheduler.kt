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
import ro.latimp.app.agenda.with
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

    /** `later()` (q9n): programul se reface la 1,5 s după ultima cerere. Pe firul principal. */
    fun refresh() {
        wait?.cancel()
        wait = core.scope.launch { delay(1500); core.scope.launch { fire() } } // separat: o cerere nouă nu oprește la mijloc o refacere începută
    }

    /**
     * Arată ce a ajuns la termen în ultimele 24 de ore (o dată), reface programul și pune alarma următoare. Nicio eroare nu lasă telefonul fără alarmă.
     * `false` = preluarea din aplicația veche nu s-a făcut: nu s-a atins nimic.
     */
    suspend fun fire(): Boolean = withContext(Dispatchers.Main.immediate) { lock.withLock { run() } }

    private suspend fun run(): Boolean {
        val ready = try { core.ready() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "state not loaded", e); null }
        if (ready == false) return false
        val t = now(); val zone = ZoneId.systemDefault()
        val old = (book ?: withContext(Dispatchers.IO) { load() }.also { onDisk = it } ?: Book(zone)).inZone(zone)
        if (!(if (ready == true) core.notifier.wanted else core.notifier.here)) {
            alarms.cancel(alarm)
            keep(old.copy(plan = emptyList()))
            return true
        }
        val recent = old.plan.filter { it.at > t.minus(1, ChronoUnit.DAYS) }
        val allowed = core.notifier.allowed
        val step = try {
            if (ready == null) null else {
                core.app.onResume(t.atZone(zone).toLocalDate()) // starea poate fi încărcată din altă zi
                val p = Planner(core.app.state.value, zone, Config.rl(core.config.rules.value), typeNames(core.notifier.texts()), core.notifier.english)
                withContext(Dispatchers.Default) { p.step(recent, t, old.shown, allowed) }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "plan failed", e); null }
        // fără calcul: programul salvat, din care iese doar ce se vede direct în stare că nu mai e; se reîncearcă cel târziu mâine
        val (due, next) = step ?: recent.filter { ready == null || stillThere(it) }.partition { it.at <= t }.let { (d, n) -> d.filter { allowed && !seen(it, zone, old.shown) } to n }
        val latest = t.plus(if (step == null) 1 else 30, ChronoUnit.DAYS) // programul acoperă 60 de zile: și când e gol, se reface singur înainte să apară ceva în el
        // alarma întâi: ce urmează nu are voie să rupă lanțul
        runCatching { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, minOf(next.firstOrNull()?.at ?: latest, latest).toEpochMilli(), alarm) }.onFailure { Log.w(TAG, "alarm not set", it) }
        due.forEach { r -> runCatching { core.notifier.show(r) }.onFailure { Log.w(TAG, "not shown", it) } }
        keep(Book(zone, next, old.shown.plusMarks(due, zone)))
        return true
    }

    private fun stillThere(r: Reminder) = r.items.isEmpty() || r.items.any { i ->
        core.app.state.value.item(i.id)?.let { it.str("d") == i.due && !truthy(it["mu"]) && !truthy(it["ex"]) && !AgendaView.snoozed(it, r.at) } ?: false
    }

    /** Memoria e cea bună: o eroare de disc nu arată memento-ul de două ori cât trăiește procesul. */
    private suspend fun keep(b: Book) {
        book = b
        if (b != onDisk) withContext(Dispatchers.IO) { runCatching { file.save(encode(b).encodeToByteArray()) } }.onSuccess { onDisk = b }.onFailure { Log.w(TAG, "plan not saved", it) }
    }

    /** `null` dacă lipsește sau e stricat. */
    private fun load(): Book? = runCatching { decode(file.readFully().decodeToString()) }.getOrNull()

    companion object {
        const val FIRE = "ro.latimp.app.REMIND"
        private const val TAG = "Scheduler"
    }
}

/** Memento-urile cerute de [state]. Un termen amânat tace până la clipa aleasă; pe site sună și memento-urile lui obișnuite de până atunci. */
private class Planner(private val state: JsonObject, private val zone: ZoneId, private val rl: JsonObject, private val names: Map<String, String>, private val english: Boolean) {
    private val items = (state["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    /** Ce se arată acum (din [saved], ce a ajuns la termen și starea mai cere) și programul de după. */
    fun step(saved: List<Reminder>, now: Instant, shown: Set<String>, allowed: Boolean): Pair<List<Reminder>, List<Reminder>> {
        val today = now.atZone(zone).toLocalDate()
        // Programul nou sare peste următorul minut și, pe 1 ale lunii, peste recapitularea de azi: acestea rămân din cel salvat.
        val kept = saved.filter { it.at <= now.plusSeconds(60) || (it.items.isEmpty() && it.at.atZone(zone).toLocalDate() == today) }
        val (due, soon) = kept.mapNotNull { still(it, shown) }.filterNot { seen(it, zone, shown) }.distinctBy { it.tag }.partition { it.at <= now }
        val show = if (allowed) due.map { asOf(it, today) } else emptyList()
        val after = shown.plusMarks(show, zone)
        return show to (soon + from(now, after)).filterNot { seen(it, zone, after) }.distinctBy { it.tag }.sortedBy { it.at }
    }

    private fun plan(s: JsonObject, now: Instant, skipLate: (Item) -> Boolean) = Reminders.plan(s, now, zone, rl, names, skipLate)

    private fun from(now: Instant, shown: Set<String>): List<Reminder> = plan(state, now) { key(it) in shown }.groupBy { it.at }.flatMap { (t, l) ->
        val asleep = l.any { r -> r.items.any { i -> state.item(i.id)?.let { AgendaView.snoozed(it, t) } ?: false } }
        if (asleep) l.filter { it.items.isEmpty() } + ofItems(t, l.flatMap { it.items }, shown) else l
    }

    /** Memento-urile termenelor exact la clipa [t], fără cele amânate până după ea; cele târzii, doar dacă sunt printre [known] (programate atunci). */
    private fun ofItems(t: Instant, known: List<Item>, shown: Set<String>): List<Reminder> {
        val ids = known.map { it.id }.toSet()
        val awake = state.with("items", JsonArray(items.filterNot { AgendaView.snoozed(it, t) }))
        return plan(awake, t.minusSeconds(61)) { key(it) in shown || it.id !in ids }.filter { it.at == t && it.items.isNotEmpty() }
    }

    /** Memento-ul programat [r], cum îl cere starea de acum; `null` dacă nu-l mai cere (termen șters, rezolvat, mutat, amânat, fără memento, pauză). */
    private fun still(r: Reminder, shown: Set<String>): Reminder? {
        val was = r.items.map(::key).toSet()
        val now = if (r.items.isNotEmpty()) ofItems(r.at, r.items, shown).filter { n -> n.items.any { key(it) in was } }
            else plan(state, r.at.minus(1, ChronoUnit.DAYS)) { true }.filter { it.at == r.at && it.items.isEmpty() } // din ajun: recapitularea lunii nu mai e în programul făcut pe 1
        return now.firstOrNull { kind(it.tag) == kind(r.tag) }
    }

    /** Arătat în altă zi decât cea programată: zilele rămase se numără de azi. */
    private fun asOf(r: Reminder, today: LocalDate): Reminder {
        if (kind(r.tag) != "lt-" || r.items.isEmpty() || r.at.atZone(zone).toLocalDate() == today) return r
        val due = LocalDate.parse(r.items[0].due)
        return r.copy(body = Reminders.dueText(ChronoUnit.DAYS.between(today, due).toInt(), due, r.items.size - 1, english))
    }
}

// ---- ce s-a arătat deja ----

private const val MAX_SHOWN = 500
private val MILLIS = Regex("\\d{13}")

private fun key(i: Item) = "${i.id}|${i.due}"
/** Felul memento-ului: eticheta fără clipă și fără termen (`lt-`, `lt-rn-`, `lt-wk-`, `lt-tr-<id>-1`…). */
private fun kind(tag: String) = tag.replace(MILLIS, "").substringBefore('~')
/** Clipe alese de utilizator, nu „ziua X la ora memento-urilor”: nu se mută cu fusul și pot fi mai multe într-o zi. */
private fun fixed(tag: String) = tag.startsWith("lt-sz-") || tag.startsWith("lt-test-")

/** Semnele memento-ului: un fel pe zi pentru fiecare termen, ca ora dată înapoi, alt fus sau altă oră aleasă în aceeași zi să nu-l repete. */
private fun marks(r: Reminder, zone: ZoneId): List<String> {
    if (fixed(r.tag)) return listOf(r.tag)
    val day = kind(r.tag) + r.at.atZone(zone).toLocalDate()
    return if (r.items.isEmpty()) listOf(day) else r.items.map { "$day|${key(it)}" }
}
private fun seen(r: Reminder, zone: ZoneId, shown: Set<String>) = shown.containsAll(marks(r, zone))
/** Plus termenul cu data lui, după care memento-ul târziu nu mai vine; doar cele mai noi [MAX_SHOWN]. */
private fun Set<String>.plusMarks(l: List<Reminder>, zone: ZoneId): Set<String> {
    val new = l.flatMap { r -> marks(r, zone) + r.items.map(::key) }.toSet()
    return if (new.isEmpty()) this else (this - new + new).toList().takeLast(MAX_SHOWN).toSet()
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
