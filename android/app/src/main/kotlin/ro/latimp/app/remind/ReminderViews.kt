package ro.latimp.app.remind

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.LocalRl
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.itemTitle
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.truthy
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.ui.roContext
import ro.latimp.core.Agenda
import ro.latimp.core.Reminders

internal val IC_BELL = siteIcon("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0")

// ---------------------------------------------------------------- istoricul, în limba ecranului

private val DUE = Regex("""^(A expirat|Termenul e azi|Termenul e mâine|Termenul e în (\d+) zile)(?:,? pe (\d{1,2}) (\p{L}{3})\p{L}*)?\.(?: Și încă (\d+) termene?\.)?$""")
private val MONTHS = listOf("ian jan", "feb", "mar", "apr", "mai may", "iun jun", "iul jul", "aug", "sep", "oct", "noi nov", "dec")

/** Istoricul se păstrează în română (ajunge și pe site): aici textul trece în limba ecranului. Ce nu e scris de `remCheck` rămâne cum e. */
internal fun historyBody(ctx: Context, s: String, en: Boolean): String {
    if (s == roContext(ctx).getString(R.string.ntf_test_body)) return ctx.getString(R.string.ntf_test_body)
    val (what, n, day, month, more) = DUE.find(s)?.destructured ?: return s
    val m = MONTHS.indexOfFirst { month.isNotEmpty() && month.lowercase() in it.split(' ') } + 1
    val date = if (day.isEmpty()) LocalDate.of(2000, 1, 1) else runCatching { LocalDate.of(2000, m, day.toInt()) }.getOrNull() ?: return s // an bisect: 29 februarie există; anul nu apare în text
    return Reminders.dueText(if (what == "A expirat") -1 else if (what.endsWith("azi")) 0 else if (what.endsWith("mâine")) 1 else n.toInt(), date, more.toIntOrNull() ?: 0, en)
}

/** Titlul din istoric: numele tipului trece și el în limba ecranului. */
internal fun historyTitle(ctx: Context, s: String): String {
    val (k, ro) = typeNames(roContext(ctx)).entries.firstOrNull { s == it.value || s.startsWith(it.value + " · ") } ?: return s
    return typeNames(ctx).getValue(k) + s.removePrefix(ro)
}

// ---------------------------------------------------------------- bannerul, prima întrebare, linia din formular

/** O notificare desenată: `#pb` și `.npv`. */
@Composable
private fun Notice(title: String, body: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme; val shape = RoundedCornerShape(20.dp)
    Row(modifier.fillMaxWidth().background(cs.surfaceVariant, shape).border(1.dp, cs.outline, shape).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).background(Color(0xFF1C7752), RoundedCornerShape(10.dp)), Alignment.Center) { Icon(painterResource(R.drawable.ic_notif), null, Modifier.size(24.dp), tint = Color.White) }
        Column {
            Text(stringResource(R.string.ntf_now), color = cs.onSurfaceVariant, fontSize = 12.sp)
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.W700)
            Text(body, fontSize = 14.sp)
        }
    }
}

/** Bannerul arătat la [at]. Trece peste rotire cu timpul rămas; `nl` s-a mutat deja, deci altfel s-ar pierde. */
internal class ShownBanner(val title: String, val body: String, val at: Long) {
    companion object {
        val Saver = listSaver<ShownBanner?, Any>({ b -> if (b == null) emptyList() else listOf(b.title, b.body, b.at) }, { l -> if (l.isEmpty()) null else ShownBanner(l[0] as String, l[1] as String, l[2] as Long) })
    }
}

/** Bannerul din aplicație (`pushBanner`, q5c, cu intrarea din q8i): stă 6,5 s, mai mult dacă telefonul cere timp în plus pentru citit; atingerea duce la Agendă. */
@Composable
internal fun ReminderBanner(b: ShownBanner, clock: () -> Long, still: Boolean, top: Dp, modifier: Modifier, onOpen: () -> Unit, onGone: () -> Unit) {
    val ctx = LocalContext.current; val en = appLocale().language != "ro"
    val a11y = LocalAccessibilityManager.current
    val gone by rememberUpdatedState(onGone)
    val left = remember(b) { (a11y?.calculateRecommendedTimeoutMillis(6500, containsIcons = false, containsText = true, containsControls = true) ?: 6500) - (clock() - b.at).coerceAtLeast(0) }
    val p = remember(b) { Animatable(if (left > 0 && (still || clock() - b.at > 1000)) 1f else 0f) } // după rotire e deja intrat
    LaunchedEffect(b) {
        if (left <= 0) return@LaunchedEffect gone() // ecran refăcut mult mai târziu
        launch { p.animateTo(1f, spring(.55f, 260f)) }
        delay(left)
        if (!still) p.animateTo(0f, tween(300))
        gone()
    }
    val shape = RoundedCornerShape(20.dp)
    val (title, body) = remember(b, ctx) { historyTitle(ctx, b.title) to historyBody(ctx, b.body, en) }
    Notice(title, body, modifier.padding(start = 12.dp, end = 12.dp, top = top + 10.dp).widthIn(max = 440.dp)
        .graphicsLayer { translationY = -30.dp.toPx() * (1 - p.value); scaleX = .86f + .14f * p.value; scaleY = scaleX; alpha = p.value.coerceIn(0f, 1f) }
        .shadow(18.dp, shape).clip(shape).clickable(role = Role.Button, onClick = onOpen).semantics { liveRegion = LiveRegionMode.Polite }.testTag("banner"))
}

