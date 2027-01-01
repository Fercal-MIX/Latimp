package ro.latimp.app.first

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.CardPreview
import ro.latimp.app.agenda.LocalRl
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.doneButton
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.agenda.with
import ro.latimp.app.edit.DateBox
import ro.latimp.app.edit.Draft
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.IC_CAKE
import ro.latimp.app.edit.IC_CAR
import ro.latimp.app.edit.IC_RECEIPT
import ro.latimp.app.edit.IC_REPEAT
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.Select
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox
import ro.latimp.app.edit.saveDraft
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.family.Said
import ro.latimp.app.remind.IC_BELL
import ro.latimp.core.Agenda
import ro.latimp.core.Config
import ro.latimp.core.ItemRules
import ro.latimp.core.LifeEvents
import ro.latimp.core.Reminders
import ro.latimp.core.Saved

private val IC_DOC = siteIcon("doc", "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M6.5 11a2 2 0 1 0 4 0a2 2 0 1 0-4 0z", "M5.5 16c.6-1.6 1.7-2.4 3-2.4s2.4.8 3 2.4M14 10h4M14 14h4")
private val IC_CAL = siteIcon("cal", "M6 5h12a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M4 10h16M8 3v4M16 3v4")
private val IC_OK = siteIcon("ok", "M5 12.5l4.5 4.5L19 7.5")

/** `TUT` (q9z): un început din ecranul gol, cu întrebările lui. [missing] = mesajul când numele lipsește; `null` = numele e opțional. */
enum class Start(
    internal val g: String, internal val t: String?, internal val icon: ImageVector, @StringRes internal val label: Int,
    @StringRes internal val who: Int, @StringRes internal val field: Int, @StringRes internal val hint: Int, @StringRes internal val missing: Int?,
    @StringRes internal val whenIs: Int, @StringRes internal val whereIs: Int,
) {
    RCA("auto", "rca", IC_CAR, R.string.tyn_rca, R.string.tut_rca_who, R.string.f_car_name, R.string.ph_car, R.string.tut_no_car, R.string.tut_valid, R.string.tut_rca_where),
    ITP("auto", "itp", IC_CAR, R.string.tyn_itp, R.string.tut_itp_who, R.string.f_car_name, R.string.ph_car, R.string.tut_no_car, R.string.tut_valid, R.string.tut_itp_where),
    BILL("fac", null, IC_RECEIPT, R.string.add_fac, R.string.q_bill, R.string.nl_fac, R.string.ph_fac, null, R.string.tut_bill_when, R.string.tut_bill_where),
    SUB("sub", null, IC_REPEAT, R.string.add_sub, R.string.tut_sub_who, R.string.f_name, R.string.tut_sub_ph, R.string.tut_no_sub, R.string.tut_sub_when, R.string.tut_sub_where),
    ID("doc", "ci", IC_DOC, R.string.t0_id, R.string.tut_id_who, R.string.tut_name_opt, R.string.ph_doc, null, R.string.tut_id_when, R.string.tut_id_where),
    BIRTHDAY("per", "zi", IC_CAKE, R.string.add_zi, R.string.tut_zi_who, R.string.f_name, R.string.ph_doc, R.string.tut_no_name, R.string.tut_zi_when, R.string.tut_zi_where),
}

/** Foile etapei 4b în care se scrie sau se alege, în `ViewModel`: trec peste rotire și peste blocarea cu PIN, dar nu ajung în starea salvată la sistem și nici pe disc. */
class FirstText {
    /** Tutorialul: începutul ales, pasul (1–3) și ciorna; `null` = închis. */
    var start by mutableStateOf<Start?>(null); private set
    var step by mutableIntStateOf(1)
    var draft by mutableStateOf(JsonObject(emptyMap()))
    /** Ce e ales în „Ce ai în viața ta?”; `null` = foaia e închisă. */
    var profile by mutableStateOf<List<String>?>(null)
    /** „Eveniment de viață”; `null` = foaia e închisă. */
    var life by mutableStateOf<Life?>(null)
    data class Life(val kind: LifeEvents.Kind, val date: LocalDate, /** Rândurile bifate sau debifate de om; celelalte urmează data: cele trecute stau nebifate. */ val picked: Map<Int, Boolean> = emptyMap())

