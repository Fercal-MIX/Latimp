package ro.latimp.app.free

import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round
import kotlin.random.Random
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.HeroText
import ro.latimp.app.agenda.Tag
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.fullDate
import ro.latimp.app.agenda.openLink
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.Select
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.TextBox
import ro.latimp.app.first.TextLink
import ro.latimp.app.first.Tiles
import ro.latimp.app.first.columns
import ro.latimp.app.remind.Rows
import ro.latimp.app.ui.Tab
import ro.latimp.app.ui.tabAccent
import ro.latimp.core.Ask
import ro.latimp.core.Breaks
import ro.latimp.core.Idea
import ro.latimp.core.Leisure
import ro.latimp.core.Weather

private const val MAPS = "https://www.google.com/maps/search/?api=1&query="
private val REFINE = listOf("cheap" to R.string.refine_cheap, "short" to R.string.refine_short, "in" to R.string.refine_in, "rain" to R.string.refine_rain)
// `PCOL` (q8k), fundal și text; al patrulea e #c96f4a pe site, unde textul are doar 3,2:1
private val LIGHT = Color(0xFFF4F2EA)
private val POSTERS = listOf(Color(0xFF11523A) to LIGHT, Color(0xFFB03D0B) to LIGHT, Color(0xFF1C7752) to LIGHT, Color(0xFFA95433) to LIGHT, Color(0xFF4F6B5C) to LIGHT, Color(0xFFF29A6E) to Color(0xFF1B1F16))

/** „Idei” (`ideasView`: q4a1, q8d). shortcut: cardul de plată și butoanele inteligenței artificiale, cu etapa 6 */
@Composable
internal fun IdeasView(state: JsonObject, today: LocalDate, content: JsonObject?, text: FreeText, weather: WeatherStore?, saved: List<Idea>, now: LocalDateTime, act: FreeActs, results: Modifier, onAsk: (Ask, String?) -> Unit) {
    val ask = text.ask; val cat = Leisure.categories.first { it.k == ask.cat }; val say = ask.cat == "say"
    // vremea automată se ține în seamă doar aici și în [FreeText.request]; ce a ales omul (`ask.wx`) e mereu înainte
    val forecast = weather?.forecast; fun auto(d: LocalDate?) = forecast?.day(d?.takeIf { it > today } ?: today)?.let(Weather::kind)
    val go = { a: Ask, d: LocalDate? -> text.day = d; onAsk(a, auto(d)) }
    if (weather != null) WeatherRefresh(weather, today)
    Inset {
        FreeHero("free_hero", fullDate(now.toLocalDate(), appLocale()), tr(Leisure.dayTitle(now)), stringResource(R.string.free_hero))
        if (weather != null && !say) WeatherCard(weather, today, ask.wx, text.day) { act.tip(R.string.wx_off) }
        FieldLabel(stringResource(R.string.free_suggest))
    }
    Chips { Leisure.suggestions(now).forEachIndexed { n, (t, a) -> val det = tr(a.det); Pill(tr(t), null, "sug_$n", 48.dp, card = true) { text.ask = a.copy(det = det); text.day = null; text.adjusting = a.filtered > 0 } } }
    Inset { FieldLabel(stringResource(R.string.free_cat)) }
    Chips { Leisure.categories.forEach { c -> Pill(tr(c.n), c == cat, "cat_${c.k}", 48.dp, card = true) { text.ask = Leisure.inCategory(text.ask, c.k) } } }
    Inset { FieldLabel(stringResource(R.string.free_sit)) }
    Chips { cat.situations.forEach { (k, n) -> Pill(tr(n), k == ask.sit, "sit_$k", 48.dp, card = true) { text.ask = text.ask.copy(sit = k) } } }
    Inset {
        if (!say) Adjust(text, auto(text.day), weather)
        val det = stringResource(R.string.free_det)
        FieldLabel(det)
        TextBox("free_det", ask.det, { text.ask = text.ask.copy(det = it) }, stringResource(if (say) R.string.free_det_say else R.string.free_det_ph), max = 200, modifier = Modifier.semantics { contentDescription = det }, onDone = { })
        Box(Modifier.padding(top = 16.dp)) {
            Tiles(listOf(true, false), columns(2, 1, 114, 222)) { first, m ->
                SheetButton(stringResource(if (first) R.string.free_go else R.string.free_any), primary = first, card = !first, modifier = m.testTag(if (first) "ideas_go" else "ideas_any")) { if (first) go(text.ask, null) else go(Leisure.surprise(text.ask, Random), null) }
            }
        }
        // shortcut: fără numărătoare cât aplicația e gratuită (`qline`, `ideasFree`); etapa 6
        Text(stringResource(R.string.free_unlimited), Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
    if (text.ideas.isNotEmpty()) key(text.asked) { Column(results) { Results(text, saved, say, act) { how ->
        val wx = auto(text.day); val a = Leisure.refine(text.ask.or(wx), how)
        go(if (text.ask.wx == null && a.wx == wx) a.copy(wx = null) else a, text.day) // vremea automată rămâne automată
    } } }
    Inset { Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
        WeekendCard(state, today, text, auto(Breaks.weekend(today).first)) { a, d -> text.adjusting = true; go(a, d) }
        ChallengeCard(state, content, today, text, act)
        if (ask.cat == "out" || ask.cat == "soc") Events(content)
    } }
}

/** `.hero` în culoarea filei. */
@Composable
internal fun FreeHero(tag: String, label: String, title: String, sub: String) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(tabAccent(Tab.FREE, isSystemInDarkTheme())).padding(22.dp).testTag(tag).semantics(mergeDescendants = true) { }) {
        HeroText(label, 14, FontWeight.W700, 0.86f); HeroText(title, 26, FontWeight.W800, 1f); HeroText(sub, 14, FontWeight.W400, 0.94f)
    }

