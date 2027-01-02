package ro.latimp.app.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import ro.latimp.app.R
import ro.latimp.app.agenda.OfficialLinks
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.fxLine
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.lock.LocalLocked
import ro.latimp.core.Actions
import ro.latimp.core.Agenda
import ro.latimp.core.Config
import ro.latimp.core.ItemRules

private fun s(v: String): JsonElement = JsonPrimitive(v)

/** Obiectul `cur` al foii: `setG`/`setT`/`setCar`/`carInit` (q3b, q3c) și `grab()` (q3c, q8a, q8i) ca funcții pure peste JSON. */
internal object Draft {
    private val AUTO_TYPES = ItemRules.AT.map { it.first }
    private val PER_TYPES = ItemRules.PT.map { it.first }
    private val SPECIAL = listOf("zi", "onom", "anv", "ev")

    fun text(d: JsonObject, k: String): String = (d[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content ?: ""
    fun flag(d: JsonObject, k: String): Boolean = (d[k] as? JsonPrimitive)?.booleanOrNull == true
    fun with(d: JsonObject, vararg kv: Pair<String, JsonElement>) = JsonObject(d + kv)

    fun types(g: String): List<String> = when (g) {
        "auto" -> AUTO_TYPES; "per" -> PER_TYPES; else -> ItemRules.XT[g]?.map { it.first } ?: emptyList()
    }

    private fun repFor(g: String, t: String): Int = ItemRules.XT[g]?.firstOrNull { it.first == t }?.second
        ?: (if (g == "auto") ItemRules.AT.toMap()[t] else ItemRules.PT.firstOrNull { it.first == t }?.second) ?: 0

    private fun ids(cars: List<JsonObject>) = cars.map { text(it, "id") }

    /** `carInit()`: la fiecare redesenare a foii de Auto, mașina aleasă trebuie să existe. */
    fun carInit(d: JsonObject, cars: List<JsonObject>): JsonObject {
        if (text(d, "g") != "auto") return d
        val car = text(d, "car")
        if (car == "new" || (car.isNotEmpty() && car in ids(cars))) return d
        val n = text(d, "n")
        val m = ItemRules.findCar(cars, n)
        if (m != null) return with(d, "car" to m["id"]!!, "n" to m["n"]!!)
        return if (n.isNotEmpty() || cars.isEmpty()) with(d, "car" to s("new")) else with(d, "car" to cars[0]["id"]!!, "n" to cars[0]["n"]!!)
    }

    /** `setG(k)` din q3c, după `grab()`: ce păstrează (nume, preț, dată, notă, …) și ce resetează (tip, repetare, la Auto și numele). */
    fun setG(d: JsonObject, k: String, cars: List<JsonObject>): JsonObject {
        val m = d.toMutableMap(); m["g"] = s(k)
        if (k == "auto") { m["n"] = s(""); m.remove("car") }
        val first = ItemRules.XT[k]?.first()
        if (first != null) { m["t"] = s(first.first); m["rep"] = JsonPrimitive(first.second); m["auto"] = JsonPrimitive(false) }
        else { m["t"] = s(if (k == "sub") "sub" else if (k == "auto") "itp" else "zi"); m["rep"] = JsonPrimitive(if (k == "auto") 24 else if (k == "per") 12 else 0); m["auto"] = JsonPrimitive(k == "per") }
        return carInit(JsonObject(m), cars)
    }

    /** `setT(k)` din q3c. */
    fun setT(d: JsonObject, k: String): JsonObject {
        val g = text(d, "g"); val r = repFor(g, k)
        return with(d, "t" to s(k), "rep" to JsonPrimitive(r), "auto" to JsonPrimitive(g == "per" && r > 0))
    }

    /** `setCar(v)` din q3b. */
    fun setCar(d: JsonObject, cars: List<JsonObject>, v: String): JsonObject =
        with(d, "car" to s(v), "n" to s(if (v == "new") "" else cars.firstOrNull { text(it, "id") == v }?.let { text(it, "n") } ?: ""))

    // ---- ce arată foaia ----
    fun showsSpecial(d: JsonObject) = text(d, "g") != "sub" && !flag(d, "ex")
    fun specialOn(d: JsonObject): Boolean { val v = d["sp"]; return v == JsonPrimitive(true) || (v == null && text(d, "g") == "per" && text(d, "t") in SPECIAL) }
    fun showsMute(d: JsonObject) = !(text(d, "g") == "per" && flag(d, "auto"))

    /** Opțiunile lui „Se repetă”, ca (valoare, text); `null` când câmpul nu există (abonament, factură). */
    fun repOptions(d: JsonObject): List<Pair<Int, Int>>? = when (val g = text(d, "g")) {
        "auto" -> listOf(0 to R.string.rep_none, 6 to R.string.rep_after_6, 12 to R.string.rep_after_12, 24 to R.string.rep_after_24)
        "per" -> listOf(0 to R.string.rep_no, 12 to R.string.rep_yearly)
        "sub", "fac" -> null
        else -> if (ItemRules.XT.containsKey(g)) listOf(0 to R.string.rep_none, 1 to R.string.billing_m, 3 to R.string.rep_3, 6 to R.string.rep_6,
            12 to R.string.billing_y, 24 to R.string.rep_24, 60 to R.string.rep_60, 120 to R.string.rep_120) else null
    }

    /** Valoarea afișată de `<select id="f_rep">`: `+c.rep||0`, iar dacă nu e între opțiuni, prima opțiune. */
    fun repValue(d: JsonObject): Int {
        val v = (d["rep"] as? JsonPrimitive)?.content?.trim()?.let { if (it.isEmpty()) 0.0 else it.toDoubleOrNull() } ?: 0.0
        return repOptions(d)?.firstOrNull { it.first.toDouble() == v }?.first ?: 0
    }

    /** `CUR` din q8a: (cod, text în listă). */
    val CUR = listOf("RON" to "lei", "EUR" to "EUR", "USD" to "USD", "GBP" to "GBP", "CHF" to "CHF")

    private fun parseNum(t: String): Double = t.toDoubleOrNull() ?: Double.NaN
    private fun round2(x: Double) = Math.floor(x * 100 + 0.5) / 100  // Math.round(x*100)/100
    private fun numJ(d: Double): JsonElement = if (d.isFinite() && d == Math.rint(d) && Math.abs(d) < 1e15) JsonPrimitive(d.toLong()) else JsonPrimitive(d)

    /** Moneda aleasă: `cu`, lei dacă lipsește. deviation from site: un cod din afara `CUR` (de pe alt dispozitiv) rămâne ales, nu se transformă în lei (site: q8a:90-91, 114). */
    fun cuValue(d: JsonObject): String = text(d, "cu").ifEmpty { "RON" }

    /** Opțiunile din lista de monede: `CUR`, plus codul necunoscut al elementului editat. */
    fun curOptions(cu: String): List<Pair<String, String>> = if (CUR.any { it.first == cu }) CUR else CUR + (cu to cu)

    /** Cheia câmpului de preț: `pa` când site-ul îl umple cu suma în monedă (`cu` nu e lei și `pa` există), altfel `p`. */
    fun priceKey(d: JsonObject): String = if (text(d, "cu").let { it.isNotEmpty() && it != "RON" } && d["pa"].let { it != null && it !is JsonNull }) "pa" else "p"

    /** Alegerea monedei: suma din câmp trece în `pa` (monedă străină) sau în `p` (lei), ca citirea lui `f_p` din `grab`. */
    fun setCu(d: JsonObject, cu: String): JsonObject {
        val vis = text(d, priceKey(d))
        return if (cu == "RON") JsonObject(d - "pa" + ("cu" to s(cu)) + ("p" to s(vis))) else with(d, "cu" to s(cu), "pa" to s(vis))
    }

    /** Cursul pentru `grab`/nota valutară: `fxRate` din [Config] pe copia salvată [fx]. [rl] = regulile cu copia salvată peste implicite. */
    fun rate(fx: JsonObject?, rl: JsonObject): (String) -> Double { return { cu -> Config.fxRate(cu, fx, rl) } }

    /** `p` și `pa` cum le-ar scrie `grab()` pentru suma tastată [vis] în moneda [cu]; `null` când suma nu e un număr ≥ 0 (atunci rămân cele din ciornă). */
    fun converted(cu: String, vis: String, rate: (String) -> Double): Pair<JsonElement, JsonElement>? {
        val a = parseNum(vis)
        if (cu == "RON" || !(a >= 0)) return null
        val r = rate(cu)
        return numJ(round2(a)) to numJ(if (r > 0) round2(a * r) else a)
    }

    fun trOn(d: JsonObject): Boolean = text(d, "tr").isNotEmpty()

    /** `trTg(on)`: la bifare, data sondei rămâne dacă e validă, altfel azi + 7 zile; la debifare se golește. */
    fun trialToggle(d: JsonObject, on: Boolean, today: LocalDate): JsonObject =
        with(d, "tr" to s(if (!on) "" else text(d, "tr").takeIf { Agenda.okDate(it) } ?: today.plusDays(7).toString()))

    /** `svcPick(i)` din q8a: completează grupul, tipul, numele și restul; alt furnizor decât cele din catalog nu schimbă nimic. */
    fun svcPick(d: JsonObject, i: Int): JsonObject {
        val sv = Config.svc.getOrNull(i) ?: return d
        if (sv.group == "sub") return with(d, "g" to s("sub"), "t" to s("sub"), "n" to s(sv.name), "e" to (if (text(d, "e").isNotEmpty()) d["e"]!! else s("📦")), "svc" to JsonPrimitive(i))
        val t = if (Regex("Digi|Orange|Vodafone").containsMatchIn(sv.name)) "tel" else if (Regex("E\\.ON|Engie").containsMatchIn(sv.name)) "gaz" else if (sv.name.contains("Apa")) "apa" else "cur"
        return with(d, "g" to s("fac"), "t" to s(t), "n" to s(sv.name), "rep" to JsonPrimitive(1))
    }

    /** `grab()` la „Salvează”: ce ar fi citit site-ul din câmpurile afișate. Prețul, data și textele sunt deja în [d] așa cum au fost scrise; [rate] = `fxRate`. */
    fun grab(d: JsonObject, rate: (String) -> Double = { 1.0 }, orig: JsonObject? = null): JsonObject {
        val m = d.toMutableMap()
        if (text(d, "g") == "sub") {
            m["c"] = s(if (text(d, "c") == "y") "y" else "m")
            // q8a: `f_p` e prețul în monedă (`pa`) pentru o monedă străină; `p` se calculează din el
            val vis = text(d, priceKey(d)); val cu = cuValue(d)
            m["cu"] = s(cu); m["p"] = s(vis)
            if (cu == "RON") m.remove("pa")
            else if (orig != null && text(orig, "cu") == cu && parseNum(text(orig, "pa")) == parseNum(vis) && orig["pa"] != null) {
                // deviation from site: o sumă și o monedă neschimbate păstrează `pa` și `p` exact ca în element, cu orice curs (altfel `p` s-ar muta și `ph` ar primi o intrare falsă)
                m["pa"] = orig["pa"]!!; orig["p"]?.let { m["p"] = it }
            } else converted(cu, vis, rate)?.let { (pa, p) -> m["pa"] = pa; m["p"] = p }
            if (text(d, "cat") in Config.subCategories) m["cat"] = d["cat"]!! else m.remove("cat")  // q8j: `f_cat` gol = automat
        }
        if (text(d, "t") == "cb") m["d"] = s(monthToDate(monthText(text(d, "d")))) // `f_m`: cardul expiră în ultima zi a lunii și când ziua vine din text
        if (repOptions(d) != null) m["rep"] = JsonPrimitive(repValue(d))
        if (showsSpecial(d)) m["sp"] = JsonPrimitive(specialOn(d))
        if (showsMute(d)) m["mu"] = JsonPrimitive(flag(d, "mu"))
        return JsonObject(m)
    }

    /** `f_m` (luna și anul de pe card) → ultima zi a lunii, ca `grab()`; gol dacă nu e o lună validă. */
    fun monthToDate(t: String): String {
        val m = Regex("^\\s*(\\d{1,2})/(\\d{4})\\s*$").find(t) ?: return ""
        val mo = m.groupValues[1].toInt(); val y = m.groupValues[2].toInt()
        return if (mo in 1..12) LocalDate.of(y, mo, 1).let { it.withDayOfMonth(it.lengthOfMonth()).toString() } else ""
    }

    fun monthText(d: String): String = Regex("^(\\d{4})-(\\d{2})").find(d)?.let { "${it.groupValues[2]}/${it.groupValues[1]}" } ?: ""
}

// ---------------------------------------------------------------- piese de interfață

@Composable
internal fun FieldLabel(text: String) =
    Text(text, Modifier.padding(top = 16.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)

@Composable
internal fun NoteText(text: String) =
    Text(text, Modifier.padding(start = 2.dp, top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

/** Pastila `.chips button` din q1.html: neselectată pe fundalul foii ([card]: pe pagină, ca un card), selectată plină cu accentul. [on] `null` = un buton, nu o alegere; [about] = ce spune TalkBack, când textul nu ajunge. */
@Composable
internal fun Pill(label: String, on: Boolean?, tag: String? = null, minHeight: Dp = 44.dp, card: Boolean = false, about: String? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = minHeight).clip(RoundedCornerShape(50)).background(if (on == true) c.primary else if (card) c.surfaceVariant else c.surface).then(if (card && on != true) Modifier.border(1.dp, c.outline, RoundedCornerShape(50)) else Modifier).then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .semantics { if (on != null) selected = on; if (about != null) contentDescription = about }.clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (on == true) c.onPrimary else c.onSurface, fontSize = 15.sp, fontWeight = if (on == true) FontWeight.W700 else FontWeight.W400) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Pills(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** Ca `<input type=number>`: doar cifre și un singur separator zecimal („,” devine „.”); altfel site-ul ar da „” și aplicația ar citi o parte din text. */
internal fun decimalOnly(t: String): String {
    var dot = false
    return t.replace(',', '.').filter { c -> c.isDigit() || (c == '.' && !dot).also { if (c == '.') dot = true } }
}

@Composable
internal fun TextBox(tag: String, value: String, onChange: (String) -> Unit, placeholder: String = "", max: Int = Int.MAX_VALUE, decimal: Boolean = false, modifier: Modifier = Modifier, search: Boolean = false, enabled: Boolean = true, keyboard: KeyboardType = KeyboardType.Text, lines: Int = 1, code: Boolean = false, keep: Boolean = false, onDone: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    OutlinedTextField(
        value = value,
        // „12,5” de la tastatura românească devine „12.5”, ca în câmpul numeric al site-ului; altfel parseFloat l-ar citi 12
        onValueChange = { onChange((if (decimal) decimalOnly(it) else it).take(max)) },
        modifier = modifier.fillMaxWidth().testTag(tag), enabled = enabled, singleLine = lines == 1, minLines = lines, maxLines = lines, shape = RoundedCornerShape(12.dp),
        placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder) }),
        keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.Characters else KeyboardCapitalization.Unspecified, autoCorrectEnabled = if (code) false else null, keyboardType = if (decimal) KeyboardType.Decimal else keyboard, imeAction = if (search) ImeAction.Search else if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }, onDone = { onDone?.invoke(); if (!keep) focus.clearFocus() }), // Search și Gata închid tastatura; [keep]: urmează alt rând
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.surface, unfocusedContainerColor = c.surface,
            focusedBorderColor = c.primary, unfocusedBorderColor = c.outline,
            focusedPlaceholderColor = c.onSurfaceVariant, unfocusedPlaceholderColor = c.onSurfaceVariant,
        ),
    )
}

