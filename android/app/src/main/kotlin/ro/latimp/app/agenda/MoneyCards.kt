package ro.latimp.app.agenda

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.TextBox
import ro.latimp.core.Agenda
import ro.latimp.core.Money

/** `out` din `budCard` (q5e): abonamentele pe lună plus facturile cu sumă; termenele de exemplu nu intră. */
internal fun outgoing(items: List<JsonObject>): Double =
    items.filter { !Agenda.isEx(it) }.sumOf { x ->
        when ((x["g"] as? JsonPrimitive)?.takeIf { it.isString }?.content) {
            "sub" -> Agenda.monthly(x)
            "fac" -> Agenda.amount(x).takeIf { it > 0 } ?: 0.0
            else -> 0.0
        }
    }

@Composable
private fun MoneyBox(tag: String, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant)
            .border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)).padding(16.dp).testTag(tag),
    ) { content() }
}

/** `.ar` din q1: eticheta la stânga, suma la dreapta. */
@Composable
private fun Ar(label: String, value: String, bold: Boolean = false, valueColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified, tag: String? = null) {
    val w = if (bold) FontWeight.W700 else FontWeight.W400
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), fontWeight = w, fontSize = 16.sp)
        Text(value, Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier), fontWeight = w, fontSize = 16.sp, color = valueColor)
    }
}

/**
 * „Pe lună, în total” (`moneyCard`, q3c, cu butonul din q8a): abonamentele, facturile pe tip, totalul, „Cam … pe an” și prețurile schimbate în ultimul an.
 * shortcut: se arată oricui, ca pe site sub lansarea gratuită; `can("monthly_total")` din configurația serverului vine la etapa 6.
 */
@Composable
fun MoneyCard(t: Money.Total, onForecast: () -> Unit) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val names = typeNames()
    MoneyBox("money_card") {
        Text(stringResource(R.string.money_title), fontWeight = FontWeight.W700, fontSize = 17.sp, modifier = Modifier.semantics { heading() })
        Ar(stringResource(R.string.money_subs), stringResource(R.string.price_lei, money(t.subs, loc)))
        t.bills.forEach { (k, v) -> Ar(names[k] ?: k, stringResource(R.string.price_lei, money(v, loc))) }
        HorizontalDivider(Modifier.padding(top = 3.dp, bottom = 3.dp), color = cs.outline)
        Ar(stringResource(R.string.money_total), stringResource(R.string.price_lei, money(t.total, loc)), bold = true, tag = "money_total")
        Text(stringResource(R.string.money_year, money(t.total * 12, loc)), color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        if (t.changes.isNotEmpty()) {
            Text(stringResource(R.string.money_changes), fontWeight = FontWeight.W700, modifier = Modifier.padding(top = 10.dp))
            t.changes.forEach { (x, old, now) ->
                Ar(x.str("n").orEmpty(), stringResource(R.string.money_change_row, money(old, loc), money(now, loc)), valueColor = if (now > old) cs.tertiary else cs.primary)
            }
        }
        Text(
            stringResource(R.string.money_forecast), color = cs.primary, fontWeight = FontWeight.W700,
            modifier = Modifier.padding(top = 6.dp).testTag("money_forecast").clickable(role = Role.Button, onClick = onForecast).defaultMinSize(minHeight = 48.dp).wrapContentHeight(Alignment.CenterVertically),
        )
    }
}

private fun num(e: kotlinx.serialization.json.JsonElement?) = (e as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0

/** `budSet` pe ecran: ce se vede în câmp pentru valoarea salvată (gol când e 0), ca `inc||""`. */
private fun shown(v: Double) = if (v > 0) (if (v == Math.floor(v)) v.toLong().toString() else v.toString()) else ""

/**
 * „Bugetul lunii” (`budCard`, q5e). Câmpurile scriu doar la confirmare (pierderea focusului sau Gata), o singură dată, cu valoarea trecută prin `budSet`.
 * shortcut: se arată oricui, ca pe site sub lansarea gratuită; `can("budget")` din configurația serverului vine la etapa 6.
 */
@Composable
fun BudgetCard(bud: JsonObject?, subsAndBills: Double, onSet: (key: String, raw: String) -> Unit, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale()
    val inc = num(bud?.get("inc")).takeIf { it > 0 } ?: 0.0
    val fn = num(bud?.get("fun")).takeIf { it > 0 } ?: 0.0
    MoneyBox("bud_card") {
        Text(stringResource(R.string.bud_title), fontWeight = FontWeight.W700, fontSize = 17.sp, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { FieldLabel(stringResource(R.string.bud_inc)); BudgetField("bud_inc", shown(inc), enabled) { onSet("inc", it) } }
            Column(Modifier.weight(1f)) { FieldLabel(stringResource(R.string.bud_fun)); BudgetField("bud_fun", shown(fn), enabled) { onSet("fun", it) } }
        }
        if (inc > 0) Ar(stringResource(R.string.bud_left), stringResource(R.string.price_lei, money(inc - subsAndBills, loc)), bold = true, valueColor = if (inc - subsAndBills < 0) cs.tertiary else androidx.compose.ui.graphics.Color.Unspecified, tag = "bud_left")
        if (fn > 0) {
            Ar(stringResource(R.string.bud_weekend), stringResource(R.string.bud_about, money(fn / 4, loc)), bold = true)
            if (inc > 0 && inc - subsAndBills - fn < 0) Text(stringResource(R.string.bud_over), color = cs.error, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp).testTag("bud_warn"))
        }
        Text(stringResource(R.string.bud_note), color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun BudgetField(tag: String, display: String, enabled: Boolean, onSet: (String) -> Unit) {
    var text by remember(display) { mutableStateOf(display) }
    var last by remember(display) { mutableStateOf(display) } // ultima valoare confirmată: Gata urmat de pierderea focusului nu scrie de două ori
    var had by remember { mutableStateOf(false) }
    fun commit() {
        val raw = text
        if (!enabled || raw == last) return
        val norm = shown((Money.budSet(null, "k", raw)["k"] as JsonPrimitive).content.toDouble())
        text = norm; last = norm
        if (norm != display) onSet(raw)
    }
    TextBox(tag, text, { text = it }, decimal = true, enabled = enabled, onDone = ::commit, modifier = Modifier.onFocusChanged { if (had && !it.isFocused) commit(); had = it.isFocused })
}
