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
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.core.Agenda
import ro.latimp.core.Config

private fun num(e: kotlinx.serialization.json.JsonElement?): Double = (e as? JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { !it.isNaN() } ?: 0.0

/** `String(n)` din JS: 8 → „8”, 8.5 → „8.5”. */
private fun plain(d: Double) = if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else d.toString()

/** `fxLine` din q8a: „3 EUR ≈ 15 lei (curs BCE din 16 dec). Prețul în lei se actualizează după curs.”; `null` pentru lei sau fără `pa`. [fx] = `latimp.fx` din copia salvată. */
@Composable
internal fun fxLine(x: JsonObject, fx: JsonObject?): String? {
    val loc = appLocale(); val cu = x.str("cu"); val pa = num(x["pa"])
    if (cu.isNullOrEmpty() || cu == "RON" || pa <= 0) return null
    val at = (fx?.get("at") as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }
    val p = money(num(x["p"]), loc); val amt = plain(pa).replace(".", ",")
    return if (at != null) stringResource(R.string.det_fx_rate, amt, cu, p, (fx?.get("src") as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() } ?: "BCE", if (Agenda.okDate(at)) shortDate(LocalDate.parse(at), loc) else at)
    else stringResource(R.string.det_fx_plain, amt, cu, p)
}

/**
 * Foaia „Detalii” a abonamentului: prețul, linia valutară (`fxLine`, q8a), scumpirea (`phTag`, q3c) și „Cum anulezi” / „Editează”.
 * Pe site „Detalii” deschide direct formularul de editare (`editItem`); foaia aceasta strânge din el ce se citește (decizia lui 2b2). [fx] = `latimp.fx` din copia salvată.
 * shortcut: istoricul plăților (`histBox`, cere `can("item_history")`), „Ai plătit cam…” și linia memento-ului lipsesc; vin cu planurile (etapa 6) și notificările (etapa 4).
 */
@Composable
internal fun DetailsSheet(x: JsonObject, today: LocalDate, fx: JsonObject?, onEdit: () -> Unit, onCancelHow: () -> Unit, onDismiss: () -> Unit) {
    val loc = appLocale(); val col = MaterialTheme.colorScheme
    val price = stringResource(if (x.str("c") == "m") R.string.per_month else R.string.per_year, money(Agenda.amount(x), loc))
    val fxText = fxLine(x, fx)
    val df = priceChange(x, today)
    val change = df?.let { if (it > 0) stringResource(R.string.det_up, money(it, loc)) else stringResource(R.string.det_down, money(-it, loc)) }
    SheetScaffold(onDismiss) {
        Text(itemTitle(x), style = MaterialTheme.typography.headlineSmall)
        Text(price, fontWeight = FontWeight.W700, modifier = Modifier.padding(top = 6.dp).testTag("det_price"))
        if (fxText != null) Text(fxText, color = col.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        if (change != null) Text(change, color = if (df!! > 0) col.tertiary else col.primary, fontWeight = FontWeight.W700, modifier = Modifier.padding(top = 4.dp))
        val ps = Modifier.padding(top = 8.dp)
        SheetButton(stringResource(R.string.act_edit), primary = true, modifier = ps.padding(top = 10.dp).testTag("det_edit"), onClick = onEdit)
        if (!Agenda.isEx(x)) SheetButton(stringResource(R.string.act_cancel_how), modifier = ps.testTag("det_cancel"), onClick = onCancelHow)
        SheetButton(stringResource(R.string.cx_close), modifier = ps, onClick = onDismiss)
    }
}

/** `phTag`: diferența dintre prețul de acum și ultimul din `ph`, doar dacă schimbarea e din ultimele 60 de zile; `null` fără schimbare. */
internal fun priceChange(x: JsonObject, today: LocalDate): Double? {
    if (x.str("g") != "sub") return null
    val l = (x["ph"] as? JsonArray)?.lastOrNull() as? JsonObject ?: return null
    val d = l.str("d")?.takeIf { Agenda.okDate(it) } ?: return null
    if (ChronoUnit.DAYS.between(LocalDate.parse(d), today) > 60) return null
    return (Math.floor((num(x["p"]) - num(l["p"])) * 100 + 0.5) / 100).takeIf { it != 0.0 }
}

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