/** Cutia cu valoare din care se alege (în loc de `<select>`). [label]: numele câmpului pentru TalkBack, când eticheta de deasupra nu e destul. */
@Composable
internal fun Select(tag: String, options: List<Pair<String, String>>, value: String, label: String? = null, onPick: (String) -> Unit) {
    var open by remember(LocalLocked.current) { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val shown = (options.firstOrNull { it.first == value } ?: options.first()).second
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(MaterialTheme.colorScheme.surface).border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .clickable(role = Role.DropdownList) { open = true }.then(if (label != null) Modifier.semantics { contentDescription = "$label, $shown" } else Modifier).padding(horizontal = 14.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown, Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o.second) }, onClick = { onPick(o.first); open = false }) }
        }
    }
}

/** Data `AAAA-LL-ZZ`, aleasă cu `DatePickerDialog`; [from] = prima zi care se poate alege. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateBox(tag: String, value: String, label: String? = null, from: LocalDate? = null, onPick: (String) -> Unit) {
    var open by remember(LocalLocked.current) { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(MaterialTheme.colorScheme.surface).border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Button) { open = true }.then(if (label != null) Modifier.semantics { contentDescription = "$label $value" } else Modifier).padding(horizontal = 14.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (value.isEmpty()) Text(stringResource(R.string.date_placeholder), color = MaterialTheme.colorScheme.onSurfaceVariant) else Text(value)
    }
    if (open) {
        val init = value.takeIf { Agenda.okDate(it) }?.let { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        val min = from?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val st = if (min == null) rememberDatePickerState(initialSelectedDateMillis = init) else rememberDatePickerState(init, initialDisplayedMonthMillis = init ?: min, selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= min
            override fun isSelectableYear(year: Int) = year >= from.year
        })
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({ st.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }; open = false }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.btn_cancel)) } },
        ) { DatePicker(st) }
    }
}

@Composable
internal fun CheckRow(tag: String, label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp).heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox, onValueChange = onChange).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, null)
        Text(label, Modifier.padding(start = 10.dp), fontSize = 16.sp)
    }
}

/** „Special” (q8i): comutator pe fundal portocaliu deschis. */
@Composable
internal fun SpecialRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(c.secondaryContainer)
            .toggleable(on, role = Role.Switch, onValueChange = onChange).testTag("f_sp").padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.special), fontWeight = FontWeight.W700)
            Text(stringResource(R.string.special_desc), color = c.onSurfaceVariant, fontSize = 13.sp)
        }
        Switch(on, null)
    }
}

