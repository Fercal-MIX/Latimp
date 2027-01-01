package ro.latimp.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.remind.ReminderReceiver
import ro.latimp.app.remind.localized
import ro.latimp.core.Agenda
import ro.latimp.core.Reminders

/**
 * Widgetul: următorul termen (cu zilele rămase) și încă trei. Numele clasei, preferințele și forma datelor sunt cele din aplicația veche: widgeturile puse deja pe ecran
 * rămân acolo și merg și înainte de prima deschidere. Citește doar preferințele, niciodată [AppCore]; datele le scrie [WidgetData].
 */
class LtWidget : AppWidgetProvider() {
    /** La punerea pe ecran, la pornirea telefonului și după actualizare. */
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = update(ctx)

    companion object {
        /** Alarma de la miezul nopții, spre [ReminderReceiver]. */
        const val MIDNIGHT = "ro.latimp.app.WIDGET_DAY"
        private const val KEY = "data"
        private val ROWS = listOf(R.id.lt_r1t to R.id.lt_r1w, R.id.lt_r2t to R.id.lt_r2w, R.id.lt_r3t to R.id.lt_r3w)
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("latimp_widget", Context.MODE_PRIVATE)

        /** Doar din [WidgetData], pe rând. `commit`: din receptor, procesul poate fi oprit imediat după. Se redesenează și cu aceleași date: zilele și alarma pot fi rămase în urmă. */
        suspend fun save(ctx: Context, data: String) = withContext(Dispatchers.IO) {
            if (runCatching { prefs(ctx).getString(KEY, null) }.getOrNull() != data) prefs(ctx).edit().putString(KEY, data).commit()
            update(ctx)
        }

        /** Redesenează widgeturile de pe ecran și reașază alarma. O eroare a sistemului nu are voie să oprească memento-urile, care vin prin același receptor. */
        fun update(ctx: Context) {
            runCatching {
                val m = AppWidgetManager.getInstance(ctx) ?: return // telefon fără widgeturi
                draw(ctx, m, m.getAppWidgetIds(ComponentName(ctx, LtWidget::class.java)))
            }.onFailure { Log.w("LtWidget", "not updated: ${it.javaClass.simpleName}") }
        }

        /** Pe rând: vine de pe firul principal și de pe cel de scriere, iar ultima desenare trebuie să fie cea cu datele noi. */
        @Synchronized private fun draw(ctx: Context, m: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val now = AppCore.clock(); val zone = ZoneId.systemDefault(); val today = now.atZone(zone).toLocalDate()
            // `setWindow`: `set` poate întârzia cu ore o alarmă pusă cu o zi înainte. Fără widget nu se mai pune.
            runCatching {
                ctx.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, today.plusDays(1).millis(zone), 600_000,
                    PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ReminderReceiver::class.java).setAction(MIDNIGHT), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }.onFailure { Log.w("LtWidget", "alarm not set: ${it.javaClass.simpleName}") }
            m.updateAppWidget(ids, views(ctx, today.millis(zone)))
        }

