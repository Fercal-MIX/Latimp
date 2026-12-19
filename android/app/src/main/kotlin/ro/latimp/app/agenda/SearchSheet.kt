package ro.latimp.app.agenda

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox
import ro.latimp.app.ui.groupLabel
import ro.latimp.core.Agenda
import ro.latimp.core.AgendaView

private val GROUPS = listOf("sub", "fac", "auto", "casa", "san", "doc", "fis", "per")

/**
 * Foaia „Caută” (`srOpen`/`srRun`, q5f): câmpul (max 60, cu focus din prima), apoi rezultatele „Termene” ca regiune live pentru TalkBack.
 * Până la prima tastă nu scrie nimic (pe site `srRun` rulează doar la `oninput`); sub 2 litere: „Scrie cel puțin două litere.”.
 * shortcut: grupurile „Persoane”, „Idei salvate” și „Liste de încercat” vin cu etapele 4 și 5, odată cu ecranele lor.
 */
@Composable
internal fun SearchSheet(state: JsonObject, today: LocalDate, onGo: (String) -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val loc = appLocale()
    val tyn = typeNames()
    val gn = GROUPS.associateWith { groupLabel(it) }
    var q by rememberSaveable { mutableStateOf<String?>(null) } // null = nimic scris încă
    val focus = remember { FocusRequester() }
    val label = stringResource(R.string.tb_search) // `aria-label` al site-ului
    SheetScaffold(onDismiss) {
        LaunchedEffect(Unit) { focus.requestFocus() } // în foaie, nu în afara ei: câmpul trebuie să existe când se cere focusul
        Text(stringResource(R.string.sr_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 10.dp))
        TextBox("sr_q", q.orEmpty(), { q = it }, stringResource(R.string.sr_hint), max = 60, modifier = Modifier.focusRequester(focus).semantics { contentDescription = label }, search = true)
        Column(Modifier.padding(top = 10.dp).testTag("sr_results").semantics { liveRegion = LiveRegionMode.Polite }) {
            val v = q
            if (v != null) {
                val hits = AgendaView.search(state, v, today, tyn, gn)
                when {
                    hits == null -> Note(stringResource(R.string.sr_two))
                    hits.isEmpty() -> Note(stringResource(R.string.sr_none, v.trim()))
                    else -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, cs.outline, RoundedCornerShape(16.dp))) {
                        Text(stringResource(R.string.sr_terms), Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)
                        hits.forEachIndexed { i, x ->
                            val id = x.str("id").orEmpty()
                            if (i > 0) HorizontalDivider(color = cs.outline)
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sr_$id").clickable(role = Role.Button) { onGo(id) }.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(Agenda.title(x, tyn), fontWeight = FontWeight.W700)
                                    val d = x.str("d")?.takeIf { Agenda.okDate(it) }?.let { shortDate(LocalDate.parse(it), loc) }.orEmpty() // `nice(x.d)`
                                    Text((gn[x.str("g")].orEmpty()) + " · " + d, color = cs.onSurfaceVariant, fontSize = 14.sp)
                                }
                                Text("›", color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(t: String) = Text(t, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