// ---------------------------------------------------------------- câmpurile pe grup

@Composable
private fun TypePills(d: JsonObject, set: (JsonObject) -> Unit) {
    val names = typeNames(); val t = Draft.text(d, "t")
    Pills { Draft.types(Draft.text(d, "g")).forEach { k -> Pill(names[k] ?: k, t == k) { set(Draft.setT(d, k)) } } }
}

@Composable
private fun RepeatField(d: JsonObject, label: Int, set: (JsonObject) -> Unit) {
    val opts = Draft.repOptions(d) ?: return
    FieldLabel(stringResource(label))
    Select("f_rep", opts.map { it.first.toString() to stringResource(it.second) }, Draft.repValue(d).toString()) { set(Draft.with(d, "rep" to JsonPrimitive(it.toInt()))) }
}

/** Câmpurile care depind de grup (și de tip), în ordinea site-ului. Cele comune (Special, notă, memento) le pune foaia. */
@Composable
internal fun GroupFields(
    d: JsonObject, cars: List<JsonObject>, set: (JsonObject) -> Unit, editing: Boolean, fx: JsonObject?, today: LocalDate, rl: JsonObject,
    onCar: (String, String) -> Unit, notify: (String) -> Unit,
) {
    val g = Draft.text(d, "g"); val t = Draft.text(d, "t")
    val ctx = LocalContext.current
    val carObj = Draft.text(d, "car").takeIf { it.isNotEmpty() }?.let { id -> cars.firstOrNull { Draft.text(it, "id") == id } }  // `carOf(cur)` (q8a)
    val onCarField: (String, String) -> Unit = { k, v -> if (carObj != null) onCar(k, v) }  // pe o mașină nouă nu se scrie nimic: se creează la salvare
    val fill: (Int) -> Unit = { id -> notify(ctx.getString(id)) }
    fun text(k: String) = Draft.text(d, k)
    fun put(k: String, v: String) = set(Draft.with(d, k to s(v)))
    when {
        g == "sub" -> {
            if (!editing) ProviderBox(d, set, fill)
            val cu = Draft.cuValue(d); val pk = Draft.priceKey(d)
            FieldLabel(stringResource(R.string.f_name)); TextBox("f_n", text("n"), { put("n", it) })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    FieldLabel(if (cu == "RON") stringResource(R.string.f_price) else stringResource(R.string.f_price_cu, cu))
                    TextBox("f_p", text(pk), { put(pk, it) }, decimal = true)
                }
                Column(Modifier.weight(1f)) {
                    FieldLabel(stringResource(R.string.f_billing))
                    Select("f_c", listOf("m" to stringResource(R.string.billing_m), "y" to stringResource(R.string.billing_y)), text("c")) { put("c", it) }
                }
            }
            // q8j: categoria, sub rândul cu prețul; „Automat” = după nume
            FieldLabel(stringResource(R.string.f_category))
            val auto = stringResource(R.string.cat_auto, ro.latimp.app.money.catName(Config.abCat(text("n"), "sub", null)))
            Select("f_cat", listOf("" to auto) + Config.subCategories.map { it to ro.latimp.app.money.catName(it) }, text("cat")) { put("cat", it) }
            FieldLabel(stringResource(R.string.f_next_pay)); DateBox("f_d", text("d")) { put("d", it) }
            // q8a `subExtra`: moneda, nota de curs, proba
            FieldLabel(stringResource(R.string.f_currency))
            Select("f_cu", Draft.curOptions(cu), cu) { set(Draft.setCu(d, it)) }
            Draft.converted(cu, text(pk), Draft.rate(fx, rl))?.let { (pa, p) ->
                fxLine(JsonObject(mapOf("cu" to s(cu), "pa" to pa, "p" to p)), fx)?.let { NoteText(it) }
            }
            CheckRow("f_trk", stringResource(R.string.f_trial), Draft.trOn(d)) { set(Draft.trialToggle(d, it, today)) }
            if (Draft.trOn(d)) {
                FieldLabel(stringResource(R.string.f_trial_end)); DateBox("f_tr", text("tr")) { put("tr", it) }
                NoteText(stringResource(R.string.note_trial))
            }
        }
        g == "auto" -> {
            FieldLabel(stringResource(R.string.f_car))
            val car = text("car")
            Pills {
                cars.forEach { k -> Pill(Draft.text(k, "n"), car == Draft.text(k, "id")) { set(Draft.setCar(d, cars, Draft.text(k, "id"))) } }
                Pill(stringResource(R.string.car_new), car == "new") { set(Draft.setCar(d, cars, "new")) }
            }
            if (car == "new") { FieldLabel(stringResource(R.string.f_car_name)); TextBox("f_n", text("n"), { put("n", it) }, stringResource(R.string.ph_car), max = 30) }
            FieldLabel(stringResource(R.string.q_expires)); TypePills(d, set)
            FieldLabel(stringResource(R.string.f_expires_on)); DateBox("f_d", text("d")) { put("d", it) }
            RepeatField(d, R.string.f_repeats_after, set)
            NoteText(stringResource(R.string.note_auto_rep))
            // q8a `autoExtra`: după nota de sub „Se repetă după”
            if (t == "rov") RovFields(d, carObj, rl, today, set, onCarField)
            if (t == "itp") ItpFields(d, carObj, rl, today, set, onCarField, notify)
        }
        ItemRules.XT.containsKey(g) -> {
            FieldLabel(stringResource(if (g == "fac") R.string.q_bill else R.string.q_what)); TypePills(d, set)
            if (g == "fac" && !editing) ProviderBox(d, set, fill)
            val (nameLabel, ph) = when (g) {
                "fac" -> R.string.nl_fac to R.string.ph_fac; "casa" -> R.string.nl_details to R.string.ph_casa; "san" -> R.string.nl_san to R.string.ph_san
                "doc" -> R.string.nl_doc to R.string.ph_doc; else -> R.string.nl_details to R.string.ph_fis
            }
            FieldLabel(stringResource(if (Regex("x[a-z]").matches(t)) R.string.f_name else nameLabel))
            TextBox("f_n", text("n"), { put("n", it) }, stringResource(ph), max = 40)
            if (g == "fac" || g == "fis") { FieldLabel(stringResource(R.string.f_amount)); TextBox("f_p", text("p"), { put("p", it) }, decimal = true) }
            if (t == "cb") {
                var m by remember { mutableStateOf(Draft.monthText(text("d"))) }
                FieldLabel(stringResource(R.string.f_card_month))
                TextBox("f_m", m, { m = it; put("d", Draft.monthToDate(it)) }, stringResource(R.string.month_placeholder), max = 7)
                NoteText(stringResource(R.string.note_card))
            } else {
                FieldLabel(stringResource(when (g) { "fac" -> R.string.f_due; "doc" -> R.string.f_expires_on; "fis" -> R.string.f_pay_term; else -> R.string.f_date }))
                DateBox("f_d", text("d")) { put("d", it) }
            }
            // q8a `docExtra`: buletinul vechi, sub data
            if (g == "doc" && t == "ci") {
                CheckRow("f_old", stringResource(R.string.f_old_id), Draft.flag(d, "old")) { set(Draft.with(d, "old" to JsonPrimitive(it))) }
                if (Draft.flag(d, "old")) NoteText(stringResource(R.string.note_old_id))
            }
            if (g == "fac") NoteText(stringResource(R.string.note_fac)) else RepeatField(d, R.string.f_repeats, set)
            Config.tip(t, rl)?.let { NoteText(ruleText(it)) }  // `TIP[c.t]`
        }
        else -> {
            FieldLabel(stringResource(R.string.q_date_kind)); TypePills(d, set)
            FieldLabel(stringResource(R.string.f_title)); TextBox("f_n", text("n"), { put("n", it) }, stringResource(R.string.ph_per), max = 60)
            if (t == "onom") SaintFields(d, today, set)
            FieldLabel(stringResource(R.string.f_date)); DateBox("f_d", text("d")) { put("d", it) }
            RepeatField(d, R.string.f_repeats, set)
        }
    }
}

