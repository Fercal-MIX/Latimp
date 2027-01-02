package ro.latimp.app.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.LocalRl
import ro.latimp.app.agenda.OfficialLinks
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.truthy
import ro.latimp.app.family.LocalInFamily
import ro.latimp.app.ui.LtSheet
import ro.latimp.core.Agenda
import ro.latimp.core.Config
import ro.latimp.core.ItemRules
import ro.latimp.core.QuickAdd
import ro.latimp.core.Saved
import ro.latimp.core.Steps

/** Salvarea din formular și din tutorial: `saveItem`, apoi `roll`, pe care site-ul îl rulează la desenare (o zi de naștere din 1990 devine aniversarea care vine). */
internal fun saveDraft(state: JsonObject, draft: JsonObject, today: LocalDate, newId: () -> String): Saved =
    ItemRules.save(state, draft, today, newId).let { if (it is Saved.Ok) it.copy(state = Agenda.roll(it.state, today)) else it }

/** Mesajele din [Saved.Err], în limba aplicației. */
internal val SAVE_ERRORS = mapOf(
    "Alege o dată validă" to R.string.err_date, "Alege luna și anul" to R.string.err_month, "Completează numele și prețul" to R.string.err_name_price,
    "Completează un nume" to R.string.err_name, "Completează numărul sau numele mașinii" to R.string.err_car, "Alege data la care se termină proba" to R.string.err_trial,
    "" to R.string.err_gone, // elementul editat nu mai există
)

/**
 * Foaia „Termen nou” / „Editează” (`drawItem` din q3b, suprascris în q3c, q8a, q8b, q8i, q8j), fără ce intră la etapele următoare.
 * [draft] e obiectul `cur`; [editing] ascunde grupurile ca pe site. „Salvează” trece prin `ItemRules.save`: la `Err` apare mesajul site-ului și foaia rămâne,
 * la `Ok` starea nouă se scrie prin [onUpdate] (calculată pe starea din acel moment, nu pe cea desenată), apoi [onSaved] și [onDismiss]. „Șterge” apare doar la editare și doar dacă [onDelete] există (Task 4).
 */
