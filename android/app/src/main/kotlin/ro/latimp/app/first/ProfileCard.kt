package ro.latimp.app.first

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.edit.IC_CLOSE
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.remind.Rows
import ro.latimp.core.Profile
import ro.latimp.core.Sync

/** Ce se poate face din cardul profilului și din lista lui; termenele propuse vin ca (grup, tip). */
internal class ProfileActs(val open: () -> Unit, val list: () -> Unit, val hide: () -> Unit, val add: (String, String) -> Unit, val skip: (String, String) -> Unit)

/** `profCard` (q5h): întrebarea, propunerile sau, de la trei termene în sus, un singur rând. */
@Composable
internal fun ProfileCard(state: JsonObject, act: ProfileActs) {
    if (Profile.hidden(state)) return
    val cs = MaterialTheme.colorScheme; val few = Sync.realCount(state) < 3
    val asks = Profile.selected(state).isEmpty(); val l = remember(state) { Profile.suggestions(state) }
    if (if (asks) !few else l.isEmpty()) return
    Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Rows {
            if (!asks && !few) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = act.list).testTag("prof_row").padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(stringResource(R.string.prof_title)) }
                    withStyle(SpanStyle(color = cs.onSurfaceVariant)) { append(" · " + pluralStringResource(R.plurals.prof_count, l.size, l.size)) }
                }, Modifier.weight(1f))
                Text("›", Modifier.clearAndSetSemantics { }, color = cs.onSurfaceVariant)
            } else Column(Modifier.testTag("prof_card").padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (asks) R.string.prof_ask else R.string.prof_title), Modifier.weight(1f).semantics { heading() }, fontWeight = FontWeight.W700)
                    val hide = stringResource(if (asks) R.string.prof_dismiss else R.string.prof_hide)
                    CloseButton("prof_dismiss", hide, act.hide)
                }
                Text(stringResource(if (asks) R.string.prof_ask_body else R.string.prof_body), Modifier.padding(end = 12.dp, bottom = 4.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
                if (!asks) Proposals(l.take(12), act)
                TextLink(if (asks) "prof_choose" else "prof_change", if (asks) R.string.prof_choose else R.string.prof_change, onClick = act.open)
            }
        }
    }
}

/** `.x`: „✕” cu ținta de 48 dp; [about] = ce spune TalkBack. */
@Composable
internal fun CloseButton(tag: String, about: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = about }.testTag(tag), Alignment.Center) { Icon(IC_CLOSE, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }

/** `profRows`; butoanele coboară sub nume când nu mai au loc. shortcut: „fac parte din Control” lipsește; etapa 6. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Proposals(l: List<Pair<String, String>>, act: ProfileActs) {
    val names = typeNames()
    for ((g, t) in l) FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        val name = names[t] ?: t
        Text(name)
        Row {
            TextLink("prof_add_${g}_$t", R.string.prof_add, about = name) { act.add(g, t) }
            TextLink("prof_skip_${g}_$t", R.string.prof_no, quiet = true, about = name) { act.skip(g, t) }
        }
    }
}

/** `profList`: „De completat” când agenda are deja termene. */
@Composable
internal fun ProfileList(state: JsonObject, act: ProfileActs, onDismiss: () -> Unit) = SheetScaffold(onDismiss) {
    Head(R.string.prof_title, R.string.prof_body_short)
    Proposals(remember(state) { Profile.suggestions(state) }, act)
    SheetButton(stringResource(R.string.prof_change), card = true, modifier = Modifier.padding(top = 14.dp).testTag("prof_change_list"), onClick = act.open)
    SheetButton(stringResource(R.string.prof_hide), card = true, modifier = Modifier.padding(top = 8.dp).testTag("prof_hide"), onClick = act.hide)
}

private val LABELS = mapOf("car" to R.string.prof_car, "apt" to R.string.prof_apt, "house" to R.string.prof_house, "rent" to R.string.prof_rent, "kids" to R.string.prof_kids, "pet" to R.string.prof_pet)

/** `profDraw`: „Ce ai în viața ta?”. */
@Composable
internal fun ProfileSheet(text: FirstText, onSave: () -> Unit) {
    val sel = text.profile ?: return
    SheetScaffold({ text.profile = null }) {
        Head(R.string.prof_q, R.string.prof_q_body)
        Pills { for (k in Profile.KEYS) Pill(LABELS[k]?.let { stringResource(it) } ?: k, k in sel, "prof_$k", minHeight = 48.dp) { text.profile = text.profile?.let { if (k in it) it - k else it + k } } }
        SheetButton(stringResource(R.string.prof_go), primary = true, modifier = Modifier.padding(top = 14.dp).testTag("prof_go"), onClick = onSave)
        SheetButton(stringResource(R.string.btn_cancel), card = true, modifier = Modifier.padding(top = 8.dp)) { text.profile = null }
    }
}

@Composable
internal fun Head(@StringRes title: Int, @StringRes body: Int) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(body), Modifier.padding(top = 4.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}