/** `autoExtra` (q8a) la rovinietă: durata, norma Euro (scrisă pe mașină, ca `euSet`) și nota de preț. */
@Composable
private fun RovFields(d: JsonObject, car: JsonObject?, rl: JsonObject, today: LocalDate, set: (JsonObject) -> Unit, onCar: (String, String) -> Unit) {
    val v = Actions.rovView(d, car, rl)
    val durs = listOf("0" to stringResource(R.string.opt_pick_date)) +
        ((rl["rov"] as? JsonObject)?.get("dur") as? JsonArray).orEmpty().mapNotNull { e ->
            (e as? JsonArray)?.takeIf { it.size >= 2 }?.let { a -> (a[0] as? JsonPrimitive)?.content?.let { k -> k to ruleText((a[1] as? JsonPrimitive)?.content.orEmpty()) } }
        }
    FieldLabel(stringResource(R.string.f_rov_dur))
    Select("f_dur", durs, v.dur) { k -> k.toDoubleOrNull()?.let { set(Actions.rovDur(d, it.toInt(), today)) } }
    FieldLabel(stringResource(R.string.f_euro))
    Select("f_eu", Config.euroNorms.map { it.first to euroName(it.first) }, v.eu) { k -> set(Draft.with(d, "eu" to s(k))); onCar("eu", k) }
    val loc = appLocale()
    // spațiile dintre propoziții sunt aici: aapt taie spațiile de la capetele textelor din resurse
    val price = v.price?.let { p -> " " + stringResource(R.string.rov_for, ruleText(v.durLabel), money(p, loc)) + (v.priceFrom?.let { " " + stringResource(R.string.rov_from, ruleText(it)) } ?: "") + "." } ?: ""
    NoteText(ruleText(v.note) + price + " " + stringResource(R.string.rov_unofficial))
}