@Composable
fun EditSheet(
    state: JsonObject, draft: JsonObject, editing: Boolean, today: LocalDate,
    onUpdate: ((JsonObject) -> JsonObject?) -> JsonObject?, onDelete: (() -> Unit)?, onDismiss: () -> Unit,
    newId: () -> String = { ItemRules.uid() }, fx: JsonObject? = null, onSaved: () -> Unit = {},
    reminder: @Composable (JsonObject) -> Unit = {}, // `chLine` (q8b): linia „Memento: …” a ciornei
    guard: TapGuard = remember { TapGuard(android.os.SystemClock::elapsedRealtime) }, // atingerea dublă la pași
    onCarField: (ref: JsonElement?, k: String, v: String) -> Unit = { _, _, _ -> }, // `k.fr=v;save()` / `k.eu=v;save()` (q8a): se scrie pe mașină imediat, nu la „Salvează”
    documents: @Composable (JsonObject?) -> Unit = {}, // `attBox`: documentele termenului salvat, `null` = termen nou
) = key(draft) { EditSheetBody(state, draft, editing, today, onUpdate, onDelete, onDismiss, newId, fx, onSaved, reminder, guard, onCarField, documents) } // altă ciornă = foaie nouă: nu se mai poate salva ciorna veche

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSheetBody(
    state: JsonObject, draft: JsonObject, editing: Boolean, today: LocalDate,
    onUpdate: ((JsonObject) -> JsonObject?) -> JsonObject?, onDelete: (() -> Unit)?, onDismiss: () -> Unit, newId: () -> String, fx: JsonObject?, onSaved: () -> Unit, reminder: @Composable (JsonObject) -> Unit, guard: TapGuard, onCarField: (JsonElement?, String, String) -> Unit, documents: @Composable (JsonObject?) -> Unit,
) {
    val cars = remember(state) { (state["cars"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList() }
    val opened = remember { Draft.carInit(draft, cars) }
    var d by remember { mutableStateOf(opened) }
    var confirmDelete by remember { mutableStateOf(false) } // `cur.del` din delItem: primul tap cere confirmarea, al doilea șterge
    val snack = remember { SnackbarHostState() }; val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val msgs = SAVE_ERRORS.mapValues { stringResource(it.value) }
    val set: (JsonObject) -> Unit = { d = Draft.carInit(it, cars) }
    val rl = LocalRl.current
    val rate = remember(fx, rl) { Draft.rate(fx, rl) }
    fun toast(msg: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(msg) } }
    val g = Draft.text(d, "g")
    val c = MaterialTheme.colorScheme

    var step by remember { mutableStateOf("") } // „Pas nou”: scris, dar neadăugat
    var quick by remember { mutableStateOf("") } // „Adaugă din text”: scris, dar necitit
    val fromText = truthy(d["fromText"])
    fun fill() { // `qaGo`: ce s-a citit înlocuiește ciorna
        if (truthy(d["fromText"])) return // a doua atingere, prelucrată înainte să dispară rândul
        if (quick.isBlank()) return toast(ctx.getString(R.string.qa_empty))
        val f = QuickAdd.parse(quick, today, cars)
        // deviere: site-ul pierde nota scrisă și, când textul nu spune nicio mașină, o pune pe prima în locul celei alese
        val keep = if (f.g == "auto" && Draft.text(d, "g") == "auto" && f.n.isEmpty()) setOf("car", "n") else emptySet()
        set(JsonObject(QuickAdd.draft(f, today) + d.filter { (k, _) -> k in keep || k == "note" && Draft.text(d, k).isNotBlank() })); quick = ""
        scope.launch { scroll.scrollTo(0) } // „Salvează” e jos, iar ce s-a completat începe sus
        if (f.d == null) toast(ctx.getString(R.string.qa_no_date))
    }
    var saved by remember { mutableStateOf(false) } // o a doua atingere, prelucrată înainte să dispară foaia, ar adăuga termenul nou încă o dată
    fun save() {
        if (saved) return
        // deviere: pe site rândul scris și necitit se pierde. Aici completează formularul neatins; în cel completat cu mâna trece doar în nota goală. O atingere dublă nu are voie să și salveze ce nu a văzut nimeni
        if (d == opened && quick.isNotBlank()) { guard.allow("qa_save"); return fill() }
        if (truthy(d["fromText"]) && !guard.allow("qa_save")) return
        val ready = if (quick.isNotBlank() && Draft.text(d, "note").isBlank()) Draft.with(d, "note" to JsonPrimitive(quick)) else d
        var res: Saved? = null; var noRoom = false
        onUpdate { cur ->
            val ok = saveDraft(cur, Draft.grab(ready, rate, draft), today, newId).also { res = it } as? Saved.Ok
            // deviere: pe site pasul scris și neadăugat se pierde. Lista plină oprește salvarea, ca un câmp greșit
            if (ok == null || step.isBlank()) ok?.state else Steps.add(ok.state, ok.id, step).takeIf { it !== ok.state }.also { noRoom = it == null }
        }
        when (val r = res) {
            null -> {}
            is Saved.Ok -> if (noRoom) toast(ctx.getString(R.string.step_no_room)) else { saved = true; onSaved(); onDismiss() }
            is Saved.Err -> toast(msgs[r.message] ?: r.message)
        }
    }

    LtSheet(onDismiss) {
        Box {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                Text(stringResource(if (editing) R.string.edit_title_edit else R.string.edit_title_new), style = MaterialTheme.typography.headlineSmall)
                // shortcut: `can("quick_add")` vine la etapa 6; până atunci rândul e deschis tuturor, ca pe site în modul gratuit
                if (!editing && !fromText) QuickAddBox(quick, { quick = it }, ::fill)
                // shortcut: toate cele 8 grupuri sunt deschise; etapa 6 pune gate("cat_extra") pe cele care nu sunt gratuite
                if (!editing) Pills {
                    ItemRules.GORD.forEach { k -> Pill(stringResource(groupLabel(k)), g == k) { set(Draft.setG(d, k, cars)) } }
                }
                if (fromText) FromTextNote()
                key(fromText) { GroupFields(d, cars, set, editing, fx, today, rl, onCar = { k, v -> onCarField(d["car"], k, v) }, notify = ::toast) } // luna cardului scrisă înainte nu rămâne peste cea citită din text
                if (Draft.showsSpecial(d)) SpecialRow(Draft.specialOn(d)) { set(Draft.with(d, "sp" to JsonPrimitive(it))) }
                FieldLabel(stringResource(R.string.f_note))
                TextBox("f_note", Draft.text(d, "note"), { set(Draft.with(d, "note" to JsonPrimitive(it))) },
                    stringResource(if (g == "auto") R.string.ph_note_auto else R.string.ph_note), max = 80)
                // shortcut: memento propriu (f_rd) și km sunt în spatele can()/fHid() (q3c:75-76); etapa 6
                OfficialLinks(d, endPad = 0.dp, minHeight = 48.dp)  // `offLinks(cur)` după nota: linkurile oficiale ale tipului, în browser
                if (Draft.showsMute(d)) CheckRow("f_mu", stringResource(R.string.f_mute), Draft.flag(d, "mu")) { set(Draft.with(d, "mu" to JsonPrimitive(it))) }
                if (!Draft.flag(d, "ex") && !Draft.flag(d, "mu")) reminder(d)
                if (g == "auto") { // shortcut: `can("item_history")` vine la etapa 6, ca la istoric
                    FieldLabel(stringResource(R.string.f_cost))
                    TextBox("f_cost", Draft.text(d, "p"), { set(Draft.with(d, "p" to JsonPrimitive(it))) }, decimal = true)
                }
                if (LocalInFamily.current && g != "sub") CheckRow("f_sh", stringResource(R.string.fam_share), truthy(d["sh"])) { set(Draft.with(d, "sh" to JsonPrimitive(it))) }
                // shortcut: `can("steps")` și `can("item_history")` vin la etapa 6; până atunci pașii și istoricul sunt deschise tuturor
                if (editing) state.item(Draft.text(draft, "id"))?.let { x -> // termenul șters între timp nu mai are nici pași, nici documente
                    StepsBlock(x, guard, step, { step = it }, onUpdate) { toast(ctx.getString(it)) }
                    HistoryBlock(x, d)
                    documents(x)
                } else documents(null)
                Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetButton(stringResource(R.string.btn_save), primary = true, onClick = ::save)
                    SheetButton(stringResource(R.string.btn_cancel), onClick = onDismiss)
                    if (editing && onDelete != null) SheetButton(stringResource(if (confirmDelete) R.string.btn_delete_again else R.string.btn_delete), danger = true, onClick = { if (confirmDelete) onDelete() else confirmDelete = true })
                }
            }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).imePadding()) // deasupra tastaturii
        }
    }
}

