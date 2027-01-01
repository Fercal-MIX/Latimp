package ro.latimp.app.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.core.Agenda
import ro.latimp.core.Config

/** Butonul „Gata” al foii: cel al grupului pe card (`DONE[g]||"Gata"`). */
internal fun doneButton(g: String?): Btn = when (g) { "auto", "doc" -> Btn.RENEWED; "fac", "fis" -> Btn.PAID; "casa", "san" -> Btn.MADE; else -> Btn.DONE }

/** `rzChk`: bifa [i] din „Ce pregătești” se pune sau se scoate; lista rămâne sortată. */
internal fun toggleCheck(x: JsonObject, i: Int): JsonObject {
    val c = ((x["chk"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() }).toMutableSet()
    if (!c.add(i)) c.remove(i)
    return x.with("chk", JsonArray(c.sorted().map { JsonPrimitive(it) }))
}

/**
 * Foaia „Rezolvă” (`solve` din q9w): titlul și termenul, procentul de pregătire, trei file (Ce riști, Ce pregătești, Cum rezolvi) și „Gata” / „Amână”.
 * Bifele trec prin [onToggle] (scrierea o face cine o cheamă). shortcut: ghidurile vin doar din valorile implicite ale site-ului; cele de pe server la etapa 3.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SolveSheet(state: JsonObject, id: String, today: LocalDate, onToggle: (Int) -> Unit, onDone: (Btn) -> Unit, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val x = state.item(id) ?: return
    val g = Config.guide(x.str("t"), LocalRl.current) ?: return
    var tab by remember(id) { mutableIntStateOf(0) }
    val loc = appLocale(); val col = MaterialTheme.colorScheme
    val chk = (x["chk"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() }
    val pct = if (g.prep.isEmpty()) 0 else (chk.count { it < g.prep.size } * 100.0 / g.prep.size).roundToInt()
    val d = x.str("d")?.takeIf { Agenda.okDate(it) }
    val n = d?.let { Agenda.left(it, today) }
    SheetScaffold(onDismiss) {
        Text(itemTitle(x), style = MaterialTheme.typography.headlineSmall)
        if (d != null && n != null) {
            val on = shortDate(LocalDate.parse(d), loc)
            Text(
                stringResource(if (n < 0) R.string.rz_expired_on else R.string.rz_expires_on, on) + if (n >= 0) " · " + (if (n <= 1) whenText(n) else pluralStringResource(R.plurals.rz_in_days, n, n)) else "",
                color = col.onSurfaceVariant,
            )
        }
        if (g.prep.isNotEmpty()) {
            val desc = stringResource(R.string.rz_progress_desc)
            LinearProgressIndicator({ pct / 100f }, Modifier.fillMaxWidth().padding(top = 10.dp).semantics { contentDescription = desc })
            Text(stringResource(R.string.rz_progress, pct), color = col.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        if (d != null && n != null) Text(
            when {
                n < 0 -> stringResource(R.string.rz_late)
                n <= g.lead -> stringResource(R.string.rz_now)
                else -> stringResource(R.string.rz_remind, shortDate(LocalDate.parse(d).minusDays(g.lead.toLong()), loc), g.lead)
            },
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup(), Arrangement.spacedBy(6.dp)) {
            listOf(R.string.rz_tab_risk, R.string.rz_tab_prep, R.string.rz_tab_how).forEachIndexed { i, label ->
                Text(
                    stringResource(label), color = if (tab == i) col.primary else col.onSurfaceVariant, fontWeight = FontWeight.W700,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(if (tab == i) col.primaryContainer else col.surface)
                        .selectable(selected = tab == i, role = Role.Tab, onClick = { tab = i }).testTag("rz_tab_$i").wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 8.dp),
                    maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        when (tab) {
            0 -> g.risks.forEach { (sev, text) ->
                Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(when (sev) { "Mare" -> R.string.rz_sev_high; "Mediu" -> R.string.rz_sev_mid; "Mic" -> R.string.rz_sev_low; else -> R.string.rz_sev_mid }),
                        color = if (sev == "Mare") col.error else col.tertiary, fontWeight = FontWeight.W700, style = MaterialTheme.typography.labelLarge,
                    )
                    Text(text, Modifier.weight(1f))
                }
            }
            1 -> if (g.prep.isEmpty()) Text(stringResource(R.string.rz_nothing), color = col.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp)) else g.prep.forEachIndexed { i, p ->
                val on = i in chk
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox, onValueChange = { onToggle(i) }).testTag("rz_chk_$i"),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) { Checkbox(on, null); Text(p, Modifier.weight(1f)) }
            }
            else -> {
                g.steps.forEachIndexed { i, s -> Text("${i + 1}. $s", Modifier.padding(top = 10.dp)) }
                val uri = LocalUriHandler.current
                if (g.links.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp)) {
                    g.links.forEach { (label, url) ->
                        Text(
                            LINK_LABELS[label]?.let { stringResource(it) } ?: label, color = col.primary, fontWeight = FontWeight.W700,
                            modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(99.dp)).background(col.primary.copy(alpha = 0.1f))
                                .clickable(role = Role.Button) { openLink(uri, url) }.padding(horizontal = 12.dp).wrapContentHeight(Alignment.CenterVertically),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
            val b = doneButton(x.str("g"))
            SheetButton(stringResource(b.label), primary = true, modifier = Modifier.weight(1f).testTag("rz_done")) { onDone(b) }
            SheetButton(stringResource(R.string.act_snooze), modifier = Modifier.weight(1f).testTag("rz_snooze"), onClick = onSnooze)
        }
    }
}
