package ro.latimp.app.free

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ro.latimp.app.R
import ro.latimp.app.agenda.IC_SEARCH
import ro.latimp.app.remind.Rows
import ro.latimp.core.Idea

/** „Salvate” (`savedView`, q4c), fără liste. shortcut: cardul votului, între idei și liste, vine cu 5b */
@Composable
internal fun SavedView(saved: List<Idea>, act: FreeActs) = Inset {
    val cs = MaterialTheme.colorScheme; val shape = RoundedCornerShape(16.dp); val about = stringResource(R.string.tb_search)
    Row( // `srBtn`
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(cs.surfaceVariant).border(1.dp, cs.outline, shape).clickable(role = Role.Button, onClick = act.search).semantics { contentDescription = about }.testTag("sr_open").padding(horizontal = 14.dp, vertical = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) { Icon(IC_SEARCH, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant); Text(stringResource(R.string.sr_title), color = cs.onSurfaceVariant) }
    Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        FreeHero("saved_hero", stringResource(R.string.saved_label), stringResource(R.string.saved_title), pluralStringResource(R.plurals.saved_count, saved.size, saved.size))
        if (saved.isEmpty()) Rows { Text(stringResource(R.string.idea_none), Modifier.padding(16.dp), color = cs.onSurfaceVariant) }
        saved.forEachIndexed { n, i -> Rows { IdeaCard(n, i, null, true, act) } }
    }
}
