package ro.latimp.app.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.core.Actions

/**
 * Foaia „Amână <titlu>” (`snooze` din q9w): momentele din `Actions.snoozeOptions` (primul evidențiat, cu data în dreapta), sfatul despre obicei și „Renunță”.
 * [nowMs] e ceasul aplicației (injectat), [onPick] primește alegerea și textul ei localizat; scrierea o face cine o cheamă, prin `AppState.update`.
 */
@Composable
internal fun SnoozeSheet(state: JsonObject, id: String, nowMs: Long, onPick: (Actions.SnoozeOpt, String) -> Unit, onDismiss: () -> Unit) {
    val x = state.item(id) ?: return
    val loc = appLocale(); val zone = ZoneId.systemDefault()
    val opts = remember(id) { Actions.snoozeOptions(state, id, LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone), zone) }
    val (hd, hh, hn) = Actions.habit(state)
    val c = ((x["snc"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0).toInt()
    val day = dayName(hd, loc)
    val tip = when {
        c >= 2 -> stringResource(R.string.snz_tip_many, c, if (hn >= 3) stringResource(R.string.snz_tip_many_habit, day, hh) else stringResource(R.string.snz_tip_pick))
        hn >= 3 -> stringResource(R.string.snz_tip_habit, day, hh)
        else -> null
    }
    SheetScaffold(onDismiss) {
        Text(stringResource(R.string.snz_title, itemTitle(x)), style = MaterialTheme.typography.headlineSmall)
        if (tip != null) Text(tip, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        val ps = Modifier.padding(top = 8.dp)
        if (opts.isEmpty()) Text(stringResource(R.string.snz_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        opts.forEachIndexed { i, o ->
            val label = snoozeLabel(o.label, loc)
            val primary = i == 0; val col = MaterialTheme.colorScheme
            Row(
                ps.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(if (primary) col.primary else col.surface)
                    .clickable(role = Role.Button) { onPick(o, label) }.testTag("snz_opt_$i").padding(horizontal = 18.dp, vertical = 14.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                Text(label, color = if (primary) col.onPrimary else col.onSurface, fontWeight = FontWeight.W700)
                Text(shortDate(Instant.parse(o.until).atZone(zone).toLocalDate(), loc), color = if (primary) col.onPrimary else col.onSurfaceVariant)
            }
        }
        SheetButton(stringResource(R.string.btn_cancel), modifier = ps, onClick = onDismiss)
    }
}

/** Numele zilei ([d]: 0 = duminică, ca `Date.getDay()`) în limba aplicației, cu litere mici. */
internal fun dayName(d: Int, loc: Locale): String = DayOfWeek.of(if (d == 0) 7 else d).getDisplayName(TextStyle.FULL, loc).let { if (loc.language == "ro") it.lowercase(loc) else it }

/** Etichetele din `snzOpts` sunt în română („Peste 3 ore”, „Joi, 10:00”); aici ajung în limba aplicației. */
@Composable
private fun snoozeLabel(l: String, loc: Locale): String {
    if (l == "Peste 3 ore") return stringResource(R.string.snz_in3h)
    if (l == "Cu o zi înainte de termen") return stringResource(R.string.snz_before)
    val m = Regex("""^(\S+), (\d\d:\d\d)$""").matchEntire(l) ?: return l
    val d = Actions.DZ.indexOf(m.groupValues[1].lowercase())
    val name = if (m.groupValues[1] == "Mâine") stringResource(R.string.snz_tomorrow) else if (d >= 0) dayName(d, loc).replaceFirstChar { it.titlecase(loc) } else m.groupValues[1]
    return stringResource(R.string.snz_at, name, m.groupValues[2])
}
