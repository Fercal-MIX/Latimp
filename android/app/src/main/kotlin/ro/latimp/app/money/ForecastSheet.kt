package ro.latimp.app.money

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.monthAbbr
import ro.latimp.app.agenda.monthAndYear
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.core.Agenda
import ro.latimp.core.Money

/**
 * „Următoarele 12 luni” (`fcOpen`, q8a): bare pe luni, „Pune deoparte cam … lei pe lună” și lunile grele cu plățile lor.
 * shortcut: se deschide oricui, ca pe site sub lansarea gratuită; `gate("budget")` din configurația serverului vine la etapa 6.
 */
@Composable
fun ForecastSheet(state: JsonObject, today: LocalDate, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val names = typeNames(); val ctx = androidx.compose.ui.platform.LocalContext.current
    val (months, tot, avg) = Money.forecast((state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>(), today)
    val mx = maxOf(1.0, months.maxOf { it.v })
    val hv = months.filter { Money.heavy(it.v, avg) }
    SheetScaffold(onDismiss) {
        Text(stringResource(R.string.money_forecast), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.fc_intro), color = cs.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
        val chart = stringResource(R.string.fc_chart)
        Row(Modifier.fillMaxWidth().height(110.dp).padding(top = 16.dp).testTag("fc_chart").semantics { contentDescription = chart }, Arrangement.spacedBy(4.dp), Alignment.Bottom) {
            months.forEach { m ->
                val label = monthAbbr(m.d, loc) + ": " + stringResource(R.string.price_lei, money(m.v, loc))
                Box(Modifier.weight(1f).fillMaxHeight(maxOf(3, (m.v / mx * 100).roundToInt()) / 100f).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(if (Money.heavy(m.v, avg)) cs.tertiary else cs.primary).testTag(if (Money.heavy(m.v, avg)) "fc_bar_heavy" else "fc_bar").semantics { contentDescription = label })
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(4.dp)) {
            // etichetele nu se taie la fonturi mari: o literă în plus iese în părți, peste vecine, în loc să dispară
            months.forEach { Text(monthAbbr(it.d, loc), Modifier.weight(1f).wrapContentWidth(unbounded = true).testTag("fc_month"), fontSize = 12.sp, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, softWrap = false) }
        }
        Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface).padding(14.dp).testTag("fc_set")) {
            Text(stringResource(R.string.fc_set, money(ceil(avg), loc)), fontWeight = FontWeight.W700)
            Text(stringResource(R.string.fc_set_sub, money(tot, loc)), color = cs.onSurface)
        }
        if (hv.isNotEmpty()) {
            Text(stringResource(R.string.fc_heavy), Modifier.padding(start = 4.dp, top = 20.dp, bottom = 6.dp), color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surface).border(1.dp, cs.outline, RoundedCornerShape(20.dp)).padding(16.dp).testTag("fc_heavy"), Arrangement.spacedBy(14.dp)) {
                hv.forEach { m ->
                    // `a[0].g!="sub"||a[0].c=="y"`: lunar, abonamentul nu e „o plată grea”; anualul da
                    val top = m.items.filter { (x, _) -> (x["g"] as? JsonPrimitive)?.content != "sub" || (x["c"] as? JsonPrimitive)?.content == "y" }
                        .sortedByDescending { it.second }.take(4)
                        .joinToString(", ") { (x, v) -> ctx.getString(R.string.fc_row, Agenda.title(x, names), money(v, loc)) }
                    Column {
                        Text(stringResource(R.string.fc_month_total, monthAndYear(m.d, loc), money(m.v, loc)), fontSize = 17.sp, fontWeight = FontWeight.W700)
                        Text(top.ifEmpty { stringResource(R.string.fc_small) }, color = cs.onSurfaceVariant, fontSize = 15.sp)
                    }
                }
            }
        }
        Text(stringResource(R.string.fc_note), Modifier.padding(start = 4.dp, top = 10.dp, bottom = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
        SheetButton(stringResource(R.string.cx_close), card = true, modifier = Modifier.testTag("fc_close"), onClick = onDismiss)
    }
}