    val isOpen get() = start != null || profile != null || life != null

    /** `tutStart`: ciorna formularului, fără dată; mașina care există e propusă după nume, ca în formular. */
    fun begin(s: Start, state: JsonObject, today: LocalDate) {
        val car = if (s.g == "auto") ((state["cars"] as? JsonArray)?.firstOrNull() as? JsonObject)?.str("n") else null
        draft = ItemRules.draftNew(s.g, s.t, today).with("d", JsonPrimitive("")).with("n", JsonPrimitive(car.orEmpty())); step = 1; start = s
    }
    fun end() { start = null; draft = JsonObject(emptyMap()) }
    /** Un pas înapoi; din primul, afară. */
    fun back() { if (step > 1) step-- else end() }
}

/** [many] coloane dacă încap cu mărimea de text a telefonului, altfel [few]: [fixed] dp de margini și [text] sp pentru cuvintele cele mai lungi de pe un rând. */
@Composable
internal fun columns(many: Int, few: Int, fixed: Int, text: Int): Int = if (LocalConfiguration.current.screenWidthDp >= fixed + text * LocalDensity.current.fontScale) many else few

/** Pătrate egale pe rând, cu înălțimea celui mai înalt. */
@Composable
internal fun <T> Tiles(items: List<T>, columns: Int, tile: @Composable (T, Modifier) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { row.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) } } }
    }

/** `.lkb` și `.acts button`: text colorat, cu ținta de 48 dp; [quiet] = `.g`. [about]: despre ce e vorba, pentru TalkBack, când același buton se repetă. */
@Composable
internal fun TextLink(tag: String, @StringRes label: Int, quiet: Boolean = false, about: String? = null, onClick: () -> Unit) = TextLink(tag, stringResource(label), quiet, about, onClick)

@Composable
internal fun TextLink(tag: String, text: String, quiet: Boolean = false, about: String? = null, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.defaultMinSize(48.dp, 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).testTag(tag).then(if (about != null) Modifier.semantics { contentDescription = "$text: $about" } else Modifier).padding(horizontal = 6.dp), Alignment.Center) {
        Text(text, color = if (quiet) cs.onSurfaceVariant else cs.primary, fontSize = 15.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center)
    }
}

/** Ecranul gol (`t0Html`, q9z): șase începuturi sau, cu [sub], doar abonamentul. [onUnsure] `null` = profilul e ales deja. */
// shortcut: „Din poză” vine cu etapa 5
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FirstCard(sub: Boolean, onStart: (Start) -> Unit, onOther: () -> Unit, onUnsure: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme; val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(shape).background(cs.surfaceVariant).border(1.dp, cs.outline, shape).padding(horizontal = 14.dp, vertical = 20.dp).testTag("first_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Drawing()
        Text(stringResource(if (sub) R.string.t0_sub_title else R.string.t0_title), Modifier.padding(top = 10.dp, bottom = 6.dp).semantics { heading() }, fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = (-0.48).sp, fontWeight = FontWeight.W800, textAlign = TextAlign.Center)
        Text(stringResource(if (sub) R.string.t0_sub_body else R.string.t0_body), Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp), color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        if (sub) SheetButton(stringResource(R.string.t0_guided), primary = true, modifier = Modifier.testTag("first_guided")) { onStart(Start.SUB) }
        else {
            Tiles(Start.entries, columns(2, 1, 164, 190)) { s, m ->
                Row(m.heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(cs.background).clickable(role = Role.Button) { onStart(s) }.testTag("start_" + s.name.lowercase()).padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(s.icon, null, Modifier.size(20.dp), tint = cs.primary)
                    Text(stringResource(s.label), fontSize = 15.sp, fontWeight = FontWeight.W700)
                }
            }
            FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                TextLink("first_other", R.string.add_alt, onClick = onOther)
                if (onUnsure != null) TextLink("first_unsure", R.string.t0_unsure, onClick = onUnsure)
            }
        }
    }
}

