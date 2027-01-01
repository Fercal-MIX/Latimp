package ro.latimp.app.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.first.FirstText
import ro.latimp.app.first.Head
import ro.latimp.app.first.Tiles
import ro.latimp.app.first.columns
import ro.latimp.core.LifeEvents
import ro.latimp.core.LifeEvents.Kind

/** Pașii din `LEV`, după numele lor de pe site. */
private val STEPS = mapOf(
    "Impozit mașină" to R.string.life_s_tax,
    "Preaviz la chirie" to R.string.life_s_notice, "Curent: contract nou" to R.string.life_s_power, "Gaz: contract nou" to R.string.life_s_gas, "Internet: contract nou" to R.string.life_s_net, "Adresa nouă în buletin" to R.string.life_s_address,
    "Certificat de naștere" to R.string.life_s_birth, "Cerere alocație" to R.string.life_s_benefit, "Control pediatru" to R.string.life_s_doctor, "Cerere concediu creștere copil" to R.string.life_s_leave,
    "Locația și avansul" to R.string.life_s_venue, "Invitațiile" to R.string.life_s_invites, "Actele la starea civilă" to R.string.life_s_registry, "Buletin pe numele nou" to R.string.life_s_id,
    "Verifică pașaportul" to R.string.life_s_passport, "Asigurare de călătorie" to R.string.life_s_insurance, "Check-in online" to R.string.life_s_checkin,
    "Contract și fișa postului" to R.string.life_s_contract, "Primul salariu" to R.string.life_s_salary, "Sfârșitul perioadei de probă" to R.string.life_s_trial,
)

internal fun lifeLabel(k: Kind): Int = when (k) {
    Kind.car -> R.string.car_new_title; Kind.move -> R.string.life_move; Kind.baby -> R.string.life_baby; Kind.wed -> R.string.life_wed; Kind.trip -> R.string.life_trip; Kind.job -> R.string.life_job
}

/** „Eveniment de viață” (`lifeOpen`, q9w): evenimentul, data, pașii bifați. [onAdd] primește rândurile alese. */
@Composable
internal fun LifeSheet(state: JsonObject, text: FirstText, today: LocalDate, onAdd: (List<LifeEvents.Row>) -> Unit) {
    val e = text.life ?: return
    val cs = MaterialTheme.colorScheme; val ctx = LocalContext.current; val types = typeNames(); val loc = appLocale()
    val rows = LifeEvents.rows(state, e.kind, e.date, today) { t, n -> STEPS[n]?.let { ctx.getString(it) } ?: n.ifEmpty { types[t] ?: t } }
    val on = rows.filter { !it.dup && (e.picked[it.i] ?: (it.date >= today)) } // diferență voită: pe site și pașii trecuți pornesc bifați
    SheetScaffold({ text.life = null }) {
        Head(R.string.life_title, R.string.life_body)
        Box(Modifier.padding(top = 8.dp).selectableGroup()) {
            Tiles(Kind.entries, columns(3, 2, 84, 200)) { k, m ->
                Box(m.heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(if (k == e.kind) cs.primary else cs.background)
                    .selectable(k == e.kind, role = Role.RadioButton) { if (k != text.life?.kind) text.life = FirstText.Life(k, LifeEvents.defaultDate(k, today)) }.testTag("life_$k").padding(6.dp), Alignment.Center) {
                    Text(stringResource(lifeLabel(k)), color = if (k == e.kind) cs.onPrimary else cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center)
                }
            }
        }
        val label = stringResource(when (e.kind) { Kind.wed -> R.string.life_date_wed; Kind.trip -> R.string.life_date_trip; else -> R.string.f_date })
        FieldLabel(label)
        DateBox("life_date", "${e.date}", label) { d -> text.life = text.life?.copy(date = LocalDate.parse(d)) }
        Column(Modifier.padding(top = 10.dp)) {
            for (r in rows) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(r in on, enabled = !r.dup, role = Role.Checkbox) { yes -> text.life = text.life?.let { it.copy(picked = it.picked + (r.i to yes)) } }
                    .testTag("life_row_${r.i}").padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(r in on, null, enabled = !r.dup)
                Column(Modifier.padding(start = 10.dp)) {
                    val day = shortDate(r.date, loc) + if (r.date.year != today.year) " ${r.date.year}" else ""
                    Text(r.name, Modifier.alpha(if (r.dup) .6f else 1f)) // motivul de dedesubt rămâne citeț
                    Text(if (r.dup) stringResource(R.string.life_dup) else if (r.date < today) stringResource(R.string.life_late, day) else if (r.rep > 0) stringResource(R.string.life_repeats, day) else day, color = cs.onSurfaceVariant, fontSize = 13.sp)
                }
            }
        }
        NoteText(stringResource(R.string.life_note))
        SheetButton(pluralStringResource(R.plurals.life_add, on.size, on.size), primary = true, enabled = on.isNotEmpty(), modifier = Modifier.padding(top = 14.dp).testTag("life_go")) { onAdd(on) }
        SheetButton(stringResource(R.string.btn_cancel), card = true, modifier = Modifier.padding(top = 8.dp)) { text.life = null }
    }
}