/** `autoExtra` (q8a) la ITP: prima înmatriculare și „Calculează data ITP” (`itpGo`: ciorna se completează, `fr` se scrie pe mașină, apare mesajul). */
@Composable
private fun ItpFields(d: JsonObject, car: JsonObject?, rl: JsonObject, today: LocalDate, set: (JsonObject) -> Unit, onCar: (String, String) -> Unit, notify: (String) -> Unit) {
    val fr = Actions.frShown(d, car); val ctx = LocalContext.current; val loc = appLocale()
    FieldLabel(stringResource(R.string.f_first_reg))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { DateBox("f_fr", fr) { set(Draft.with(d, "fr" to s(it))) } }
        Column(Modifier.weight(1f)) {
            SheetButton(stringResource(R.string.btn_itp)) {
                val r = Actions.itpGo(d, fr, today, rl)
                if (r == null) notify(ctx.getString(R.string.msg_itp_nodate))
                else { set(r); onCar("fr", fr); notify(ctx.getString(R.string.msg_itp_done, shortDate(LocalDate.parse(Draft.text(r, "d")), loc))) }
            }
        }
    }
    NoteText(stringResource(R.string.note_itp))
}

/** `onomSel` (q3c): sfântul din listă completează data (următoarea apariție), repetarea anuală și, dacă lipsește, numele. */
@Composable
private fun SaintFields(d: JsonObject, today: LocalDate, set: (JsonObject) -> Unit) {
    val loc = appLocale()
    FieldLabel(stringResource(R.string.f_saint))
    val opts = listOf("" to stringResource(R.string.opt_pick_date)) + Config.onom.mapIndexed { i, o -> i.toString() to "${o.name}, ${shortDate(LocalDate.of(today.year, o.month + 1, o.day), loc)}" }
    Select("f_on", opts, "") { k -> k.toIntOrNull()?.let { Actions.onomPick(d, it, today) }?.let(set) }
    NoteText(stringResource(R.string.note_onom))
}

