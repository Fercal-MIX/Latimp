package ro.latimp.app.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.agenda.with
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox
import ro.latimp.app.edit.groupLabel
import ro.latimp.core.Agenda
import ro.latimp.core.Inbox

/** Textul foii (`LIB`, q9x), în `ViewModel`: trece peste refacerea ecranului, dar nu ajunge în starea salvată la sistem și nici pe disc. */
class InboxText {
    /** Venit din „Partajează”, încă nedeschis. */
    var shared by mutableStateOf<String?>(null)
    /** Ce e în foaie; `null` = foaia e închisă. */
    var text by mutableStateOf<String?>(null); private set
    /** Separat de [text]: cine îl citește nu se redesenează la fiecare literă. */
    val isOpen by derivedStateOf { text != null }
    /** Textul e scris sau schimbat de mână: altul partajat nu are voie să-l înlocuiască. */
    var typed by mutableStateOf(false); private set

    fun open(t: String) { text = t; typed = false }
    fun type(t: String) { text = t; typed = t.isNotBlank() }
    fun close() { text = null; typed = false }
}

/** Foaia „Trimite către LaTimp” (`inboxDraw`, q9x): textul, ce s-a înțeles din el, „Salvează” (doar cu o dată bună), „Modifică”, „Renunță”. [onSave] și [onEdit] primesc propunerea din `Inbox.parse`. */
@Composable
internal fun InboxSheet(inbox: InboxText, today: LocalDate, onSave: (JsonObject) -> Unit, onEdit: (JsonObject) -> Unit) {
    val text = inbox.text ?: return
    // o dată pe care formularul n-o primește („15.12.126”) e ca una negăsită
    val o = remember(text, today) { if (text.isBlank()) null else Inbox.parse(text, today).let { if (Agenda.okDate(it.str("d"))) it else it.with("d", JsonPrimitive("")) } }
    val c = MaterialTheme.colorScheme
    val gap = Modifier.padding(top = 10.dp)
    SheetScaffold(inbox::close) {
        Text(stringResource(R.string.inb_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.inb_hint), Modifier.padding(top = 4.dp), color = c.onSurfaceVariant)
        FieldLabel(stringResource(R.string.inb_text))
        TextBox("inbox_text", text, inbox::type, stringResource(R.string.inb_ph), max = Inbox.MAX, lines = 3)
        if (o != null) {
            val shape = RoundedCornerShape(18.dp)
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().background(c.surfaceVariant, shape).border(1.dp, c.outline, shape).padding(horizontal = 14.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                rows(o).forEachIndexed { i, (label, value) ->
                    if (i > 0) HorizontalDivider(color = c.outline)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
                        Text(label, color = c.onSurfaceVariant)
                        Text(value, Modifier.weight(1f), fontWeight = FontWeight.W700, textAlign = TextAlign.End)
                    }
                }
            }
            NoteText(stringResource(if (o.str("g") == "fac") R.string.inb_note_fac else R.string.inb_note))
            Row(gap, Arrangement.spacedBy(10.dp)) {
                SheetButton(stringResource(R.string.btn_save), primary = true, modifier = Modifier.weight(1f), enabled = !o.str("d").isNullOrEmpty()) { onSave(o) }
                SheetButton(stringResource(R.string.inb_edit), card = true, modifier = Modifier.weight(1f)) { onEdit(o) }
            }
        }
        SheetButton(stringResource(if (o != null) R.string.btn_cancel else R.string.cx_close), card = true, modifier = gap, onClick = inbox::close)
    }
}

@Composable
private fun rows(o: JsonObject): List<Pair<String, String>> {
    val g = o.str("g").orEmpty(); val group = stringResource(groupLabel(g)); val loc = appLocale()
    val p = Agenda.amount(o); val rep = o.str("rep")?.toIntOrNull() ?: 0; val d = o.str("d").orEmpty()
    return listOf(
        stringResource(R.string.inb_what) to if (g == "sub") group else stringResource(R.string.inb_what_value, group, typeNames()[o.str("t")].orEmpty()),
        stringResource(R.string.f_name) to o.str("n").orEmpty().ifEmpty { "–" },
        stringResource(R.string.inb_amount) to if (p > 0) stringResource(R.string.price_lei, money(p, loc)) else "–",
        stringResource(R.string.f_date) to if (d.isEmpty()) stringResource(R.string.inb_no_date) else shortDate(LocalDate.parse(d), loc),
        stringResource(R.string.f_repeats) to when {
            g == "sub" -> stringResource(if (o.str("c") == "y") R.string.inb_yearly else R.string.inb_monthly)
            g == "fac" -> stringResource(R.string.inb_monthly)
            rep > 0 -> stringResource(R.string.inb_every, rep)
            else -> stringResource(R.string.inb_no)
        },
    )
}
