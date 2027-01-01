package ro.latimp.app.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ro.latimp.app.R

/** `qaBox` (q3c): un rând scris completează formularul. Diferență voită: butonul stă sub câmp, nu lângă el, ca exemplul să se vadă întreg. */
@Composable
internal fun QuickAddBox(typed: String, onTyped: (String) -> Unit, onFill: () -> Unit) {
    val label = stringResource(R.string.qa_label)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp)) {
        TextBox("qa_t", typed, onTyped, stringResource(R.string.qa_example), max = 120, onDone = onFill, modifier = Modifier.semantics { contentDescription = label })
        SheetButton(stringResource(R.string.qa_fill), card = true, modifier = Modifier.testTag("qa_go"), onClick = onFill)
    }
}

/** `.sg` din `drawItem` (q3b), după completarea din text. */
@Composable
internal fun FromTextNote() {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(c.surface).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.padding(12.dp)) {
        Text(stringResource(R.string.qa_done), fontSize = 14.sp, fontWeight = FontWeight.W700)
        Text(stringResource(R.string.qa_check), fontSize = 14.sp)
    }
}
