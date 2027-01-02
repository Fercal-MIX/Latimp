package ro.latimp.app.free

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.util.AtomicFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.openLink
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.truthy
import ro.latimp.app.cloud.Supa
import ro.latimp.app.data.LegacyImport
import ro.latimp.app.data.save
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.first.TextLink
import ro.latimp.app.lock.LocalLocked
import ro.latimp.app.remind.Rows
import ro.latimp.core.Weather

private const val HOUR_MS = 3_600_000L
private const val TRIES = 12
private const val RETRY_MS = 60_000L
private const val MET = "https://www.met.no/en"
private const val CLOUD = "M7 14h10a4 4 0 0 0 .4-8 6 6 0 0 0-11.5 1.6A3.3 3.3 0 0 0 7 14z"
private const val TEMP = "temp"
/** `IC` (q2), pentru [Weather.word]. */
private val ICONS = mapOf(
    "sun" to siteIcon("sun", "M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0z", "M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"),
    "cloud" to siteIcon("cloud", "M7 18h10a4 4 0 0 0 .4-8 6 6 0 0 0-11.5 1.6A3.3 3.3 0 0 0 7 18z"),
    "rain" to siteIcon("rain", "M7 15h10a4 4 0 0 0 .4-8 6 6 0 0 0-11.5 1.6A3.3 3.3 0 0 0 7 15z", "M8 18l-1 2.5M12 18l-1 2.5M16 18l-1 2.5"),
    "snow" to siteIcon("snow", CLOUD, "M8 18h.01M12 18h.01M16 18h.01M10 21h.01M14 21h.01"),
    "storm" to siteIcon("storm", CLOUD, "M12.5 15l-2 3.5h3l-2 3.5"),
    "fog" to siteIcon("fog", "M4 9h16M6 13h12M4 17h16"),
    "partly" to siteIcon("partly", "M5.5 8.5a3 3 0 1 0 6 0a3 3 0 1 0-6 0z", "M8.5 2.5v1.2M3.7 8.5H2.5M5 5l.8.8M12 5l-.8.8", "M9 19h8.5a3.5 3.5 0 0 0 .3-7 5 5 0 0 0-9.5 1.4A2.8 2.8 0 0 0 9 19z"),
    TEMP to siteIcon(TEMP, "M10 14.5V5a2 2 0 0 1 4 0v9.5a4 4 0 1 1-4 0z", "M12 9v7"),
)

/**
 * Vremea automată (`latimp.wx`, q8f): locul rotunjit cu ultima prognoză, `{on,la,lo,d,t}`, sau „Nu acum”, `{no}`. Stă în `weather.json`, doar pe telefon: nu în agendă, deci nici în cont.
 * La prima pornire o ia pe cea din aplicația veche. Constructorul lucrează cu discul; restul se cheamă de pe firul principal și scrie pe alt fir.
 */
// shortcut: locul pornit în aplicația veche rămâne și în datele ei din WebView, care nu se ating până nu se șterg toate, la etapa 8
class WeatherStore(dir: File, private val supa: Supa, private val legacy: LegacyImport, private val now: () -> Long) {
    private val file = AtomicFile(File(dir, "weather.json"))
    private var data by mutableStateOf(runCatching { Json.parseToJsonElement(file.readFully().decodeToString()) as JsonObject }.getOrDefault(JsonObject(emptyMap())))
    private val disk = CoroutineScope(Dispatchers.IO.limitedParallelism(1)) // un singur fir: scrierile ajung în ordinea lor
    private var failedAt = 0L
    init {
        if (data.isEmpty()) legacy.weather()?.let { data = it; keep(it) }
        if (file.baseFile.exists()) runCatching { legacy.dropWeather() } // și dacă omul a răspuns înaintea unei preluări reluate
    }
    /** Ultima încercare n-a mers. */
    var failed by mutableStateOf(false); private set
    /** Crește la fiecare apăsare care cere prognoza. */
    internal var asked by mutableIntStateOf(0); private set

