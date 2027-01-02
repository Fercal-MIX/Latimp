package ro.latimp.app.agenda

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.edit.SheetButton
import ro.latimp.core.Agenda
import ro.latimp.app.free.tr
import ro.latimp.core.AgendaView

private val DOW = listOf("L", "M", "M", "J", "V", "S", "D") // fix, ca pe site (`days` din `calView`), și în en

/**
 * Calendarul lunii (`calView`, q5e, cu învelișul din q8k): antetul cu luna, grila, nota de sub ea și, când e aleasă o zi, titlul ei, butoanele rapide și cardurile (sau „Nimic în ziua asta.”).
 * [items] sunt termenele deja filtrate; luna e `today + cmo`, ziua [cday] (`""` = niciuna). [onMonth] primește luna și ziua nouă; [onAddOn] e `calAdd`;
 * [dayCards] desenează cardurile zilei. [still] = `reduceMotion`: fără arc și fără glisare animată.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthView(
    items: List<JsonObject>, today: LocalDate, maxT: Int, cmo: Int, cday: String, canWrite: Boolean, still: Boolean,
    onMonth: (Int, String) -> Unit, onAddOn: (String) -> Unit, dayCards: @Composable (List<JsonObject>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val loc = appLocale()
    val (off, days) = remember(items, today, cmo, maxT) { AgendaView.month(items, today, cmo, maxT) }
    val first = today.withDayOfMonth(1).plusMonths(cmo.toLong())
    val cells: List<AgendaView.Day?> = List(off) { null } + days
    val swipe = rememberSwipe(still) { dir -> onMonth(cmo + dir, "") }
    val prev = stringResource(R.string.cal_prev); val next = stringResource(R.string.cal_next)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant)
            .border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)).padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Arrow("cal_prev", "‹", prev) { onMonth(cmo - 1, "") }
            Text(monthYear(first, loc), Modifier.testTag("cal_title"), fontSize = 18.sp, fontWeight = FontWeight.W700)
            Arrow("cal_next", "›", next) { onMonth(cmo + 1, "") }
        }
        Column(Modifier.testTag("cal_grid").then(swipe)) {
            Row(Modifier.fillMaxWidth().testTag("cal_dow").semantics(mergeDescendants = true) {}) {
                DOW.forEach { Text(it, Modifier.weight(1f).padding(vertical = 4.dp), color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center) }
            }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), Arrangement.spacedBy(2.dp)) {
                    week.forEach { d -> if (d == null) Box(Modifier.weight(1f)) else DayCell(d, d.date.toString() == cday, still, loc, Modifier.weight(1f)) { onMonth(cmo, if (d.date.toString() == cday) "" else d.date.toString()) } }
                    repeat(7 - week.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        Text(stringResource(R.string.cal_legend), Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
    }
    if (cday.isEmpty()) return
    val date = LocalDate.parse(cday)
    val ho = AgendaView.holidays(date.year).firstOrNull { it.first == date }?.second
    val dayItems = items.filter { (it["d"] as? JsonPrimitive)?.content == cday }
    val arc = remember { Animatable(1f) }
    LaunchedEffect(cday) { if (!still) { arc.snapTo(0f); arc.animateTo(1f, tween(520)) } } // `calFx`: ziua aleasă intră cu arc (translateY 18, scale .96); fără pe-card, un singur arc pe secțiune
    val dy = with(LocalDensity.current) { 18.dp.toPx() }
    Column(Modifier.graphicsLayer { alpha = arc.value; translationY = dy * (1f - arc.value); scaleX = 0.96f + 0.04f * arc.value; scaleY = scaleX }) {
        Text(
            shortDate(date, loc) + (ho?.let { " · " + holiday(it) } ?: ""), Modifier.padding(start = 20.dp, top = 10.dp, bottom = 8.dp).testTag("cal_day_title"),
            fontSize = 13.sp, fontWeight = FontWeight.W700, color = cs.onSurfaceVariant,
        )
        FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp)) { // `.qpl`
            Quick("cal_add_day", stringResource(R.string.cal_add_day), canWrite) { onAddOn(cday) }
            Quick("cal_today", stringResource(R.string.today_lbl)) { onMonth(0, today.toString()) }
            Quick("cal_close", stringResource(R.string.cal_close)) { onMonth(cmo, "") }
        }
        if (dayItems.isNotEmpty()) dayCards(dayItems)
        else Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant).border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text(stringResource(R.string.cal_empty), Modifier.testTag("cal_empty"), color = cs.onSurfaceVariant, fontSize = 14.sp)
            SheetButton(stringResource(R.string.add_a_date), modifier = Modifier.padding(top = 8.dp).testTag("cal_empty_add"), enabled = canWrite) { onAddOn(cday) }
        }
    }
}

@Composable
private fun Arrow(tag: String, glyph: String, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).testTag(tag).semantics { contentDescription = desc }.clip(CircleShape).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Text(glyph, color = MaterialTheme.colorScheme.primary, fontSize = 20.sp)
    }
}

/** Butonul rapid (`.qpl button`): pastilă cu accentul la 12%, ținta de 48 dp. */
@Composable
private fun Quick(tag: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.defaultMinSize(minHeight = 48.dp).testTag(tag).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick), Alignment.Center) {
        Text(label, Modifier.clip(CircleShape).background(cs.primary.copy(alpha = if (enabled) 0.12f else 0.06f)).padding(horizontal = 14.dp, vertical = 9.dp), color = if (enabled) cs.primary else cs.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.W700)
    }
}