/** `svcBox` din q8a: primii 6 furnizori ai grupului (abonamente sau facturi), apoi „Toate (N)”. Doar la termen nou, ca pe site. */
@Composable
private fun ProviderBox(d: JsonObject, set: (JsonObject) -> Unit, notify: (Int) -> Unit) {
    val g = if (Draft.text(d, "g") == "fac") "fac" else "sub"
    val list = Config.svc.withIndex().filter { it.value.group == g }
    var all by remember { mutableStateOf(false) }
    FieldLabel(stringResource(R.string.svc_pick))
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (all) list else list.take(6)).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (i, sv) -> ProviderTile(i, sv, Modifier.weight(1f)) { set(Draft.svcPick(d, i)); notify(if (sv.group == "sub") R.string.svc_fill_sub else R.string.svc_fill_fac) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    if (list.size > 6 && !all) SheetButton(stringResource(R.string.svc_all, list.size), modifier = Modifier.padding(top = 8.dp)) { all = true }
}

/** `.svc button` din q8a: inițiala pe fundalul furnizorului și numele; cel puțin 48 dp înălțime. */
@Composable
private fun ProviderTile(i: Int, sv: Config.Svc, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(c.surface).border(1.dp, c.outline, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp).testTag("svc_$i"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF000000 or sv.color.removePrefix("#").toLong(16))), contentAlignment = Alignment.Center) {
            Text(sv.name.take(1), color = Color.White, fontWeight = FontWeight.W800, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(sv.name, fontWeight = FontWeight.W700, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
