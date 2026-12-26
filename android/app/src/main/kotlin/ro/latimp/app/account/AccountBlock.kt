package ro.latimp.app.account

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ro.latimp.app.R
import ro.latimp.app.cloud.SyncInfo
import ro.latimp.app.cloud.SyncStatus

/**
 * „Cont și copie de siguranță” (`more`, q5a): contul și starea copiei. [onOpen] deschide foaia, [onYear] „Anul tău”, ultimul rând al grupului.
 * shortcut: pe site blocul e în grupul „Cont și date”; grupurile și rândurile lui „Exportă agenda (CSV)”, „Restaurează achizițiile”, invitațiile și „Copie într-un fișier” vin la etapele 6 și 7.
 */
@Composable
fun AccountBlock(acct: JsonObject?, info: SyncInfo, clock: () -> Long, enabled: Boolean, onYear: () -> Unit = {}, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val now by produceState(clock(), info) { while (true) { value = clock(); delay(60_000) } } // „acum N min” merge mai departe cât ecranul e deschis
    val min = ((now - info.at) / 60_000.0).roundToLong()
    val shape = RoundedCornerShape(24.dp)
    Text(stringResource(R.string.acc_group), Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp).semantics { heading() }, color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)
    Column(Modifier.fillMaxWidth().clip(shape).background(cs.surfaceVariant).border(1.dp, cs.outline, shape).testTag("acc_block")) {
        if (acct == null) Row(
            Modifier.fillMaxWidth().clickable(enabled, role = Role.Button, onClick = onOpen).testTag("acc_open").padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Texts(stringResource(R.string.acc_create), stringResource(R.string.acc_create_sub), Modifier.weight(1f))
            Text("›", color = cs.onSurfaceVariant)
        } else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Texts(stringResource(R.string.acc_row), stringResource(R.string.acc_row_sub, (acct["e"] as? JsonPrimitive)?.contentOrNull.orEmpty()), Modifier.weight(1f))
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled, role = Role.Button, onClick = onOpen).testTag("acc_open").padding(horizontal = 8.dp), Alignment.Center) {
                Text(stringResource(R.string.acc_manage), fontSize = 14.sp, fontWeight = FontWeight.W700)
            }
        }
        HorizontalDivider(color = cs.outline)
        Texts(stringResource(R.string.acc_backup), when (info.status) {
            SyncStatus.None -> stringResource(R.string.sync_none)
            SyncStatus.Connecting -> stringResource(R.string.sync_connecting)
            SyncStatus.Checking -> stringResource(R.string.sync_checking)
            SyncStatus.Saved -> if (min < 1) stringResource(R.string.sync_saved_now) else stringResource(R.string.sync_saved_min, min)
            SyncStatus.Failed -> stringResource(R.string.sync_failed)
            SyncStatus.Expired -> stringResource(R.string.sync_expired)
        }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp))
        HorizontalDivider(color = cs.outline)
        LinkRow("year_open", R.string.yr_row, onYear)
    }
    Text(stringResource(R.string.acc_note), Modifier.padding(start = 2.dp, top = 10.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
}

/** Titlul și a doua linie dintr-un rând `.it`. */
@Composable
internal fun Texts(title: String, sub: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.W700)
    Text(sub, Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
}

/** Rândul `.it` care doar deschide ceva (`lnk`, q5a). */
@Composable
internal fun LinkRow(tag: String, @StringRes title: Int, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).testTag(tag).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(stringResource(title), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.W700)
    Text("›", Modifier.clearAndSetSemantics { }, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