/** „Vrei să-ți amintim la timp?” (`primeOpen`, q8b, cu previzualizarea din q8i), o singură dată, după primul termen, [x]; `null` = după conectare, când contul le vrea și telefonul nu le are. [onMail]: doar cât serverul trimite e-mailuri. Diferență voită: când niciun memento obișnuit nu mai încape înainte de termen, site-ul spune „chiar în ziua”, ceea ce nu se întâmplă; aici nu se spune nicio zi. */
@Composable
internal fun PrimeSheet(state: JsonObject, x: JsonObject?, joined: Boolean, today: LocalDate, now: Instant, phone: PhoneSwitch, still: Boolean, onMail: (() -> Unit)?, onDismiss: () -> Unit) = SheetScaffold(onDismiss) {
    if (x != null) x.str("d")?.takeIf { Agenda.okDate(it) }?.let { LocalDate.parse(it) }?.let { due ->
        val p = remember { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(Unit) { if (!still) { delay(160); p.animateTo(1f, spring(.55f, 220f)) } }
        Notice(itemTitle(x), Reminders.dueText(ChronoUnit.DAYS.between(today, due).toInt(), due, 0, appLocale().language != "ro"),
            Modifier.clearAndSetSemantics { }.graphicsLayer { translationY = -26.dp.toPx() * (1 - p.value); scaleX = .82f + .18f * p.value; scaleY = scaleX; alpha = p.value.coerceIn(0f, 1f) })
    }
    Text(stringResource(R.string.prm_title), Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text(if (joined) stringResource(R.string.prm_account) else if (x == null) stringResource(R.string.prm_what) else { val title = itemTitle(x); val h = Reminders.hour(state).toString(); when (val d = Reminders.firstRem(state, x, now, ZoneId.systemDefault(), LocalRl.current)) { null -> stringResource(R.string.prm_what); 0 -> stringResource(R.string.prm_what_0, title, h); else -> pluralStringResource(R.plurals.prm_what_n, d, title, h, d) } }, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gap = Modifier.padding(top = 8.dp)
    if (phone.push == PushState.Denied) {
        NoteText(stringResource(R.string.ntf_blocked))
        SheetButton(stringResource(R.string.ntf_open_settings), primary = true, modifier = gap.testTag("prm_settings")) { onDismiss(); phone.openSettings() }
    } else SheetButton(stringResource(R.string.prm_yes), primary = true, modifier = gap.testTag("prm_yes")) { onDismiss(); phone.turnOn() }
    if (onMail != null) SheetButton(stringResource(R.string.prm_mail), card = true, modifier = gap.testTag("prm_mail")) { onDismiss(); onMail() }
    SheetButton(stringResource(R.string.prm_later), card = true, modifier = gap.testTag("prm_later"), onClick = onDismiss)
    NoteText(stringResource(R.string.prm_note))
}

/** `chLine` (q8b): pe unde și când vine memento-ul termenului [x], în formular. Deviere: „Pornește” cere permisiunea pe loc; pe site închide foaia și pierde ce ai scris. */
@Composable
internal fun ReminderLine(state: JsonObject, x: JsonObject, phone: PhoneSwitch) {
    val cs = MaterialTheme.colorScheme
    var tapped by remember { mutableStateOf(false) } // un refuz mai vechi, din altă parte, nu se arată aici
    val on = phone.push == PushState.On; val mail = truthy(state.nt["mail"])
    val how = stringResource(if (on && mail) R.string.rem_by_both else if (on) R.string.rem_by_phone else if (mail) R.string.rem_by_mail else R.string.rem_by_app)
    val days = Reminders.days(state, x, LocalRl.current).first.sortedDescending().map { if (it < 2) dayWords(it) else pluralStringResource(R.plurals.rem_n_before, it, it) }
    val whole = stringResource(R.string.rem_sum_one, (listOf(how) + days).joinToString(", "), Reminders.hour(state).toString()) + "."
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(if (on || mail) cs.primaryContainer else cs.tertiaryContainer).padding(horizontal = 12.dp, vertical = 10.dp).testTag("rem_line")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(IC_BELL, null, Modifier.size(20.dp))
            Text(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(stringResource(R.string.rem_line)) }; append(" $whole") }, Modifier.weight(1f), fontSize = 14.sp)
        }
        // insula e sub foaie, deci răspunsul stă aici
        val declined = tapped && phone.declined
        if (!on && !mail && (declined || phone.push == PushState.Denied)) Text(stringResource(if (declined) R.string.ntf_not_on else R.string.ntf_blocked), Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 14.sp, fontWeight = FontWeight.W700)
        if (!on && !mail) Box(Modifier.align(Alignment.End)) {
            if (phone.push == PushState.Denied) Action("rem_line_settings", R.string.ntf_open_settings, onClick = phone.openSettings) else Action("rem_line_on", R.string.ntf_turn_on) { tapped = true; phone.turnOn() }
        }
    }
}
