package ro.latimp.app.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.util.AtomicFile
import java.io.File
import java.time.Duration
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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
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

/**
 * Două evidențe, care nu se amestecă, pe disc ca să treacă de oprirea procesului.
 *
 * A telefonului, după ceasul lui; doar alarma de aici se uită la ea:
 * - [plan], programul, calculat în fusul [zone], și [quiet], ce nu sună de aici din el: ce trimite serverul pe un telefon legat ([PushLink]) sau tot, cu notificările oprite;
 * - [shown]: semnele a ce s-a arătat, cu clipa de la care sunt adevărate. Unul din viitor vine dintr-un ceas dat înainte și între timp pus la loc, deci nu mai contează.
 *
 * A serverului, după ceasul lui; doar programul trimis se uită la ea. [sent]: ultimul program primit de el de la acest telefon, legat sau nu, pentru contul [account],
 * plus ce a trimis dinainte. Un memento e trimis când i-a trecut ora, oricând ar fi sunat pe acest telefon. `null` = nimic încă.
 */
private data class Book(
    val zone: ZoneId, val plan: List<Reminder> = emptyList(), val quiet: List<Reminder> = emptyList(), val shown: Map<String, Instant> = emptyMap(),
    val account: String? = null, val sent: List<Reminder>? = null,
)

/**
 * Serverul trimite acest memento, cu toate termenele din el. Unul nou sau schimbat, încă netrimis, sună deci de aici.
 * Mesajul lui numește doar primul termen: cu altul în față acoperă doar dacă acela e „prea aproape” (a sunat deja aici); altfel a fost șters sau rezolvat între timp.
 */
private fun List<Reminder>.covers(r: Reminder) = any { it.at == r.at && (it.tag == r.tag || kind(it.tag) == kind(r.tag) && it.items.firstOrNull()?.late == true) && it.items.map(::key).containsAll(r.items.map(::key)) }

