package ro.latimp.app.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.core.Config

private val CX_STEPS = listOf(
    emptyList(),
    listOf(R.string.cx_1_1, R.string.cx_1_2, R.string.cx_1_3), listOf(R.string.cx_2_1, R.string.cx_2_2, R.string.cx_2_3),
    listOf(R.string.cx_3_1, R.string.cx_3_2, R.string.cx_3_3), listOf(R.string.cx_4_1, R.string.cx_4_2, R.string.cx_4_3),
)

/** Foaia „Cum anulezi <nume>” (`cxOpen`, q8a): pașii furnizorului din catalog (altfel cei generici), linkul lui, nota și „Marchează de anulat”. */
@Composable
internal fun CancelSheet(x: JsonObject, onMark: () -> Unit, onDismiss: () -> Unit) {
    val g = Config.cancelGuide(x.str("n")); val col = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    SheetScaffold(onDismiss) {
        Text(stringResource(R.string.cx_title, x.str("n").orEmpty()), style = MaterialTheme.typography.headlineSmall)
        CX_STEPS[g.group].forEachIndexed { i, s -> Text("${i + 1}. " + stringResource(s), Modifier.padding(top = 10.dp)) }
        g.site?.let { site -> Text(
            site, color = col.primary, fontWeight = FontWeight.W700,
            modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(99.dp)).background(col.primary.copy(alpha = 0.1f))
                .clickable(role = Role.Button) { openLink(uri, "https://www." + site) }.padding(horizontal = 12.dp).wrapContentHeight(Alignment.CenterVertically),
        ) }
        Text(stringResource(R.string.cx_note), color = col.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
        val ps = Modifier.padding(top = 8.dp)
        SheetButton(stringResource(if (truthy(x["k"])) R.string.cx_unmark else R.string.act_mark), primary = true, modifier = ps.padding(top = 10.dp).testTag("cx_mark"), onClick = onMark)
        SheetButton(stringResource(R.string.cx_close), modifier = ps, onClick = onDismiss)
    }
}
