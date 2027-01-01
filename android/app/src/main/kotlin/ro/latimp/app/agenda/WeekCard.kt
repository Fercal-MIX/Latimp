package ro.latimp.app.agenda

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.first.CloseButton
import ro.latimp.app.first.TextLink
import ro.latimp.app.first.Tiles
import ro.latimp.app.first.columns
import ro.latimp.core.Agenda
import ro.latimp.core.Config
import ro.latimp.core.Recap

/** Butonul din rezumat deschide „Rezolvă”; altfel duce la card. */
internal fun solves(x: JsonObject) = x.str("t") in Config.guideTypes

/** „Săptămâna ta” din Agendă (`wkCard`, q5c). [onGo]: unul dintre butoanele rezumatului. */
@Composable
internal fun WeekCard(state: JsonObject, today: LocalDate, onClose: () -> Unit, onGo: (JsonObject) -> Unit) {
    val cs = MaterialTheme.colorScheme; val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(shape).background(cs.surfaceVariant).drawBehind { drawRect(cs.primary, size = size.copy(width = 4.dp.toPx())) }
            .border(BorderStroke(1.dp, cs.outline), shape).testTag("wk_card").padding(start = 20.dp, top = 4.dp, end = 4.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.wk_title), Modifier.weight(1f).semantics { heading() }, fontWeight = FontWeight.W700)
            CloseButton("wk_close", stringResource(R.string.wk_hide), onClose)
        }
        Column(Modifier.padding(end = 12.dp)) { WeekBody(state, today, onGo) }
    }
}

/** „Vezi cum arată” din Notificări (`wkShow`, q5c). */
@Composable
internal fun WeekSheet(state: JsonObject, today: LocalDate, onGo: (JsonObject) -> Unit, onDismiss: () -> Unit) = MaterialTheme(MaterialTheme.colorScheme.run { copy(primary = onSurface, onPrimary = surface) }, typography = MaterialTheme.typography) { SheetScaffold(onDismiss) { // accentul filei Mai mult
    Text(stringResource(R.string.wk_title), Modifier.padding(bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    WeekBody(state, today, onGo)
    NoteText(stringResource(R.string.wk_note))
    SheetButton(stringResource(R.string.btn_close), card = true, modifier = Modifier.padding(top = 14.dp).testTag("wk_done"), onClick = onDismiss)
} }

/** `wkBody` (q5c, q9w): propoziția, lista, barele și cifrele, toate pe aceleași șapte zile. shortcut: barele nu cresc animat, ca pe site; când se fac și celelalte animații ale cardurilor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekBody(state: JsonObject, today: LocalDate, onGo: (JsonObject) -> Unit) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val names = typeNames()
    val w = remember(state, today) { Recap.week(state, today) }; val n = w.list.size
    Text(
        if (n == 0) stringResource(R.string.wk_none) else if (w.subs > 0) pluralStringResource(R.plurals.wk_sum_subs, n, n, money(w.subs, loc)) else pluralStringResource(R.plurals.wk_sum, n, n),
        color = cs.onSurfaceVariant, fontSize = 14.sp,
    )
    w.list.take(5).forEachIndexed { i, x ->
        val d = LocalDate.parse(x.str("d")!!)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("wk_row_$i").semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp)) {
            Text(Agenda.title(x, names), Modifier.weight(1f), fontSize = 15.sp)
            Text(if (d == today) stringResource(R.string.when_today) else shortDate(d, loc), color = cs.onSurfaceVariant, fontSize = 15.sp)
        }
    }
    if (n > 5) Text(stringResource(R.string.wk_more, n - 5), Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
    val top = w.top ?: return
    fun day(d: LocalDate) = dayName(d.dayOfWeek.value % 7, loc)
    val said = stringResource(R.string.wk_bars, w.days.filter { it.n > 0 }.joinToString { "${day(it.date)} ${it.n}" })
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("wk_bars").clearAndSetSemantics { contentDescription = said }, Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        w.days.forEach { d ->
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height((8 + 70f * d.n / top.n).dp).background(if (d === top) cs.primary else cs.primary.copy(alpha = .22f), RoundedCornerShape(99.dp)))
                Text(day(d.date).take(1).uppercase(loc), color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.W700)
            }
        }
    }
    val all = w.days.sumOf { it.n }
    Box(Modifier.padding(top = 10.dp)) {
        Tiles(listOf(
            Triple("wk_n", "$all", pluralStringResource(R.plurals.wk_n, all)), Triple("wk_pay", money(w.pay, loc), stringResource(R.string.wk_pay)),
            Triple("wk_birthdays", "${w.birthdays}", pluralStringResource(R.plurals.wk_birthdays, w.birthdays)),
        ), columns(3, 1, 144, 176)) { (tag, value, label), m -> Figure(tag, value, label, 18, m) }
    }
    if (top.n > 1) Text(stringResource(R.string.wk_top, day(top.date)), Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
    if (w.actions.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
        w.actions.forEach { x -> val t = Agenda.title(x, names); TextLink("wk_go_" + x.str("id"), if (solves(x)) stringResource(R.string.wk_solve, t) else t) { onGo(x) } }
    }
}

/** O cifră cu numele ei (`.wks div`, `.yr`); TalkBack le citește împreună. */
@Composable
internal fun Figure(tag: String, value: String, label: String, size: Int, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.background).testTag(tag).semantics(mergeDescendants = true) { }.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(value, fontSize = size.sp, fontWeight = FontWeight.W700)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = if (size > 18) 13.sp else 12.sp)
    }