/** `T0A`: foaia de calendar cu „+”. */
@Composable
private fun Drawing() {
    val cs = MaterialTheme.colorScheme
    Canvas(Modifier.size(112.dp)) {
        scale(size.width / 112f, Offset.Zero) {
            fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Color = cs.primary, width: Float = 4f) = drawLine(color, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)
            drawCircle(cs.primary.copy(alpha = .1f), 52f, Offset(56f, 56f))
            for (fill in listOf(true, false)) drawRoundRect(if (fill) cs.surfaceVariant else cs.primary, Offset(28f, 32f), Size(56f, 52f), CornerRadius(12f), if (fill) androidx.compose.ui.graphics.drawscope.Fill else Stroke(4f))
            line(28f, 48f, 84f, 48f); line(42f, 25f, 42f, 37f); line(70f, 25f, 70f, 37f)
            line(42f, 60f, 52f, 60f, cs.primary.copy(alpha = .45f)); line(42f, 71f, 60f, 71f, cs.primary.copy(alpha = .45f))
            drawCircle(Color(0xFFB03D0B), 15f, Offset(80f, 80f)); line(80f, 73f, 80f, 87f, Color.White, 3.5f); line(73f, 80f, 87f, 80f, Color.White, 3.5f)
        }
    }
}

/** Tutorialul primului termen (`tutDraw`, `tutNext`, q9z): numele, data, cum arată în agendă. Până la [onSave] nu se scrie nimic; el spune ce lipsește sau `null` = salvat. */
@Composable
internal fun Tutorial(state: JsonObject, text: FirstText, guard: TapGuard, today: LocalDate, now: Instant, onSave: () -> Int?) {
    val q = text.start ?: return
    val cs = MaterialTheme.colorScheme; val step = text.step
    var miss by remember(step) { mutableStateOf<Int?>(null) }
    var misses by remember { mutableIntStateOf(0) } // câte apăsări au găsit ceva lipsă: fiecare se anunță din nou
    val focus = remember { FocusRequester() }
    LaunchedEffect(misses) { if (misses > 0 && text.step == 1) focus.requestFocus() }
    fun put(k: String, v: String) { text.draft = text.draft.with(k, JsonPrimitive(v)); miss = null }
    fun other() = text.draft.str("t") == "xf" // „Altă factură” e doar un nume, deci îl cere (`ItemRules.save`)
    fun next() {
        if (!guard.allow("tut")) return // „Continuă” și „Salvează” stau în același loc
        val d = text.draft; val missing = if (other()) R.string.tut_no_name else q.missing
        miss = when (text.step) {
            1 -> if (missing != null && Draft.text(d, "n").isBlank()) missing else if (q == Start.SUB && Draft.text(d, "p").toDoubleOrNull()?.let { it >= 0 } != true) R.string.tut_no_price else null
            2 -> if (Agenda.okDate(d.str("d"))) null else R.string.tut_no_date
            else -> onSave()
        }
        if (miss != null) misses++ else if (text.step < 3) text.step++
    }
    SheetScaffold(text::end, onBack = text::back, scroll = remember(step) { ScrollState(0) }) {
        val title = stringResource(if (step == 1) q.who else if (step == 2) q.whenIs else R.string.tut_looks)
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Polite }) {
            Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                for (i in 1..3) Box(Modifier.size(26.dp, 6.dp).background(if (i <= step) cs.primary else cs.outline, CircleShape))
                Text(stringResource(R.string.tut_step, step), Modifier.weight(1f), color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.End)
            }
            Text(title, style = MaterialTheme.typography.headlineSmall)
        }
        if (step == 1) {
            val label = stringResource(if (other()) R.string.f_name else q.field)
            if (q == Start.BILL) { val names = typeNames(); Pills { Draft.types("fac").forEach { t -> Pill(names[t] ?: t, text.draft.str("t") == t, minHeight = 48.dp) { text.draft = Draft.setT(text.draft, t); miss = null } } } }
            FieldLabel(label)
            TextBox("f_n", Draft.text(text.draft, "n"), { put("n", it) }, stringResource(q.hint), max = 40, onDone = ::next,
                modifier = (if (miss != R.string.tut_no_price) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = label })
            if (q == Start.SUB) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val price = stringResource(R.string.f_price); val pays = stringResource(R.string.f_billing)
                Column(Modifier.weight(1f)) {
                    FieldLabel(price)
                    TextBox("f_p", Draft.text(text.draft, "p"), { put("p", it) }, decimal = true, onDone = ::next, modifier = (if (miss == R.string.tut_no_price) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = price })
                }
                Column(Modifier.weight(1f)) { FieldLabel(pays); Select("f_c", listOf("m" to stringResource(R.string.billing_m), "y" to stringResource(R.string.billing_y)), Draft.text(text.draft, "c"), pays) { put("c", it) } }
            }
        } else if (step == 2) {
            val label = stringResource(R.string.f_date)
            Text(stringResource(q.whereIs), Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant)
            FieldLabel(label); DateBox("f_d", Draft.text(text.draft, "d"), label) { put("d", it) }
        } else {
            val made = remember(state, text.draft, today) { (saveDraft(state, text.draft, today) { "tut" } as? Saved.Ok)?.let { it.state.item(it.id) } }
            if (made != null) Looks(state, made, q, today, now)
        }
        miss?.let { key(misses) { Said(it, bad = true) } }
        SheetButton(stringResource(if (step == 3) R.string.tut_save else R.string.tut_next), primary = true, modifier = Modifier.padding(top = 18.dp).testTag("tut_next"), onClick = ::next)
        SheetButton(stringResource(if (step == 1) R.string.btn_cancel else R.string.lock_back), card = true, modifier = Modifier.padding(top = 8.dp).testTag("tut_back")) { if (guard.allow("tut")) text.back() }
    }
}