    private fun num(k: String) = (data[k] as? JsonPrimitive)?.doubleOrNull
    private val place: Pair<Double, Double>? get() { val la = num("la"); val lo = num("lo"); return if (truthy(data["on"]) && la != null && lo != null) la to lo else null }
    /** Pornită; locul e știut, deci prognoza se poate cere. */
    val on: Boolean get() = place != null
    /** „Nu acum” sau „Oprește”. Se pornește la loc din „Ajustează” ([WeatherBack]), cu locul de atunci. */
    val refused: Boolean get() = truthy(data["no"])
    val forecast: Weather.Forecast? get() = if (on) Weather.read(data["d"]) else null
    /** Când a venit [forecast], după ceasul telefonului. */
    val at: Long get() = num("t")?.toLong() ?: 0

    /** Prognoza nu mai e din ultima oră. */
    fun old(): Boolean = now() - at !in 0 until HOUR_MS

    fun start(lat: Double, lon: Double) { write(JsonObject(mapOf("on" to JsonPrimitive(1), "la" to JsonPrimitive(lat), "lo" to JsonPrimitive(lon)))); again() }
    fun again() { failed = false; asked++ }

    /** Locul dispare din datele acestei aplicații. */
    fun off() { write(JsonObject(mapOf("no" to JsonPrimitive(1)))); failed = false }

    private fun write(o: JsonObject) { data = o; disk.launch { keep(o) } }
    private fun keep(o: JsonObject) { runCatching { file.save(o.toString().encodeToByteArray()) }.onFailure { file.delete() } } // mai bine se întreabă din nou decât să rămână pe disc un loc oprit

    /** `wxLoad`: cel mult o dată pe oră, dacă prognoza are ziua de azi; după o încercare care n-a mers, abia peste un minut, dacă nu apasă omul. Oprită la mijloc, nu schimbă nimic. */
    suspend fun refresh(today: LocalDate): Unit = withContext(Dispatchers.Main) {
        val p = place ?: return@withContext
        if (!old() && forecast?.day(today) != null) return@withContext
        if (failed && now() - failedAt in 0 until RETRY_MS) return@withContext
        failed = false
        val got = supa.area("wx", p.first, p.second, TRIES)?.takeIf { Weather.read(it)?.day(today) != null }
        if (place != p) return@withContext // oprită chiar atunci
        if (got == null) { failed = true; failedAt = now() } else write(JsonObject(data + mapOf("d" to got, "t" to JsonPrimitive(now()))))
    }
}

/** Cere prognoza doar cât „Idei” se vede: nici din altă filă, nici din fundal, nici sub PIN. */
@Composable
internal fun WeatherRefresh(w: WeatherStore, today: LocalDate) {
    val owner = LocalLifecycleOwner.current; val locked = LocalLocked.current
    LaunchedEffect(w, w.on, w.asked, today, locked) { if (w.on && !locked) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { w.refresh(today) } }
}

/**
 * `wxCard` (q8f). [own]: vremea aleasă de om; [day]: ziua întrebării, `null` = azi. Diferențe voite: refuzul locației se spune în card, cu butonul care îl rezolvă (pe site trece ca mesaj);
 * o prognoză veche își spune ora; „Ideile țin cont” apare doar la ploaie și frig, singurele care scot idei ([ro.latimp.core.Leisure.ideas]); „din Ajustează” arată ce a ales omul (site-ul scrie acolo vremea de azi).
 */
@Composable
internal fun WeatherCard(w: WeatherStore, today: LocalDate, own: String?, day: LocalDate?, onOff: () -> Unit) {
    if (w.on) Report(w, today, own, day) { w.off(); onOff() } else if (!w.refused) Offer(w)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Offer(w: WeatherStore) {
    val place = rememberPlace(perDegree = 10, onPlace = w::start)
    Card("partly", stringResource(R.string.wx_title), null, stringResource(place.problem?.text ?: R.string.wx_body)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceButton(place, "wx_on", R.string.wx_on)
            TextLink("wx_later", R.string.wx_later, quiet = true, about = stringResource(R.string.wx_title), onClick = w::off)
        }
    }
}

