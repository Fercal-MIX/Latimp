package ro.latimp.app.free

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.Tag
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.monthLabel
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox
import ro.latimp.app.family.Said
import ro.latimp.app.first.TextLink
import ro.latimp.app.remind.Rows
import ro.latimp.core.Leisure

/** Titlul unui card și ce stă în dreapta lui; cu text mare, dedesubt. */
@Composable
private fun Top(title: String, end: @Composable () -> Unit) {
    val name = @Composable { m: Modifier -> Text(title, m.semantics { heading() }, fontWeight = FontWeight.W700) }
    if (LocalDensity.current.fontScale <= 1.15f) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { name(Modifier.weight(1f)); end() }
    else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { name(Modifier); end() }
}

/** Provocarea lunii (`chCard`: q4c, cu textul din panou, q7c). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChallengeCard(state: JsonObject, content: JsonObject?, today: LocalDate, text: FreeText, act: FreeActs) = Rows {
    val cs = MaterialTheme.colorScheme; val month = YearMonth.from(today); val panel = Leisure.challenge(content, month); val bold = SpanStyle(fontWeight = FontWeight.W700)
    if (!Leisure.challengeOn(state)) Column(Modifier.padding(16.dp).testTag("ch_card")) {
        Top(stringResource(R.string.ch_off_title)) { TextLink("ch_on", R.string.ntf_turn_on, about = stringResource(R.string.ch_off_title)) { act.challenge(true) } }
        Text(buildAnnotatedString {
            if (!panel?.title.isNullOrEmpty()) { append(stringResource(R.string.ch_now) + " "); withStyle(bold) { append(panel!!.title) }; append(". ") }
            append(stringResource(R.string.ch_off_body))
        }, Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant)
    } else Column(Modifier.fillMaxWidth().drawBehind { drawRect(cs.primary, size = Size(4.dp.toPx(), size.height)) }.padding(start = 20.dp, top = 16.dp, end = 16.dp, bottom = 8.dp).testTag("ch_card")) {
        val did = Leisure.doneIn(state, month); val streak = Leisure.streak(state, month)
        Top(stringResource(R.string.ch_title, monthLabel(today, today, appLocale()))) { Tag(stringResource(if (did != null) R.string.ch_yes else R.string.ch_no), did != null) }
        Text(buildAnnotatedString {
            if (did != null) append(stringResource(R.string.ch_did, tr(did)))
            else if (panel == null) append(stringResource(R.string.ch_any))
            else { if (panel.title.isNotEmpty()) { withStyle(bold) { append(panel.title) }; append(". ") }; append(panel.text) }
            if (streak > 0) append(" " + pluralStringResource(R.plurals.ch_streak, streak, streak))
        }, Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant)
        panel?.steps?.forEach { Text("• $it", Modifier.padding(start = 8.dp, top = 6.dp)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextLink("ch_do", if (did != null) R.string.rem_change else R.string.ch_do) { text.did = did.orEmpty() }
            TextLink("ch_off", R.string.ch_stop, quiet = true) { act.challenge(false) }
        }
    }
}

/** „Ce ai făcut nou?” (`chDone`, q4c), cât [FreeText.did] nu e `null`. Textul gol se spune în foaie: insula e sub ea. */
@Composable
internal fun ChallengeSheet(state: JsonObject, today: LocalDate, text: FreeText, act: FreeActs) {
    val did = text.did ?: return; val close: () -> Unit = { text.did = null }; var empty by remember { mutableStateOf(false) }
    val save: () -> Unit = { if (text.did?.isBlank() == true) empty = true else act.did(text.did) }
    SheetScaffold(close) {
        Text(stringResource(R.string.ch_ask), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        FieldLabel(stringResource(R.string.ch_short))
        TextBox("ch_t", did, { text.did = it; empty = false }, stringResource(R.string.ch_ph), max = 80, onDone = save)
        if (empty) Said(R.string.ch_empty, bad = true)
        val ideas = Leisure.saved(state).take(6)
        if (ideas.isNotEmpty()) {
            FieldLabel(stringResource(R.string.ch_from))
            Pills { ideas.forEachIndexed { n, i -> val t = tr(i.t); Pill(t, null, "ch_idea_$n", 48.dp) { text.did = t.take(80); empty = false } } }
        }
        SheetButton(stringResource(R.string.ch_tick), primary = true, modifier = Modifier.padding(top = 14.dp).testTag("ch_save"), onClick = save)
        if (Leisure.doneIn(state, YearMonth.from(today)) != null) SheetButton(stringResource(R.string.ch_untick), danger = true, card = true, modifier = Modifier.padding(top = 8.dp).testTag("ch_clear")) { act.did(null) }
        SheetButton(stringResource(R.string.btn_cancel), card = true, modifier = Modifier.padding(top = 8.dp).testTag("ch_cancel"), onClick = close)
    }
}