/** Pasul al treilea: cardul termenului [x], cum va fi salvat, și ce face aplicația cu el. */
@Composable
private fun Looks(state: JsonObject, x: JsonObject, q: Start, today: LocalDate, now: Instant) {
    val n = Agenda.left(x.str("d")!!, today); val rl = LocalRl.current
    CardPreview(x, state, today, Modifier.padding(top = 14.dp, bottom = 6.dp).testTag("tut_card"))
    Fact(IC_CAL, if (n == 0) stringResource(R.string.tut_today) else if (n < 0) stringResource(R.string.tut_past) else count(R.plurals.tut_left, n))
    Reminders.firstRem(state, x, now, ZoneId.systemDefault(), rl)?.let { Fact(IC_BELL, if (it == 0) stringResource(R.string.tut_rem_day) else count(R.plurals.tut_rem, it)) }
    Fact(IC_OK, when {
        q == Start.SUB -> stringResource(R.string.tut_after_pay)
        q == Start.BIRTHDAY -> stringResource(R.string.tut_after_birthday)
        Config.guide(x.str("t"), rl) != null -> stringResource(R.string.tut_after_solve)
        else -> stringResource(R.string.tut_after_done, stringResource(doneButton(q.g).label))
    })
}

@Composable
private fun count(@PluralsRes id: Int, n: Int) = pluralStringResource(id, n, n)

@Composable
private fun Fact(icon: ImageVector, text: String) = Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
    Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    Text(text, Modifier.weight(1f))
}