/** Programul memento-urilor și alarma locală, una singură, pentru cel mai apropiat. Când sună, arată ce a ajuns la termen și starea mai cere, apoi o pune pe următoarea. */
class Scheduler(private val ctx: Context, private val core: AppCore, private val now: () -> Instant) {
    private val file by lazy { AtomicFile(File(ctx.filesDir, "remind.json")) }
    private val alarms get() = ctx.getSystemService(AlarmManager::class.java)
    private val alarm get() = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ReminderReceiver::class.java).setAction(FIRE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private val lock = Mutex()
    private var book: Book? = null
    private var onDisk: Book? = null
    private var wait: Job? = null

    /** Din [AppCore], după încărcare: orice schimbare a stării (și cele venite din cont, care nu trec prin `onSaved`), a setărilor din panou sau a sesiunii reface programul. */
    fun start() { core.scope.launch { merge(core.app.state, core.config.rules, core.config.fcm, core.supa.session).collect { refresh() } } }

    /** `later()` (q9n): programul se reface la 1,5 s după ultima cerere. Pe firul principal. */
    fun refresh() {
        wait?.cancel()
        wait = core.scope.launch { delay(1500); core.scope.launch { fire() } } // separat: o cerere nouă nu oprește la mijloc o refacere începută
    }

    /** La ieșirea din aplicație: ce aștepta cele 1,5 s se face acum, fiindcă procesul poate fi oprit imediat (glisat din Recente). */
    fun finishWaiting() { if (wait?.isActive == true) { wait?.cancel(); core.scope.launch { fire() } } }

    /**
     * Arată ce a ajuns la termen în ultimele 24 de ore (o dată), reface programul și pune alarma următoare. Nicio eroare nu lasă telefonul fără alarmă.
     * Agenda doar o citește: rulează și fără ecran, când ora telefonului poate fi greșită. `false` = preluarea din aplicația veche nu s-a făcut: sună doar ce programase ea ([ringOld]).
     */
    suspend fun fire(): Boolean = withContext(Dispatchers.Main.immediate) { lock.withLock {
        try { run() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "reminders failed: ${e.javaClass.simpleName}"); true }
    } }

    private suspend fun run(): Boolean {
        val t = now(); val zone = ZoneId.systemDefault()
        val retry = t.plus(15, ChronoUnit.MINUTES)
        if (core.notifier.here) arm(retry) // cea care a sunat e consumată, iar procesul poate fi oprit oricând până la alarma adevărată
        val ready = try { core.ready() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "state not loaded: ${e.javaClass.simpleName}"); null }
        if (ready == false) { ringOld(t, retry); return false }
        val link = if (ready == true) core.push else null
        val real = link?.now ?: t // alarma de aici merge după ceasul telefonului, programul trimis după al serverului
        val stored = (book ?: withContext(Dispatchers.IO) { load() }.also { onDisk = it } ?: if (ready == true) fromOldApp(t, zone) else Book(zone)).inZone(zone)
        // Ce a tăcut aici și i-a venit ora se socotește arătat, fiindcă îl trimite serverul. E o presupunere: nu aflăm dacă mesajul a ajuns, iar un telefon fără rețea la ora lui îl poate pierde.
        val old = stored.copy(shown = stored.shown.filterValues { it <= t }.plusMarks(stored.quiet.filter { it.at <= t }, zone) { it.at })
        val account = link?.account ?: stored.account
        val had = stored.sent.takeIf { account == stored.account }.let { link?.accepted?.over(it.orEmpty()) ?: it }
        val on = if (ready == true) core.notifier.wanted else core.notifier.here
        if (!on && link?.sharing != true) {
            keep(old.copy(plan = emptyList(), quiet = emptyList(), account = account, sent = had))
            link?.follow(emptyList(), core.app.state.value, real)
            if (link?.unfinished(emptyList()) == true) arm(t.plus(link.pause(emptyList()))) else alarms.cancel(alarm)
            return true
        }
        val recent = old.plan.filter { it.at > t.minus(1, ChronoUnit.DAYS) }
        val allowed = on && core.notifier.allowed
        val saved = core.app.state.value; var state = saved; var share: List<Reminder>? = null
        val step = try {
            if (ready == null) null else {
                val rl = Config.rl(core.config.rules.value); val names = typeNames(core.notifier.texts())
                fun rolled(at: Instant) = Agenda.roll(saved, at.atZone(zone).toLocalDate()) // reînnoirea rămâne aici; o scrie doar un ecran
                withContext(Dispatchers.Default) {
                    if (link?.sharing == true) share = Planner(rolled(real), zone, rl, names).step(stored.plan + had.orEmpty(), real, had.orEmpty().filter { it.at <= real }.flatMap { allMarks(it, zone) }.toSet(), false).second
                    state = rolled(t)
                    Planner(state, zone, rl, names).step(recent, t, old.shown.keys, allowed)
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w(TAG, "plan failed: ${e.javaClass.simpleName}"); null }
        // fără calcul: programul salvat, din care iese doar ce se vede direct în stare că nu mai e; se reîncearcă cel târziu mâine
        val (due, next) = step ?: recent.filter { ready == null || stillThere(state, it, zone) }.partition { it.at <= t }.let { (d, n) -> d.filter { allowed && !seen(it, zone, old.shown.keys) } to n }
        // întâi arătat, apoi notat: un proces oprit între ele repetă memento-ul, nu îl pierde
        // cu altă etichetă dacă serverul are una la fel, dar mai săracă: mesajul lui, venit după, nu are voie să o înlocuiască
        val (done, failed) = due.partition { r -> runCatching { core.notifier.show(if (link?.linked != false && had.orEmpty().any { it.tag == r.tag }) r.copy(tag = r.tag + "+") else r) }.onFailure { Log.w(TAG, "not shown", it) }.isSuccess }
        val forServer = share ?: next
        val sent = had ?: forServer.takeIf { link?.linked == true } // legat fără să fi trimis nimic: prima pornire după aplicația veche, iar serverul are programul ei
        val quiet = if (link == null) old.quiet else if (!on) next else if (link.linked) next.filter { sent.orEmpty().covers(it) } else emptyList()
        // Programul acoperă 60 de zile: și când e gol, se reface singur înainte să apară ceva în el. Legătura cu serverul se reia mai des.
        val latest = t.plus(minOf(if (step == null) RETRY else WINDOW, link?.pause(forServer) ?: WINDOW))
        arm(minOf(next.firstOrNull { it !in quiet }?.at ?: latest, if (failed.isEmpty()) latest else retry))
        keep(Book(zone, failed + next, quiet, old.shown.plusMarks(done, zone) { it.dayStart(zone) }, account, sent))
        if (step != null) link?.follow(forServer, saved, real)
        return true
    }

    /**
     * Cât preluarea așteaptă un ecran, alarmele aplicației vechi nu mai sună: arătăm noi ce programase, cu textele ei, ce a ajuns la termen în ultimele 24 de ore, o dată.
     * Alarma întâi: un proces oprit la mijloc nu rupe șirul.
     */
    private suspend fun ringOld(t: Instant, retry: Instant) {
        val shown = core.notifier.oldShown
        val (due, next) = withContext(Dispatchers.IO) { core.notifier.oldReminders() }.filter { it.at > t.minus(1, ChronoUnit.DAYS) && it.tag !in shown }.partition { it.at <= t }
        val at = next.firstOrNull()?.at
        if (at != null) arm(at) else alarms.cancel(alarm)
        if (!core.notifier.allowed) return
        val failed = due.filter { r -> runCatching { core.notifier.showOld(r) }.onFailure { Log.w(TAG, "not shown", it) }.isFailure }
        if (failed.isNotEmpty()) arm(minOf(retry, at ?: retry))
    }

    /**
     * Prima refacere de după preluare: ce avea programat aplicația veche până acum, ca unul care nu a apucat să sune să vină, iar cele arătate de [ringOld] să nu se repete, nici ca „prea aproape”.
     * Depozitul ei nu spune termenele din spatele unui memento; le știe programul site-ului, refăcut pentru clipa dinaintea primului rămas.
     */
    private suspend fun fromOldApp(t: Instant, zone: ZoneId): Book {
        val old = withContext(Dispatchers.IO) { if (file.baseFile.exists()) emptyList() else core.notifier.oldReminders() }.filter { it.at <= t.plusSeconds(60) }
        if (old.isEmpty()) return Book(zone)
        val rung = old.filter { it.tag in core.notifier.oldShown }
        val state = core.app.state.value; val rl = Config.rl(core.config.rules.value); val names = typeNames(core.notifier.texts())
        return withContext(Dispatchers.Default) { runCatching {
            fun List<Reminder>.has(r: Reminder) = any { it.at == r.at && kind(it.tag) == kind(r.tag) }
            val plan = Reminders.plan(state, old.first().at.minusSeconds(61), zone, rl, names).filter { old.has(it) }
            Book(zone, plan, shown = emptyMap<String, Instant>().plusMarks(plan.filter { rung.has(it) }, zone) { it.dayStart(zone) })
        }.onFailure { Log.w(TAG, "old plan failed: ${it.javaClass.simpleName}") }.getOrDefault(Book(zone)) }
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
        private val RETRY = Duration.ofDays(1)
        internal val WINDOW = Duration.ofDays(30)
    }
}

