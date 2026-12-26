package ro.latimp.app.family

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import ro.latimp.app.R
import ro.latimp.app.account.Texts
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.family.FamilySync.Status
import ro.latimp.app.remind.Action
import ro.latimp.app.remind.Rows
import ro.latimp.core.Family

/**
 * Familia în Mai mult: cardul cu termenele celorlalți (`famCard`, q4b) sau, fără familie, rândul din „Instrumente” (q5h). Codul nu apare aici.
 * Pe site cardul stă în Agendă, iar în Mai mult e un pătrat (q9v:84) care vine cu grupurile, la etapa 7.
 */
@Composable
internal fun FamilyCard(family: FamilySync, joined: Boolean, today: LocalDate, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (!joined) return Rows {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).testTag("fam_open").padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Texts(stringResource(R.string.fam_title), stringResource(R.string.fam_row_sub), Modifier.weight(1f))
            Text(stringResource(R.string.fam_start), fontSize = 14.sp, fontWeight = FontWeight.W700)
        }
    }
    val members by family.members.collectAsState(); val status by family.status.collectAsState(); val loc = appLocale()
    val rows = remember(members, today) { Family.rows(members, today).take(6) }
    val known = status == Status.Ready || members.isNotEmpty()
    Rows {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).testTag("fam_card")) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.fam_title), Modifier.semantics { heading() }, fontWeight = FontWeight.W700)
                if (known) Text(pluralStringResource(R.plurals.fam_people, members.size + 1, members.size + 1), color = cs.onSurfaceVariant, fontSize = 14.sp)
            }
            for (r in rows) Row(Modifier.padding(top = 8.dp).fillMaxWidth().semantics(mergeDescendants = true) {}.testTag("fam_row"), Arrangement.spacedBy(12.dp)) {
                Text("${r.who} · ${r.title}", Modifier.weight(1f))
                Text(shortDate(r.date, loc), color = cs.onSurfaceVariant, fontSize = 14.sp)
            }
            // membrii stau doar în memorie: necitiți încă, nu înseamnă că nu e nimeni
            if (rows.isEmpty()) (if (known) stringResource(R.string.fam_nothing) else familyTrouble(status))?.let { Text(it, Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant, fontSize = 14.sp) }
            Action("fam_manage", R.string.acc_manage, onClick = onOpen)
        }
    }
}
