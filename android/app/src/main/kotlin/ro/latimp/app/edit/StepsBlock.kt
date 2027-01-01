package ro.latimp.app.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.doneButton
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.truthy
import ro.latimp.app.first.CloseButton
import ro.latimp.app.remind.Line
import ro.latimp.core.Agenda
import ro.latimp.core.ItemRules
import ro.latimp.core.Steps

/** `STP` în limba aplicației. În agendă se scrie textul românesc, ca pe site, care îl traduce la fel la afișare. */
private val NAMES = mapOf(
    "Programare la stație" to R.string.st_station, "Talonul și cartea mașinii" to R.string.st_carpapers, "Plata" to R.string.st_payment, "Compară oferte" to R.string.st_compare,
    "Plătește polița" to R.string.st_pay_policy, "Păstrează polița" to R.string.st_keep_policy, "Cumpără de pe site-ul oficial" to R.string.st_official, "Păstrează dovada plății" to R.string.st_proof,
    "Programare la service" to R.string.st_garage, "Ulei și filtre" to R.string.st_oil, "Lista de verificat" to R.string.st_checklist, "Programare online" to R.string.st_online,
    "Poze și acte" to R.string.st_photos, "Taxa" to R.string.st_fee, "Programare" to R.string.st_appointment, "Acte" to R.string.st_papers, "Fișa medicală" to R.string.st_medical,
    "Verifică dacă a sosit cardul nou" to R.string.st_card_arrived, "Activează cardul" to R.string.st_card_on, "Verifică suma la primărie" to R.string.st_townhall, "Plătește" to R.string.st_pay,
    "Plătește a doua rată" to R.string.st_second, "Adună actele" to R.string.st_gather, "Completează declarația" to R.string.st_return, "Sună firma de service" to R.string.st_firm,
    "Programează vizita" to R.string.st_visit, "Programare la veterinar" to R.string.st_vet, "Carnetul de sănătate" to R.string.st_booklet, "Sună o firmă autorizată ANRE" to R.string.st_anre,
    "Programează revizia" to R.string.st_overhaul, "Citește indexul" to R.string.st_meter, "Trimite-l în aplicația furnizorului" to R.string.st_send_meter,
)

@Composable
private fun stepName(t: String) = NAMES[t]?.let { stringResource(it) } ?: t

private fun JsonObject.steps() = (this["ss"] as? JsonArray).orEmpty()
private fun JsonObject.number(k: String) = str(k)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }

/** Pașii termenului salvat [x] (`stepBox`, q5f). Se scriu pe loc prin [onUpdate], fără ciorna formularului; `ItemRules.save` nu atinge `ss`. [typed]: ce e scris și neadăugat, pe care îl ia și „Salvează”. */
@Composable
internal fun StepsBlock(x: JsonObject, guard: TapGuard, typed: String, onTyped: (String) -> Unit, onUpdate: ((JsonObject) -> JsonObject?) -> JsonObject?, notify: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme; val id = x.str("id").orEmpty()
    val list = x.steps().map { it as? JsonObject }; val full = list.size >= Steps.MAX
    fun change(f: (JsonObject) -> JsonObject) = onUpdate { cur -> f(cur).takeIf { it !== cur } } != null
    // lista se poate schimba din cont între desenare și atingere: pe locul [i] trebuie să fie tot pasul [t]
    fun at(i: Int, t: String?, f: (JsonObject) -> JsonObject) = change { cur -> if ((cur.item(id)?.steps()?.getOrNull(i) as? JsonObject)?.str("t") == t) f(cur) else cur }
    // aceeași gardă pentru propuneri și pentru „Adaugă”: după prima atingere, propunerea următoare vine sub deget
    fun add(t: String) = change { Steps.add(it, id, t) }
    fun addTyped() { if (!guard.allow("step_add")) return; if (typed.isBlank()) notify(R.string.step_missing) else if (add(typed)) onTyped("") else if (full) notify(R.string.step_no_room) }

    FieldLabel(stringResource(R.string.steps))
    list.forEachIndexed { i, s ->
        val t = s?.str("t"); val done = truthy(s?.get("dn")); val name = stepName(t.orEmpty())
        if (i > 0) Line()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).toggleable(done, role = Role.Checkbox) { at(i, t) { cur -> Steps.toggle(cur, id, i) } }.testTag("step_$i"), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, null)
                Text(name, Modifier.padding(start = 10.dp), color = if (done) cs.onSurfaceVariant else cs.onSurface, textDecoration = if (done) TextDecoration.LineThrough else null)
            }
            CloseButton("step_del_$i", stringResource(R.string.step_remove, name)) { if (guard.allow("step_del")) at(i, t) { cur -> Steps.remove(cur, id, i) } }
        }
    }
    if (full) NoteText(stringResource(R.string.steps_full))
    val more = if (full) emptyList() else remember(x) { Steps.suggested(x) }
    if (more.isNotEmpty()) Pills { more.forEachIndexed { i, t -> Pill("+ " + stepName(t), false, "step_sug_$i", 48.dp) { if (guard.allow("step_add")) add(t) } } }
    if (full && typed.isEmpty()) return // un text rămas fără loc stă la vedere
    val label = stringResource(R.string.step_new)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        TextBox("step_new", typed, onTyped, label, max = 60, onDone = { if (typed.isNotBlank()) addTyped() }, modifier = Modifier.weight(1f).semantics { contentDescription = label })
        SheetButton(stringResource(R.string.prof_add), card = true, modifier = Modifier.width(IntrinsicSize.Max).testTag("step_add"), onClick = ::addTyped)
    }
}

/** Istoricul termenului salvat [x] (`histBox`, q5e): ultimele zece, cele noi primele. [d] = ciorna. Diferență voită: gol, apare doar unde butonul „Gata” lasă istoric (`renew`); site-ul îl promite peste tot. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryBlock(x: JsonObject, d: JsonObject) {
    val loc = appLocale(); val past = (x["hist"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>(); val g = Draft.text(d, "g")
    if (past.isEmpty() && g != "fac" && !((g == "auto" || g in ItemRules.XT) && Draft.repValue(d) > 0)) return
    FieldLabel(stringResource(R.string.hist))
    if (past.isEmpty()) NoteText(stringResource(R.string.hist_none, stringResource(doneButton(g).label)))
    past.takeLast(10).asReversed().forEachIndexed { i, e ->
        val day = e.str("d")?.takeIf(Agenda::okDate)?.let(LocalDate::parse)
        val paid = e.number("p")?.let { stringResource(R.string.price_lei, money(it, loc)) } ?: "–"
        FlowRow(Modifier.fillMaxWidth().testTag("hist_$i").semantics(mergeDescendants = true) { }.padding(top = 8.dp), Arrangement.SpaceBetween) {
            Text(day?.let { shortDate(it, loc) + " ${it.year}" } ?: "–", Modifier.padding(end = 12.dp))
            Text(paid + (e.number("km")?.let { " · " + stringResource(R.string.hist_km, money(it, loc)) } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
