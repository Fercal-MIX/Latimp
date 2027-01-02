package ro.latimp.app.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ro.latimp.app.R
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.ui.groupLabel

internal val IC_SEARCH = siteIcon("search", "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0-13 0z", "M16 16l4.5 4.5")
private val IC_FILTER = siteIcon("filter", "M4 6h16M7 12h10M10 18h4") // `FIC` din q9v

/**
 * Bara de unelte a Agendei (`.tb.tb3`, q9v): „Caută”, „Listă / Calendar” și „Filtre” (cu grupul activ, evidențiat când nu e „Toate”).
 * Fiecare țintă are 48 dp; „Filtre” își strânge textul înaintea celorlalte când nu încape (grup cu nume lung pe ecran îngust).
 */
@Composable
internal fun AgendaToolbar(fil: String, calv: String, onSearch: () -> Unit, onCalv: (String) -> Unit, onFilters: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val act = fil != "all"
    val searchDesc = stringResource(R.string.tb_search)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).testTag("tb_search").semantics { contentDescription = searchDesc }.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onSearch), Alignment.Center) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceVariant).border(1.dp, cs.outline, RoundedCornerShape(14.dp)), Alignment.Center) {
                Icon(IC_SEARCH, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
            }
        }
        Row(Modifier.height(48.dp).clip(CircleShape).background(cs.surfaceVariant).border(1.dp, cs.outline, CircleShape).selectableGroup()) {
            Seg("tb_list", R.string.view_list, calv == "list") { onCalv("list") }
            Seg("tb_month", R.string.view_calendar, calv == "month") { onCalv("month") }
        }
        Row(
            Modifier.weight(1f, fill = false).height(48.dp).testTag("tb_filters").clip(CircleShape).background(cs.surfaceVariant)
                .border(if (act) 2.dp else 1.dp, if (act) cs.primary else cs.outline, CircleShape)
                .clickable(role = Role.Button, onClick = onFilters).padding(horizontal = 14.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Icon(IC_FILTER, null, Modifier.size(16.dp), tint = cs.onSurface)
            Text(if (act) stringResource(R.string.filters_on, groupLabel(fil)) else stringResource(R.string.filters), fontSize = 13.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Un buton al comutatorului: ținta de 48 dp, pastila vizibilă cu 3 dp mai mică (`.seg button`). */
@Composable
internal fun Seg(tag: String, label: Int, on: Boolean, onClick: () -> Unit) = Seg(tag, stringResource(label), on, onClick = onClick)

@Composable
internal fun Seg(tag: String, label: String, on: Boolean, modifier: Modifier = Modifier, lines: Int = 1, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.widthIn(min = 64.dp).fillMaxHeight().testTag(tag).selectable(on, role = Role.RadioButton, onClick = onClick).padding(3.dp), Alignment.Center) {
        Box(Modifier.matchParentSize().clip(CircleShape).background(if (on) cs.primary else Color.Transparent)) // matchParentSize: fillMaxSize ar lua tot locul rândului
        Text(label, Modifier.padding(horizontal = 12.dp), fontSize = 13.sp, fontWeight = if (on) FontWeight.W700 else FontWeight.W600, color = if (on) cs.onPrimary else cs.onSurfaceVariant, maxLines = lines, textAlign = TextAlign.Center)
    }
}