private fun Reminder.dayStart(zone: ZoneId) = at.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()

/** Fus schimbat: aceeași oră locală, în fusul nou. Ce are serverul rămâne la clipa trimisă, până primește programul nou. */
private fun Book.inZone(to: ZoneId) = if (to == zone) this else copy(zone = to, plan = plan.map { if (fixed(it.tag)) it else it.copy(at = it.at.atZone(zone).toLocalDateTime().atZone(to).toInstant()) }.sortedBy { it.at })

// ---- pe disc ----

private fun encode(l: List<Reminder>) = JsonArray(l.map { r -> JsonObject(mapOf(
    "at" to JsonPrimitive(r.at.toString()), "title" to JsonPrimitive(r.title), "body" to JsonPrimitive(r.body), "tag" to JsonPrimitive(r.tag), "late" to JsonPrimitive(r.late),
    "items" to JsonArray(r.items.map { JsonArray(listOf(JsonPrimitive(it.id), JsonPrimitive(it.due), JsonPrimitive(it.late))) }),
)) })

private fun encode(b: Book): String = JsonObject(mapOf(
    "zone" to JsonPrimitive(b.zone.id), "plan" to encode(b.plan), "quiet" to encode(b.quiet), "shown" to JsonObject(b.shown.mapValues { JsonPrimitive(it.value.toString()) }), "account" to JsonPrimitive(b.account), "sent" to (b.sent?.let(::encode) ?: JsonNull),
)).toString()

private fun decode(s: String): Book {
    val o = Json.parseToJsonElement(s).jsonObject
    fun list(a: JsonArray) = a.map { e ->
        val r = e.jsonObject
        fun t(k: String) = r[k]!!.jsonPrimitive
        Reminder(Instant.parse(t("at").content), t("title").content, t("body").content, t("tag").content, t("late").boolean,
            r["items"]!!.jsonArray.map { i -> i.jsonArray.let { Item(it[0].jsonPrimitive.content, it[1].jsonPrimitive.content, it[2].jsonPrimitive.boolean) } })
    }
    return Book(ZoneId.of(o["zone"]!!.jsonPrimitive.content), list(o["plan"]!!.jsonArray), list(o["quiet"]!!.jsonArray), o["shown"]!!.jsonObject.mapValues { Instant.parse(it.value.jsonPrimitive.content) }, o["account"]!!.jsonPrimitive.contentOrNull, (o["sent"] as? JsonArray)?.let(::list))
}