/** „Vremea automată”, lângă filtrele de vreme, cât e oprită: o pornește la loc, cu locul aflat acum. */
@Composable
internal fun WeatherBack(w: WeatherStore) {
    val place = rememberPlace(perDegree = 10, onPlace = w::start)
    place.problem?.let { Text(stringResource(it.text), Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp) }
    PlaceButton(place, "wx_back", R.string.wx_title, quiet = true)
}

/** Butonul care pornește căutarea sau, după un refuz, cel care îl rezolvă. */
@Composable
private fun PlaceButton(place: Place, tag: String, label: Int, quiet: Boolean = false) {
    val p = place.problem
    if (place.busy) Loading() else if (p == null) TextLink(tag, label, quiet, onClick = place.ask) else TextLink("wx_solve", p.button, onClick = place.solve)
}

/** În locul butonului: apăsat din nou, n-ar avea ce face. */
@Composable
private fun Loading() = Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 6.dp), Alignment.Center) { Text(stringResource(R.string.wx_load), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, fontWeight = FontWeight.W700) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Report(w: WeatherStore, today: LocalDate, own: String?, day: LocalDate?, onOff: () -> Unit) {
    val f = w.forecast; val d = f?.day(today); val now = f?.now; val loc = appLocale(); val uri = LocalUriHandler.current; val name = stringResource(R.string.wx_title)
    if (d == null) return Card(TEMP, stringResource(if (w.failed) R.string.wx_failed else R.string.wx_load), null, if (w.failed) stringResource(R.string.wx_failed_body) else null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (w.failed) TextLink("wx_again", R.string.place_again, onClick = w::again)
            TextLink("wx_off", R.string.wx_stop, quiet = true, about = name, onClick = onOff)
        }
    }
    val (icon, word) = Weather.word(d); val kind = Weather.kind(d); val old = w.old()
    fun withWord(t: String) = t + if (word.isEmpty()) "" else ", " + tr(word, loc)
    val at = Instant.ofEpochMilli(w.at).atZone(ZoneId.systemDefault())
    val since = when {
        old -> stringResource(R.string.wx_at, (if (at.toLocalDate() == today) "" else shortDate(at.toLocalDate(), loc) + ", ") + DateTimeFormatter.ofPattern("HH:mm").format(at)) + " "
        now != null -> stringResource(R.string.wx_now, now) + " "
        else -> ""
    }
    val about = if (own != null) stringResource(R.string.wx_own, tr(own)) else if (day != null && day > today) stringResource(R.string.wx_other) else if (kind == null) stringResource(R.string.wx_plain) else if (kind in listOf("Ploaie", "Frig")) stringResource(R.string.wx_used, tr(kind)) else stringResource(R.string.wx_fine)
    Card(icon, stringResource(R.string.wx_today, withWord(if (d.mn == d.mx) "${d.mx}°" else "${d.mn}…${d.mx}°")), if (d.mn == d.mx) null else stringResource(R.string.wx_today, withWord(pluralStringResource(R.plurals.wx_between, abs(d.mx), d.mn, d.mx))), since + about) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.heightIn(min = 48.dp), Alignment.Center) { Text(stringResource(R.string.wx_src), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp) }
            TextLink("wx_src", "MET Norway", quiet = true) { openLink(uri, MET) }
            if (old && w.failed) TextLink("wx_again", R.string.place_again, onClick = w::again)
            TextLink("wx_off", R.string.wx_stop, quiet = true, about = name, onClick = onOff)
        }
    }
}

/** [said]: titlul pentru TalkBack, unde „1…9°” nu se citește ca interval. */
@Composable
private fun Card(icon: String, title: String, said: String?, body: String?, actions: @Composable ColumnScope.() -> Unit) = Box(Modifier.padding(top = 14.dp)) { Rows {
    Column(Modifier.fillMaxWidth().testTag("wx_card").padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (LocalDensity.current.fontScale <= 1.5f) Icon(ICONS.getValue(icon), null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary) // cu text foarte mare, cuvintele lungi au nevoie de tot rândul
            Column(Modifier.weight(1f)) {
                Text(title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite; if (said != null) contentDescription = said }, fontWeight = FontWeight.W700)
                if (body != null) Text(body, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
} }
