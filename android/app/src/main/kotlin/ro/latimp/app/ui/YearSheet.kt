package ro.latimp.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.Figure
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.moreBtn
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.family.Said
import ro.latimp.app.first.Tiles
import ro.latimp.app.first.columns
import ro.latimp.core.Recap

/**
 * „Anul tău în LaTimp” (`yrShow`, `yrCopy`, q5f).
 * shortcut: ce vine din Timp liber (lucruri noi, liste, idei, cadouri) se arată doar când agenda, adusă de pe site, le are; mereu de la etapele 5 și 7.
 */
@Composable
internal fun YearSheet(state: JsonObject, today: LocalDate, onDismiss: () -> Unit) {
    val loc = appLocale(); val ctx = LocalContext.current
    val y = remember(state, today) { Recap.year(state, today) }; val saving = money(y.saving * 12, loc)
    val done = pluralStringResource(R.plurals.yr_done, y.done); val new = pluralStringResource(R.plurals.yr_new, y.tried.size); val lists = pluralStringResource(R.plurals.yr_lists, y.listed)
    val text = stringResource(R.string.yr_text, y.year, listOfNotNull(
        "${y.done} $done", "${y.tried.size} $new".takeIf { y.tried.isNotEmpty() }, "${y.listed} $lists".takeIf { y.listed > 0 }, stringResource(R.string.yr_text_save, saving).takeIf { y.saving > 0 },
    ).joinToString())
    var copied by remember { mutableIntStateOf(0) }
    SheetScaffold(onDismiss) {
        Text(stringResource(R.string.yr_title, y.year), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Box(Modifier.padding(vertical = 14.dp)) {
            Tiles(listOfNotNull(
                Triple("yr_done", "${y.done}", done),
                Triple("yr_save", stringResource(R.string.price_lei, saving), stringResource(if (y.saving > 0) R.string.yr_save else R.string.yr_save_none)),
                Triple("yr_new", "${y.tried.size}", new).takeIf { y.tried.isNotEmpty() },
                Triple("yr_lists", "${y.listed}", lists).takeIf { y.listed > 0 },
                Triple("yr_ideas", "${y.saved}", pluralStringResource(R.plurals.yr_ideas, y.saved)).takeIf { y.saved > 0 },
                Triple("yr_gifts", "${y.gifts}", pluralStringResource(R.plurals.yr_gifts, y.gifts)).takeIf { y.gifts > 0 },
            ), columns(2, 1, 90, 200)) { (tag, value, label), m -> Figure(tag, value, label, 24, m) }
        }
        if (y.tried.isNotEmpty()) Text(stringResource(R.string.yr_things, y.tried.joinToString()), Modifier.padding(bottom = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        SheetButton(stringResource(R.string.yr_copy), primary = true, brush = moreBtn(), modifier = Modifier.testTag("yr_copy")) {
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(ctx.getString(R.string.yr_row), text)); copied++
        }
        if (copied > 0) key(copied) { Said(R.string.yr_copied) }
        SheetButton(stringResource(R.string.btn_close), card = true, modifier = Modifier.padding(top = 8.dp).testTag("yr_close"), onClick = onDismiss)
        NoteText(stringResource(R.string.yr_note))
    }
}