/** `.chips.sc`: un rând care se derulează până la marginea ecranului. */
@Composable
internal fun Chips(content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) { content() }

/** „Ajustează”: filtrele și bugetul; numărul e al filtrelor, cu vremea automată [wx] cu tot, ca pe site. */
@Composable
private fun Adjust(text: FreeText, wx: String?, weather: WeatherStore?) = Box(Modifier.padding(top = 16.dp)) {
    val cs = MaterialTheme.colorScheme; val ask = text.ask.or(wx); val open = text.adjusting
    fun toggle(): Boolean { text.adjusting = !text.adjusting; return true }
    Rows {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { toggle() }.semantics { if (open) collapse { toggle() } else expand { toggle() } }.testTag("adjust").padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.free_adjust) + if (ask.filtered > 0) " · ${ask.filtered}" else "", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.W700)
            Text(if (open) "×" else "+", Modifier.clearAndSetSemantics { }, color = cs.primary, fontSize = 22.sp, fontWeight = FontWeight.W700)
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            for (f in Leisure.filters) {
                FieldLabel(tr(f.n))
                Pills { f.values.forEachIndexed { n, v -> Pill(tr(v), ask.filter(f.k) == v, "flt_${f.k}_$n", 48.dp) { text.ask = text.ask.filter(f.k, v.takeIf { text.ask.filter(f.k) != v }) } } }
                if (f.k == "wx" && weather?.refused == true) WeatherBack(weather)
            }
            val bud = stringResource(R.string.free_budget)
            FieldLabel(bud); Select("free_bud", Leisure.budgets.map { it to tr(it) }, ask.bud, bud) { text.ask = text.ask.copy(bud = it) }
        }
    }
}

/** Ideile primite, „Nu e ce cauți?” și nota. [say]: categoria aleasă acum e „Ce spun”, care nu se ajustează. */
@Composable
private fun Results(text: FreeText, saved: List<Idea>, say: Boolean, act: FreeActs, onRefine: (String) -> Unit) {
    val a = text.answered; val words = a.cat == "say"; val titles = saved.map { it.t }.toSet()
    val sit = Leisure.categories.first { it.k == a.cat }.situations.first { it.first == a.sit }.second
    Inset { Text(stringResource(if (words) R.string.wordings_of else R.string.ideas_of, tr(sit)), Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }.testTag("ideas_title"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700) }
    if (text.ideas.size > 1) Carousel(text, a, titles, act)
    else Inset { text.ideas.forEach { i -> Rows { IdeaCard(0, i, a, i.t in titles, act) } } }
    Inset {
        if (!words && !say) {
            Text(stringResource(R.string.refine), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Pills { for ((how, label) in REFINE) Pill(stringResource(label), null, "refine_$how", 48.dp, card = true) { text.adjusting = true; onRefine(how) } }
        }
        Box(Modifier.testTag("ideas_note")) { NoteText(stringResource(if (words) R.string.wordings_note else R.string.ideas_note)) }
    }
}

/** `ideasCar` (q8k): cartonașe de aceeași înălțime, cel din față la mijloc, și punctele de sub ele. Fără reflexia culorilor în bara de jos. */
@Composable
private fun Carousel(text: FreeText, a: Ask, titles: Set<String>, act: FreeActs) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val cs = MaterialTheme.colorScheme; val d = LocalDensity.current; val n = text.ideas.size
    val card = (maxWidth - 32.dp) * if (d.fontScale > 1.5f) 1f else .82f // cu text foarte mare, un cuvânt lung are nevoie de tot rândul
    val step = with(d) { card.roundToPx() + 12.dp.roundToPx() }; val side = with(d) { ((maxWidth - 32.dp - card) / 2).roundToPx() }; val fast = with(d) { 400.dp.toPx() }
    // nu `IntrinsicSize`: `FlowRow` își socotește înălțimea după cel mai lung cuvânt al fiecărui buton și ar lăsa pe dinafară rândurile care nu mai încap
    var tallest by remember(step) { mutableIntStateOf(0) }
    val scroll = remember { ScrollState(maxOf(0, text.page * step - side)) } // nu `rememberScrollState`: după rotire ar aduce locul de pe lățimea veche
    LaunchedEffect(step) {
        withFrameNanos { } // după așezare: altfel derularea s-ar opri la capătul lățimii vechi
        scroll.scrollTo(maxOf(0, text.page * step - side)) // după rotire sau întoarcerea în filă, același cartonaș
        snapshotFlow { scroll.value }.collect { text.page = round((it + side) / step.toFloat()).toInt() }
    }
    Column {
        Row(Modifier.horizontalScroll(scroll, flingBehavior = rememberSnapFlingBehavior(remember(step) { Snap(scroll, step, side, fast) })).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
            text.ideas.forEachIndexed { k, i ->
                val (bg, fg) = POSTERS[k % POSTERS.size]
                MaterialTheme(cs.copy(primary = fg, onSurfaceVariant = fg, background = (if (fg == LIGHT) Color.Black else Color.White).copy(alpha = .16f))) {
                    CompositionLocalProvider(LocalContentColor provides fg) {
                        IdeaCard(k, i, a, i.t in titles, act, Modifier.width(card).heightIn(min = maxOf(230.dp, with(d) { tallest.toDp() })).onSizeChanged { tallest = maxOf(tallest, it.height) }.clip(RoundedCornerShape(24.dp)).background(bg).testTag("poster_$k"), stringResource(R.string.idea_place, k + 1, n))
                    }
                }
            }
        }
        Row(Modifier.padding(bottom = 10.dp).fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            repeat(n) { k -> val on = k == text.page; Box(Modifier.size(if (on) 18.dp else 6.dp, 6.dp).background(if (on) cs.primary else cs.outline, CircleShape)) }
        }
    }
}