internal fun groupLabel(g: String): Int = when (g) {
    "sub" -> R.string.gn_sub; "fac" -> R.string.gn_fac; "auto" -> R.string.gn_auto; "casa" -> R.string.gn_casa
    "san" -> R.string.gn_san; "doc" -> R.string.gn_doc; "fis" -> R.string.gn_fis; else -> R.string.gn_per
}

/** `.btn` din q1.html: plin cu accentul (principal), pe fundal (secundar) sau cu text roșu (ștergere); oprit, pălește tot (`.btn:disabled`). */
@Composable
internal fun SheetButton(label: String, primary: Boolean = false, danger: Boolean = false, card: Boolean = false, modifier: Modifier = Modifier, enabled: Boolean = true, brush: androidx.compose.ui.graphics.Brush? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).alpha(if (enabled) 1f else 0.6f).clip(RoundedCornerShape(16.dp)).then(if (brush != null) Modifier.background(brush) else Modifier.background(if (primary) c.primary else if (card) c.surfaceVariant else c.surface)).then(if (card) Modifier.border(1.dp, c.outline, RoundedCornerShape(16.dp)) else Modifier) // card: `.btn.alt` (q1) = --card cu inel --ln
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (brush != null) androidx.compose.ui.graphics.Color.White else if (primary) c.onPrimary else if (danger) c.error else c.onSurface, fontWeight = FontWeight.W700, textAlign = TextAlign.Center) } // și textul pe două rânduri
}

/** Foaia de jos a acțiunilor (Amână, Rezolvă, Cum anulezi, contul): același înveliș ca la [EditSheet]. [onBack]: vezi [LtSheet]. */
@Composable
internal fun SheetScaffold(onDismiss: () -> Unit, onBack: (() -> Unit)? = null, scroll: ScrollState = rememberScrollState(), content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    LtSheet(onDismiss, onBack) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp), content = content)
    }
}
