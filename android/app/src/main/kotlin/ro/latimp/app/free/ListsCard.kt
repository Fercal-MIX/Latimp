package ro.latimp.app.free

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.TextBox
import ro.latimp.app.first.CloseButton
import ro.latimp.app.first.TextLink
import ro.latimp.app.first.columns
import ro.latimp.app.remind.Group
import ro.latimp.app.remind.Line
import ro.latimp.app.remind.Rows
import ro.latimp.core.Leisure

private const val DONE_MAX = 20
// shortcut: „Idei din lista mea” e ascuns, pentru că ideile din aplicație nu țin cont de listă; `true` odată cu inteligența artificială, etapa 6
private const val LIST_IDEAS = false

/** Numele listei [k] în mijlocul unei propoziții: „filme”. */
@Composable
private fun listName(k: String) = tr(Leisure.lists.first { it.first == k }.second).lowercase(appLocale())

/** „Liste de încercat” (`listsView`, q4c) și propunerile din panou (q7c). [onIdeas]: „Idei din lista mea”. */
@Composable
internal fun ListsCard(state: JsonObject, content: JsonObject?, text: FreeText, act: FreeActs, onIdeas: () -> Unit) {
    val cs = MaterialTheme.colorScheme; val all = Leisure.listed(state)
    val (done, open) = all.filter { it.k == text.list }.partition { it.done }; val shown = open + done.take(DONE_MAX)
    Inset { Group(R.string.tl_title) }
    Chips { Leisure.lists.forEach { (k, n) -> val left = all.count { it.k == k && !it.done }; Pill(tr(n) + if (left > 0) " $left" else "", k == text.list, "tl_$k", 48.dp, card = true) { text.list = k } } }
    Inset {
        val add: () -> Unit = { if (act.add(text.list, text.entry, false)) text.entry = "" }
        val about = stringResource(R.string.tl_in); val hint = stringResource(R.string.tl_to, listName(text.list))
        val field = @Composable { m: Modifier -> TextBox("tl_n", text.entry, { text.entry = it }, hint, max = 80, keep = text.entry.isNotBlank(), modifier = m.semantics { contentDescription = about }, onDone = add) }
        val go = @Composable { m: Modifier -> SheetButton(stringResource(R.string.prof_add), card = true, modifier = m.testTag("tl_add"), onClick = add) }
        // unde îndemnul nu mai încape lângă buton, butonul coboară
        if (columns(2, 1, 108, 222) == 2) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { field(Modifier.weight(1f)); go(Modifier.width(IntrinsicSize.Max)) }
        else Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { field(Modifier); go(Modifier) }
        Column(Modifier.padding(top = 10.dp)) { Rows {
            if (open.isEmpty()) Text(stringResource(R.string.tl_none), Modifier.padding(16.dp), color = cs.onSurfaceVariant)
            shown.forEachIndexed { n, x ->
                if (n > 0 || open.isEmpty()) Line()
                key(x.id) {
                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).heightIn(min = 56.dp).toggleable(x.done, role = Role.Checkbox) { act.tick(x.id, it) }.testTag("tl_${x.id}").padding(start = 16.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            Checkbox(x.done, null)
                            Text(x.n, color = if (x.done) cs.onSurfaceVariant else cs.onSurface, textDecoration = if (x.done) TextDecoration.LineThrough else null)
                        }
                        CloseButton("tl_x_${x.id}", stringResource(R.string.tl_delete, x.n)) { act.remove(x.id) }
                    }
                }
            }
        } }
        if (LIST_IDEAS && open.isNotEmpty()) TextLink("tl_ideas", R.string.tl_ideas, onClick = onIdeas)
        val offers = Leisure.offers(content, state)
        if (offers.isNotEmpty()) {
            Group(R.string.tl_offers)
            Rows { Column(Modifier.padding(16.dp)) {
                offers.forEachIndexed { i, (name, l) ->
                    Text(name, color = cs.onSurfaceVariant, fontSize = 13.sp)
                    Pills { l.forEachIndexed { j, t -> Pill("+ $t", null, "tl_offer_${i}_$j", 48.dp, about = stringResource(R.string.tl_offer, t)) { act.add(text.list, t, true) } } }
                }
                NoteText(stringResource(R.string.tl_offers_note))
            } }
        }
    }
}