/** Oprirea pe un cartonaș (`scroll-snap-type: x mandatory`): cel mai apropiat sau, la o mișcare repede, următorul. */
private class Snap(private val scroll: ScrollState, private val step: Int, private val side: Int, private val fast: Float) : SnapLayoutInfoProvider {
    override fun calculateApproachOffset(velocity: Float, decayOffset: Float) = 0f
    override fun calculateSnapOffset(velocity: Float): Float {
        val at = (scroll.value + side) / step.toFloat()
        val k = if (abs(velocity) < fast) round(at) else if (velocity > 0) ceil(at) else floor(at)
        return (k * step - side).coerceIn(0f, scroll.maxValue.toFloat()) - scroll.value
    }
}

/** `ideaCard`. [a] = întrebarea la care a răspuns, `null` la cele salvate; [on] = salvată; [place] = „2 din 6”, în carusel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IdeaCard(n: Int, i: Idea, a: Ask?, on: Boolean, act: FreeActs, modifier: Modifier = Modifier.fillMaxWidth(), place: String? = null) {
    val uri = LocalUriHandler.current; val title = tr(i.t); val cost = tr(i.c)
    val beside = cost.length <= 12 && LocalDensity.current.fontScale <= 1.15f // altfel costul ar strâmta titlul: coboară între etichete
    val tags = (if (beside || cost.isEmpty()) emptyList() else listOf(cost)) + Leisure.tags(i, a).map { tr(it) }
    Column(modifier.padding(16.dp), Arrangement.SpaceBetween) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading(); if (place != null) stateDescription = place }.testTag("idea_$n"), Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (place != null) Text(title, Modifier.weight(1f), fontSize = 20.sp, lineHeight = 23.sp, fontWeight = FontWeight.W800) else Text(title, Modifier.weight(1f), fontWeight = FontWeight.W700)
                if (beside && cost.isNotEmpty()) Tag(cost, false)
            }
            if (i.d.isNotEmpty()) Text(tr(i.d))
            if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { tags.forEach { Tag(it, false) } }
        }
        FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
            if (a != null) TextLink("idea_save_$n", if (on) R.string.idea_saved else R.string.idea_save, about = title) { act.save(i) }
            if (a?.cat != "say") TextLink("idea_agenda_$n", R.string.idea_agenda, about = title) { act.toAgenda(i) }
            if (i.m.isNotEmpty()) TextLink("idea_map_$n", R.string.idea_map, about = title) { openLink(uri, MAPS + Uri.encode(i.m)) }
            if (a == null) TextLink("idea_save_$n", R.string.btn_delete, quiet = true, about = title) { act.unsave(i) }
        }
    }
}

/** `evCard` (q8d): doar legături spre cine publică evenimentele. */
@Composable
private fun Events(content: JsonObject?) {
    val l = remember(content) { Leisure.events(content) }; val uri = LocalUriHandler.current
    if (l.isNotEmpty()) Rows { Column(Modifier.padding(16.dp)) {
        Text(stringResource(R.string.events), Modifier.semantics { heading() }, fontWeight = FontWeight.W700)
        Text(stringResource(R.string.events_body), Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Pills { l.forEachIndexed { n, (name, url) -> Pill(name, null, "event_$n", 48.dp) { openLink(uri, url) } } }
    } }
}