        private fun views(ctx: Context, today: Long): RemoteViews {
            var en = false
            val items = runCatching {
                val o = Json.parseToJsonElement(prefs(ctx).getString(KEY, null) ?: "{}").jsonObject
                en = (o["lang"] as? JsonPrimitive)?.content == "en"
                fun text(x: JsonObject, k: String) = (x[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
                // rotunjit: o zi cu ora schimbată are 23 sau 25 de ore, iar în alt fus miezul nopții scris acasă cade la altă oră
                (o["items"] as? JsonArray).orEmpty().map { it.jsonObject }.map { Triple(((it["d"]!!.jsonPrimitive.long - today) / 86_400_000.0).roundToLong(), text(it, "t"), text(it, "l")) }
                    .filter { it.first >= 0 }.take(4)
            }.getOrDefault(emptyList())
            val c = localized(ctx, en)
            val v = RemoteViews(ctx.packageName, R.layout.lt_widget)
            v.setTextViewText(R.id.lt_h, c.getString(R.string.widget_title))
            val (n, title, date) = items.firstOrNull() ?: Triple(null, c.getString(R.string.widget_empty), c.getString(R.string.widget_empty_sub))
            v.setTextViewText(R.id.lt_n, n?.toString() ?: "–")
            v.setTextViewText(R.id.lt_u, if (n == null) "" else c.getString(if (n == 1L) R.string.unit_day else R.string.unit_days))
            v.setTextViewText(R.id.lt_t, title)
            v.setTextViewText(R.id.lt_d, date)
            ROWS.forEachIndexed { i, (t, w) ->
                val x = items.getOrNull(i + 1)
                v.setTextViewText(t, x?.second.orEmpty())
                v.setTextViewText(w, when (val left = x?.first) { null -> ""; 0L -> c.getString(R.string.when_today); 1L -> c.getString(R.string.when_tomorrow); else -> c.resources.getQuantityString(R.plurals.when_days, left.toInt(), left.toInt()) })
            }
            ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
                v.setOnClickPendingIntent(R.id.lt_root, PendingIntent.getActivity(ctx, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            return v
        }
    }
}

private fun LocalDate.millis(zone: ZoneId) = atStartOfDay(zone).toInstant().toEpochMilli()

/** `wg` din q9x: `{lang, items: [{t: titlu, d: miezul nopții locale, l: data scurtă}]}`, cel mult 8 termene viitoare, în ordinea zilelor. [hidden] = fără titluri. */
fun widgetData(state: JsonObject, today: LocalDate, hidden: Boolean, zone: ZoneId, names: Map<String, String>): JsonObject {
    val en = Reminders.english(state)
    val items = (state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filterNot(Agenda::isEx)
        .mapNotNull { x -> (x["d"] as? JsonPrimitive)?.contentOrNull?.takeIf(Agenda::okDate)?.let { LocalDate.parse(it) to x } }
        .filter { it.first >= today }.sortedBy { it.first }.take(8)
    return JsonObject(mapOf("lang" to JsonPrimitive(if (en) "en" else "ro"), "items" to JsonArray(items.map { (d, x) -> JsonObject(mapOf(
        "t" to JsonPrimitive(if (!hidden) Agenda.title(x, names).take(60) else if (en) "Deadline" else "Termen"),
        "d" to JsonPrimitive(d.millis(zone)), "l" to JsonPrimitive(Reminders.short(d, en)),
    )) })))
}

/** Scrie datele widgetului după orice schimbare a stării, și după cele venite din cont, care nu trec prin `onSaved`. */
class WidgetData(private val ctx: Context, private val core: AppCore, private val now: () -> Instant) {
    private val lock = Mutex() // altfel o scriere începută înainte de pornirea PIN-ului s-ar putea termina după cea fără titluri
    private var wait: Job? = null
    private var cleared = false

    /** Din [AppCore], după încărcare. */
    fun start() {
        core.scope.launch { core.app.state.collect { refresh() } }
        core.scope.launch { core.lock.on.drop(1).collect { refresh(300) } }
    }

    /** La 0,8 s după ultima cerere, ca pe site; la schimbarea PIN-ului, 300. Pe firul principal. */
    fun refresh(ms: Long = 800) {
        wait?.cancel()
        wait = core.scope.launch { delay(ms); core.scope.launch { write() } } // separat, ca în [ro.latimp.app.remind.Scheduler]
    }

    /** La ieșirea din aplicație: procesul poate fi oprit imediat. */
    fun finishWaiting() { if (wait?.isActive == true) { wait?.cancel(); core.scope.launch { write() } } }

    /** Golește widgetul, înainte de ștergerea datelor de pe telefon. După ea procesul nu mai scrie nimic: agenda e încă în memorie și ar aduce titlurile înapoi. */
    suspend fun clear() = withContext(Dispatchers.Main.immediate) {
        cleared = true; wait?.cancel()
        lock.withLock { LtWidget.save(ctx, "{}") }
    }

    /** Ștergerea datelor nu a mers: widgetul își ia datele înapoi. */
    suspend fun restore() { cleared = false; write() }

    /** Cu datele reînnoite doar în memorie. Cât preluarea așteaptă un ecran sau agenda nu se poate citi, widgetul rămâne cu ce avea. */
    suspend fun write() = withContext(Dispatchers.Main.immediate) { lock.withLock {
        try {
            if (cleared || !core.ready()) return@withLock
            val state = core.app.state.value; val zone = ZoneId.systemDefault(); val today = now().atZone(zone).toLocalDate()
            val data = withContext(Dispatchers.IO) {
                // o reînnoire care eșuează nu are voie să lase pe ecran titlurile de dinaintea PIN-ului
                val s = runCatching { Agenda.roll(state, today) }.getOrDefault(state)
                widgetData(s, today, core.locked(), zone, typeNames(localized(ctx, Reminders.english(s)))).toString()
            }
            LtWidget.save(ctx, data)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("WidgetData", "not written: ${e.javaClass.simpleName}") }
    } }
}
