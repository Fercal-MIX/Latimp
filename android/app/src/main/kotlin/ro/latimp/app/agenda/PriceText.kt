package ro.latimp.app.agenda

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.core.Agenda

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

/** `phTag`: diferența dintre prețul de acum și ultimul din `ph`, doar dacă schimbarea e din ultimele 60 de zile; `null` fără schimbare. */
internal fun priceChange(x: JsonObject, today: LocalDate): Double? {
    if (x.str("g") != "sub") return null
    val l = (x["ph"] as? JsonArray)?.lastOrNull() as? JsonObject ?: return null
    val d = l.str("d")?.takeIf { Agenda.okDate(it) } ?: return null
    if (ChronoUnit.DAYS.between(LocalDate.parse(d), today) > 60) return null
    return (Math.floor((num(x["p"]) - num(l["p"])) * 100 + 0.5) / 100).takeIf { it != 0.0 }
}