/**
 * Ziua din grilă (`.cday`): cifra, punctul de severitate, contur azi, cifră colorată pentru zi liberă, fundal verde când e aleasă.
 * Înălțimea e de 48 dp; lățimea e a coloanei (cam 43 dp pe 360 dp), pentru că șapte coloane de 48 dp nu încap între marginile de 16 dp.
 */
/** Două sărbători în aceeași zi vin unite cu virgulă ([AgendaView.holidays]). */
@Composable
private fun holiday(names: String): String = names.split(", ").map { tr(it) }.joinToString()

@Composable
private fun DayCell(d: AgendaView.Day, on: Boolean, still: Boolean, loc: Locale, modifier: Modifier, onTap: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val colors = if (isSystemInDarkTheme()) HeroDark else HeroLight
    val shape = RoundedCornerShape(12.dp)
    val terms = if (d.count > 0) ", " + stringResource(if (d.count == 1) R.string.cal_terms_one else R.string.cal_terms_many, d.count) else ""
    val label = shortDate(d.date, loc) + terms + (d.holiday?.let { ", " + holiday(it) } ?: "") // `aria-label` din `calView`
    val pop = remember { Animatable(1f) }
    LaunchedEffect(on) { if (on && !still) { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f)) } }
    Box(
        modifier.height(48.dp).testTag("cday_" + d.date).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(shape)
            .then(if (on) Modifier.background(Brush.linearGradient(colors)) else Modifier)
            .then(if (d.today) Modifier.border(2.dp, cs.primary, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onTap).semantics(mergeDescendants = true) { contentDescription = label },
        Alignment.Center,
    ) {
        Text(
            d.date.dayOfMonth.toString(), fontSize = 15.sp, fontWeight = if (d.today || d.holiday != null) FontWeight.W800 else FontWeight.W400,
            color = if (on) Color.White else if (d.holiday != null) cs.secondary else cs.onSurface,
        )
        d.dot?.let {
            val c = when (it) { Agenda.Sev.D -> cs.error; Agenda.Sev.WA -> cs.tertiary; Agenda.Sev.NONE -> cs.onSurfaceVariant }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(6.dp).clip(CircleShape).background(if (on) Color.White else c))
        }
    }
}

/**
 * Glisarea grilei (`calFx`): grila urmează degetul cu 0,6 din drum; peste 60 dp iese într-o parte, luna se schimbă și grila intră din cealaltă; altfel revine.
 * [still]: luna se schimbă pe loc. [onStep] primește +1 (în față) sau -1.
 */
@Composable
private fun rememberSwipe(still: Boolean, onStep: (Int) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val off = remember { Animatable(0f) }; val alpha = remember { Animatable(1f) }
    val step = rememberUpdatedState(onStep)
    val w = remember { floatArrayOf(0f) }
    val limit = with(LocalDensity.current) { 60.dp.toPx() }
    val dx = remember { floatArrayOf(0f) }
    return Modifier.onSizeChanged { w[0] = it.width.toFloat() }.pointerInput(still) { // înaintea `graphicsLayer`: gesturile se măsoară pe grila nemutată (prag 60 dp, ca pe site)
        detectHorizontalDragGestures(
            onDragStart = { dx[0] = 0f },
            onDragEnd = {
                val d = dx[0]; dx[0] = 0f
                scope.launch {
                    if (abs(d) > limit) {
                        val dir = if (d < 0) 1 else -1
                        if (still) { step.value(dir); off.snapTo(0f) }
                        else {
                            val far = dir * 0.4f * w[0]
                            launch { alpha.animateTo(0f, tween(180)) }
                            off.animateTo(-far, tween(180, easing = FastOutLinearInEasing))
                            step.value(dir)
                            off.snapTo(far); alpha.snapTo(0f)
                            launch { alpha.animateTo(1f, tween(520)) }
                            off.animateTo(0f, tween(520))
                        }
                    } else if (still) off.snapTo(0f) else off.animateTo(0f, spring(dampingRatio = 0.6f))
                }
            },
            onDragCancel = { dx[0] = 0f; scope.launch { off.snapTo(0f) } },
            onHorizontalDrag = { c, d -> c.consume(); dx[0] += d; scope.launch { off.snapTo(dx[0] * 0.6f) } },
        )
    }.graphicsLayer { translationX = off.value; this.alpha = alpha.value }
}
