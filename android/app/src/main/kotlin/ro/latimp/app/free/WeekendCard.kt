package ro.latimp.app.free

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.dayName
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.agenda.weekDate
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.first.Head
import ro.latimp.app.first.TextLink
import ro.latimp.app.remind.Line
import ro.latimp.app.remind.Rows
import ro.latimp.core.Agenda
import ro.latimp.core.Ask
import ro.latimp.core.Breaks
import ro.latimp.core.Leisure

/** „mie., 6 ian. – joi, 7 ian.”; o singură zi, o dată. [year] = și anul. */
@Composable
private fun range(a: LocalDate, b: LocalDate, year: Boolean = false): String {
    val loc = appLocale()
    return if (a == b) weekDate(a, loc, year) else weekDate(a, loc, year && a.year != b.year) + " – " + weekDate(b, loc, year)
}

/** `breakLine`. Diferență voită: o zi de concediu deja trecută nu se mai propune. */
@Composable
private fun breakLine(b: Breaks.Break, today: LocalDate, year: Boolean = false): String =
    range(b.from, b.to, year) + ": " + pluralStringResource(R.plurals.br_days, b.days, b.days) + (b.leave?.takeIf { it >= today }?.let { stringResource(R.string.br_leave, b.withLeave ?: 0, weekDate(it, appLocale())) } ?: "")

@Composable
private fun names(b: Breaks.Break): String = b.names.map { tr(it) }.joinToString()

/** „Curent · Enel (6 ian.)”. */
@Composable
private fun due(l: List<JsonObject>): String { val tyn = typeNames(); val loc = appLocale(); return l.joinToString { Agenda.title(it, tyn) + " (" + shortDate(LocalDate.parse(it.str("d")!!), loc) + ")" } }

/** `brLine` (q5h): minivacanța, ca rând în insulă; cel mult două termene, ca butoanele ei să rămână pe ecran. */
@Composable
internal fun breakNote(w: Pair<Breaks.Break, List<JsonObject>>): String = stringResource(R.string.br_line, range(w.first.from, w.first.to), due(w.second.take(2)) + if (w.second.size > 2) " " + stringResource(R.string.isl_more, w.second.size - 2) else "")

/** `brWarn` (q5e): cardul din Agendă, când insula nu are nimic urgent în care să-l spună. */
@Composable
internal fun BreakCard(w: Pair<Breaks.Break, List<JsonObject>>) = Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) { Rows { Column(Modifier.testTag("br_warn").semantics(mergeDescendants = true) { }.padding(16.dp)) {
    Text(stringResource(R.string.br_title, range(w.first.from, w.first.to)), fontWeight = FontWeight.W700)
    Text(stringResource(R.string.br_have, due(w.second)) + " " + stringResource(R.string.br_before), Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
} } }

/**
 * „Weekendul tău” (`forYou`, q4c, q5e), cu minivacanța care se apropie.
 * [wx]: vremea de sâmbătă (duminica, cea de azi) din prognoză; `null` = nu se știe.
 * Diferențe voite: fără prognoză pentru sâmbătă, site-ul ia vremea de azi; nota „Prognoza automată vine cu aplicația instalată” lipsește, iar din „Ce spun” ideile trec pe „Afară” (pe site ar veni formulări de refuz).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeekendCard(state: JsonObject, today: LocalDate, text: FreeText, wx: String?, onAsk: (Ask, LocalDate) -> Unit) = Rows { Column(Modifier.testTag("we_card").padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp)) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val en = loc.language == "en"; val tyn = typeNames()
    val (sat, sun) = Breaks.weekend(today); val busy = Breaks.weekendBusy(state, today); val budget = Breaks.budget(state); val br = remember(today) { Breaks.soon(today) }
    fun ask() = text.ask.let { if (it.cat == "say") Leisure.inCategory(it, "out") else it }
    Text(stringResource(R.string.we_title, range(sat, sun)), Modifier.semantics { heading() }, fontWeight = FontWeight.W700)
    Text(if (busy.isEmpty()) stringResource(R.string.we_none) else stringResource(R.string.we_busy, busy.joinToString("; ") { (d, x) -> dayName(d.dayOfWeek.value % 7, loc) + ": " + Agenda.title(x, tyn) }), Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant)
    if (budget > 0) Text(stringResource(R.string.we_budget, money(budget, loc)), Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
    FieldLabel(stringResource(R.string.we_wx))
    Pills { Leisure.filters.first { it.k == "wx" }.values.forEachIndexed { n, v -> Pill(tr(v), text.ask.or(wx).wx == v, "we_wx_$n", 48.dp) { text.ask = text.ask.copy(wx = v.takeIf { text.ask.wx != v }) } } }
    TextLink("we_ideas", R.string.we_ideas) { onAsk(Breaks.weekendAsk(ask().or(wx), state, today, tyn, en).copy(wx = text.ask.wx), sat) }
    if (br == null) TextLink("hol_open", R.string.hol_title) { text.holidays = true }
    else {
        val have = Breaks.inBreak(state, br)
        Box(Modifier.padding(top = 4.dp, bottom = 14.dp)) { Line() }
        Text(stringResource(R.string.br_title, names(br)), Modifier.semantics { heading() }, fontWeight = FontWeight.W700)
        Text(breakLine(br, today), Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant)
        if (have.isNotEmpty()) Text(stringResource(R.string.br_have, due(have)), Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextLink("br_ideas", R.string.br_ideas) { onAsk(Breaks.breakAsk(ask(), br, en) { weekDate(it, loc) }, br.from) }
            TextLink("hol_open", R.string.br_all) { text.holidays = true }
        }
    }
} }

/** „Zile libere și minivacanțe” (`holShow`, q4c). Diferență voită: cu anul fiecărei pauze și cu sfârșitul adevărat al listei. */
@Composable
internal fun HolidaySheet(today: LocalDate, onDismiss: () -> Unit) = SheetScaffold(onDismiss) {
    Head(R.string.hol_title, R.string.hol_body)
    for (b in remember(today) { Breaks.next(today) }) Column(Modifier.padding(top = 10.dp).semantics(mergeDescendants = true) { }) {
        Text(names(b), fontWeight = FontWeight.W700)
        Text(breakLine(b, today, year = true), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
    NoteText(stringResource(R.string.hol_note, today.year + 2))
    SheetButton(stringResource(R.string.btn_close), card = true, modifier = Modifier.padding(top = 14.dp).testTag("hol_close"), onClick = onDismiss)
}
